export function createMouseButtons(getInterface) {
  const owners = new Map();
  return (owner, button, down) => {
    let held = owners.get(button);
    if (!held) owners.set(button, held = new Set());
    const wasDown = held.size > 0;
    if (down) held.add(owner);
    else held.delete(owner);
    if (wasDown !== (held.size > 0)) getInterface()?.sendMouseButton(button, held.size > 0);
  };
}

function stick(x, y) {
  x = Number.isFinite(x) ? Math.max(-1, Math.min(1, x)) : 0;
  y = Number.isFinite(y) ? Math.max(-1, Math.min(1, y)) : 0;
  const magnitude = Math.hypot(x, y);
  if (magnitude <= 0.2) return [0, 0];
  const scale = (Math.min(1, magnitude) - 0.2) / (0.8 * magnitude);
  return [x * scale, y * scale];
}

export function createGamepadMouse(getInterface, isEnabled, mouseButton, options = {}) {
  const requestFrame = options.requestFrame ?? requestAnimationFrame;
  const cancelFrame = options.cancelFrame ?? cancelAnimationFrame;
  const now = options.now ?? (() => performance.now());
  const getLeftClickKey = options.getLeftClickKey ?? (() => 102);
  const devices = new Map();
  let frame = null;
  let previous = 0;

  function release(deviceId = null) {
    for (const [id] of devices) {
      if (deviceId !== null && id !== deviceId) continue;
      for (const keyCode of [102, 103]) mouseButton(`stick:${id}:${keyCode}`, 0, false);
      devices.delete(id);
    }
    if (devices.size === 0 && frame !== null) {
      cancelFrame(frame);
      frame = null;
    }
  }

  function tick(time) {
    frame = null;
    if (!isEnabled()) {
      release();
      return;
    }
    let movement = [0, 0];
    for (const device of devices.values()) {
      if (Math.hypot(...device.motion) > Math.hypot(...movement)) movement = device.motion;
    }
    const seconds = Math.max(0, Math.min(0.05, (time - previous) / 1000));
    previous = time;
    if (movement.some(value => value !== 0)) {
      getInterface().sendMouseRelativeMotion(movement[0] * 480 * seconds, movement[1] * 480 * seconds);
      frame = requestFrame(tick);
    }
  }

  function device(id) {
    if (!devices.has(id)) devices.set(id, { motion: [0, 0] });
    return devices.get(id);
  }

  return {
    axes(id, lx, ly, rx, ry) {
      if (!isEnabled()) {
        release(id);
        return;
      }
      const left = stick(lx, ly);
      const right = stick(rx, ry);
      device(id).motion = Math.hypot(...left) >= Math.hypot(...right) ? left : right;
      if (frame === null && device(id).motion.some(value => value !== 0)) {
        previous = now();
        frame = requestFrame(tick);
      }
    },
    button(id, keyCode, down) {
      if (keyCode !== 102 && keyCode !== 103) return false;
      if (keyCode !== getLeftClickKey()) return false;
      if (isEnabled()) {
        device(id);
        mouseButton(`stick:${id}:${keyCode}`, 0, down);
      } else {
        release(id);
      }
      return true;
    },
    release
  };
}
