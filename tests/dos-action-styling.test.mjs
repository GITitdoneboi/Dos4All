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

test('eXoDOS action buttons use the shared stepped ANSI drawable and palette', () => {
  const theme = section('private fun applyLauncherTheme(', 'private var archiveCurrentPage');
  assert.match(theme, /val states = if \(isDosPanelAction\) dosAnsiActionDrawable\(dosActionTag\)/);
  const drawable = section('private fun dosAnsiActionDrawable(', 'private fun styleDosAnsiActionButton(');
  assert.match(drawable, /"dos-action-play"\s*->\s*Triple\(0xFF000B05\.toInt\(\), 0xFF43F02B\.toInt\(\), 0xFF123A17\.toInt\(\)\)/);
  assert.match(drawable, /"dos-action-install"\s*->\s*Triple\(0xFF06143B\.toInt\(\), 0xFF4C83FF\.toInt\(\), 0xFF17265B\.toInt\(\)\)/);
  assert.match(drawable, /dosAnsiPanelDrawable\(color, stroke, darkerFrameStroke\(stroke\)\)/);
});

test('both Local Installs detail layouts tag their Play action for the shared ANSI style', () => {
  const fullWidth = section('private fun refreshDosGameDetails(', 'private fun retroCompatibilityAccent(');
  assert.match(fullWidth, /val play = Button\(this\)\.apply\s*\{\s*tag = "dos-action-play"/);
  assert.match(fullWidth, /val configure = Button\(this\)\.apply\s*\{\s*tag = "dos-action-details"/);
  const detailRow = source;
  assert.match(detailRow, /primary -> "dos-action-play"/);
  assert.match(detailRow, /description\.contains\("favourite", ignoreCase = true\) -> "dos-action-compatibility"/);
  assert.match(detailRow, /else -> "dos-action-details"/);
});

test('RGB detail pane Play and Install actions use the eXoDOS tags in DOS launcher mode', () => {
  const details = section('private fun refreshRetroDetails(', 'private fun buildLegacyHome(');
  assert.match(details, /if \(usesDosGameLauncher\(\)\) tag = "dos-action-play"/);
  assert.match(details, /if \(usesDosGameLauncher\(\)\) tag = "dos-action-install"/);
  assert.match(details, /if \(usesDosGameLauncher\(\)\) tag = "dos-action-details"/);
});

test('launch confirmation styles Play, Save to device and Cancel consistently', () => {
  const helper = section('private fun styleDosAnsiDialogButtons(', 'private fun applyPlayerOverlayTheme(');
  assert.match(helper, /positiveAction: String\? = "dos-action-play"/);
  assert.match(helper, /neutralAction: String\? = "dos-action-install"/);
  assert.match(helper, /negativeAction: String\? = "dos-action-details"/);
  const launch = section('private fun AlertDialog.Builder.showGameLaunchDialog(', 'private fun playClassicGame(');
  assert.match(launch, /styleDosAnsiDialogButtons\(dialog\)/);
});

test('install progress and install-time approval popups use the same framed ANSI controls', () => {
  const install = section('private fun installProviderGame(', 'private fun playInstalled(');
  assert.match(install, /styleDosAnsiDialogButtons\(dialog, positiveAction = null, neutralAction = null, negativeAction = "dos-action-details"\)/);
  assert.match(install, /styleDosAnsiDialogButtons\(it, "dos-action-details", null, null\)/);
  const approval = section('private fun approveWorkerAction(', 'private fun showOrDeferDownloadError(');
  assert.match(approval, /styleDosAnsiDialogButtons\(approvalDialog, positiveAction = "dos-action-install", neutralAction = null, negativeAction = "dos-action-details"\)/);
});
