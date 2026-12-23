import assert from "node:assert/strict";
import { spawn } from "node:child_process";
import { createServer } from "node:http";
import { mkdtemp, mkdir, readFile, rm, writeFile } from "node:fs/promises";
import { tmpdir } from "node:os";
import path from "node:path";
import { fileURLToPath } from "node:url";
import test from "node:test";

const browser = process.env.DOS4ALL_LAYOUT_BROWSER;
const root = fileURLToPath(new URL("../", import.meta.url));
const delay = ms => new Promise(resolve => setTimeout(resolve, ms));

test("landscape controls and pause menu fit, and closing waits for a successful save", {
  skip: browser ? false : "set DOS4ALL_LAYOUT_BROWSER to a Chromium executable",
  timeout: 120000
}, async t => {
  const profile = await mkdtemp(path.join(tmpdir(), "dos4all-layout-"));
  const server = createServer(async (request, response) => {
    try {
      const url = new URL(request.url, "http://localhost");
      const relative = decodeURIComponent(url.pathname).replace(/^\/+/, "");
      const source = relative.startsWith("player/")
        ? path.join(root, "android-app", "app", "src", "main", "assets", relative)
        : relative.endsWith(".json")
          ? path.join(root, "control-profiles", relative)
          : path.join(root, "build", "dos4all-runtime", relative);
      if (!source.startsWith(root) || relative.split("/").includes("..")) throw Error("Invalid path");
      const bytes = await readFile(source);
      const type = { ".js": "text/javascript", ".mjs": "text/javascript", ".css": "text/css",
        ".html": "text/html", ".json": "application/json", ".wasm": "application/wasm" }[path.extname(source)];
      response.writeHead(200, { "Content-Type": type ?? "application/octet-stream" });
      response.end(bytes);
    } catch (error) {
      response.writeHead(404);
      response.end(error.message);
    }
  });
  await new Promise(resolve => server.listen(0, "127.0.0.1", resolve));
  const child = spawn(browser, ["--headless=new", "--no-first-run", "--no-default-browser-check",
    "--remote-debugging-port=0", `--user-data-dir=${profile}`, "about:blank"], { stdio: "ignore" });
  let socket;
  let send;
  try {
    let port;
    for (let attempt = 0; attempt < 100; attempt++) {
      try { port = (await readFile(path.join(profile, "DevToolsActivePort"), "utf8")).split("\n")[0]; }
      catch (error) { if (error.code !== "ENOENT") throw error; }
      if (port) break;
      await delay(100);
    }
    assert.ok(port, "headless browser started");
    const targets = await (await fetch(`http://127.0.0.1:${port}/json`)).json();
    socket = new WebSocket(targets.find(target => target.type === "page").webSocketDebuggerUrl);
    await new Promise((resolve, reject) => { socket.onopen = resolve; socket.onerror = reject; });
    let next = 0;
    const pending = new Map();
    socket.onmessage = ({ data }) => {
      const result = JSON.parse(data);
      const call = pending.get(result.id);
      if (!call) return;
      pending.delete(result.id);
      clearTimeout(call.timer);
      if (result.error) call.reject(Error(JSON.stringify(result.error)));
      else call.resolve(result.result);
    };
    send = (method, params = {}) => new Promise((resolve, reject) => {
      const id = ++next;
      const timer = setTimeout(() => { pending.delete(id); reject(Error(`${method} timed out`)); }, 30000);
      pending.set(id, { resolve, reject, timer });
      socket.send(JSON.stringify({ id, method, params }));
    });
    const evaluate = async expression => {
      const result = await send("Runtime.evaluate", { expression, returnByValue: true, awaitPromise: true });
      assert.ok(!result.exceptionDetails, JSON.stringify(result.exceptionDetails));
      return result.result.value;
    };
    await send("Page.navigate", { url: `http://127.0.0.1:${server.address().port}/player/player.html` });
    for (let attempt = 0; attempt < 100; attempt++) {
      if (await evaluate("Boolean(window.Dos4AllPlayer && window.Dos)")) break;
      await delay(100);
    }
    await evaluate(`(async () => {
      window.libraryReturns = 0;
      window.settingsRequests = 0;
      window.Dos4All = {
        requestLibraryState(gameId) { Dos4AllPlayer.setLibraryState(gameId, false, false, false); },
        returnToLibrary() { libraryReturns++; },
        openSettings() { settingsRequests++; }
      };
      await new Promise((resolve,reject) => {
        const script = document.createElement("script"); script.src = "../emulators/emulators.js";
        script.onload = resolve; script.onerror = reject; document.head.appendChild(script);
      });
      emulators.pathPrefix = new URL("../emulators/", location.href).href;
      const bundle = await (await emulators.bundle()).autoexec("echo Layout regression fixture").toUint8Array();
      window.layoutFixtureBundle = bundle;
      const originalFetch = window.fetch;
      window.fetch = (url, options) => String(url).includes("/installed/layout.jsdos")
        ? Promise.resolve(new Response(bundle.slice())) : originalFetch(url, options);
      const originalDos = window.Dos;
      window.keyEvents = [];
      window.mouseEvents = [];
      window.Dos = (node, options) => {
        const callback = options.onEvent;
        options.onEvent = (event, ci) => {
          if (event === "ci-ready") {
            const send = ci.sendKeyEvent.bind(ci);
            ci.sendKeyEvent = (key, down) => { keyEvents.push([key,down]); send(key,down); };
            const mouse = ci.sendMouseButton.bind(ci);
            ci.sendMouseButton = (button, down) => { mouseEvents.push([button,down]); mouse(button,down); };
          }
          callback?.(event, ci);
        };
        window.layoutPlayer = originalDos(node, options);
        return layoutPlayer;
      };
      await Dos4AllPlayer.launch("/installed/layout.jsdos", "layout:synthetic", "Keyboard layout fixture");
    })()`);
    for (let attempt = 0; attempt < 150; attempt++) {
      if (await evaluate("document.getElementById('loading').hidden")) break;
      await delay(100);
    }
    assert.equal(await evaluate("document.getElementById('loading').hidden"), true, "synthetic DOS frame rendered");

    const geometry = () => evaluate(`(() => {
      const visible = node => node.checkVisibility() && node.getBoundingClientRect().width > 0;
      const rect = node => {
        const r = node.getBoundingClientRect();
        return { label: node.textContent, x:r.x, y:r.y, right:r.right, bottom:r.bottom, width:r.width, height:r.height };
      };
      const keys = [...document.querySelectorAll("[data-key-code]")].filter(visible);
      const failures = [];
      for (const key of keys) {
        const r = rect(key);
        if (r.x < 0 || r.y < 0 || r.right > innerWidth + 1 || r.bottom > innerHeight + 1)
          failures.push("offscreen: " + r.label);
        if (key.scrollWidth > key.clientWidth + 1 || key.scrollHeight > key.clientHeight + 1)
          failures.push("clipped label: " + r.label);
        if (!key.contains(document.elementFromPoint(r.x + r.width/2, r.y + r.height/2)))
          failures.push("obscured: " + r.label);
      }
      for (let i=0; i<keys.length; i++) for (let j=i+1; j<keys.length; j++) {
        const a=rect(keys[i]), b=rect(keys[j]);
        if (Math.min(a.right,b.right)-Math.max(a.x,b.x)>1 && Math.min(a.bottom,b.bottom)-Math.max(a.y,b.y)>1)
          failures.push("overlap: " + a.label + "/" + b.label);
      }
      const player = rect(document.getElementById("player"));
      const container = rect(document.getElementById("player-container"));
      const shortcuts = document.getElementById("dos4all-tap-shortcuts");
      if (visible(shortcuts)) {
        const bar = rect(shortcuts);
        if (Math.abs(bar.x - container.x - 8) > 1 || Math.abs(container.right - bar.right - 8) > 1)
          failures.push("bottom shortcut bar does not span the container");
        const rail = rect(document.getElementById("dos4all-tap-right"));
        if (Math.abs(bar.right - rail.right) > 1 || Math.abs(bar.height - rail.width) > 1 || rail.bottom > bar.y)
          failures.push("control bars are not uniformly aligned");
        const bottomStyle = getComputedStyle(shortcuts.firstElementChild);
        const rightStyle = getComputedStyle(document.querySelector("#dos4all-tap-right button"));
        if (bottomStyle.borderRadius !== rightStyle.borderRadius || bottomStyle.padding !== rightStyle.padding ||
          bottomStyle.fontSize !== rightStyle.fontSize)
          failures.push("shortcut key styles are inconsistent");
      }
      if (keys.some(key => { const r=rect(key); return r.x < player.right-1 && r.right > player.x+1 &&
        r.y < player.bottom-1 && r.bottom > player.y+1; })) failures.push("controls overlap player");
      return { failures, keys:keys.length, keyboards:[...document.querySelectorAll(".dos4all-keyboard")].filter(visible).length,
        right:[...document.querySelectorAll("#dos4all-tap-right button")].filter(visible).map(rect),
        bottom:[...document.querySelectorAll("#dos4all-tap-shortcuts button")].filter(visible).map(rect) };
    })()`);
    const screenshot = async name => {
      if (!process.env.DOS4ALL_LAYOUT_SCREENSHOTS) return;
      await mkdir(process.env.DOS4ALL_LAYOUT_SCREENSHOTS, { recursive: true });
      const { data } = await send("Page.captureScreenshot", { format: "png" });
      await writeFile(path.join(process.env.DOS4ALL_LAYOUT_SCREENSHOTS, `${name}.png`), Buffer.from(data, "base64"));
    };
    for (const [width, height] of [[853,480], [960,540], [1280,720], [640,360]]) {
      await send("Emulation.setDeviceMetricsOverride", { width, height, deviceScaleFactor: 1, mobile: false });
      await evaluate("Dos4AllPlayer.setPaused(false)");
      await delay(150);
      const bars = await geometry();
      assert.deepEqual(bars.failures, [], `${width}x${height} tap bars`);
      assert.equal(bars.right.length, 9);
      assert.equal(bars.bottom.length, 22);
      assert.ok(bars.bottom.every(key => Math.abs(key.y - bars.bottom[0].y) < 1));
      if (width === 853) await screenshot("landscape-tap-bars");
      await evaluate("Dos4AllPlayer.toggleDirectTouch()");
      assert.equal(await evaluate("document.getElementById('mouse-click-button').textContent"), "Click: Left", "touch clicks default to left");
      const defaultPoint = await evaluate("(() => { const r = document.querySelector('#player canvas').getBoundingClientRect(); return {x:r.x+r.width/2,y:r.y+r.height/2}; })()");
      await send("Input.dispatchTouchEvent", { type:"touchStart", touchPoints:[defaultPoint] });
      await send("Input.dispatchTouchEvent", { type:"touchEnd", touchPoints:[] });
      assert.deepEqual(await evaluate("mouseEvents.splice(0)"), [[0,true],[0,false]], "game touch sends a left mouse click by default");
      await evaluate("document.getElementById('mouse-click-button').click()");
      const pointer = await evaluate(`(() => {
        const button = document.getElementById("mouse-click-button");
        const r = button.getBoundingClientRect();
        const canvas = document.querySelector("#player canvas").getBoundingClientRect();
        return { visible:button.checkVisibility(), label:button.textContent, pressed:button.getAttribute("aria-pressed"),
          fits:r.x >= 0 && r.right <= innerWidth && r.bottom <= innerHeight &&
            button.contains(document.elementFromPoint(r.x+r.width/2,r.y+r.height/2)),
          point:{x:canvas.x+canvas.width/2,y:canvas.y+canvas.height/2} };
      })()`);
      assert.equal(pointer.visible && pointer.fits, true, `${width}x${height} mouse-click switch fits`);
      assert.equal(pointer.label, "Click: Right");
      assert.equal(pointer.pressed, "true");
      assert.deepEqual((await geometry()).failures, [], `${width}x${height} pointer controls fit`);
      await send("Input.dispatchTouchEvent", { type:"touchStart", touchPoints:[pointer.point] });
      await send("Input.dispatchTouchEvent", { type:"touchEnd", touchPoints:[] });
      assert.deepEqual(await evaluate("mouseEvents.splice(0)"), [[1,true],[1,false]], "switch selects right touch click");
      if (width === 853) await screenshot("landscape-pointer-click-switch");
      await evaluate("document.getElementById('mouse-click-button').click()");
      await send("Input.dispatchTouchEvent", { type:"touchStart", touchPoints:[pointer.point] });
      await send("Input.dispatchTouchEvent", { type:"touchEnd", touchPoints:[] });
      assert.deepEqual(await evaluate("mouseEvents.splice(0)"), [[0,true],[0,false]], "switch restores left touch click");
      await evaluate("Dos4AllPlayer.toggleDirectTouch()");
      assert.equal(await evaluate("document.getElementById('mouse-click-button').hidden"), true);
      await evaluate("Dos4AllPlayer.toggleControls()");
      await delay(100);
      const full = await geometry();
      assert.deepEqual(full.failures, [], `${width}x${height} full keyboard`);
      assert.equal(full.keyboards, 1);
      assert.equal(full.keys, 81);
      // Mount the real js-dos keyboard too, reproducing the previously duplicated layers.
      await evaluate(`document.querySelector("#player .sidebar-button svg#Layer_1").closest(".sidebar-button").click()`);
      await delay(100);
      assert.equal((await geometry()).keyboards, 1, "fallback suppresses the built-in layer");
      if (width === 853) await screenshot("landscape-full-keyboard");
      await evaluate("Dos4AllPlayer.toggleControls()");
      await delay(100);
      const builtIn = await geometry();
      assert.deepEqual(builtIn.failures, [], `${width}x${height} built-in keyboard`);
      assert.equal(builtIn.keyboards, 1);
      if (width === 853) {
        await evaluate("layoutPlayer.setSoftFullscreen(true)");
        await delay(100);
        assert.deepEqual((await geometry()).failures, [], "fullscreen keyboard");
        await screenshot("landscape-fullscreen-keyboard");
        await evaluate("layoutPlayer.setSoftFullscreen(false)");
        await delay(100);
      }
      if (width === 853) await screenshot("landscape-built-in-keyboard");
      const positions = await evaluate(`[290,259,340,65,257].map(code => {
        const r = document.querySelector('#player [data-key-code="' + code + '"]').getBoundingClientRect();
        return { x:r.x+r.width/2, y:r.y+r.height/2 };
      })`);
      for (const position of positions) {
        await send("Input.dispatchMouseEvent", { type:"mousePressed", ...position, button:"left", clickCount:1 });
        await send("Input.dispatchMouseEvent", { type:"mouseReleased", ...position, button:"left", clickCount:1 });
      }
      assert.deepEqual(await evaluate("keyEvents.splice(0)"),
        [290,259,340,65,257].flatMap(code => [[code,true],[code,false]]));
      await evaluate(`document.querySelector("#player .sidebar-button svg#Layer_1").closest(".sidebar-button").click()`);
      await delay(100);
      await evaluate("Dos4AllPlayer.setPaused(true)");
      const menu = await evaluate(`(() => {
        const panel = document.getElementById("pause-panel");
        const bounds = panel.getBoundingClientRect();
        const actions = [...panel.querySelectorAll("button,select")].filter(node => node.checkVisibility());
        return { scrolls:panel.scrollHeight > panel.clientHeight + 1,
          actions:actions.length, failures:actions.filter(node => {
            const r = node.getBoundingClientRect();
            return r.x < bounds.x || r.right > bounds.right || r.y < bounds.y || r.bottom > bounds.bottom ||
              !node.contains(document.elementFromPoint(r.x+r.width/2,r.y+r.height/2));
          }).map(node => node.id) };
      })()`);
      const reachableActions = await evaluate("(() => { const p = document.getElementById('pause-panel'); return [...p.querySelectorAll('button,select')].filter(n => n.checkVisibility()).map(n => { n.scrollIntoView({block:'nearest'}); const r=n.getBoundingClientRect(); const b=p.getBoundingClientRect(); return r.x>=b.x && r.right<=b.right && r.y>=b.y && r.bottom<=b.bottom && n.contains(document.elementFromPoint(r.x+r.width/2,r.y+r.height/2)); }); })()");
      assert.deepEqual(reachableActions.filter(reachable => !reachable), [], "all pause actions remain reachable by scrolling");
      if (width > 640) assert.equal(menu.scrolls, false, "larger pause menus fit without scrolling");
      else assert.equal(menu.scrolls, true, "the smallest pause menu uses its scrollable panel");
      assert.equal(menu.actions, 8, "six buttons and two visible game-setting selectors");
      assert.equal(await evaluate(`(() => {
        const before = settingsRequests;
        document.getElementById("pause-settings-button").click();
        return settingsRequests === before + 1 && document.getElementById("gamepad-button") === null &&
          document.getElementById("back-button") === null;
      })()`), true, "one Settings entry reaches the native gamepad/MIDI menu");
      await evaluate("Dos4AllPlayer.toggleGamepadSettings(); Dos4AllPlayer.toggleGamepadSettings()");
      assert.equal(await evaluate("document.activeElement.id"), "pause-settings-button",
        "gamepad settings return focus to the consolidated Settings entry");
      if (width === 853) await screenshot("landscape-pause-menu");
      t.diagnostic(`${width}x${height}: controls and pause menu fit; input press/release delivered`);
    }
    const close = await evaluate(`(async () => {
      const originalSave = layoutPlayer.save;
      layoutPlayer.save = () => new Promise(() => {});
      const started = performance.now();
      await Dos4AllPlayer.closeGame();
      const elapsed = performance.now() - started;
      const returnedImmediately = libraryReturns === 1;
      layoutPlayer.save = originalSave;
      return {returnedImmediately, elapsed};
    })()`);
    assert.equal(close.returnedImmediately, true, "Close game returns to the library without waiting for a pending save");
    assert.ok(close.elapsed < 1000, `Close game completes within one second (actual ${close.elapsed.toFixed(1)}ms)`);
    await evaluate(`(async () => {
      const badBundle = await emulators.bundleUpdateConfig(layoutFixtureBundle, {
        dosboxConf: "[midi]\\nmpu401=uart\\nmididevice=mt32\\n[autoexec]\\necho MT-32 regression fixture",
        jsdosConf: { version: "8" }
      });
      const originalFetch = window.fetch;
      window.fetch = (url, options) => String(url).includes("/installed/mt32-missing.jsdos")
        ? Promise.resolve(new Response(badBundle.slice())) : originalFetch(url, options);
      await Dos4AllPlayer.launch("/installed/mt32-missing.jsdos", "layout:missing-roms", "Missing ROM fixture");
    })()`);
    for (let attempt = 0; attempt < 150; attempt++) {
      if (await evaluate("!document.getElementById('player-error').hidden")) break;
      await delay(100);
    }
    const failure = await evaluate(`(() => {
      const notice = document.getElementById("player-error");
      const r = notice.getBoundingClientRect();
      return {
        step:layoutPlayer.editor.state().step,
        loading:!document.getElementById("loading").hidden,
        message:notice.textContent,
        unobscured:[r.x+14,r.x+r.width/2,r.right-14].every(x =>
          notice.contains(document.elementFromPoint(x,r.y+r.height/2)))
      };
    })()`);
    assert.equal(failure.step, "emu-error", "actual packaged worker failed to initialize");
    assert.equal(failure.loading, false, "startup errors replace the loading screen");
    assert.equal(failure.unobscured, true, "runtime panels do not obscure the error or recovery instructions");
    assert.match(failure.message, /MT-32: control ROM is missing or unreadable/);
    assert.match(failure.message, /Menu > Settings/);
    const closeStateAfterNewLaunch = await evaluate("(() => { const button = document.getElementById('close-game-button'); return {text:button.textContent, disabled:button.disabled}; })()");
    assert.deepEqual(closeStateAfterNewLaunch, {text:"Close game", disabled:false},
      "a new game launch resets the previous game's pending close state");
    await screenshot("landscape-startup-error");
    await evaluate("Dos4AllPlayer.setPaused(true); Dos4AllPlayer.openSettings();");
    assert.equal(await evaluate("settingsRequests"), 5, "Settings remains available after startup failure");
    await evaluate("Dos4AllPlayer.closeGame()");
    assert.equal(await evaluate("libraryReturns"), 2, "Close game returns after startup failure");
    await evaluate('Dos4AllPlayer.launch("/installed/layout.jsdos", "layout:synthetic", "Recovered fixture")');
    for (let attempt = 0; attempt < 150; attempt++) {
      if (await evaluate("document.getElementById('loading').hidden")) break;
      await delay(100);
    }
    assert.equal(await evaluate(`layoutPlayer.editor.state().ready && document.getElementById("player-error").hidden`),
      true, "a normal launch recovers without stale errors or loading monitors");
  } finally {
    if (send && socket?.readyState === WebSocket.OPEN) {
      try { await send("Browser.close"); } catch { /* Browser shutdown may close CDP first. */ }
    }
    socket?.close();
    if (child.exitCode === null) child.kill();
    server.closeAllConnections();
    await new Promise(resolve => server.close(resolve));
    await rm(profile, { recursive: true, force: true, maxRetries: 10, retryDelay: 200 });
  }
});
