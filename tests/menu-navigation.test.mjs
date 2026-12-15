import assert from "node:assert/strict";
import { readFile } from "node:fs/promises";
import test from "node:test";
import vm from "node:vm";
import { createMenuNavigation } from "../android-app/app/src/main/assets/player/menu-navigation.js";

function fixture() {
  const document = { activeElement: null };
  const events = [];
  function control(name, extra = {}) {
    return {
      name, tagName: "BUTTON", disabled: false,
      closest: () => null, getClientRects: () => [1],
      focus() { document.activeElement = this; },
      scrollIntoView() { events.push(["scroll", name]); },
      click() { events.push(["click", name]); },
      ...extra
    };
  }
  const resume = control("resume");
  const favorite = control("favorite");
  const installed = control("installed", { disabled: true });
  const hidden = control("hidden", { closest: () => ({}) });
  const speed = control("speed", {
    tagName: "SELECT", options: [{}, { disabled: true }, {}], selectedIndex: 0,
    dispatchEvent(event) { events.push([event.type, this.selectedIndex]); }
  });
  const exit = control("exit");
  let visible = true;
  const menu = { ownerDocument: document, querySelectorAll: () =>
    [resume, favorite, installed, hidden, speed, exit] };
  const navigation = createMenuNavigation(() => visible ? menu : null,
    () => events.push(["dismiss"]));
  return { document, events, navigation, resume, favorite, speed, exit,
    hide() { visible = false; } };
}

test("controller reaches every menu action, skips unavailable actions and scrolls into view", () => {
  const { navigation, document, resume, favorite, speed, exit, events } = fixture();
  for (const target of [resume, favorite, speed, exit, resume]) {
    assert.equal(navigation.button(7, 20, true), true);
    assert.equal(document.activeElement, target);
  }
  navigation.button(7, 20, false);
  assert.equal(document.activeElement, resume);
  navigation.button(7, 96, true);
  navigation.button(7, 97, true);
  assert.deepEqual(events.filter(([name]) => name !== "scroll"),
    [["click", "resume"], ["dismiss"]]);
  assert.equal(events.filter(([name]) => name === "scroll").length, 5);
});

test("left/right and confirm change select values with change events, skipping disabled choices", () => {
  const { navigation, speed, events } = fixture();
  speed.focus();
  navigation.button(2, 22, true);
  assert.equal(speed.selectedIndex, 2);
  navigation.button(2, 21, true);
  assert.equal(speed.selectedIndex, 0);
  navigation.button(2, 96, true);
  assert.deepEqual(events, [["change", 2], ["change", 0], ["change", 2]]);
});

test("stick/hat menu navigation requires a neutral crossing and stops consuming inputs on close", () => {
  const { navigation, document, resume, favorite, hide } = fixture();
  navigation.axes(1, 0, 0, 0, 1);
  assert.equal(document.activeElement, resume);
  navigation.axes(1, 0, 0, 0, 1);
  assert.equal(document.activeElement, resume);
  navigation.axes(1, 0, 0, 0, 0);
  navigation.axes(1, 0, 1, 0, 0);
  assert.equal(document.activeElement, favorite);
  hide();
  assert.equal(navigation.axes(1, 0, 1, 0, 0), false);
  assert.equal(navigation.button(1, 96, true), false);
});

test("keyboard focus stays in the dialog and Escape dismisses it", () => {
  const { navigation, document, resume, exit, events } = fixture();
  let prevented = 0;
  function key(key, shiftKey = false) {
    navigation.keydown({ key, shiftKey, preventDefault() { prevented++; },
      stopImmediatePropagation() {} });
  }
  key("Tab");
  assert.equal(document.activeElement, resume);
  key("Tab", true);
  assert.equal(document.activeElement, exit);
  key("Escape");
  assert.equal(prevented, 3);
  assert.deepEqual(events.at(-1), ["dismiss"]);
});

test("game menu reflects favorite/install progress and ignores another session's response", async () => {
  const source = await readFile(new URL(
    "../android-app/app/src/main/assets/player/player.js", import.meta.url), "utf8");
  const implementation = source.match(/function setLibraryState\([\s\S]*?\n\}/)?.[0];
  assert.ok(implementation);
  const elements = new Map(["favorite-button", "library-button", "library-status"].map(id =>
    [id, { disabled: true, textContent: "", setAttribute(name, value) { this[name] = value; } }]));
  const context = vm.createContext({ activeGameId: "game:1",
    document: { getElementById: id => elements.get(id) } });
  vm.runInContext(implementation, context);
  context.setLibraryState("game:1", false, false, false);
  assert.equal(elements.get("favorite-button").disabled, false);
  assert.equal(elements.get("library-button").textContent, "Save to library");
  context.setLibraryState("game:1", true, false, true);
  assert.equal(elements.get("favorite-button")["aria-pressed"], "true");
  assert.equal(elements.get("library-button").disabled, true);
  assert.equal(elements.get("library-button").textContent, "Saving to library…");
  context.setLibraryState("game:1", true, true, false);
  assert.equal(elements.get("library-button").textContent, "In your library");
  assert.equal(elements.get("library-button").disabled, true);
  context.setLibraryState("game:old", false, false, false);
  assert.equal(elements.get("favorite-button")["aria-pressed"], "true");
  assert.equal(elements.get("library-button").disabled, true);
});
