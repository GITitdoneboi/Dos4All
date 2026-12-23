package com.dos4all

/**
 * Holds a launch target until the player page is ready, then dispatches it once.
 *
 * This is deliberately main-thread owned by the activity; it is not a general-purpose
 * concurrent queue. A newer pending target replaces the older one.
 */
internal class PlayerReadyLaunchQueue<T : Any> {
    private var pending: T? = null

    fun submit(target: T, playerReady: Boolean, dispatch: (T) -> Unit) {
        if (playerReady) {
            pending = null
            dispatch(target)
        } else {
            pending = target
        }
    }

    fun dispatchPending(dispatch: (T) -> Unit) {
        val target = pending ?: return
        pending = null
        dispatch(target)
    }

    fun clear() {
        pending = null
    }
}
