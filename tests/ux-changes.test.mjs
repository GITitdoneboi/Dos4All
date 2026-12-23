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

test("mouse toolbar toggles ON/OFF and assigns both controller mouse buttons", async () => {
  const html = await source("android-app/app/src/main/assets/player/player.html");
  const js = await source("android-app/app/src/main/assets/player/player.js");
  const mouse = await source("android-app/app/src/main/assets/player/gamepad-mouse.js");
  assert.match(html, /aria-label="Toggle mouse mode\. LB is left-click and RB is right-click when enabled\."/);
  assert.match(html, /id="mouse-click-button"[^>]*toggleMouseClick\(\)[^>]*hidden>Click: Left<\/button>/);
  assert.match(js, /pointerButton\.textContent = mouseMode === "on" \? "Mouse ON" : "Mouse OFF"/);
  assert.match(js, /Mouse is on\. Controller LB is left-click and RB is right-click/);
  assert.match(js, /hideDirectTouch\(\);\s+saveControlMode\(null\);/);
  assert.doesNotMatch(js, /mouseMode = "lb"|mouseMode = "rb"|getLeftClickKey/);
  assert.match(mouse, /keyCode === 102 \? 0 : 1/);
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
