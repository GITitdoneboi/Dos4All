import assert from "node:assert/strict";
import { readFile } from "node:fs/promises";
import test from "node:test";

const player = await readFile(new URL("../android-app/app/src/main/assets/player/player.js", import.meta.url), "utf8");

test("a new game launch clears the previous game's closing state", () => {
  const launchStart = player.indexOf("async function launch(");
  const activeGame = player.indexOf("activeGameId = gameId;", launchStart);
  assert.ok(launchStart >= 0, "player launch function exists");
  assert.ok(activeGame > launchStart, "launch reaches active game assignment");
  const launch = player.slice(launchStart, activeGame);
  const stop = launch.indexOf("if (!(await stop(true))) return;");
  const reset = launch.indexOf("closingGame = false;");
  assert.ok(stop >= 0 && reset > stop, "reset occurs after the previous game has stopped successfully");
  assert.match(launch, /const closeButton = document\.getElementById\("close-game-button"\)/);
  assert.match(launch, /closeButton\.disabled = false/);
  assert.match(launch, /closeButton\.textContent = "Close game"/);
});
