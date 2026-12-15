export function createMenuNavigation(getMenu, dismiss) {
  const directions = new Map();
  function controls(menu) {
    return [...menu.querySelectorAll("button, select, input, [tabindex]")]
      .filter(control => !control.disabled && !control.closest("[hidden]") &&
        control.getClientRects().length > 0);
  }
  function move(keyCode) {
    const menu = getMenu();
    if (!menu) return false;
    if ([4, 97, 108].includes(keyCode)) {
      dismiss();
      return true;
    }
    const items = controls(menu);
    if (!items.length) return true;
    const focused = menu.ownerDocument.activeElement;
    const index = items.indexOf(focused);
    if ([21, 22].includes(keyCode) && focused?.tagName === "SELECT" && index >= 0) {
      changeSelection(focused, keyCode === 21 ? -1 : 1);
    } else if ([19, 20, 21, 22].includes(keyCode)) {
      const step = keyCode === 19 || keyCode === 21 ? -1 : 1;
      const next = index < 0 ? 0 : (index + step + items.length) % items.length;
      items[next].focus();
      items[next].scrollIntoView({ block: "nearest", inline: "nearest" });
    } else if ([23, 96].includes(keyCode)) {
      const target = index < 0 ? items[0] : focused;
      if (target.tagName === "SELECT") changeSelection(target, 1);
      else target.click();
    }
    return true;
  }
  function changeSelection(select, step) {
    const count = select.options.length;
    for (let offset = 1; offset <= count; offset++) {
      const index = (select.selectedIndex + step * offset + count) % count;
      if (!select.options[index].disabled) {
        select.selectedIndex = index;
        select.dispatchEvent(new Event("change", { bubbles: true }));
        return;
      }
    }
  }
  return {
    button(deviceId, keyCode, down) {
      if (!getMenu()) {
        directions.delete(deviceId);
        return false;
      }
      if (down) move(keyCode);
      return true;
    },
    axes(deviceId, lx, ly, hx, hy) {
      if (!getMenu()) {
        directions.delete(deviceId);
        return false;
      }
      const x = Math.abs(hx) > Math.abs(lx) ? hx : lx;
      const y = Math.abs(hy) > Math.abs(ly) ? hy : ly;
      const key = Math.max(Math.abs(x), Math.abs(y)) < 0.5 ? null :
        Math.abs(y) >= Math.abs(x) ? (y < 0 ? 19 : 20) : (x < 0 ? 21 : 22);
      if (key !== null && directions.get(deviceId) !== key) move(key);
      directions.set(deviceId, key);
      return true;
    },
    keydown(event) {
      if (!getMenu()) return;
      const keys = { ArrowUp: 19, ArrowDown: 20, ArrowLeft: 21, ArrowRight: 22,
        Enter: 23, " ": 23, Escape: 4, Tab: event.shiftKey ? 19 : 20 };
      if (keys[event.key] === undefined) return;
      event.preventDefault();
      event.stopImmediatePropagation();
      move(keys[event.key]);
    },
    release(deviceId = null) {
      if (deviceId === null) directions.clear();
      else directions.delete(deviceId);
    }
  };
}
