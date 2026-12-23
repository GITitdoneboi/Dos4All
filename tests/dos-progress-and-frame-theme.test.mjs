import assert from "node:assert/strict";
import { readFile } from "node:fs/promises";
import test from "node:test";

const source = await readFile(
  new URL("../android-app/app/src/main/java/com/dos4all/MainActivity.kt", import.meta.url),
  "utf8"
);
const dialogBackground = await readFile(
  new URL("../android-app/app/src/main/res/drawable/dos_dialog_background.xml", import.meta.url),
  "utf8"
);
const styles = await readFile(
  new URL("../android-app/app/src/main/res/values/styles.xml", import.meta.url),
  "utf8"
);

test("all native loading and download progress uses the same segmented gradient meter", () => {
  const progress = source.slice(
    source.indexOf("private fun dosLoadingProgressBar()"),
    source.indexOf("private fun rebuildLauncherHome()")
  );
  assert.match(progress, /tag = "dos-loading-progress"/);
  assert.match(progress, /0xFF1769B2[\s\S]*0xFF248ED0[\s\S]*0xFF36C9BD[\s\S]*0xFF9BE8A4/);
  assert.match(progress, /segmented\(fillCopy\)/);
  assert.match(progress, /layers\(level\)/);
  assert.match(progress, /setLayerInset\(1, dp\(4\), dp\(4\), dp\(4\), dp\(4\)\)/);
  assert.match(source, /view\.tag != "dos-loading-progress"/);
  assert.match(source, /view\.progressTintList = null[\s\S]*view\.indeterminateTintList = null/);
  assert.doesNotMatch(source, /android\.app\.ProgressDialog/);
});

test("the shared DOS panel drawable bevels top/right highlights against bottom/left shadows", () => {
  const panel = source.slice(
    source.indexOf("private fun dosAnsiPanelDrawable("),
    source.indexOf("private fun themedShape(")
  );
  assert.match(panel, /steppedTopRightPath/);
  assert.match(panel, /steppedBottomLeftPath/);
  assert.match(panel, /lighter\(border\)/);
  assert.match(panel, /darkerFrameStroke\(border\)/);
  assert.match(panel, /canvas\.translate\(dp\(1\)\.toFloat\(\), dp\(1\)\.toFloat\(\)\)/);
});

test("all DOS AlertDialogs inherit a top/right-highlighted and bottom/left-shadowed frame", () => {
  assert.match(dialogBackground, /android:gravity="top"[\s\S]*#617AFF/);
  assert.match(dialogBackground, /android:gravity="right"[\s\S]*#526DFF/);
  assert.match(dialogBackground, /android:gravity="bottom"[\s\S]*#0B164D/);
  assert.match(dialogBackground, /android:gravity="left"[\s\S]*#111D63/);
  assert.match(styles, /name="DosDialogTheme"/);
  assert.match(styles, /android:windowBackground.*dos_dialog_background/);
});

test("eXoDOS detail page, hero artwork and video panel receive framed DOS surfaces", () => {
  const detail = source.slice(
    source.indexOf("private fun showExoDosDetail("),
    source.indexOf("private fun closeExoDosDetail(")
  );
  assert.match(detail, /background = if \(usesDosGameLauncher\(\)\) dosAnsiPanelDrawable/);
  assert.match(detail, /styleDosPanelShadow\(it\)/);
  assert.match(detail, /foreground = if \(usesDosGameLauncher\(\)\)/);
  assert.match(detail, /dosAnsiPanelDrawable\(0xFF152338/);
});
