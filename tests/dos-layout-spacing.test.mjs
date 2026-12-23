import assert from "node:assert/strict";
import { readFile } from "node:fs/promises";
import test from "node:test";

const source = await readFile(
  new URL("../android-app/app/src/main/java/com/dos4all/MainActivity.kt", import.meta.url),
  "utf8"
);

test("DOS catalogue status badges match the narrower, taller reference proportions", () => {
  assert.match(source, /FrameLayout\.LayoutParams\(dp\(42\), dp\(30\), Gravity\.CENTER\)/);
  assert.match(source, /minWidth = 0/);
  assert.match(source, /minimumWidth = 0/);
  assert.match(source, /includeFontPadding = false/);
  assert.match(source, /tableHeading\("Status", 94\)/);
  assert.match(source, /addView\(statusCell, LinearLayout\.LayoutParams\(dp\(94\), dp\(36\)\)\)/);
});

test("DOS launcher lays behind system bars and removes top and bottom gaps", () => {
  assert.match(source, /val topInset = if \(usesDosGameLauncher\(\)\) 0 else safe\.top/);
  assert.match(source, /val bottomInset = if \(usesDosGameLauncher\(\)\) 0 else safe\.bottom/);
  assert.match(source, /view\.setPadding\(safe\.left, topInset, safe\.right, bottomInset\)/);
  assert.match(source, /applyImmersiveMode\(usesDosGameLauncher\(\)\)/);
  assert.match(source, /View\.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN/);
  assert.match(source, /View\.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION/);
  assert.match(source, /if \(dosEdgeToEdge\)/);
});
