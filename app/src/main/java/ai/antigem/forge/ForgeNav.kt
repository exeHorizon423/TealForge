package ai.antigem.forge

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** Which TealForge screen covers the app; [HIDDEN] shows the workspace (chat, editor, terminal…) underneath. */
object ForgeNav {
    enum class Screen { HIDDEN, DASHBOARD, API, ENVIRONMENT }

    var screen by mutableStateOf(Screen.DASHBOARD)
        private set

    fun open(to: Screen = Screen.DASHBOARD) { screen = to }
    fun hide() { screen = Screen.HIDDEN }
}
