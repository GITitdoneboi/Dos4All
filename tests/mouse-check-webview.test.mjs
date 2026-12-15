import assert from "node:assert/strict";
import test from "node:test";

const endpoint = process.env.DOS4ALL_WEBVIEW_CDP;

test("packaged mouse check tests the driver and preserves local helper precedence", {
  skip: endpoint ? false : "set DOS4ALL_WEBVIEW_CDP for a disposable Android emulator",
  timeout: 60000,
}, async t => {
  const targets = await (await fetch(`${endpoint}/json`)).json();
  const page = targets.find(item => item.title === "Dos4All Player" && item.type === "page");
  assert.ok(page, "open the disposable emulator player");
  const socket = new WebSocket(page.webSocketDebuggerUrl);
  await new Promise((resolve, reject) => { socket.onopen = resolve; socket.onerror = reject; });
  let next = 0;
  const pending = new Map();
  socket.onmessage = ({data}) => {
    const message = JSON.parse(data);
    const call = pending.get(message.id);
    if (!call) return;
    pending.delete(message.id);
    clearTimeout(call.timer);
    if (message.error) call.reject(Error(JSON.stringify(message.error)));
    else call.resolve(message.result);
  };
  const send = (method, params = {}) => new Promise((resolve, reject) => {
    const id = ++next;
    const timer = setTimeout(() => {
      pending.delete(id);
      reject(Error(method + " timed out"));
    }, method === "Runtime.evaluate" ? 45000 : 5000);
    pending.set(id, {resolve, reject, timer});
    socket.send(JSON.stringify({id, method, params}));
  });
  try {
    await send("Page.reload", {ignoreCache: true});
    await new Promise(resolve => setTimeout(resolve, 1500));
    const response = await send("Runtime.evaluate", {awaitPromise: true, returnByValue: true,
      expression: `(async () => {
        await new Promise((resolve,reject) => {
          const script=document.createElement("script");script.src="../emulators/emulators.js";
          script.onload=resolve;script.onerror=reject;document.head.appendChild(script);
        });
        emulators.pathPrefix=new URL("../emulators/",location.href).href;
        const encode=text=>new TextEncoder().encode(text);
        const results=[];
        const resident=handler=>new Uint8Array([
          0x0e,0x1f,0xba,0x12,0x01,0xb8,0x33,0x25,0xcd,0x21,
          0xba,0x20,0x00,0xb8,0x00,0x31,0xcd,0x21,...handler
        ]);
        const clearVector=new Uint8Array([
          0x31,0xc0,0x8e,0xd8,0x31,0xd2,0xb8,0x33,0x25,0xcd,0x21,0xb8,0x00,0x4c,0xcd,0x21
        ]);
        for(const [name,setup,local,expected] of [
          ["installed",null,null,"PRESENT"],
          ["null-vector",clearVector,null,"ABSENT"],
          ["iret-vector",resident([0xcf]),null,"ABSENT"],
          ["driver-reports-absent",resident([0x31,0xc0,0xcf]),null,"ABSENT"],
          ["provided-helper",null,new Uint8Array([0xb8,0x01,0x4c,0xcd,0x21]),"ABSENT"],
        ]) {
          const config="[cpu]\\ncycles=3000\\n[autoexec]\\n@echo off\\nmount c .\\nc:\\n"+
            (setup?"setup.com\\n":"")+"run.bat\\n";
          const batch="mousechk\\nif errorlevel 1 goto absent\\n"+
            "cd missing\\necho PRESENT>RESULT.TXT\\ngoto done\\n"+
            ":absent\\necho ABSENT>RESULT.TXT\\n:done\\n";
          const bundles=[{dosboxConf:config,jsdosConf:{version:"8.5.3"}},
            {path:"RUN.BAT",contents:encode(batch)}];
          if(setup) bundles.push({path:"SETUP.COM",contents:setup});
          if(local) bundles.push({path:"MOUSECHK.COM",contents:local});
          const ci=await Promise.race([emulators.dosboxWorker(bundles,{audioWorklet:false}),
            new Promise((_,reject)=>setTimeout(()=>reject(Error("startup timeout: "+name)),10000))]);
          try {
            await new Promise(resolve=>setTimeout(resolve,700));
            const data=await Promise.race([ci.fsReadFile("RESULT.TXT"),
              new Promise((_,reject)=>setTimeout(()=>reject(Error("missing result: "+name)),3000))]);
            results.push({name,expected,result:new TextDecoder().decode(data).trim(),panic:ci.panicMessages});
          } finally { ci.exit(); }
        }
        return results;
      })()`});
    assert.ok(!response.exceptionDetails, JSON.stringify(response.exceptionDetails));
    for (const result of response.result.value) {
      t.diagnostic(JSON.stringify(result));
      assert.equal(result.result, result.expected);
      assert.deepEqual(result.panic, []);
    }
    assert.equal(response.result.value.length, 5);
  } finally {
    try { await send("Page.reload", {ignoreCache: true}); }
    finally { socket.close(); }
  }
});
