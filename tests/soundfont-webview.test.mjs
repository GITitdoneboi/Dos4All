import assert from "node:assert/strict";
import {readFile, writeFile} from "node:fs/promises";
import test from "node:test";

const endpoint = process.env.DOS4ALL_WEBVIEW_CDP;
const bankPath = process.env.DOS4ALL_TEST_SF2;
const gamePath = process.env.DOS4ALL_TEST_MIDI_GAME;

test("packaged MPU-401 SoundFont path renders MIDI and rejects missing or invalid banks", {
  skip: endpoint && bankPath && gamePath ? false :
    "set DOS4ALL_WEBVIEW_CDP, DOS4ALL_TEST_SF2 and DOS4ALL_TEST_MIDI_GAME (shareware Doom MIDI bundle)",
  timeout: 120000,
}, async t => {
  const targets = await (await fetch(`${endpoint}/json`)).json();
  const target = targets.find(item => item.title === "Dos4All Player" && item.type === "page");
  assert.ok(target, "open the disposable emulator player");
  const socket = new WebSocket(target.webSocketDebuggerUrl);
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
    }, method === "Runtime.evaluate" ? 80000 : 5000);
    pending.set(id, {resolve, reject,timer});
    socket.send(JSON.stringify({id, method, params}));
  });
  const bank = (await readFile(bankPath)).toString("base64");
  const game = (await readFile(gamePath)).toString("base64");
  try {
    await send("Page.reload", {ignoreCache:true});
    await new Promise(resolve => setTimeout(resolve, 1500));
    const response = await send("Runtime.evaluate", {awaitPromise:true, returnByValue:true,
      expression:`(async () => {
        await new Promise((resolve,reject) => {
          const script=document.createElement("script"); script.src="../emulators/emulators.js";
          script.onload=resolve;script.onerror=reject;document.head.appendChild(script);
        });
        emulators.pathPrefix=new URL("../emulators/",location.href).href;
        const decode=s=>Uint8Array.from(atob(s),c=>c.charCodeAt(0));
        const bank=decode(${JSON.stringify(bank)});
        const game=decode(${JSON.stringify(game)});
        const results=[];
        const config=device=>"[mixer]\\nrate=44100\\n[midi]\\nmpu401=uart\\nmididevice="+device+
          "\\nmidiconfig=.jsdos/dos4all-selected.sf2\\n[sblaster]\\nsbtype=none\\noplmode=none"+
          "\\n[speaker]\\npcspeaker=false\\ntandy=off\\ndisney=false\\n[autoexec]\\nmount c .\\nc:\\ntone.com\\n";
        const tone=new Uint8Array([
          0xba,0x31,0x03,0xb0,0x3f,0xee,0x4a,
          0xb0,0xc0,0xee,0xb0,0x00,0xee,
          0xb0,0x90,0xee,0xb0,0x45,0xee,0xb0,0x64,0xee,
          0xb4,0x86,0xb9,0x4c,0x00,0xba,0x40,0x4b,0xcd,0x15,0xcd,0x20
        ]);
        async function run(name,bundles,wait) {
          window.soundfontProbePhase=name;
          const ci=await Promise.race([emulators.dosboxWorker(bundles,{audioWorklet:false}),
            new Promise((_,reject)=>setTimeout(()=>reject(Error("startup timeout: "+name)),15000))]);
          let count=0,energy=0,peak=0,frames=0;
          ci.events().onFrame(()=>frames++);
          ci.events().onSoundPush(block=>{for(const sample of block) {
            count++;energy+=sample*sample;peak=Math.max(peak,Math.abs(sample));
          }});
          await new Promise(resolve=>setTimeout(resolve,wait));
          const program=name==="doom" ? await Promise.race([ci.getRunningProgram(),
            new Promise((_,reject)=>setTimeout(()=>reject(Error("running program unavailable")),3000))]) : name;
          let screenshot;
          if(name==="doom") {
            const image=await ci.screenshot();
            const canvas=document.createElement("canvas");
            canvas.width=image.width;canvas.height=image.height;
            canvas.getContext("2d").putImageData(image,0,0);
            screenshot=canvas.toDataURL("image/png");
          }
          results.push({name,count,rms:Math.sqrt(energy/Math.max(1,count)),peak,frames,program,
            panic:ci.panicMessages,screenshot});
          ci.exit();
        }
        await run("midi",[{dosboxConf:config("fluidsynth"),jsdosConf:{version:"8.5.3"}},
          {path:"tone.com",contents:tone.slice()},{path:".jsdos/dos4all-selected.sf2",contents:bank.slice()}],4000);
        await run("default",[{dosboxConf:config("default"),jsdosConf:{version:"8.5.3"}},
          {path:"tone.com",contents:tone.slice()}],2000);
        for(const name of ["missing","invalid"]) {
          let failure;
          const bundles=[{dosboxConf:config("fluidsynth"),jsdosConf:{version:"8.5.3"}},
            {path:"tone.com",contents:tone.slice()}];
          if(name==="invalid") bundles.push({path:".jsdos/dos4all-selected.sf2",
            contents:new TextEncoder().encode("RIFF invalid SoundFont")});
          try {
            const ci=await Promise.race([emulators.dosboxWorker(bundles,{audioWorklet:false}),
              new Promise((_,reject)=>setTimeout(()=>reject(Error(name+"-bank startup timeout")),10000))]);
            await new Promise(resolve=>setTimeout(resolve,500));
            failure=JSON.stringify(ci.panicMessages);ci.exit();
          } catch(error) { failure=String(error); }
          results.push({name,error:failure});
        }
        await run("doom",[game],15000);
        return results;
      })()`});
    assert.ok(!response.exceptionDetails, JSON.stringify(response.exceptionDetails));
    const results = response.result.value;
    for (const result of results) {
      const {screenshot, ...details} = result;
      t.diagnostic(JSON.stringify(details));
      if (screenshot && process.env.DOS4ALL_TEST_SCREENSHOT)
        await writeFile(process.env.DOS4ALL_TEST_SCREENSHOT, Buffer.from(screenshot.split(",")[1], "base64"));
    }
    const tone = results.find(item => item.name === "midi");
    const unchanged = results.find(item => item.name === "default");
    const doom = results.find(item => item.name === "doom");
    assert.ok(tone.count > 44100 && tone.rms > 0.0001 && tone.peak < 1, JSON.stringify(tone));
    assert.ok(unchanged.count > 44100 && unchanged.peak === 0, JSON.stringify(unchanged));
    for (const name of ["missing", "invalid"])
      assert.match(results.find(item => item.name === name).error, /FluidSynth:.*(select|load|bank)/i);
    assert.ok(doom.count > 44100 && doom.rms > 0.0001 && doom.peak < 1 && doom.frames > 20,
      JSON.stringify(doom));
    assert.match(doom.program, /doom/i);
    for (const result of [tone, unchanged, doom]) assert.deepEqual(result.panic, []);
  } finally {
    try { await send("Page.reload", {ignoreCache:true}); }
    finally { socket.close(); }
  }
});
