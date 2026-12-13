package ai.antigem.forge.ui

import ai.antigem.forge.ForgeNav
import ai.antigem.ui.chat.ChatViewModel
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.compose.animation.Crossfade
import androidx.compose.runtime.Composable

/** Draws the current TealForge screen over the workspace. Composed after it, so its back handling wins. */
@Composable
fun ForgeHost(viewModel: ChatViewModel) {
    if (ForgeNav.screen == ForgeNav.Screen.HIDDEN) return
    val activity = LocalActivity.current
    BackHandler { activity?.moveTaskToBack(true) }
    Crossfade(ForgeNav.screen, label = "forge") { screen ->
        when (screen) {
            ForgeNav.Screen.DASHBOARD -> DashboardScreen(viewModel)
            ForgeNav.Screen.API -> ApiManagerScreen()
            ForgeNav.Screen.ENVIRONMENT -> EnvironmentScreen(viewModel)
            ForgeNav.Screen.HIDDEN -> Unit
        }
    }
}
