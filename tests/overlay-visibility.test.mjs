import assert from "node:assert/strict";
import { readFile } from "node:fs/promises";
import test from "node:test";

const source = await readFile(
  new URL("../android-app/app/src/main/assets/player/overlay-visibility.js", import.meta.url),
  "utf8"
);
const { createOverlayVisibility } =
  await import(`data:text/javascript;base64,${Buffer.from(source).toString("base64")}`);

function fixture() {
  let visible = true;
  let pending = null;
  const overlay = createOverlayVisibility(
    (value) => { visible = value; },
    (callback, delay) => { pending = { callback, delay }; return pending; },
    () => { pending = null; }
  );
  return {
    overlay,
    visible: () => visible,
    delay: () => pending?.delay,
    expire: () => { const task = pending; pending = null; task?.callback(); }
  };
}

test("overlay hides after five idle seconds and returns on touch", () => {
  const f = fixture();
  f.overlay.setEnabled(true);
  assert.equal(f.delay(), 5000);
  f.expire();
  assert.equal(f.visible(), false);
  f.overlay.pointer({ type: "pointerdown", pointerType: "touch", pointerId: 1 });
  assert.equal(f.visible(), false);
  assert.equal(f.delay(), undefined);
  f.overlay.pointer({ type: "pointerup", pointerType: "touch", pointerId: 1 });
  assert.equal(f.delay(), 0);
  assert.equal(f.visible(), false);
  f.expire();
  assert.equal(f.visible(), true);
  assert.equal(f.delay(), 5000);
  f.expire();
  assert.equal(f.visible(), false);
});

test("held and multiple touches keep overlay visible; mouse input does not reset timeout", () => {
  const f = fixture();
  f.overlay.setEnabled(true);
  f.overlay.pointer({ type: "pointerdown", pointerType: "touch", pointerId: 1 });
  f.overlay.pointer({ type: "pointerdown", pointerType: "touch", pointerId: 2 });
  f.overlay.pointer({ type: "pointerup", pointerType: "touch", pointerId: 1 });
  assert.equal(f.delay(), undefined);
  f.overlay.pointer({ type: "pointercancel", pointerType: "touch", pointerId: 2 });
  assert.equal(f.delay(), 5000);
  f.overlay.pointer({ type: "pointerdown", pointerType: "mouse", pointerId: 3 });
  f.expire();
  assert.equal(f.visible(), false);
});

test("disabling for menus or stopped games restores overlay and cancels timeout", () => {
  const f = fixture();
  f.overlay.setEnabled(true);
  f.expire();
  f.overlay.setEnabled(false);
  assert.equal(f.visible(), true);
  assert.equal(f.delay(), undefined);
  f.overlay.pointer({ type: "pointerup", pointerType: "touch", pointerId: 1 });
  assert.equal(f.delay(), undefined);
});
