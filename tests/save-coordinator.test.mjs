import assert from "node:assert/strict";
import { readFile } from "node:fs/promises";
import test from "node:test";

const source = await readFile(
  new URL("../android-app/app/src/main/assets/player/save-coordinator.js", import.meta.url), "utf8"
);
const { createSaveCoordinator } =
  await import(`data:text/javascript;base64,${Buffer.from(source).toString("base64")}`);

test("rapid relaunch waits for an in-flight save and player shutdown", async () => {
  let releaseSave;
  const gate = new Promise((resolve) => { releaseSave = resolve; });
  const events = [];
  const player = {
    async save() { events.push("save"); await gate; },
    async stop() { events.push("stop"); }
  };
  const coordinator = createSaveCoordinator(() => assert.fail("unexpected save error"));
  const first = coordinator.stop(player, true);
  const relaunch = coordinator.stop(null, true).then(() => events.push("launch"));
  await new Promise((resolve) => setTimeout(resolve, 0));
  assert.deepEqual(events, ["save"]);
  releaseSave();
  await Promise.all([first, relaunch]);
  assert.deepEqual(events, ["save", "stop", "launch"]);
});

test("flush completes before shutdown and save failures are reported", async () => {
  const events = [];
  const failures = [];
  let count = 0;
  const player = {
    async save() {
      events.push(`save ${++count}`);
      if (count === 2) throw new Error("storage full");
    },
    async stop() { events.push("stop"); }
  };
  const coordinator = createSaveCoordinator((error) => failures.push(error.message));
  const flush = coordinator.save(player);
  const stop = coordinator.stop(player, true);
  await Promise.all([flush, stop]);
  assert.deepEqual(events, ["save 1", "save 2", "stop"]);
  assert.deepEqual(failures, ["storage full"]);
});

test("failed shutdown is reported without poisoning the next launch barrier", async () => {
  const failures = [];
  const coordinator = createSaveCoordinator((error) => failures.push(error.message));
  const player = { stop: async () => { throw new Error("shutdown failed"); } };
  await coordinator.stop(player, false);
  await coordinator.stop(null, true);
  assert.deepEqual(failures, ["Could not stop the previous game: shutdown failed"]);
});
test("a stalled save cannot prevent emulator shutdown", async () => {
  const events = [];
  const failures = [];
  const player = {
    save() { events.push("save"); return new Promise(() => {}); },
    async stop() { events.push("stop"); }
  };
  const coordinator = createSaveCoordinator((error) => failures.push(error.message));
  const flush = coordinator.save(player);
  const started = Date.now();
  const stopping = coordinator.stop(player, true);
  await stopping;
  assert.ok(Date.now() - started < 1000, "shutdown should be bounded to under one second");
  assert.deepEqual(events, ["save", "stop"]);
  assert.deepEqual(failures, []);
  void flush;
});

test("a stalled final save is bounded and emulator stop is still requested", async () => {
  const events = [];
  const failures = [];
  const player = { save() { events.push("save"); return new Promise(() => {}); }, async stop() { events.push("stop"); } };
  const coordinator = createSaveCoordinator(error => failures.push(error.message));
  const started = Date.now();
  await coordinator.stop(player, true);
  assert.ok(Date.now() - started < 1200);
  assert.deepEqual(events, ["save", "stop"]);
  assert.deepEqual(failures, ["Final game-file save timed out after 750 ms"]);
});

test("a stalled emulator stop is bounded and does not poison the next launch", async () => {
  const failures = [];
  const coordinator = createSaveCoordinator(error => failures.push(error.message));
  const player = { save: async () => true, stop: () => new Promise(() => {}) };
  const started = Date.now();
  await coordinator.stop(player, false);
  assert.ok(Date.now() - started < 2200);
  await coordinator.stop(null, false);
  assert.deepEqual(failures, ["Could not stop the previous game: Emulator shutdown timed out after 1500 ms"]);
});
