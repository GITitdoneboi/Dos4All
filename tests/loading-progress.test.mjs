import assert from "node:assert/strict";
import { readFile } from "node:fs/promises";
import test from "node:test";

const source = await readFile(
  new URL("../android-app/app/src/main/assets/player/loading-progress.js", import.meta.url),
  "utf8"
);
const { byteProgress, frameHasContent } =
  await import(`data:text/javascript;base64,${Buffer.from(source).toString("base64")}`);

test("byte progress reports a fraction only for a known total", () => {
  assert.deepEqual(byteProgress(512 * 1024, 1024 * 1024), { fraction: 0.5, text: "512 KB of 1.0 MB" });
  assert.deepEqual(byteProgress(2048, -1), { fraction: null, text: "2 KB received" });
  assert.deepEqual(byteProgress(2048, null), { fraction: null, text: "2 KB received" });
  assert.equal(byteProgress(5000, 1000).fraction, 1);
});

test("first-picture detection ignores alpha and black frames", () => {
  assert.equal(frameHasContent(new Uint8Array([0, 0, 0, 255, 0, 0, 0, 255]), 4, 1), false);
  assert.equal(frameHasContent(new Uint8Array([0, 0, 0, 255, 0, 9, 0, 255]), 4, 1), true);
  assert.equal(frameHasContent(new Uint8Array(0)), false);
});
