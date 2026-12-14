package com.whereq.dosbox

internal data class RuntimeControlDefaults(
    val gameMode: GameModeView.Profile,
    val dpad: GameModeView.Dpad,
    val mouseSensitivity: Float
) {
    companion object {
        fun parse(
            gameMode: String,
            dpad: String,
            mouseSensitivity: Double
        ): RuntimeControlDefaults {
            require(mouseSensitivity.isFinite() && mouseSensitivity in 0.25..4.0) {
                "mouseSensitivity must be between 0.25 and 4.0"
            }
            return RuntimeControlDefaults(
                GameModeView.Profile.valueOf(gameMode),
                GameModeView.Dpad.valueOf(dpad),
                mouseSensitivity.toFloat()
            )
        }
    }
}
