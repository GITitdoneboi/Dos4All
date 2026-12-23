import assert from "node:assert/strict";
import { readFile } from "node:fs/promises";
import test from "node:test";

const root = new URL("../", import.meta.url);
const main = await readFile(new URL("android-app/app/src/main/java/com/dos4all/MainActivity.kt", root), "utf8");
const guide = await readFile(new URL("documentation/UI_STYLE_GUIDE.md", root), "utf8");
const agents = await readFile(new URL("AGENTS.md", root), "utf8");

function authoredSp(label) {
  const offset = main.indexOf(`"${label}"`);
  assert.notEqual(offset, -1, `missing text label ${label}`);
  const sample = main.slice(offset + label.length + 2, offset + label.length + 60);
  const match = sample.match(/,\s*(\d+(?:\.\d+)?)f/);
  assert.ok(match, `missing authored text size for ${label}`);
  return Number(match[1]);
}

test("Local Installs save-retention copy remains below its section heading", () => {
  assert.equal(authoredSp("LOCAL INSTALLS"), 12);
  assert.equal(authoredSp("Ready offline. Removing a game keeps its saves."), 11);
  assert.match(main, /theme != LauncherTheme\.DOS_GAME_LAUNCHER[\s\S]*?view is Button -> 1f[\s\S]*?else -> 1\.32f/);
  assert.match(guide, /helper sentence is now \*\*11sp\*\*/);
});

test("style guide records all four launcher palettes and player overlay roles", () => {
  for (const token of ["Original Dos4All", "Classic DOS Blue", "Amber CRT", "DOS Game Launcher",
    "--dos-background", "--dos-border", "--dos-accent", "--dos-muted", "DOS Bitmap", "Spleen 8",
    "11sp", "13px", "24px", "Appendix A", "Appendix B"]) {
    assert.ok(guide.includes(token), `style guide is missing ${token}`);
  }
  assert.match(agents, /documentation\/UI_STYLE_GUIDE\.md/);
});
