export const functionKeys = Array.from({ length: 12 }, (_, index) =>
  [`F${index + 1}`, 290 + index]);

export const keyboardRows = [
  [["Esc", 256], ...functionKeys, ["Ins", 260], ["Del", 261]],
  [["`", 96], ...Array.from("1234567890", digit => [digit, digit.charCodeAt(0)]),
    ["-", 45], ["=", 61], ["Bksp", 259, 2]],
  [["Tab", 258, 1.5], ...Array.from("QWERTYUIOP", letter => [letter, letter.charCodeAt(0)]),
    ["[", 91], ["]", 93], ["\\", 92]],
  [["Caps", 280, 1.5], ...Array.from("ASDFGHJKL", letter => [letter, letter.charCodeAt(0)]),
    [";", 59], ["'", 39], ["Enter", 257, 2]],
  [["Shift", 340, 2], ...Array.from("ZXCVBNM", letter => [letter, letter.charCodeAt(0)]),
    [",", 44], [".", 46], ["/", 47], ["Shift", 344, 2]],
  [["Ctrl", 341], ["Alt", 342], ["Space", 32, 4], ["Alt", 346], ["Ctrl", 345],
    ["Home", 268], ["End", 269], ["PgUp", 266], ["PgDn", 267],
    ["\u2190", 263], ["\u2193", 264], ["\u2191", 265], ["\u2192", 262]]
];

export function appendKey(parent, [label, keyCode, weight = 1]) {
  const button = parent.ownerDocument.createElement("button");
  button.type = "button";
  button.className = "touch-key";
  button.textContent = label;
  button.setAttribute("aria-label", label);
  button.dataset.keyCode = String(keyCode);
  button.style.flexGrow = String(weight);
  parent.appendChild(button);
  return button;
}

export function renderKeyboard(container) {
  const keyboard = container.ownerDocument.createElement("div");
  keyboard.className = "dos4all-keyboard";
  keyboard.setAttribute("aria-label", "DOS keyboard");
  for (const keys of keyboardRows) {
    const row = container.ownerDocument.createElement("div");
    row.className = "dos4all-keyboard-row";
    for (const key of keys) appendKey(row, key);
    keyboard.appendChild(row);
  }
  container.replaceChildren(keyboard);
}
