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

test("catalogue refresh times the operation and styles only the library/details subtrees", () => {
  const wrapper = section("private fun refreshLibrary()", "private fun refreshLibraryContent()");
  assert.match(wrapper, /SystemClock\.elapsedRealtime\(\)/);
  assert.match(wrapper, /Dos4AllPerf/);
  const refresh = section("private fun refreshLibraryContent()", "private fun retroGridParams(");
  assert.match(refresh, /applyLauncherTheme\(localGames\)/);
  assert.match(refresh, /applyLauncherTheme\(localDetails\)/);
  assert.doesNotMatch(refresh, /applyLauncherTheme\(home\)/);
});

test("online catalogue paging styles only newly added cards", () => {
  const exo = section("private fun appendExoDosGames()", "private fun gameCompatibility(");
  const classic = section("private fun appendClassicGames()", "private fun classicCard(");
  assert.match(exo, /firstNewChild = grid\.childCount/);
  assert.match(exo, /for \(childIndex in firstNewChild until grid\.childCount\)[\s\S]*applyLauncherTheme\(grid\.getChildAt\(childIndex\)\)/);
  assert.match(classic, /firstNewChild = classicGrid\.childCount/);
  assert.match(classic, /for \(childIndex in firstNewChild until classicGrid\.childCount\)[\s\S]*applyLauncherTheme\(classicGrid\.getChildAt\(childIndex\)\)/);
  assert.doesNotMatch(exo + classic, /applyLauncherTheme\(home\)/);
});

test("theme traversal reports slow operations for future ANR diagnosis", () => {
  const theme = section("private fun applyLauncherTheme(target: View)", "private var archiveCurrentPage = 0");
  assert.match(theme, /themeStartedAt = SystemClock\.elapsedRealtime\(\)/);
  assert.match(theme, /themeElapsed >= 120L/);
  assert.match(theme, /Dos4AllPerf/);
});


test("the full eXoDOS filter and sort runs on a worker, not during the UI-thread library refresh", () => {
  const gate = section("private fun ensureExoCataloguePrepared()", "private fun refreshLibrary()" /* first wrapper follows helper */);
  assert.match(gate, /exoCatalogueExecutor\.execute/);
  assert.match(gate, /entries\.filter/);
  assert.match(gate, /sortDosCatalogue\([\s\S]*?sortOverride = key\.sort/);
  assert.match(gate, /runOnUiThread/);
  const refresh = section("private fun refreshLibrary()", "private fun refreshLibraryContent()");
  assert.match(refresh, /ensureExoCataloguePrepared\(\)/);
  const content = section("private fun refreshLibraryContent()", "private fun retroGridParams(");
  assert.match(content, /preparedExoCatalogueEntries/);
  assert.doesNotMatch(content, /val allRetroExoGames[\s\S]*?sortDosCatalogue/);
});
