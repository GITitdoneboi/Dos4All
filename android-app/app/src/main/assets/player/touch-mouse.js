function clamp(value) {
  return Math.max(0, Math.min(1, value));
}

export function fitLetterboxedRect(containerRect, frameWidth, frameHeight) {
  if (!containerRect || !Number.isFinite(frameWidth) || !Number.isFinite(frameHeight) ||
      frameWidth <= 0 || frameHeight <= 0 || containerRect.width <= 0 ||
      containerRect.height <= 0) {
    return null;
  }

  const aspect = frameWidth / frameHeight;
  let width = containerRect.width;
  let height = width / aspect;
  if (height > containerRect.height) {
    height = containerRect.height;
    width = height * aspect;
  }

  return {
    left: containerRect.left + (containerRect.width - width) / 2,
    top: containerRect.top + (containerRect.height - height) / 2,
    width,
    height
  };
}

export function mapClientPoint(clientX, clientY, contentRect) {
  if (!contentRect || contentRect.width <= 0 || contentRect.height <= 0) return null;
  return {
    x: clamp((clientX - contentRect.left) / contentRect.width),
    y: clamp((clientY - contentRect.top) / contentRect.height)
  };
}

export function createTouchMouseController(commandInterface, getContentRect, options = {}) {
  const longPressMs = options.longPressMs ?? 500;
  const movementThreshold = options.movementThreshold ?? 8;
  const leftClickButton = options.mouseButton ?? 0;
  const rightClickButton = options.rightClickButton ?? 1;
  let touchButton = leftClickButton;
  const setTimer = options.setTimer ?? setTimeout;
  const clearTimer = options.clearTimer ?? clearTimeout;
  const pointers = new Map();

  function sendMotion(clientX, clientY) {
    const point = mapClientPoint(clientX, clientY, getContentRect());
    if (point) commandInterface.sendMouseMotion(point.x, point.y);
  }

  function pointerDown(pointerId, clientX, clientY, pointerType, button = 0) {
    if (pointers.size > 0) return false;
    const contentRect = getContentRect();
    const point = mapClientPoint(clientX, clientY, contentRect);
    if (!point) return false;

    const pressedButton = pointerType === "touch"
      ? touchButton
      : (button === 0 ? 0 : 1);
    const pointer = {
      startX: clientX,
      startY: clientY,
      button: pressedButton,
      timer: null
    };
    pointers.set(pointerId, pointer);
    commandInterface.sendMouseMotion(point.x, point.y);
    commandInterface.sendMouseButton(pressedButton, true);

    if (pointerType === "touch" && pressedButton === leftClickButton) {
      const timer = setTimer(() => {
        if (pointers.get(pointerId) !== pointer || pointer.button !== leftClickButton ||
            pointer.timer !== timer) return;
        commandInterface.sendMouseButton(leftClickButton, false);
        commandInterface.sendMouseButton(rightClickButton, true);
        pointer.button = rightClickButton;
        pointer.timer = null;
      }, longPressMs);
      pointer.timer = timer;
    }
    return true;
  }

  function pointerMove(pointerId, clientX, clientY) {
    const pointer = pointers.get(pointerId);
    if (!pointer) return;
    if (pointer.timer !== null &&
        Math.hypot(clientX - pointer.startX, clientY - pointer.startY) > movementThreshold) {
      clearTimer(pointer.timer);
      pointer.timer = null;
    }
    sendMotion(clientX, clientY);
  }

  function pointerUp(pointerId, clientX, clientY) {
    const pointer = pointers.get(pointerId);
    if (!pointer) return;
    if (pointer.timer !== null) clearTimer(pointer.timer);
    sendMotion(clientX, clientY);
    commandInterface.sendMouseButton(pointer.button, false);
    pointers.delete(pointerId);
  }

  function releaseAll() {
    for (const [pointerId, pointer] of pointers) {
      if (pointer.timer !== null) clearTimer(pointer.timer);
      commandInterface.sendMouseButton(pointer.button, false);
      pointers.delete(pointerId);
    }
  }

  function setTouchButton(button) {
    if (button !== leftClickButton && button !== rightClickButton) {
      throw new RangeError("Unsupported touch mouse button");
    }
    releaseAll();
    touchButton = button;
  }

  return { pointerDown, pointerMove, pointerUp, releaseAll, setTouchButton };
}
