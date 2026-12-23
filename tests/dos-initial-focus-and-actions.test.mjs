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

test("DOS launcher only gives initial focus to grid cards; table rows use explicit selection colour", () => {
  assert.match(source, /private var dosInitialGameFocusPending = true/);
  const refresh = section("private fun refreshLibraryContent()", "private fun retroGridParams(");
  assert.match(refresh, /dosInitialGameFocusPending &&[\s\S]*?retroExoGames\.isNotEmpty\(\) \|\| retroClassicGames\.isNotEmpty\(\) \|\| orderedGames\.isNotEmpty\(\)/);
  assert.match(refresh, /dosInitialGameFocusPending = false[\s\S]*?localGames\.getChildAt\(0\)\?\.let \{ firstGame ->\s*if \(dosGridView\) firstGame\.requestFocus\(\)/);
});

test("direct catalogue selection refresh reapplies the DOS game-panel action frames", () => {
  const refresh = section("private fun refreshDosSelectionDetails()", "private fun moveDosCatalogueSelection(");
  assert.match(refresh, /refreshRetroDetails\(selected, state, chosenClassic, chosenExo\)\s*\/\/ Recreated details buttons are added after the catalogue refresh; reapply the DOS action-frame theme\.\s*if \(::home\.isInitialized\) applyLauncherTheme\(localDetails\)/);
  assert.match(source, /private fun dosAnsiActionDrawable\(actionTag: String\)/);
});