import assert from "node:assert/strict";
import { readFile } from "node:fs/promises";
import test from "node:test";

const source = await readFile(
  new URL("../android-app/app/src/main/java/com/dos4all/MainActivity.kt", import.meta.url),
  "utf8"
);
function section(start, end) {
  const from = source.indexOf(start);
  assert.notEqual(from, -1, `missing section start ${start}`);
  const to = source.indexOf(end, from + start.length);
  assert.notEqual(to, -1, `missing section end ${end}`);
  return source.slice(from, to);
}

test("table and grid artwork scans binary-search the visible row range", () => {
  const scan = section("private fun loadVisibleThumbnailsNow()", "private fun releaseOffscreenThumbnail(");
  assert.match(scan, /::localGames\.isInitialized && ::localGamesScroll\.isInitialized/);
  assert.match(scan, /visibleGridChildRange\(grid, viewport, margin\)/);
  assert.match(scan, /visibleGridChildRange\(localGames, viewport, margin \+ dp\(240\)\)/);
  assert.match(scan, /activeArtworkTargets/);
  assert.doesNotMatch(scan, /for \(i in 0 until (?:grid|localGames)\.childCount\)/);
  const range = section("private fun visibleGridChildRange(", "private fun loadVisibleThumbnailsNow()");
  assert.match(range, /while \(low < high\)/);
  assert.match(range, /grid\.getChildAt\(middle\)\.top/);
});

test("Load More appends the next eXoDOS page in both table and grid layouts", () => {
  const factory = section("private fun addExoLoadMoreButton(", "private fun retroGridParams(");
  assert.match(factory, /tag = "dos-exo-load-more"/);
  assert.match(factory, /usesDosGameLauncher\(\) && dosCatalogSource == "EXODOS"/);
  assert.match(factory, /appendMoreExoDosGames\(\)/);
  const card = section("private fun dosExoCatalogueCard(", "private fun addExoLoadMoreButton(");
  assert.match(card, /PendingThumbnail\("exodos-art:/);
  assert.match(card, /applyFavouriteStar/);
  const append = section("private fun appendMoreExoDosGames()", "private fun retroGridParams(");
  assert.match(append, /val first = retroExoShown/);
  assert.match(append, /val end = minOf\(first \+ 60, entries\.size\)/);
  assert.match(append, /localGames\.removeViewAt\(oldMoreIndex\)/);
  assert.match(append, /if \(!dosGridView\)[\s\S]*dosExoCatalogueRow/);
  assert.match(append, /else[\s\S]*dosExoCatalogueCard/);
  assert.match(append, /dosVisibleGameIds = entries\.take\(end\)\.map/);
  assert.match(append, /eXoDOS incremental append added=/);
  assert.doesNotMatch(append, /localGames\.removeAllViews\(\)/);
});

test("slow local thumbnail scans report bounded child visits", () => {
  const scan = section("private fun loadVisibleThumbnailsNow()", "private fun releaseOffscreenThumbnail(");
  assert.match(scan, /localRowsVisited\+\+/);
  assert.match(scan, /thumbnail scan elapsed=/);
  assert.match(scan, /localChildrenVisited=\$localRowsVisited/);
});


test("RGB Classic Games renders and appends in 60-item pages in both layouts", () => {
  const refresh = section("private fun refreshLibraryContent()", "private fun retroGridParams(");
  assert.match(refresh, /val retroClassicVisibleGames = retroClassicGames\.take\(retroClassicShown\)/);
  assert.match(refresh, /retroClassicVisibleGames\.forEachIndexed/);
  assert.match(refresh, /retroClassicVisibleGames\.size < retroClassicGames\.size/);
  assert.match(refresh, /addClassicLoadMoreButton/);
  const append = section("private fun appendMoreClassicGames()", "private fun retroGridParams(");
  assert.match(append, /val first = retroClassicShown/);
  assert.match(append, /val end = minOf\(first \+ 60, entries\.size\)/);
  assert.match(append, /if \(!dosGridView\)[\s\S]*dosClassicCatalogueRow/);
  assert.match(append, /else[\s\S]*dosClassicCatalogueCard/);
  assert.match(append, /RGB incremental append added=/);
});

test("D-pad navigation extends RGB by appending the next page without a full refresh", () => {
  const move = section("private fun moveDosCatalogueSelection(", "override fun dispatchKeyEvent(");
  assert.match(move, /"RGB" -> targetIndex >= retroClassicShown/);
  assert.match(move, /if \(dosCatalogSource == "RGB"\) \{[\s\S]*appendMoreClassicGames\(\)/);
  assert.match(move, /scheduleDosCatalogueNavigationDetailsRefresh\(\)/);
});
