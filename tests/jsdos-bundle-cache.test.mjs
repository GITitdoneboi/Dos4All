import assert from "node:assert/strict";
import { createRequire } from "node:module";
import { readFile } from "node:fs/promises";
import path from "node:path";
import test from "node:test";
import vm from "node:vm";

const require = createRequire(import.meta.url);
const ts = require(path.resolve("build/jsdos-8.5.4/node_modules/typescript"));
const source = await readFile("build/jsdos-8.5.4/src/host/bundle-storage.ts", "utf8");
const code = ts.transpileModule(source, {
  compilerOptions: { module: ts.ModuleKind.CommonJS }
}).outputText;

function runtime(initialCache, responseBytes) {
  const cache = new Map(initialCache);
  const calls = { reads: 0, writes: 0, fetches: 0 };
  const modules = {
    "../store/storage": { storageSlice: { actions: {
      reset: () => ({}), progress: () => ({})
    } } },
    "../v8/config": { brCdn: "https://cdn.example/", isDhry2Bundle: () => false },
    "../store": { getNonSerializableStore: store => store },
    "./opfs": {
      getBundle: async key => { calls.reads++; return cache.get(key) ?? null; },
      putBundle: async (key, bytes) => { calls.writes++; cache.set(key, bytes); },
      getChanges: async () => null
    }
  };
  const context = {
    exports: {}, require: name => modules[name], Uint8Array, Math, Number, console,
    fetch: async () => {
      calls.fetches++;
      let done = false;
      return {
        status: 200, headers: { get: () => String(responseBytes.length) },
        body: { getReader: () => ({ read: async () => {
          if (done) return { done: true };
          done = true;
          return { done: false, value: responseBytes };
        } }) }
      };
    }
  };
  vm.runInNewContext(code, context);
  return { load: url => context.exports.bundleFromUrl(url, {
    opfsRoot: "dos4all-bundle-cache", dispatch() {}
  }), cache, calls };
}

for (const path of ["sessions/session-1.jsdos", "installed/game.jsdos", "bundles/game.jsdos"]) {
  test(`local ${path} reads the current bundle instead of an old cached game`, async () => {
    const url = `https://appassets.androidplatform.net/${path}`;
    const oldGame = new Uint8Array([1, 2]);
    const selectedGame = new Uint8Array([3, 4]);
    const player = runtime([[url, oldGame]], selectedGame);
    assert.deepEqual(Array.from(await player.load(url)), Array.from(selectedGame));
    assert.deepEqual(player.calls, { reads: 0, writes: 0, fetches: 1 });
    assert.equal(player.cache.get(url), oldGame);
  });
}

test("non-library URLs retain js-dos cache behavior", async () => {
  const url = "https://example.org/game.jsdos";
  const cachedGame = new Uint8Array([5, 6]);
  const player = runtime([[url, cachedGame]], new Uint8Array([7, 8]));
  assert.equal(await player.load(url), cachedGame);
  assert.deepEqual(player.calls, { reads: 1, writes: 0, fetches: 0 });
});

test("reusing a session URL after restart never substitutes the previous game's bundle", async () => {
  const url = "https://appassets.androidplatform.net/sessions/session-1.jsdos";
  const firstGame = new Uint8Array([0x50, 0x4b, 1, 2]);
  const secondGame = new Uint8Array([0x50, 0x4b, 3, 4]);
  const firstProcess = runtime([], firstGame);
  assert.deepEqual(Array.from(await firstProcess.load(url)), Array.from(firstGame));
  const secondProcess = runtime([[url, firstGame]], secondGame);
  assert.deepEqual(Array.from(await secondProcess.load(url)), Array.from(secondGame));
  assert.equal(secondProcess.calls.reads, 0);
});
