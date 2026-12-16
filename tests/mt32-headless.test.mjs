import assert from "node:assert/strict";
import {spawn} from "node:child_process";
import {createServer} from "node:http";
import {mkdtemp, readFile, rm} from "node:fs/promises";
import {tmpdir} from "node:os";
import path from "node:path";
import test from "node:test";

const browser = process.env.DOS4ALL_TEST_BROWSER;
const runtime = process.env.DOS4ALL_TEST_EMULATORS;

test("offline DOSBox worker rejects missing and invalid MT-32 ROMs without changing default MIDI", {
  skip: browser && runtime ? false : "set DOS4ALL_TEST_BROWSER and DOS4ALL_TEST_EMULATORS",
  timeout: 90000,
}, async () => {
  const profile = await mkdtemp(path.join(tmpdir(), "dos4all-mt32-test-"));
  const server = createServer(async (req, res) => {
    const name = new URL(req.url, "http://localhost").pathname.slice(1);
    if (!name) {
      res.writeHead(200, {"Content-Type": "text/html"});
      res.end("<title>Dos4All MT-32 test</title><script src='/emulators.js'></script>");
      return;
    }
    if (!/^[\w.-]+$/.test(name)) {
      res.writeHead(404).end();
      return;
    }
    try {
      const data = await readFile(path.join(runtime, name));
      res.writeHead(200, {"Content-Type": name.endsWith(".wasm") ? "application/wasm" : "text/javascript"});
      res.end(data);
    } catch {
      res.writeHead(404).end();
    }
  });
  await new Promise(resolve => server.listen(0, "127.0.0.1", resolve));
  const url = `http://127.0.0.1:${server.address().port}/`;
  const child = spawn(browser, [
    "--headless=new", "--disable-gpu", "--no-first-run", "--no-default-browser-check",
    "--remote-debugging-port=0", `--user-data-dir=${profile}`, url
  ], {stdio: "ignore"});
  let spawnError;
  child.on("error", error => { spawnError = error; });
  let socket;
  try {
    let port;
    for (let attempt = 0; attempt < 100 && !port; attempt++) {
      if (spawnError) throw spawnError;
      if (child.exitCode != null) throw Error(`Headless browser exited: ${child.exitCode}`);
      try { port = (await readFile(path.join(profile, "DevToolsActivePort"), "utf8")).split("\n")[0]; }
      catch { await new Promise(resolve => setTimeout(resolve, 100)); }
    }
    assert.ok(port, "headless browser did not expose DevTools");
    let target;
    for (let attempt = 0; attempt < 100 && !target; attempt++) {
      const targets = await (await fetch(`http://127.0.0.1:${port}/json`)).json();
      target = targets.find(item => item.type === "page" && item.url === url);
      if (!target) await new Promise(resolve => setTimeout(resolve, 100));
    }
    assert.ok(target, "test page did not open");
    socket = new WebSocket(target.webSocketDebuggerUrl);
    await new Promise((resolve, reject) => { socket.onopen = resolve; socket.onerror = reject; });
    await new Promise(resolve => setTimeout(resolve, 1500));
    const reply = new Promise((resolve, reject) => {
      socket.onmessage = ({data}) => {
        const message = JSON.parse(data);
        if (message.id !== 1) return;
        if (message.error) reject(Error(JSON.stringify(message.error)));
        else resolve(message.result);
      };
    });
    socket.send(JSON.stringify({id: 1, method: "Runtime.evaluate", params: {
      awaitPromise: true, returnByValue: true,
      expression: `(async () => {
        while (!window.emulators) await new Promise(resolve => setTimeout(resolve, 50));
        emulators.pathPrefix = location.origin + "/";
        const config = device => "[midi]\\nmpu401=uart\\nmididevice=" + device +
          (device === "fluidsynth" ? "\\nmidiconfig=.jsdos/test.sf2" : "") +
          "\\n[autoexec]\\nmount c .\\nc:\\ngame.com\\n";
        async function start(device, extra = []) {
          try {
            const game = {path:"game.com", contents:new Uint8Array([0xeb,0xfe])};
            const ci = await Promise.race([
              emulators.dosboxWorker([{dosboxConf:config(device),jsdosConf:{version:"8.5.3"}}, game, ...extra],
                {audioWorklet:false}),
              new Promise((_, reject) => setTimeout(() => reject(Error("startup timeout")), 15000))
            ]);
            const panic = JSON.stringify(ci.panicMessages);
            ci.exit();
            return {started:true, panic};
          } catch (error) { return {started:false, error:String(error)}; }
        }
        const ordinary = await start("default");
        const missing = await start("mt32");
        const invalid = await start("mt32", [
          {path:".jsdos/dos4all-mt32-control.rom",contents:new Uint8Array([1,2,3])},
          {path:".jsdos/dos4all-mt32-pcm.rom",contents:new Uint8Array([4,5,6])}
        ]);
        const invalidBank = await start("fluidsynth", [
          {path:".jsdos/test.sf2",contents:new Uint8Array([1,2,3])}
        ]);
        return {ordinary, missing, invalid, invalidBank};
      })()`
    }}));
    const result = await reply;
    assert.ok(!result.exceptionDetails, JSON.stringify(result.exceptionDetails));
    const {ordinary, missing, invalid, invalidBank} = result.result.value;
    assert.equal(ordinary.started, true, JSON.stringify(ordinary));
    assert.equal(ordinary.panic, "[]");
    assert.equal(missing.started, false, JSON.stringify(missing));
    assert.match(missing.error, /MT-32: control ROM is missing or unreadable/i);
    assert.equal(invalid.started, false, JSON.stringify(invalid));
    assert.match(invalid.error, /MT-32: invalid or unsupported control ROM/i);
    assert.equal(invalidBank.started, false, JSON.stringify(invalidBank));
    assert.match(invalidBank.error, /FluidSynth:.*(load|bank)/i);
  } finally {
    socket?.close();
    if (child.pid && child.exitCode == null) {
      const exited = new Promise(resolve => child.once("exit", resolve));
      child.kill();
      await exited;
    }
    await new Promise(resolve => server.close(resolve));
    await rm(profile, {recursive: true, force: true, maxRetries: 5, retryDelay: 200});
  }
});
