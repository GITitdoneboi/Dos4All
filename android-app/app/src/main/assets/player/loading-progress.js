export function formatBytes(bytes) {
  if (bytes < 1024) return `${bytes} B`;
  if (bytes < 1024 * 1024) return `${(bytes / 1024).toFixed(0)} KB`;
  return `${(bytes / (1024 * 1024)).toFixed(1)} MB`;
}

// Returns a determinate fraction only when the total size is actually known.
export function byteProgress(loaded, total) {
  if (!Number.isFinite(loaded) || loaded < 0) return { fraction: null, text: "" };
  if (Number.isFinite(total) && total > 0) {
    const bounded = Math.min(loaded, total);
    return {
      fraction: bounded / total,
      text: `${formatBytes(bounded)} of ${formatBytes(total)}`
    };
  }
  return { fraction: null, text: `${formatBytes(loaded)} received` };
}

// True when a sampled RGB (3 channels) or RGBA (4 channels) frame contains a
// non-black pixel. Alpha is ignored.
export function frameHasContent(pixels, channels = 3, pixelStride = 7) {
  if (!pixels || pixels.length === 0) return false;
  const step = channels * pixelStride;
  for (let i = 0; i + 2 < pixels.length; i += step) {
    if (pixels[i] !== 0 || pixels[i + 1] !== 0 || pixels[i + 2] !== 0) return true;
  }
  return false;
}
