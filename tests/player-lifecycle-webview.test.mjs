import assert from "node:assert/strict";
import test from "node:test";

const endpoint = process.env.DOS4ALL_WEBVIEW_CDP;

test("overlapping saves and ended sessions preserve stored saves and allow the next game", {
  skip: endpoint ? false : "set DOS4ALL_WEBVIEW_CDP for a disposable Android emulator",
  timeout: 45000,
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
    }, method === "Runtime.evaluate" ? 30000 : 5000);
    pending.set(id, {resolve, reject, timer});
    socket.send(JSON.stringify({id, method, params}));
  });
  try {
    await send("Page.reload", {ignoreCache: true});
    await new Promise(resolve => setTimeout(resolve, 1200));
    const response = await send("Runtime.evaluate", {awaitPromise: true, returnByValue: true,
      expression: `(async () => {
        const delay=ms=>new Promise(resolve=>setTimeout(resolve,ms));
        const bounded=(promise,label)=>Promise.race([promise,new Promise((_,reject)=>
          setTimeout(()=>reject(Error(label+" still pending")),4000))]);
        await new Promise((resolve,reject)=>{
          const script=document.createElement("script");script.src="../emulators/emulators.js";
          script.onload=resolve;script.onerror=reject;document.head.appendChild(script);
        });
        emulators.pathPrefix=new URL("../emulators/",location.href).href;
        const live=await (await emulators.bundle()).autoexec("echo preserved>SAVED.TXT").toUint8Array();
        const ended=await (await emulators.bundle()).autoexec("exit").toUint8Array();
        const originalFetch=window.fetch;
        window.fetch=(url,options)=>{
          const path=new URL(String(url),location.href).pathname;
          if(path==="/installed/lifecycle-live.jsdos") return Promise.resolve(new Response(live.slice()));
          if(path==="/installed/lifecycle-ended.jsdos") return Promise.resolve(new Response(ended.slice()));
          return originalFetch(url,options);
        };
        const players=[];
        const interfaces=[];
        const originalDos=window.Dos;
        window.Dos=(root,options)=>{
          const callback=options.onEvent;
          options.onEvent=(event,value)=>{
            if(event==="ci-ready") interfaces.push(value);
            callback?.(event,value);
          };
          const player=originalDos(root,options);players.push(player);return player;
        };
        async function ready(count) {
          await bounded((async()=>{while(interfaces.length<count) await delay(20);})(),"emulator readiness");
          await delay(500);
        }
        async function savedBytes() {
          return new Promise((resolve,reject)=>{
            const request=indexedDB.open("dos4all-player",1);
            request.onerror=()=>reject(request.error);
            request.onsuccess=()=>{
              const db=request.result;
              const tx=db.transaction("game-saves","readonly");
              const get=tx.objectStore("game-saves").get("game:lifecycle:preserved");
              tx.oncomplete=()=>{db.close();resolve(get.result?Array.from(new Uint8Array(get.result)):null);};
              tx.onerror=()=>{db.close();reject(tx.error);};
            };
          });
        }
        await window.Dos4AllPlayer.launch("/installed/lifecycle-live.jsdos","lifecycle:preserved","Live session");
        await ready(1);
        const text=new TextDecoder().decode(await bounded(interfaces[0].fsReadFile("SAVED.TXT"),"DOS file"));
        await bounded(players[0].save(),"live save");
        const before=await savedBytes();
        const snapshots=await bounded(Promise.all([
          interfaces[0].persist(true),interfaces[0].persist(true)
        ]),"concurrent file snapshots");
        const concurrentSavesMatch=JSON.stringify(snapshots[0]&&Array.from(snapshots[0]))===
          JSON.stringify(snapshots[1]&&Array.from(snapshots[1]));
        await window.Dos4AllPlayer.launch("/installed/lifecycle-ended.jsdos","lifecycle:preserved","Ended session");
        await ready(2);
        await bounded(interfaces[1].exit(),"previous exit");
        let endedError="";
        try {await bounded(interfaces[1].persist(true),"ended persistence");}
        catch(error) {endedError=error.message;}
        await bounded(window.Dos4AllPlayer.launch("/installed/lifecycle-live.jsdos",
          "lifecycle:next","Next session"),"next launch");
        await ready(3);
        const after=await savedBytes();
        const nextFile=new TextDecoder().decode(await bounded(interfaces[2].fsReadFile("SAVED.TXT"),"next DOS file"));
        const saveDuringExit=await bounded(Promise.allSettled([
          interfaces[2].persist(true),players[2].stop()
        ]),"concurrent save and shutdown");
        return {text,endedError,storedBytes:before?.length??0,
          savesUnchanged:JSON.stringify(before)===JSON.stringify(after),
          nextRunning:document.body.innerText.includes("Next session") &&
            !document.body.innerText.includes("Preparing game files"),
          nextFile,concurrentSavesMatch,saveDuringExit:saveDuringExit.map(item=>item.status)};
      })()`});
    assert.ok(!response.exceptionDetails, JSON.stringify(response.exceptionDetails));
    const result = response.result.value;
    t.diagnostic(JSON.stringify(result));
    assert.equal(result.text.trim(), "preserved");
    assert.match(result.endedError, /DOS session has ended/);
    assert.ok(result.storedBytes > 0);
    assert.equal(result.savesUnchanged, true);
    assert.equal(result.nextRunning, true);
    assert.equal(result.nextFile.trim(), "preserved");
    assert.equal(result.concurrentSavesMatch, true);
    assert.equal(result.saveDuringExit[1], "fulfilled");
  } finally {
    try { await send("Page.reload", {ignoreCache: true}); }
    finally { socket.close(); }
  }
});
