import assert from "node:assert/strict";
import test from "node:test";

const endpoint = process.env.DOS4ALL_WEBVIEW_CDP;

test("DOSBox aspect-corrected frames contain every scanline, including after partial updates", {
  skip: endpoint ? false : "set DOS4ALL_WEBVIEW_CDP for a disposable Android emulator",
  timeout: 60000,
}, async () => {
  const targets = await (await fetch(`${endpoint}/json`)).json();
  const page = targets.find(target => target.title === "Dos4All Player" && target.type === "page");
  assert.ok(page, "open the player on the disposable emulator first");
  const socket = new WebSocket(page.webSocketDebuggerUrl);
  await new Promise((resolve, reject) => {
    socket.onopen = resolve;
    socket.onerror = reject;
  });
  let id = 0;
  const pending = new Map();
  socket.onmessage = ({ data }) => {
    const message = JSON.parse(data);
    if (!pending.has(message.id)) return;
    const { resolve, reject } = pending.get(message.id);
    pending.delete(message.id);
    if (message.error) reject(new Error(JSON.stringify(message.error)));
    else resolve(message.result);
  };
  const send = (method, params = {}) => new Promise((resolve, reject) => {
    const next = ++id;
    pending.set(next, { resolve, reject });
    socket.send(JSON.stringify({ id: next, method, params }));
  });
  try {
    await send("Page.reload", { ignoreCache: true });
    await new Promise(resolve => setTimeout(resolve, 1500));
    const result = await send("Runtime.evaluate", {
      awaitPromise: true, returnByValue: true,
      expression: `(async () => {
        await new Promise((resolve, reject) => {
          const script = document.createElement("script");
          script.src = "../emulators/emulators.js";
          script.onload = resolve;
          script.onerror = reject;
          document.head.appendChild(script);
        });
        emulators.pathPrefix = new URL("../emulators/", location.href).href;
        // Mode 13h: fill each row with its row index, then blink the first pixel.
        const program = new Uint8Array([
          0xb8,0x13,0x00,0xcd,0x10,0xb8,0x00,0xa0,0x8e,0xc0,0x31,0xff,
          0xba,0xc8,0x00,0x88,0xd0,0xb9,0x40,0x01,0xf3,0xaa,0x4a,0x75,0xf6,
          0x26,0x80,0x36,0x00,0x00,0x01,0xeb,0xf8
        ]);
        const frames = [];
        for (const mode of [0x13, 0x12]) for (const aspect of [false, true]) {
          const contents = program.slice();
          contents[1] = mode;
          if (mode === 0x12) {
            contents[13] = 0xe0;
            contents[14] = 0x01;
            contents[18] = 0x50;
            contents[19] = 0x00;
          }
          const ci = await emulators.dosboxWorker([
            {dosboxConf:"[render]\\naspect=" + aspect +
              "\\nscaler=normal2x\\n[autoexec]\\n@echo off\\nmount c .\\nc:\\npattern.com\\n",
              jsdosConf:{version:"8.5.3"}},
            {path:"pattern.com",contents}
          ], {audioWorklet:false});
          let latest = null;
          let updates = 0;
          let partialUpdates = 0;
          ci.events().onFrame(rgb => {
            if (ci.width() !== (mode === 0x13 ? 320 : 640)) return;
            if (latest?.length === rgb.length) {
              let changedTop = false, changedElsewhere = false;
              for (let i = 0; i < rgb.length; i++) {
                if (latest[i] === rgb[i]) continue;
                if (i < ci.width() * 3 * 2) changedTop = true;
                else { changedElsewhere = true; break; }
              }
              if (changedTop && !changedElsewhere) partialUpdates++;
            }
            latest = rgb.slice();
            updates++;
          });
          await new Promise(resolve => setTimeout(resolve, 2500));
          const width = ci.width(), height = ci.height();
          const rows = [];
          let inconsistentRows = 0;
          if (latest) for (let y = 0; y < height; y++) {
            const start = (y * width + 8) * 3;
            const color = [...latest.slice(start, start + 3)];
            let signature = 2166136261;
            for (let i = start; i < (y + 1) * width * 3; i++) {
              signature = Math.imul(signature ^ latest[i], 16777619) >>> 0;
            }
            rows.push(signature);
            if (mode === 0x13) for (let x = 9; x < width; x++) {
              const offset = (y * width + x) * 3;
              if (color.some((value, channel) => latest[offset + channel] !== value)) {
                inconsistentRows++;
                break;
              }
            }
          }
          frames.push({mode,aspect,width,height,updates,partialUpdates,rows,inconsistentRows});
          await ci.exit();
        }
        return frames;
      })()`,
    });
    assert.ok(!result.exceptionDetails, JSON.stringify(result.exceptionDetails));
    const [normal, corrected, vgaNormal, vgaCorrected] = result.result.value;
    assert.deepEqual([normal.width, normal.height], [320, 200]);
    assert.deepEqual([corrected.width, corrected.height], [320, 240]);
    assert.ok(normal.partialUpdates > 2 && corrected.partialUpdates > 2,
      "repeated first-scanline updates leave the rest of the framebuffer intact");
    assert.equal(normal.inconsistentRows, 0, "source scanlines are complete");
    assert.equal(corrected.inconsistentRows, 0, "aspect-corrected scanlines are complete");
    const runs = rows => rows.reduce((result, color) => {
      if (result.at(-1)?.color === color) result.at(-1).count++;
      else result.push({color,count:1});
      return result;
    }, []);
    const sourceRuns = runs(normal.rows), correctedRuns = runs(corrected.rows);
    assert.deepEqual(correctedRuns.map(row => row.color), sourceRuns.map(row => row.color),
      "the corrected framebuffer preserves every source scanline in order");
    assert.ok(correctedRuns.every((row, i) =>
      row.count >= sourceRuns[i].count && row.count <= sourceRuns[i].count * 2),
    "aspect correction duplicates rows without a missing or stale lower strip");
    for (const frame of [vgaNormal, vgaCorrected]) {
      assert.deepEqual([frame.width, frame.height], [640, 480]);
      assert.ok(frame.partialUpdates > 2);
      assert.equal(frame.rows.length, 480);
      assert.ok(new Set(frame.rows).size > 2, "the VGA pattern was drawn");
    }
    assert.deepEqual(vgaCorrected.rows, vgaNormal.rows,
      "640x480 pixels are unchanged when no aspect expansion is needed");
  } finally {
    socket.close();
  }
});
