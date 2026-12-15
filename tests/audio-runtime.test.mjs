import assert from "node:assert/strict";
import { createRequire } from "node:module";
import { readFile } from "node:fs/promises";
import path from "node:path";
import test from "node:test";
import vm from "node:vm";

const runtime = path.resolve("build/dos4all-runtime/emulators");
const require = createRequire(import.meta.url);
const ts = require(path.resolve("build/emulators-8.5.3/node_modules/typescript"));

async function workletSource() {
  const map = JSON.parse(await readFile(path.join(runtime, "emulators.js.map"), "utf8"));
  const source = map.sourcesContent[map.sources.findIndex(name => name.endsWith("audio-worklet.ts"))];
  assert.ok(source, "packaged worklet source is present");
  return source;
}

test("worklet buffer target follows output latency with sensible bounds", async () => {
  const source = await workletSource();
  const js = ts.transpileModule(source, {compilerOptions:{module:ts.ModuleKind.CommonJS}}).outputText;
  for (const [latency, expected] of [[0.01, 2048 / 44100], [0.09, 0.135], [1, 0.25]]) {
    let options;
    class FakeContext {
      constructor() {
        this.baseLatency = latency;
        this.state = "running";
        this.destination = {};
        this.audioWorklet = {addModule:async () => {}};
      }
      async close() {}
    }
    class FakeNode {
      constructor(_context, _name, value) { options = value; this.port = {close() {}}; }
      connect() {}
      disconnect() {}
    }
    const context = {
      exports:{}, AudioContext:FakeContext, AudioWorkletNode:FakeNode,
      Blob:class {}, URL:{createObjectURL:() => "blob:test", revokeObjectURL() {}},
      document:{addEventListener() {}, removeEventListener() {}}, console,
    };
    vm.runInNewContext(js, context);
    const audio = await context.exports.createAudioPort();
    assert.ok(audio, "audio port was created");
    assert.ok(Math.abs(options.processorOptions.bufferSeconds - expected) < 1e-10);
    audio.dispose();
  }
});

for (const sourceRate of [22050, 44100, 48000, 49716]) {
test(`worklet handles bursty output at ${sourceRate} Hz without pitch drift or underruns`, async () => {
  const source = await workletSource();
  const code = source.match(/export const audioWorkletCode = `([\s\S]*?)`;/)?.[1];
  assert.ok(code, "packaged worklet source is present");
  let Processor;
  const context = {
    sampleRate:48000, Float32Array, Math,
    AudioWorkletProcessor:class { constructor() { this.port = {}; } },
    registerProcessor:(_, processor) => { Processor = processor; },
  };
  vm.runInNewContext(code, context);
  const processor = new Processor({processorOptions:{bufferSeconds:0.090833333 * 1.5}});
  processor.port.onmessage({data:{type:"init",sourceRate}});
  let underruns = 0, crossings = 0, previous = 0, sourceIndex = 0;
  const stop = processor.stopForUnderflow.bind(processor);
  processor.stopForUnderflow = () => { underruns++; stop(); };
  let nextInput = 0, nextOutput = 0;
  while (Math.min(nextInput, nextOutput) < 5000) {
    if (nextInput <= nextOutput) {
      const block = new Float32Array(512);
      for (let i=0; i<block.length; i++) block[i] = Math.sin(2 * Math.PI * 440 * sourceIndex++ / sourceRate);
      processor.port.onmessage({data:block});
      nextInput += 512 / sourceRate * 1000;
    } else {
      for (let i=0; i<34; i++) {
        const output = new Float32Array(128);
        processor.process([], [[output]]);
        if (nextOutput > 1000) {
          for (const sample of output) {
            if (previous <= 0 && sample > 0) crossings++;
            previous = sample;
          }
        }
      }
      nextOutput += 4352 / 48000 * 1000;
    }
  }
  assert.equal(underruns, 0);
  const pitch = crossings / (Math.ceil((5000 - 1000) / (4352 / 48000 * 1000)) * 4352 / 48000);
  assert.ok(pitch > 425 && pitch < 455, `worklet pitch: ${pitch}`);
});
}
