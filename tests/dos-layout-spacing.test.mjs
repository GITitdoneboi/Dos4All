import assert from "node:assert/strict";
import { readFile } from "node:fs/promises";
import test from "node:test";

const source = await readFile(
  new URL("../android-app/app/src/main/java/com/dos4all/MainActivity.kt", import.meta.url),
  "utf8"
);

test("DOS catalogue status badges use the wider reference proportions", () => {
  assert.match(source, /FrameLayout\.LayoutParams\(dp\(52\), dp\(28\), Gravity\.CENTER\)/);
  assert.match(source, /tableHeading\("Status", 94\)/);
  assert.match(source, /addView\(statusCell, LinearLayout\.LayoutParams\(dp\(94\), dp\(36\)\)\)/);
});

test("DOS launcher removes top and bottom system-bar gaps but preserves side cutout insets", () => {
  assert.match(source, /val topInset = if \(usesDosGameLauncher\(\)\) 0 else safe\.top/);
  assert.match(source, /val bottomInset = if \(usesDosGameLauncher\(\)\) 0 else safe\.bottom/);
  assert.match(source, /view\.setPadding\(safe\.left, topInset, safe\.right, bottomInset\)/);
  assert.match(source, /applyImmersiveMode\(usesDosGameLauncher\(\)\)/);
});
