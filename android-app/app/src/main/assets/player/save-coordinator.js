export function createSaveCoordinator(reportFailure) {
  let pending = Promise.resolve();

  return {
    save(player) {
      const result = pending.then(() => player.save());
      pending = result.catch(() => {});
      return result;
    },
    stop(player, persist) {
      if (player) {
        pending = pending.then(async () => {
          if (persist) {
            try {
              await player.save();
            } catch (error) {
              reportFailure(error);
            }
          }
          try {
            await player.stop();
          } catch (error) {
            reportFailure(new Error(`Could not stop the previous game: ${error?.message || error}`));
            throw error;
          }
        });
      }
      return pending;
    }
  };
}
