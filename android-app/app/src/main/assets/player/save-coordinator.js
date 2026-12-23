export function createSaveCoordinator(reportFailure) {
  let pending = Promise.resolve();
  const saveWaitMs = 750;
  const stopWaitMs = 1500;
  function bounded(operation, timeoutMs, label) {
    let timer;
    const timeout = new Promise((_, reject) => {
      timer = setTimeout(() => reject(new Error(label + " timed out after " + timeoutMs + " ms")), timeoutMs);
    });
    return Promise.race([Promise.resolve().then(operation), timeout]).finally(() => clearTimeout(timer));
  }
  return {
    save(player) {
      const result = pending.then(() => player.save());
      pending = result.catch(() => {});
      return result;
    },
    stop(player, persist) {
      if (player) {
        const previous = pending;
        const stopping = (async () => {
          let previousSettled = false;
          await Promise.race([previous.then(() => { previousSettled = true; }), new Promise(resolve => setTimeout(resolve, saveWaitMs))]);
          if (persist && previousSettled) {
            try { await bounded(() => player.save(), saveWaitMs, "Final game-file save"); }
            catch (error) { reportFailure(error); }
          }
          try { await bounded(() => player.stop(), stopWaitMs, "Emulator shutdown"); }
          catch (error) { reportFailure(new Error("Could not stop the previous game: " + (error?.message || error))); }
        })();
        pending = stopping.catch(error => { reportFailure(error); });
      }
      return pending;
    }
  };
}
