import assert from "node:assert/strict";
import { readFile } from "node:fs/promises";
import test from "node:test";

const activity = await readFile(
  new URL("../android-app/app/src/main/java/com/dos4all/MainActivity.kt", import.meta.url),
  "utf8"
);

test("DOS list rows stay text-only and carry invisible artwork prefetch targets", () => {
  assert.match(activity, /dosArtworkPrefetchView\(artworkTag\)/);
  assert.match(activity, /PendingImportedArtwork\(item\.game\)/);
  assert.match(activity, /PendingInstalledArtwork\(item\.game\)/);
  assert.match(activity, /artworkTag = game\.thumbnailUrl\?\.let \{ PendingThumbnail\(it\) \}/);
  assert.match(activity, /artworkTag = PendingThumbnail\("exodos-art:" \+ entry\.id\)/);
  assert.match(activity, /visibility = View\.INVISIBLE/);
  assert.match(activity, /LinearLayout\.LayoutParams\(1, 1\)/);
  assert.doesNotMatch(activity, /dosArtworkThumbnail/);
});

test("DOS list and grid modes prefetch only visible rows and safely handle early scroll callbacks", () => {
  const scannerStart = activity.indexOf("private fun loadVisibleThumbnailsNow()");
  const scannerEnd = activity.indexOf("private fun releaseOffscreenThumbnail", scannerStart);
  assert.ok(scannerStart >= 0 && scannerEnd > scannerStart);
  const scanner = activity.slice(scannerStart, scannerEnd);
  assert.match(scanner, /::localGames\.isInitialized && ::localGamesScroll\.isInitialized/);
  assert.match(scanner, /visibleGridChildRange\(localGames, viewport, margin \+ dp\(240\)\)/);
  assert.match(scanner, /activeArtworkTargets/);
  assert.match(scanner, /for \(i in visibleGridChildRange\(grid, viewport, margin\)\)/);
  assert.match(activity, /private fun visibleGridChildRange\(/);
  assert.match(scanner, /if \(!nearViewport\) \{\s*releaseOffscreenThumbnail/);
  assert.match(scanner, /loadThumbnail\(pending\.url, image, fallback, pending\.retriesRemaining, priority\)/);
  assert.match(scanner, /loadImportedArtwork\(pending\.game, image, fallback\)/);
  assert.match(scanner, /loadInstalledArtwork\(pending\.game, image, fallback\)/);
  assert.match(activity, /setOnScrollChangeListener \{ _, _, _, _, _ -> loadVisibleThumbnails\(\) \}/);
});

test("artwork frames show queued, loading, retry and unavailable states and clear on success", () => {
  assert.match(activity, /private fun updateArtworkStatus\(target: ImageView, message: String\?, loading: Boolean = false\)/);
  assert.match(activity, /ProgressBar\(this, null, android\.R\.attr\.progressBarStyleSmall\)/);
  assert.match(activity, /updateArtworkStatus\(target, "Loading artwork…", loading = true\)/);
  assert.match(activity, /updateArtworkStatus\(target, "Queued…", loading = true\)/);
  assert.match(activity, /"Retrying artwork…"/);
  assert.match(activity, /updateArtworkStatus\(target, "Artwork unavailable"\)/);
  assert.ok((activity.match(/target\.width\.takeIf \{ it > dp\(8\) \} \?: dp\(220\)/g) || []).length >= 2);
  assert.ok((activity.match(/updateArtworkStatus\(target, null\)/g) || []).length >= 3,
    "cached and successfully decoded artwork hides its loading indicator");
});
