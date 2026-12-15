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
  await Promise.resolve();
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

test("failed shutdown prevents a subsequent launch from passing the barrier", async () => {
  const failures = [];
  const coordinator = createSaveCoordinator((error) => failures.push(error.message));
  const player = { stop: async () => { throw new Error("shutdown failed"); } };
  await assert.rejects(coordinator.stop(player, false), /shutdown failed/);
  await assert.rejects(coordinator.stop(null, true), /shutdown failed/);
  assert.deepEqual(failures, ["Could not stop the previous game: shutdown failed"]);
});
