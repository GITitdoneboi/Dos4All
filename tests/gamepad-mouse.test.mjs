import assert from "node:assert/strict";
import { readFile } from "node:fs/promises";
import test from "node:test";
import vm from "node:vm";

const source = await readFile(
  new URL("../android-app/app/src/main/assets/player/gamepad-mouse.js", import.meta.url), "utf8"
);
const { createGamepadMouse, createMouseButtons } =
  await import(`data:text/javascript;base64,${Buffer.from(source).toString("base64")}`);

function harness() {
  const events = [];
  let enabled = true, time = 0, next = 0;
  const frames = new Map();
  const ci = {
    sendMouseRelativeMotion: (x, y) => events.push(["move", x, y]),
    sendMouseButton: (button, down) => events.push(["button", button, down])
  };
  const button = createMouseButtons(() => ci);
  const mouse = createGamepadMouse(() => ci, () => enabled, button, {
    now: () => time,
    requestFrame: fn => { frames.set(++next, fn); return next; },
    cancelFrame: id => frames.delete(id)
  });
  return {
    mouse, events, button, frames,
    disable() { enabled = false; },
    step(ms = 20) {
      time += ms;
      const callbacks = [...frames.values()];
      frames.clear();
      callbacks.forEach(fn => fn(time));
    }
  };
}

test("either stick moves continuously with a radial dead zone and bounded diagonal speed", () => {
  const h = harness();
  h.mouse.axes(1, 0.1, -0.1, 0, 0);
  assert.equal(h.frames.size, 0);
  h.mouse.axes(1, 1, 0, 0, 0);
  h.step();
  h.step();
  assert.deepEqual(h.events, [["move", 9.6, 0], ["move", 9.6, 0]]);
  h.mouse.axes(1, 0, 0, 0, -1);
  h.step();
  assert.deepEqual(h.events.at(-1), ["move", 0, -9.6]);
  h.mouse.axes(1, 1, 1, 1, 1);
  h.step();
  assert.ok(Math.abs(Math.hypot(...h.events.at(-1).slice(1)) - 9.6) < 1e-10);
  h.mouse.axes(1, 0, 0, NaN, Infinity);
  h.step();
  assert.equal(h.frames.size, 0);
});

test("LB always sends left-click and RB always sends right-click, with per-controller release ownership", () => {
  const h = harness();
  assert.equal(h.mouse.button(1, 102, true), true);
  assert.equal(h.mouse.button(1, 103, true), true);
  assert.equal(h.mouse.button(2, 102, true), true);
  assert.equal(h.mouse.button(2, 103, true), true);
  assert.deepEqual(h.events.filter(e => e[0] === "button"), [
    ["button", 0, true], ["button", 1, true]
  ]);
  h.mouse.release(1);
  assert.deepEqual(h.events.filter(e => e[0] === "button"), [
    ["button", 0, true], ["button", 1, true]
  ], "releasing one controller must not release buttons still held by another");
  h.mouse.release(2);
  assert.deepEqual(h.events.filter(e => e[0] === "button"), [
    ["button", 0, true], ["button", 1, true], ["button", 0, false], ["button", 1, false]
  ]);
  assert.equal(h.mouse.button(3, 102, true), true);
  h.mouse.button(3, 102, false);
  h.mouse.button(3, 103, true);
  h.mouse.button(3, 103, false);
  assert.deepEqual(h.events.filter(e => e[0] === "button").slice(-4), [
    ["button", 0, true], ["button", 0, false], ["button", 1, true], ["button", 1, false]
  ]);
  assert.equal(h.frames.size, 0);
});
test("touch and stick clicks share ownership without prematurely releasing a drag", () => {
  const h = harness();
  h.button("touch", 0, true);
  h.mouse.button(1, 102, true);
  h.button("touch", 0, false);
  assert.deepEqual(h.events, [["button", 0, true]]);
  h.mouse.release();
  assert.deepEqual(h.events.at(-1), ["button", 0, false]);
});

test("mode suspension cancels motion and releases both mouse buttons", () => {
  const h = harness();
  h.mouse.button(1, 102, true);
  h.mouse.button(1, 103, true);
  h.mouse.axes(1, 1, 0, 0, 0);
  h.disable();
  h.step();
  assert.deepEqual(h.events, [["button", 0, true], ["button", 1, true], ["button", 0, false], ["button", 1, false]]);
  assert.equal(h.frames.size, 0);
  h.mouse.axes(1, 1, 0, 0, 0);
  assert.equal(h.frames.size, 0);
});

const player = await readFile(
  new URL("../android-app/app/src/main/assets/player/player.js", import.meta.url), "utf8"
);
const physicalInput = player.slice(player.indexOf("function physicalInput("), player.indexOf("\nfunction releaseGamepad("));
const button = player.slice(player.indexOf("  gamepadButton("), player.indexOf("\n  gamepadAxes(", player.indexOf("  gamepadButton(")));
const axes = player.slice(player.indexOf("  gamepadAxes("), player.indexOf("\n  releaseGamepad(deviceId", player.indexOf("  gamepadAxes(")));
const gamepadSource = await readFile(
  new URL("../android-app/app/src/main/assets/player/gamepad.js", import.meta.url), "utf8"
);
const { axisDirections } = await import(`data:text/javascript;base64,${Buffer.from(gamepadSource).toString("base64")}`);

test("Mouse mode routes LB and RB to left/right mouse buttons and restores Q/E when off", () => {
  const events = [];
  const context = {
    directTouch: { hidden: false }, commandInterface: {}, paused: false,
    gamepadJoystickEnabled: false, mouseMode: "on",
    dosJoystick: {
      setAxes: (x, y) => events.push(["joystickAxes", x, y]),
      setButton: (index, down) => events.push(["joystickButton", index, down])
    },
    document: { getElementById: () => ({ hidden: true }) },
    gamepadMapping: { "key:102": 81, "key:103": 69, "axis:lx+": 262, "axis:rx+": 68, "axis:hx+": 10 },
    gamepadMouse: {
      button: (deviceId, keyCode, down) => {
        if (keyCode !== 102 && keyCode !== 103) return false;
        events.push(["mouseButton", deviceId, keyCode, keyCode === 102 ? 0 : 1, down]);
        return true;
      },
      axes: (...args) => events.push(["mouseAxes", ...args])
    },
    releasePointer: id => events.push(["release", id]),
    pressKey: (id, key) => events.push(["key", id, key]),
    axisDirections,
    menuNavigation: { axes: () => false, button: () => false }
  };
  vm.createContext(context);
  vm.runInContext(physicalInput + "\nglobalThis.bridge = {" + button + axes + "};", context);
  context.physicalInput(7, "key:102", true);
  context.physicalInput(7, "key:103", true);
  context.physicalInput(7, "key:102", false);
  context.physicalInput(7, "key:103", false);
  context.bridge.gamepadAxes(7, 1, 0, 1, 0, 1, 0, 0, 0);
  assert.deepEqual(events.filter(e => e[0] === "mouseButton"), [
    ["mouseButton", 7, 102, 0, true], ["mouseButton", 7, 103, 1, true],
    ["mouseButton", 7, 102, 0, false], ["mouseButton", 7, 103, 1, false]
  ]);
  assert.deepEqual(events.filter(e => e[0] === "key" && (e[2] === 81 || e[2] === 69)), [], "mouse shoulders must not leak their Q/E keyboard mappings");
  assert.equal(events.filter(e => e[0] === "mouseAxes").length, 1);
  events.length = 0;
  context.directTouch.hidden = true;
  context.physicalInput(7, "key:102", true);
  context.physicalInput(7, "key:103", true);
  assert.deepEqual(events.filter(e => e[0] === "key").map(e => e[2]), [81, 69]);
  assert.equal(events.filter(e => e[0].startsWith("mouse")).length, 0);
  events.length = 0;
  context.gamepadJoystickEnabled = true;
  context.bridge.gamepadAxes(7, 0.25, -0.75, 1, 0, 1, 0, 0, 0);
  context.bridge.gamepadButton(7, 96, true);
  context.bridge.gamepadButton(7, 97, true);
  assert.deepEqual(events.filter(e => e[0] === "joystickAxes"), [["joystickAxes", 0.25, -0.75]]);
  assert.deepEqual(events.filter(e => e[0] === "joystickButton"), [["joystickButton", 0, true], ["joystickButton", 1, true]]);
});
