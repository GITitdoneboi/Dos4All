import assert from "node:assert/strict";
import { readFile } from "node:fs/promises";
import test from "node:test";

const source = await readFile(
  new URL("../android-app/app/src/main/java/com/dos4all/MainActivity.kt", import.meta.url),
  "utf8"
);

function section(start, end) {
  const from = source.indexOf(start);
  assert.notEqual(from, -1, `missing source marker: ${start}`);
  const to = source.indexOf(end, from + start.length);
  assert.notEqual(to, -1, `missing section end marker: ${end}`);
  return source.slice(from, to);
}

test("held DOS catalogue navigation keeps the selected row centred whenever the list has room", () => {
  const scroll = section("private fun scheduleDosCatalogueNavigationScroll()", "private fun moveDosCatalogueSelection(");
  assert.match(scroll, /val centredScroll = row\.top \+ row\.height \/ 2 - viewportHeight \/ 2/);
  assert.match(scroll, /dosCatalogueNavigationScrollTargetY = centredScroll\.coerceIn/);
  assert.match(scroll, /localGamesScroll\.scrollBy\(0, distance\.coerceIn\(-maxStep, maxStep\)\)/);
  assert.match(scroll, /dp\(300\)/);
  assert.match(scroll, /localGamesScroll\.postOnAnimation\(this\)/);
  assert.doesNotMatch(scroll, /scrollTo\(|smoothScrollTo\(/);
});

test("rapid DOS navigation retargets one active frame loop without restarting it", () => {
  const scroll = section("private fun scheduleDosCatalogueNavigationScroll()", "private fun moveDosCatalogueSelection(");
  assert.match(scroll, /if \(dosCatalogueNavigationScrollRunnable != null\) return/);
  assert.match(scroll, /dosCatalogueNavigationScrollTargetY/);
  assert.match(scroll, /SystemClock\.uptimeMillis\(\)/);
  assert.doesNotMatch(scroll, /removeCallbacks/);
});

test("DOS catalogue details refresh is debounced during held navigation and flushed on key release", () => {
  const scheduler = section("private fun scheduleDosCatalogueNavigationDetailsRefresh()", "private fun moveDosCatalogueSelection(");
  assert.match(scheduler, /postDelayed\(refresh, 180L\)/);
  assert.match(source, /scheduleDosCatalogueNavigationDetailsRefresh\(\)/);
  assert.match(source, /event\.action == KeyEvent\.ACTION_UP[\s\S]*?flushDosCatalogueNavigationDetailsRefresh\(\)/);
});


test("DOS table rows use non-focus selection so Android cannot inject a competing scroll or focus tint", () => {
  const localRow = section("private fun dosCatalogueRow(", "private fun dosClassicCatalogueRow(");
  const metadataRow = section("private fun dosCatalogueMetadataRow(", "private fun dosArtworkPrefetchView(");
  const scroll = section("private fun scheduleDosCatalogueNavigationScroll()", "private fun moveDosCatalogueSelection(");
  assert.match(localRow, /isFocusable = false/);
  assert.match(localRow, /isFocusableInTouchMode = false/);
  assert.match(metadataRow, /isFocusable = false/);
  assert.match(metadataRow, /isFocusableInTouchMode = false/);
  assert.match(scroll, /if \(dosGridView\) row\.requestFocus\(\)/);
});

test("DOS table highlight is derived from stable game IDs and enforces a single selected row", () => {
  const highlight = section("private fun applyDosCatalogueSelectionHighlight()", "private fun updateDosCatalogueRowSelection(");
  assert.match(highlight, /rowTag\.startsWith\("dos-game:"\)/);
  assert.match(highlight, /rowTag\.removePrefix\("dos-game:"\) == selectedId/);
  assert.match(highlight, /0xFF142CC4/);
  assert.match(highlight, /highlightedRows <= 1/);
  assert.match(highlight, /if \(row\.isSelected != selected\) \{[\s\S]*?row\.setBackgroundColor/);
  assert.match(source, /tag = "dos-game:\$\{item\.id\}"/);
  assert.match(source, /tag = "dos-game:\$gameId"/);
  assert.match(source, /applyDosCatalogueSelectionHighlight\(\)/);
});


test("DOS launcher opens with neutral shell focus so first DPAD Down selects a game, not Change Catalogue", () => {
  const shell = section("retroShell = LinearLayout(this).apply", "pages.addView(retroShell");
  const topAction = section("fun topAction(label: String", "topAction(\"Change Catalogue\")");
  assert.match(shell, /isFocusable = true/);
  assert.match(shell, /isFocusableInTouchMode = true/);
  assert.match(topAction, /isFocusable = false/);
  assert.match(topAction, /isFocusableInTouchMode = false/);
  assert.match(source, /retroShell\.post \{ if \(retroShell\.visibility == View\.VISIBLE\) retroShell\.requestFocus\(\) \}/);
});

test("initial catalogue refresh reapplies the stable selected-row colour after rows are rendered", () => {
  const refresh = section("private fun refreshLibraryContent()", "private fun retroGridParams(");
  assert.match(refresh, /if \(usesDosGameLauncher\(\) && !dosGridView\) applyDosCatalogueSelectionHighlight\(\)/);
});


test("DOS launcher restores neutral catalogue focus whenever the app window regains focus", () => {
  const focus = section("override fun onWindowFocusChanged(hasFocus: Boolean)", "override fun onPause()");
  assert.match(focus, /hasFocus && usesDosGameLauncher\(\)/);
  assert.match(focus, /!dosLauncherDialogOpen && !dosGridView/);
  assert.match(focus, /retroShell\.requestFocus\(\)/);
});


test("DOS catalogue scroll clamps elapsed-frame movement to avoid row-sized jumps", () => {
  const scroll = section("private fun scheduleDosCatalogueNavigationScroll()", "private fun moveDosCatalogueSelection(");
  assert.match(scroll, /coerceIn\(8L, 32L\)/);
  assert.match(scroll, /dp\(300\)\.toFloat\(\) \* elapsed/);
  assert.match(scroll, /distance\.coerceIn\(-maxStep, maxStep\)/);
});
