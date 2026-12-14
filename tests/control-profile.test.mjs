import assert from "node:assert/strict";
import { readFile } from "node:fs/promises";
import test from "node:test";

const profilePath = new URL("../control-profiles/default.json", import.meta.url);
const profile = JSON.parse(await readFile(profilePath, "utf8"));

test("default fallback profile has valid unique keyboard controls", () => {
  assert.equal(profile.schemaVersion, 1);
  assert.equal(profile.id, "default");
  assert.ok(Array.isArray(profile.fallbackControls));
  assert.equal(profile.logicalDisplay.aspectRatio, "4:3");
  assert.equal(
    profile.logicalDisplay.width / profile.logicalDisplay.height,
    4 / 3
  );

  const ids = new Set();
  for (const control of profile.fallbackControls) {
    assert.ok(control.id);
    assert.ok(!ids.has(control.id), `duplicate control ${control.id}`);
    ids.add(control.id);
    assert.ok(Number.isInteger(control.keyCode));
    assert.ok(control.keyCode >= 0 && control.keyCode <= 511);
    assert.ok(["dpad", "actions"].includes(control.group));
    assert.ok(control.row >= 1 && control.row <= 3);
    assert.ok(control.column >= 1 && control.column <= 3);
  }
  for (const direction of ["up", "down", "left", "right"]) {
    assert.ok(ids.has(direction));
  }
});

test("fallback mode is opt-in and does not replace bundle control layers", () => {
  assert.equal(profile.mapping["virtual-keyboard"].fallbackOnly, true);
  assert.equal(
    profile.mapping["bundle-defined-touch"].target,
    "jsdos-control-layers"
  );
  assert.ok(profile.inputModes.includes("direct-touch"));
  assert.equal(profile.directTouch.mouseButton, 0);
  assert.equal(profile.directTouch.rightClickButton, 1);
  assert.ok(!profile.inputModes.includes("paddle"));
  assert.ok(!profile.inputModes.includes("external-gamepad"));
});
