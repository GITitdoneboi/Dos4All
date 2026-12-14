package com.whereq.dosbox

internal data class RuntimeControlDefaults(
    val gameMode: GameModeView.Profile,
    val dpad: GameModeView.Dpad
) {
    companion object {
        fun parse(gameMode: String, dpad: String): RuntimeControlDefaults =
            RuntimeControlDefaults(
                GameModeView.Profile.valueOf(gameMode),
                GameModeView.Dpad.valueOf(dpad)
            )
    }
}
