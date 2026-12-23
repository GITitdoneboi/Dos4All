import assert from "node:assert/strict";
import { readFile } from "node:fs/promises";
import test from "node:test";

const source = await readFile(
  new URL("../android-app/app/src/main/assets/player/player.js", import.meta.url),
  "utf8"
);

function section(start, end) {
  const from = source.indexOf(start);
  assert.notEqual(from, -1, `missing source marker: ${start}`);
  const to = source.indexOf(end, from + start.length);
  assert.notEqual(to, -1, `missing section end marker: ${end}`);
  return source.slice(from, to);
}

test("running emulator cannot leave the blocking loading panel stuck over gameplay", () => {
  const startup = section("function monitorStartup(ci, generation)", "function emulationStats(");
  assert.match(startup, /startupFallbackTimer = setTimeout\([\s\S]*?\}, 12000\)/);
  assert.match(startup, /generation !== launchGeneration \|\| firstPicture/);
  assert.match(startup, /markTiming\("first-picture-fallback"\);[\s\S]*?hideLoading\(\);/);
  const fallback = startup.slice(startup.indexOf('startupFallbackTimer = setTimeout'), startup.indexOf('}, 12000)'));
  assert.doesNotMatch(fallback, /firstPictureVisible/, 'fallback must not reveal touch controls before an actual frame is detected');
  assert.match(startup, /firstPicture = true;\s*stopStartupFallback\(\);\s*markTiming\("first-picture"\);/);
});

test("startup fallback is cancelled when the game is stopped or initialization fails", () => {
  assert.match(source, /function stopStartupFallback\(\) \{\s*if \(startupFallbackTimer !== null\) clearTimeout\(startupFallbackTimer\);\s*startupFallbackTimer = null;\s*\}/);
  const stop = section("async function stop(keepLoading = false)", "async function launch(");
  assert.match(stop, /stopStartupFallback\(\);/);
  const initialization = section("function monitorInitialization(", "function monitorStartup(");
  assert.match(initialization, /stopStartupFallback\(\);/);
});