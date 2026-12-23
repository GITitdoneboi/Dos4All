import assert from "node:assert/strict";
import { readFile } from "node:fs/promises";
import test from "node:test";

const source = await readFile(
  new URL("../android-app/app/src/main/assets/player/gamepad-joystick.js", import.meta.url),
  "utf8"
);
const { createDosJoystick } = await import(
  `data:text/javascript;base64,${Buffer.from(source).toString("base64")}`
);

test("real joystick state stays quiet while disabled then sends analogue axes and buttons", () => {
  const events = [];
  const joystick = createDosJoystick((event) => events.push(event));

  joystick.setAxes(0.25, -0.75);
  joystick.setButton(0, true);
  assert.equal(events.length, 0);

  joystick.setEnabled(true);
  assert.deepEqual(events.at(-1), {
    type: "dos4all-joystick", enabled: true, x: 0.25, y: -0.75, buttons: 1
  });

  joystick.setButton(1, true);
  assert.equal(events.at(-1).buttons, 3);
  joystick.setButton(0, false);
  assert.equal(events.at(-1).buttons, 2);
  joystick.setAxes(1.5, -1.5);
  assert.equal(events.at(-1).x, 1);
  assert.equal(events.at(-1).y, -1);
});

test("reset and disable always release held joystick buttons and centre both axes", () => {
  const events = [];
  const joystick = createDosJoystick((event) => events.push(event));
  joystick.setEnabled(true);
  joystick.setAxes(-1, 1);
  joystick.setButton(0, true);
  joystick.reset();
  assert.deepEqual(events.at(-1), {
    type: "dos4all-joystick", enabled: true, x: 0, y: 0, buttons: 0
  });

  joystick.setAxes(0.5, 0.5);
  joystick.setButton(1, true);
  joystick.setEnabled(false);
  assert.deepEqual(events.at(-1), {
    type: "dos4all-joystick", enabled: false, x: 0, y: 0, buttons: 0
  });
  assert.deepEqual(joystick.getState(), { enabled: false, x: 0.5, y: 0.5, buttons: 2 });
  joystick.setEnabled(true);
  assert.deepEqual(events.at(-1), {
    type: "dos4all-joystick", enabled: true, x: 0.5, y: 0.5, buttons: 2
  });
});

test("invalid joystick events are rejected", () => {
  assert.throws(() => createDosJoystick(null), /sender/);
  const joystick = createDosJoystick(() => {});
  assert.throws(() => joystick.setAxes(Number.NaN, 0), /finite/);
  assert.throws(() => joystick.setButton(2, true), /button/);
  assert.throws(() => joystick.setButton(0, 1), /button/);
  assert.throws(() => joystick.setEnabled(1), /boolean/);
});

test("toolbar button is adjacent to Mouse and the worker reaches DOSBox joystick hardware", async () => {
  const html = await readFile(
    new URL("../android-app/app/src/main/assets/player/player.html", import.meta.url), "utf8"
  );
  const toolbar = html.slice(html.indexOf('<header id="player-toolbar">'), html.indexOf("</header>"));
  assert.ok(toolbar.indexOf('id="pointer-button"') < toolbar.indexOf('id="joystick-button"'));
  assert.match(toolbar, /id="pointer-button"[^>]*cycleMouseMode\(\)">Mouse OFF<\/button>/);
  assert.match(toolbar, /id="mouse-click-button"[^>]*toggleMouseClick\(\)[^>]*hidden>Click: Left<\/button>/);
  assert.doesNotMatch(toolbar, /mouse-left-button|mouse-right-button/);
  assert.match(toolbar, /id="joystick-button"[^>]*aria-pressed="false"/);

  const player = await readFile(
    new URL("../android-app/app/src/main/assets/player/player.js", import.meta.url), "utf8"
  );
  assert.match(player, /let touchMouseButton = 0/);
  assert.match(player, /sendBackendEvent\(event\)/);
  assert.match(player, /dosJoystick\.setAxes\(lx, ly\)/);
  assert.match(player, /if \(!commandInterface\) \{/);
  assert.doesNotMatch(player.slice(player.indexOf("function setDosJoystickEnabled"), player.indexOf("function toggleDosJoystick")),
    /!dosPlayer/);
  assert.match(player, /Joystick mode applies to this session only because the game ID is unavailable/);
  assert.match(player, /const joystickButton = keyCode === 96 \? 0 : keyCode === 97 \? 1 : null/);
  assert.match(player, /dosJoystick\.setButton\(joystickButton, down\)/);

  const patch = await readFile(
    new URL("../build-tools/patches/emulators-8.5.3-joystick.patch", import.meta.url), "utf8"
  );
  for (const symbol of [
    "#include <dosbox.h>",
    "#include <joystick.h>",
    'case "dos4all-joystick"',
    "Module._dos4allJoystick",
    "JOYSTICK_Enable(0, enabled != 0)",
    "JOYSTICK_Move_X(0, x)",
    "JOYSTICK_Move_Y(0, y)",
    "JOYSTICK_Button(0, 0",
    "JOYSTICK_Button(0, 1"
  ]) assert.ok(patch.includes(symbol), symbol);
});
