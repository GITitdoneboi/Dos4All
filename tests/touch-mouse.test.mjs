import assert from "node:assert/strict";
import { readFile } from "node:fs/promises";
import test from "node:test";

const source = await readFile(
  new URL("../android-app/app/src/main/assets/player/touch-mouse.js", import.meta.url),
  "utf8"
);
const helperUrl = `data:text/javascript;base64,${Buffer.from(source).toString("base64")}`;
const { createTouchMouseController, fitLetterboxedRect, mapClientPoint } =
  await import(helperUrl);

test("letterbox bounds map the visible game area to normalized coordinates", () => {
  const bounds = fitLetterboxedRect(
    { left: 10, top: 20, width: 200, height: 200 },
    640,
    400
  );
  assert.deepEqual(bounds, { left: 10, top: 57.5, width: 200, height: 125 });
  assert.deepEqual(mapClientPoint(110, 120, bounds), { x: 0.5, y: 0.5 });
  assert.deepEqual(mapClientPoint(110, 20, bounds), { x: 0.5, y: 0 });
  assert.deepEqual(mapClientPoint(210, 183, bounds), { x: 1, y: 1 });
});

test("direct mouse drag sends normalized motion and balanced button events", () => {
  const events = [];
  const bounds = { left: 0, top: 0, width: 100, height: 100 };
  const controller = createTouchMouseController(
    {
      sendMouseMotion: (x, y) => events.push(["move", x, y]),
      sendMouseButton: (button, pressed) => events.push(["button", button, pressed])
    },
    () => bounds
  );

  assert.equal(controller.pointerDown(1, 25, 50, "mouse", 0), true);
  controller.pointerMove(1, 75, 50);
  controller.pointerUp(1, 75, 50);
  assert.deepEqual(events, [
    ["move", 0.25, 0.5],
    ["button", 0, true],
    ["move", 0.75, 0.5],
    ["move", 0.75, 0.5],
    ["button", 0, false]
  ]);

  controller.pointerDown(2, 20, 20, "mouse", 2);
  controller.pointerUp(2, 20, 20);
  assert.deepEqual(events.slice(-4), [
    ["move", 0.2, 0.2],
    ["button", 1, true],
    ["move", 0.2, 0.2],
    ["button", 1, false]
  ]);
});

test("direct mouse uses the current rendered canvas bounds after a resize", () => {
  const events = [];
  let bounds = { left: 100, top: 50, width: 200, height: 100 };
  const controller = createTouchMouseController(
    {
      sendMouseMotion: (x, y) => events.push([x, y]),
      sendMouseButton: () => {}
    },
    () => bounds
  );
  controller.pointerDown(1, 200, 100, "mouse", 0);
  controller.pointerUp(1, 200, 100);
  bounds = { left: 0, top: 0, width: 400, height: 200 };
  controller.pointerDown(2, 200, 100, "mouse", 0);
  controller.pointerUp(2, 200, 100);
  assert.deepEqual(events, [[0.5, 0.5], [0.5, 0.5], [0.5, 0.5], [0.5, 0.5]]);
});

test("touch long press changes left click to a right click", () => {
  const events = [];
  let scheduled;
  let cancelled = false;
  const controller = createTouchMouseController(
    {
      sendMouseMotion: (x, y) => events.push(["move", x, y]),
      sendMouseButton: (button, pressed) => events.push(["button", button, pressed])
    },
    () => ({ left: 0, top: 0, width: 100, height: 100 }),
    {
      setTimer: (callback) => {
        scheduled = callback;
        return 1;
      },
      clearTimer: () => {
        cancelled = true;
      }
    }
  );

  controller.pointerDown(3, 50, 50, "touch", 0);
  scheduled();
  controller.pointerUp(3, 50, 50);
  assert.equal(cancelled, false);
  assert.deepEqual(events, [
    ["move", 0.5, 0.5],
    ["button", 0, true],
    ["button", 0, false],
    ["button", 1, true],
    ["move", 0.5, 0.5],
    ["button", 1, false]
  ]);
});

test("moving a touch cancels the long-press right-click", () => {
  const events = [];
  let scheduled;
  let cancelled = false;
  const controller = createTouchMouseController(
    {
      sendMouseMotion: (x, y) => events.push(["move", x, y]),
      sendMouseButton: (button, pressed) => events.push(["button", button, pressed])
    },
    () => ({ left: 0, top: 0, width: 100, height: 100 }),
    {
      movementThreshold: 5,
      setTimer: (callback) => {
        scheduled = callback;
        return 1;
      },
      clearTimer: () => {
        cancelled = true;
      }
    }
  );

  controller.pointerDown(4, 50, 50, "touch", 0);
  controller.pointerMove(4, 60, 50);
  scheduled();
  controller.pointerUp(4, 60, 50);
  assert.equal(cancelled, true);
  assert.deepEqual(
    events.filter(([type]) => type === "button"),
    [["button", 0, true], ["button", 0, false]]
  );
});

test("switching touch click releases held buttons and preserves physical mouse buttons", () => {
  const events = [];
  let scheduled;
  let timers = 0;
  let cancelled = 0;
  const controller = createTouchMouseController(
    {
      sendMouseMotion: () => {},
      sendMouseButton: (button, down) => events.push([button, down])
    },
    () => ({ left: 0, top: 0, width: 100, height: 100 }),
    {
      setTimer: callback => { scheduled = callback; return ++timers; },
      clearTimer: () => { cancelled++; }
    }
  );
  controller.pointerDown(1, 50, 50, "touch");
  controller.setTouchButton(1);
  scheduled();
  controller.pointerUp(1, 50, 50);
  controller.pointerDown(2, 50, 50, "touch");
  controller.pointerMove(2, 70, 50);
  controller.pointerUp(2, 70, 50);
  assert.equal(timers, 1, "right-click mode needs no long press");
  assert.equal(cancelled, 1);
  controller.pointerDown(3, 50, 50, "mouse", 0);
  controller.pointerUp(3, 50, 50);
  controller.setTouchButton(0);
  controller.pointerDown(4, 50, 50, "touch");
  controller.releaseAll();
  assert.deepEqual(events, [
    [0, true], [0, false], [1, true], [1, false],
    [0, true], [0, false], [0, true], [0, false]
  ]);
});
