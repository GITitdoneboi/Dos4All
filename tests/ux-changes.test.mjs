import test from "node:test";
import assert from "node:assert/strict";
import { readFile } from "node:fs/promises";

const root = new URL("../", import.meta.url);
const source = async path => readFile(new URL(path, root), "utf8");

test("catalogue exposes a floating top control after scrolling", async () => {
  const activity = await source("android-app/app/src/main/java/com/dos4all/MainActivity.kt");
  assert.match(activity, /Scroll to the top of the game catalogue/);
  assert.match(activity, /scroll\.smoothScrollTo\(0, 0\)/);
  assert.match(activity, /topButton\.visibility = if \(y > dp\(300\)\) View\.VISIBLE else View\.GONE/);
});

test("mouse toolbar cycles ON and assigns left click to LB or RB before OFF", async () => {
  const html = await source("android-app/app/src/main/assets/player/player.html");
  const js = await source("android-app/app/src/main/assets/player/player.js");
  const mouse = await source("android-app/app/src/main/assets/player/gamepad-mouse.js");
  assert.match(html, /id="pointer-button"[^>]*cycleMouseMode\(\)">Mouse OFF<\/button>/);
  assert.match(html, /id="mouse-click-button"[^>]*toggleMouseClick\(\)[^>]*hidden>Click: Left<\/button>/);
  assert.doesNotMatch(html, /id="controls-button"|mouse-left-button|mouse-right-button/);
  assert.match(js, /let touchMouseButton = 0/);
  assert.match(js, /mouseClickButton\.hidden = false/);
  assert.match(js, /function toggleMouseClick\(\)/);
  assert.match(js, /touchMouseButton === 0 \? 1 : 0/);
  assert.match(js, /off: "Mouse OFF", on: "Mouse ON", lb: "Mouse LB", rb: "Mouse RB"/);
  assert.match(js, /mouseMode === "lb" \? 102 : mouseMode === "rb" \? 103 : null/);
  assert.match(js, /mouseMode = "lb"/);
  assert.match(js, /mouseMode = "rb"/);
  assert.match(mouse, /keyCode !== getLeftClickKey\(\)/);
  assert.match(js, /gamepadMouse\.button\(deviceId, Number\(id\.slice\(4\)\), down\)/);
  assert.match(js, /touchMouseController\?\.setTouchButton\(button\)/);
});

test("eXoDOS card opens a full detail page with metadata and launch actions", async () => {
  const activity = await source("android-app/app/src/main/java/com/dos4all/MainActivity.kt");
  const cards = await source("android-app/app/src/main/java/com/dos4all/ProviderCatalogCardFactory.kt");
  assert.match(activity, /showExoDosDetail\(entry, index\)/);
  assert.match(activity, /ABOUT THIS GAME/);
  assert.match(activity, /GAMEPLAY \/ TRAILER/);
  assert.match(activity, /WATCH CLIP/);
  assert.match(activity, /PLAY NOW/);
  assert.match(activity, /SAVE TO DEVICE/);
  assert.match(activity, /if \(exoDetailPage != null\)/);
  assert.match(cards, /GameCompatibility\.WORKING -> "OK"/);
});

test("launcher and player use a DOS-inspired visual theme", async () => {
  const activity = await source("android-app/app/src/main/java/com/dos4all/MainActivity.kt");
  const css = await source("android-app/app/src/main/assets/player/player.css");
  assert.match(activity, /Typeface\.MONOSPACE/);
  assert.match(activity, /0xFFFFC857/);
  assert.match(css, /Lucida Console/);
  assert.match(css, /#b9822d/);
});
