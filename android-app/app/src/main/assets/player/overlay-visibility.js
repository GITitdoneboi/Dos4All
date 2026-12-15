export function createOverlayVisibility(setVisible, setTimer = setTimeout, clearTimer = clearTimeout) {
  let enabled = false;
  let timer = null;
  let revealTimer = null;
  let visible = true;
  const touches = new Set();

  function cancelTimer() {
    if (timer !== null) clearTimer(timer);
    timer = null;
    if (revealTimer !== null) clearTimer(revealTimer);
    revealTimer = null;
  }

  function show() {
    visible = true;
    setVisible(true);
  }

  function schedule() {
    cancelTimer();
    if (enabled && touches.size === 0) {
      timer = setTimer(() => {
        timer = null;
        visible = false;
        setVisible(false);
      }, 5000);
    }
  }

  return {
    setEnabled(value) {
      enabled = value;
      cancelTimer();
      touches.clear();
      show();
      if (enabled) schedule();
    },
    pointer(event) {
      if (!enabled || event.pointerType !== "touch") return;
      if (event.type === "pointerdown") touches.add(event.pointerId);
      if (event.type === "pointerup" || event.type === "pointercancel") touches.delete(event.pointerId);
      cancelTimer();
      if (touches.size > 0) return;
      if (visible) {
        schedule();
      } else {
        revealTimer = setTimer(() => {
          revealTimer = null;
          show();
          schedule();
        }, 0);
      }
    },
    clearTouches() {
      touches.clear();
      if (visible) schedule();
    }
  };
}
