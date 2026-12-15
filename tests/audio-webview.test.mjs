import assert from "node:assert/strict";
import test from "node:test";

const endpoint = process.env.DOS4ALL_WEBVIEW_CDP;

test("packaged DOSBox worker keeps its sample clock and pitch", {
  skip: endpoint ? false : "set DOS4ALL_WEBVIEW_CDP for a disposable Android emulator",
  timeout: 60000,
}, async t => {
  const targets = await (await fetch(`${endpoint}/json`)).json();
  const page = targets.find(target => target.title === "Dos4All Player" && target.type === "page");
  assert.ok(page, "open the Dos4All player on the Android emulator first");
  const socket = new WebSocket(page.webSocketDebuggerUrl);
  await new Promise((resolve, reject) => {
    socket.onopen = resolve;
    socket.onerror = reject;
  });
  let id = 0;
  const pending = new Map();
  socket.onmessage = ({data}) => {
    const message = JSON.parse(data);
    if (!pending.has(message.id)) return;
    const {resolve, reject} = pending.get(message.id);
    pending.delete(message.id);
    if (message.error) reject(new Error(JSON.stringify(message.error)));
    else resolve(message.result);
  };
  const send = (method, params = {}) => new Promise((resolve, reject) => {
    const next = ++id;
    pending.set(next, {resolve, reject});
    socket.send(JSON.stringify({id:next, method, params}));
  });
  try {
    await send("Page.reload", {ignoreCache:true});
    await new Promise(resolve => setTimeout(resolve, 2000));
    const expression = `(async () => {
      await new Promise((resolve, reject) => {
        const script = document.createElement("script");
        script.src = "../emulators/emulators.js";
        script.onload = resolve;
        script.onerror = reject;
        document.head.appendChild(script);
      });
      emulators.pathPrefix = new URL("../emulators/", location.href).href;
      const speakerTone = new Uint8Array([
        0xb0,0xb6,0xe6,0x43,0xb8,0x98,0x0a,0xe6,0x42,0x88,0xe0,0xe6,0x42,
        0xe4,0x61,0x0c,0x03,0xe6,0x61,0xb4,0x86,0xb9,0x98,0x00,0xba,0x80,
        0x96,0xcd,0x15,0xe4,0x61,0x24,0xfc,0xe6,0x61,0xcd,0x20
      ]);
      // OPL F-number 580 at block 4 produces approximately 440 Hz.
      const oplWrites = [
        [0x20,0x21],[0x23,0x21],[0x40,0x3f],[0x43,0x00],
        [0x60,0xf0],[0x63,0xf0],[0x80,0x00],[0x83,0x00],
        [0xc0,0x01],[0xa0,0x44],[0xb0,0x32],
      ];
      const oplTone = new Uint8Array([
        ...oplWrites.flatMap(([register,value]) =>
          [0xba,0x88,0x03,0xb0,register,0xee,0x42,0xb0,value,0xee]),
        0xb4,0x86,0xb9,0x98,0x00,0xba,0x80,0x96,0xcd,0x15,
        0xba,0x88,0x03,0xb0,0xb0,0xee,0x42,0xb0,0x12,0xee,0xcd,0x20,
      ]);
      const results = [];
      for (const [rate,source] of [
        [22050,"speaker"],[44100,"speaker"],[48000,"speaker"],[49716,"speaker"],[49716,"opl"],
      ]) {
        const tone = source === "opl" ? oplTone : speakerTone;
        const config = "[cpu]\\\\ncycles=auto\\\\n[mixer]\\\\nrate=" + rate +
          "\\\\n[sblaster]\\\\noplrate=" + rate +
          "\\\\n[autoexec]\\\\nmount c .\\\\nc:\\\\ntone.com\\\\n";
        const ci = await Promise.race([
          emulators.dosboxWorker(
            [{dosboxConf:config.replaceAll("\\\\n","\\n"),jsdosConf:{version:"8.5.3"}},
             {path:"tone.com",contents:tone.slice()}], {audioWorklet:false}),
          new Promise((_, reject) => setTimeout(() => reject(Error("DOSBox worker startup timed out")), 10000)),
        ]);
        let samples = 0, crossings = 0, previous = 0;
        const start = performance.now();
        ci.events().onSoundPush(block => {
          samples += block.length;
          for (const sample of block) {
            if (previous <= 0 && sample > 0) crossings++;
            previous = sample;
          }
        });
        await new Promise(resolve => setTimeout(resolve, 5000));
        const elapsed = (performance.now() - start) / 1000;
        results.push({source,rate,reportedRate:ci.soundFrequency(),samplesPerSecond:samples/elapsed,
          pitch:crossings*rate/samples});
        ci.exit();
      }
      return results;
    })()`;
    let timer;
    const result = await Promise.race([
      send("Runtime.evaluate", {expression, awaitPromise:true, returnByValue:true}),
      new Promise((_, reject) => {
        timer = setTimeout(() => reject(new Error("WebView audio probe timed out")), 45000);
      }),
    ]).finally(() => clearTimeout(timer));
    assert.ok(!result.exceptionDetails, JSON.stringify(result.exceptionDetails));
    assert.equal(result.result.value.length, 5);
    for (const item of result.result.value) {
      t.diagnostic(JSON.stringify(item));
      assert.equal(item.reportedRate, item.rate);
      assert.ok(Math.abs(item.samplesPerSecond / item.rate - 1) < 0.06, JSON.stringify(item));
      assert.ok(item.pitch > 420 && item.pitch < 460, JSON.stringify(item));
    }
  } finally {
    socket.close();
  }
});
