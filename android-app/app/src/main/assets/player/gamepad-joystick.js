function clampAxis(value) {
  if (!Number.isFinite(value)) throw new Error("DOS joystick axis must be finite.");
  return Math.max(-1, Math.min(1, value));
}

/**
 * Bridges Retroid analogue input to the native DOSBox joystick exposed by the
 * pinned js-dos worker. Axes and buttons are cached while disabled so enabling
 * the feature starts from the current physical controller state.
 */
export function createDosJoystick(sendBackendEvent) {
  if (typeof sendBackendEvent !== "function") {
    throw new Error("A DOS joystick backend-event sender is required.");
  }

  let enabled = false;
  let x = 0;
  let y = 0;
  let buttons = 0;

  function send() {
    sendBackendEvent({
      type: "dos4all-joystick",
      enabled,
      x: enabled ? x : 0,
      y: enabled ? y : 0,
      buttons: enabled ? buttons : 0
    });
  }

  function setEnabled(value) {
    if (typeof value !== "boolean") throw new Error("DOS joystick enabled state must be boolean.");
    if (enabled === value) return;
    enabled = value;
    send();
  }

  function setAxes(nextX, nextY) {
    x = clampAxis(nextX);
    y = clampAxis(nextY);
    if (enabled) send();
  }

  function setButton(index, pressed) {
    if (![0, 1].includes(index) || typeof pressed !== "boolean") {
      throw new Error("Invalid DOS joystick button.");
    }
    const mask = 1 << index;
    buttons = pressed ? (buttons | mask) : (buttons & ~mask);
    if (enabled) send();
  }

  function reset() {
    x = 0;
    y = 0;
    buttons = 0;
    if (enabled) send();
  }

  return {
    setEnabled,
    setAxes,
    setButton,
    reset,
    getState() {
      return { enabled, x, y, buttons };
    }
  };
}
