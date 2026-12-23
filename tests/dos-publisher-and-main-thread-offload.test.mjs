import assert from "node:assert/strict";
import { readFile } from "node:fs/promises";
import test from "node:test";

const main = await readFile(new URL("../android-app/app/src/main/java/com/dos4all/MainActivity.kt", import.meta.url), "utf8");
const provider = await readFile(new URL("../android-app/app/src/main/java/com/dos4all/providers/ExoDosProvider.kt", import.meta.url), "utf8");
const publisherTags = await readFile(new URL("../android-app/app/src/main/java/com/dos4all/DosPublisherTags.kt", import.meta.url), "utf8");

function section(source, start, end) {
  const from = source.indexOf(start);
  assert.notEqual(from, -1, `missing section start ${start}`);
  const to = source.indexOf(end, from + start.length);
  assert.notEqual(to, -1, `missing section end ${end}`);
  return source.slice(from, to);
}

test("publisher options are distinct, sorted, case-insensitive and exact-match", () => {
  assert.match(publisherTags, /fun options\(values: Collection<String>\)/);
  assert.match(publisherTags, /distinctBy \{ it\.lowercase\(\) \}/);
  assert.match(publisherTags, /fun contains\(value: String\?, selectedPublisher: String\)/);
  assert.match(publisherTags, /equals\(selected, ignoreCase = true\)/);
});

test("publisher filter is exposed beside genre and composes with other catalogue filters", () => {
  const picker = section(main, "private fun showDosFilterPicker(showGenreUnavailable: Boolean)", "private fun matchesDosCatalogueFilter(");
  assert.match(picker, /addLabel\("PUBLISHER"\)/);
  assert.match(picker, /DosPublisherTags\.options\(exoPublisherById\.values\)/);
  assert.match(picker, /dosCataloguePublisher = if/);
  assert.match(picker, /dosCataloguePublisher = null/);
  assert.match(main, /dosCataloguePublisher\?\.let \{ parts \+= it \}/);
  const filter = section(main, "private fun ensureExoCataloguePrepared()", "private fun ensureClassicCataloguePrepared()");
  assert.match(filter, /publisher = dosCataloguePublisher/);
  assert.match(filter, /DosPublisherTags\.contains\(key\.publishers\[entry\.id\], key\.publisher\)/);
  assert.match(filter, /key\.genre[\s\S]*key\.publisher/);
});

test("publisher and genre indexes are built together from one parsed metadata map off-main", () => {
  const detailIndex = section(provider, "fun fetchDetailsIndex()", "fun fetchDetails(entry:");
  assert.match(detailIndex, /ExoDosArtwork\.details\(file\.readBytes\(\)\)/);
  const loader = section(main, "private fun showDosFilterPicker()", "private fun showDosFilterPicker(showGenreUnavailable: Boolean)");
  assert.match(loader, /exoCatalogueExecutor\.execute/);
  assert.match(loader, /exoProvider\.fetchDetailsIndex\(\)/);
  assert.match(loader, /details\.genre/);
  assert.match(loader, /details\.publisher/);
  assert.doesNotMatch(loader, /exoProvider\.fetchDetails\(entry\)/);
});

test("RGB catalogue filtering, compatibility, favourites, year checks and sort run on the worker", () => {
  const worker = section(main, "private fun ensureClassicCataloguePrepared()", "private fun refreshLibrary()");
  assert.match(worker, /exoCatalogueExecutor\.execute/);
  assert.match(worker, /entries\.filter/);
  assert.match(worker, /key\.favoriteIds/);
  assert.match(worker, /key\.compatibilityValues/);
  assert.match(worker, /key\.minimumYear/);
  assert.match(worker, /sortDosCatalogue\([\s\S]*?sortOverride = key\.sort/);
  assert.match(worker, /RGB preparation entries=.*off-main/);
  const refresh = section(main, "private fun refreshLibrary()", "private fun refreshLibraryContent()");
  assert.match(refresh, /ensureClassicCataloguePrepared\(\)/);
  const content = section(main, "private fun refreshLibraryContent()", "private fun retroGridParams(");
  assert.match(content, /preparedClassicCatalogueGames/);
  assert.doesNotMatch(content, /classicGames\.filter[\s\S]*sortDosCatalogue/);
});

test("thumbnail scans cannot read an uninitialised scroll view or walk every grid child", () => {
  const scan = section(main, "private fun loadVisibleThumbnailsNow()", "private fun releaseOffscreenThumbnail(");
  assert.match(scan, /::localGames\.isInitialized && ::localGamesScroll\.isInitialized/);
  assert.match(scan, /visibleGridChildRange\(grid, viewport, margin\)/);
  assert.match(scan, /visibleGridChildRange\(localGames, viewport, margin \+ dp\(240\)\)/);
  assert.doesNotMatch(scan, /for \(i in 0 until (?:grid|localGames)\.childCount\)/);
  const range = section(main, "private fun visibleGridChildRange(", "private fun loadVisibleThumbnailsNow()");
  assert.match(range, /while \(low < high\)/);
  assert.match(range, /grid\.getChildAt\(middle\)\.top/);
});

test("thumbnail frame callbacks and image delivery are lifecycle guarded", () => {
  const scheduler = section(main, "private fun loadVisibleThumbnails()", "private fun visibleGridChildRange(");
  assert.match(scheduler, /activityDestroyed/);
  assert.match(scheduler, /isFinishing \|\| isDestroyed/);
  assert.match(main, /target\.isAttachedToWindow && !isFinishing && !isDestroyed/);
  const destroy = section(main, "override fun onDestroy()", "private fun buildHome()");
  assert.match(destroy, /classicCataloguePreparationGeneration\+\+/);
  assert.match(destroy, /exoCatalogueExecutor\.shutdownNow\(\)/);
});
