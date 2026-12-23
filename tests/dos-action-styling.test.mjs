import { readFile } from 'node:fs/promises';
import assert from 'node:assert/strict';
import test from 'node:test';

const source = await readFile(new URL('../android-app/app/src/main/java/com/dos4all/MainActivity.kt', import.meta.url), 'utf8');
const styles = await readFile(new URL('../android-app/app/src/main/res/values/styles.xml', import.meta.url), 'utf8');
const playerCss = await readFile(new URL('../android-app/app/src/main/assets/player/player.css', import.meta.url), 'utf8');
const dialogBackground = await readFile(new URL('../android-app/app/src/main/res/drawable/dos_dialog_background.xml', import.meta.url), 'utf8');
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


test('all native alert and catalogue menus use the shared DOS dialog theme', () => {
  assert.match(source, /private fun dosDialogContext\(\)/);
  assert.match(source, /AlertDialog\.Builder\(this, R\.style\.DosDialogTheme\)/);
  assert.equal((source.match(/AlertDialog\.Builder\(this(?:@MainActivity)?\)/g) || []).length, 1, 'only the non-DOS branch of the shared factory may use the default builder');
  assert.match(source, /dosDialogContext\(\), android\.R\.layout\.simple_spinner_dropdown_item/);
  assert.match(source, /val loadingBar = dosLoadingProgressBar\(\)\.apply \{ isIndeterminate = true \}/);
  assert.match(source, /setTitle\("Loading catalogue metadata"\)/);
  assert.doesNotMatch(source, /android\.app\.ProgressDialog/);
  assert.match(styles, /name="DosDialogTheme"/);
  assert.match(styles, /#10DDE8/);
  assert.match(styles, /#000724/);
  assert.match(styles, /colorBackgroundFloating/);
  assert.match(styles, /@drawable\/dos_dialog_background/);
  assert.match(dialogBackground, /#617AFF/);
  assert.match(dialogBackground, /#1B2EAA/);
});

test('catalogue and install progress bars share the player DOS loading meter palette and segmented pattern', () => {
  assert.match(source, /private fun dosLoadingProgressBar\(\): ProgressBar/);
  assert.match(source, /BitmapDrawable\(resources, segmentBitmap\)/);
  assert.match(source, /tileModeX = android\.graphics\.Shader\.TileMode\.REPEAT/);
  assert.match(source, /rgba\(4,20,32,\.22\) 0 3px, transparent 3px 12px/);
  assert.match(source, /addFrame\(layers\(level\), 90\)/);
  assert.match(source, /listOf\(2200, 3600, 5200, 7000, 8800, 7000, 5200, 3600\)/);
  assert.match(source, /segmented\(fillCopy\)/);
  assert.match(source, /intArrayOf\(0xFF1769B2\.toInt\(\), 0xFF248ED0\.toInt\(\), 0xFF36C9BD\.toInt\(\), 0xFF9BE8A4\.toInt\(\)\)/);
  assert.match(source, /classicProgress = dosLoadingProgressBar\(\)/);
  assert.match(source, /val progress = dosLoadingProgressBar\(\)/);
  assert.match(playerCss, /#1769b2 0%, #248ed0 32%, #36c9bd 72%, #9be8a4 100%/i);
});
