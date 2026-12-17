import assert from "node:assert/strict";
import { execFile } from "node:child_process";
import { mkdir, writeFile } from "node:fs/promises";
import path from "node:path";
import { promisify } from "node:util";
import test from "node:test";

const serial = process.env.DOS4ALL_SETTINGS_ANDROID_SERIAL;
const exec = promisify(execFile);

test("Android landscape Settings exposes MIDI and gamepad without duplicate header buttons", {
  skip: serial ? false : "set DOS4ALL_SETTINGS_ANDROID_SERIAL to a disposable emulator with the current APK",
  timeout: 90000
}, async () => {
  const adb = async (...args) => (await exec(process.env.ADB ?? "adb", ["-s", serial, ...args],
    { timeout: 15000, maxBuffer: 8 * 1024 * 1024 })).stdout.trim();
  const rotation = await adb("shell", "settings", "get", "system", "user_rotation");
  const automatic = await adb("shell", "settings", "get", "system", "accelerometer_rotation");
  const remoteXml = "/sdcard/dos4all-settings-test.xml";
  let dialogOpen = false;
  const read = async () => {
    await adb("shell", "uiautomator", "dump", remoteXml);
    const xml = await adb("shell", "cat", remoteXml);
    return [...xml.matchAll(/<node\b([^>]+)>/g)].map(([, attributes]) =>
      Object.fromEntries([...attributes.matchAll(/([\w-]+)="([^"]*)"/g)].map(([, key, value]) => [key, value])));
  };
  const click = async label => {
    const matches = (await read()).filter(node => node.text.toLowerCase() === label.toLowerCase());
    assert.equal(matches.length, 1, `unique visible control: ${label}`);
    const [left, top, right, bottom] = matches[0].bounds.match(/\d+/g).map(Number);
    await adb("shell", "input", "tap", String(Math.round((left + right) / 2)), String(Math.round((top + bottom) / 2)));
  };
  const capture = async name => {
    if (!process.env.DOS4ALL_LAYOUT_SCREENSHOTS) return;
    await mkdir(process.env.DOS4ALL_LAYOUT_SCREENSHOTS, { recursive: true });
    const { stdout } = await exec(process.env.ADB ?? "adb", ["-s", serial, "exec-out", "screencap", "-p"],
      { encoding: "buffer", timeout: 15000, maxBuffer: 8 * 1024 * 1024 });
    await writeFile(path.join(process.env.DOS4ALL_LAYOUT_SCREENSHOTS, `${name}.png`), stdout);
  };
  try {
    await adb("shell", "settings", "put", "system", "accelerometer_rotation", "0");
    await adb("shell", "settings", "put", "system", "user_rotation", "1");
    await adb("shell", "am", "start", "-W", "-n", "com.dos4all.library/com.dos4all.MainActivity");
    const home = await read();
    assert.ok(!home.some(node => ["MIDI", "Gamepad"].includes(node.text)), "one Settings header entry");
    await click("Settings");
    dialogOpen = true;
    const settings = await read();
    for (const label of ["Default gamepad mappings", "Default General MIDI SoundFont", "MT-32 ROMs"]) {
      assert.ok(settings.some(node => node.text === label), label);
    }
    const [left, top, right, bottom] = settings[0].bounds.match(/\d+/g).map(Number);
    assert.ok(right - left > bottom - top, "native device surface is landscape");
    await capture("android-landscape-settings");
    await click("Default General MIDI SoundFont");
    const soundFont = await read();
    await capture("android-landscape-midi");
    assert.ok(soundFont.some(node => node.text.includes("TimGM6mb (built-in)")));
    assert.ok(soundFont.some(node => node.text.includes("next game launch")));
    assert.ok(soundFont.some(node => node.text.toLowerCase() === "choose local sf2"));
    assert.ok(!soundFont.some(node => node.text.toLowerCase() === "use built-in bank"), "no remove action without an override");
    await click("Cancel");
    dialogOpen = false;
    await click("Settings");
    dialogOpen = true;
    await click("MT-32 ROMs");
    const mt32 = await read();
    assert.ok(mt32.some(node => node.text === "Choose control ROM (not selected)"));
    assert.ok(mt32.some(node => node.text === "Choose PCM ROM (not selected)"));
    assert.ok(!mt32.some(node => node.text.startsWith("Remove ")), "no remove actions without ROMs");
    await click("Cancel");
    dialogOpen = false;
  } finally {
    if (dialogOpen) await adb("shell", "input", "keyevent", "4");
    await adb("shell", "rm", "-f", remoteXml);
    for (const [key, value] of [["user_rotation", rotation], ["accelerometer_rotation", automatic]]) {
      if (value === "null") await adb("shell", "settings", "delete", "system", key);
      else await adb("shell", "settings", "put", "system", key, value);
    }
  }
});
