import { readFile } from 'node:fs/promises';
import assert from 'node:assert/strict';
import test from 'node:test';

const source = await readFile(new URL('../android-app/app/src/main/java/com/dos4all/MainActivity.kt', import.meta.url), 'utf8');

function section(start, end) {
  const from = source.indexOf(start);
  assert.notEqual(from, -1, `missing source marker: ${start}`);
  const to = source.indexOf(end, from + start.length);
  assert.notEqual(to, -1, `missing section end marker: ${end}`);
  return source.slice(from, to);
}

test('eXoDOS initial selection follows the visible sorted and filtered catalogue order', () => {
  const load = section('private fun searchExoDos(', 'private fun showExoDosResults(');
  assert.match(load, /if \(!retroUserSelectedGame && loaded\.entries\.isNotEmpty\(\)\) \{\s*selectedLocalGameId = null\s*selectedClassicGameId = null\s*[\s\S]*?selectedExoDosId = null\s*\}/);
  assert.doesNotMatch(load, /selectedExoDosId\s*=\s*loaded\.entries\.first\(\)\.id/);

  const refresh = section('private fun refreshLibraryContent()', 'private fun retroGridParams(');
  const buildSortedList = refresh.indexOf('val allRetroExoGames =');
  const chooseInitialSelection = refresh.indexOf('selectedExoDosId = retroExoGames.first().id');
  assert.ok(buildSortedList >= 0, 'refreshLibrary must build the sorted eXoDOS list');
  assert.ok(chooseInitialSelection > buildSortedList, 'initial selection must come from the already sorted visible list');
});
test('DOS launcher selects the first sorted game once at startup and focuses its row', () => {
  assert.match(source, /private var initialDosCatalogueSelectionPending = true/);
  const refresh = section('private fun refreshLibraryContent()', 'private fun retroGridParams(');
  const sorted = refresh.indexOf('val allRetroExoGames =');
  const initial = refresh.indexOf('if (initialDosCatalogueSelectionPending && usesDosGameLauncher())');
  const chosenFirst = refresh.indexOf('selectedExoDosId = firstInitialId');
  assert.ok(initial > sorted, 'initial selection waits until the active sorted list is available');
  assert.ok(chosenFirst > initial, 'first visible eXoDOS title becomes the selected title');
  assert.match(refresh, /"EXODOS" -> allRetroExoGames\.firstOrNull\(\)\?\.id/);
  assert.match(refresh, /initialDosCatalogueSelectionPending = false/);
  assert.match(refresh, /dosInitialGameFocusPending[\s\S]*?firstGame\.requestFocus\(\)/);
});
