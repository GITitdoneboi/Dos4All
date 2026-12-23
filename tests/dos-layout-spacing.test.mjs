import assert from "node:assert/strict";
import { readFile } from "node:fs/promises";
import test from "node:test";

const source = await readFile(
  new URL("../android-app/app/src/main/java/com/dos4all/MainActivity.kt", import.meta.url),
  "utf8"
);

test("DOS catalogue status badges retain their pre-expansion dimensions and align to the scrollbar edge", () => {
  assert.match(source, /FrameLayout\.LayoutParams\(dp\(36\), dp\(24\), Gravity\.RIGHT or Gravity\.CENTER_VERTICAL\)/);
  assert.match(source, /minWidth = 0/);
  assert.match(source, /minimumWidth = 0/);
  assert.match(source, /includeFontPadding = false/);
  assert.match(source, /tableHeading\("Status", 64\)/);
  assert.match(source, /val tableHeader = LinearLayout\(this\)\.apply[\s\S]*?clipChildren = false\s+clipToPadding = false/);
  assert.match(source, /if \(label == "Status"\) translationX = dp\(\(64 - 36\) \/ 2\)\.toFloat\(\)/);
  assert.match(source, /clipChildren = false\s+clipToPadding = false/);
  assert.match(source, /background = retroSurface\(0xFF000724\.toInt\(\), 0xFF304BFF\.toInt\(\), 0\)/);
  assert.match(source, /tableHeaderViewport = LinearLayout\(this\)\.apply \{[\s\S]*?clipChildren = false\s+clipToPadding = false/);
  assert.match(source, /tableHeaderViewport.addView\(View\(this\), LinearLayout\.LayoutParams\(dp\(33\), 1\)\)/);
  assert.match(source, /addView\(statusCell, LinearLayout\.LayoutParams\(dp\(64\), dp\(36\)\)\)/);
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


test("DOS launcher command panel and footer have no outer top or bottom gap", () => {
  assert.match(source, /val centre = LinearLayout\(this\)\.apply \{\s*orientation = LinearLayout\.VERTICAL\s*\/\/ Let the command panel and footer meet the workspace edges; retain side gutters only\.\s*setPadding\(dp\(7\), 0, dp\(4\), 0\)/);
});
