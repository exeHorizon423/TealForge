package ai.antigem.ui.onboarding

import ai.antigem.data.local.LocalEnvironmentManager
import ai.antigem.data.preferences.TerminalLauncherManager
import ai.antigem.data.updater.AppUpdateInfo
import ai.antigem.ui.chat.ChatViewModel
import ai.antigem.ui.components.AppIconImage
import ai.antigem.ui.components.rememberAppPermissionsState
import ai.antigem.forge.ForgeNav
import ai.antigem.forge.ui.ForgeCard
import ai.antigem.forge.ui.ForgePage
import ai.antigem.forge.ui.Note
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

/**
 * The setup's pages in order. [number]: its place in "Step x of 5" (0: not counted). The server / PC page is part of
 * the Linux step (it is the other answer to "where do the agents run").
 */
enum class SetupStep(val number: Int) { WELCOME(0), PERMISSIONS(1), LINUX(2), SERVER(2), AGENTS(3), LOOK(4), SAFETY(5), DONE(0) }

private const val TOTAL_STEPS = 5

/**
 * TealForge's first launch: welcome, notifications (optional), then "Explore the app" or "Install Linux environment".
 * No quiz, no agent choice and nothing is downloaded unless the second choice is taken. Storage and microphone access
 * are asked for when a feature first needs them.
 */
@Composable
fun OnboardingHost(
    viewModel: ChatViewModel,
    updateInfo: AppUpdateInfo?,
    onOpenUpdate: () -> Unit,
    onFinished: (FirstSetup.Linux?) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val prefs = viewModel.authPreferences
    var step by rememberSaveable { mutableStateOf(SetupStep.WELCOME) }
    var installing by remember { mutableStateOf(false) }
    var finishing by remember { mutableStateOf(false) }

    fun finish(linux: FirstSetup.Linux) {
        if (finishing) return
        finishing = true
        FirstSetup.setLinux(linux)
        // connecting to a server or PC opens its settings page, which must not be covered by the dashboard
        if (linux == FirstSetup.Linux.SERVER || linux == FirstSetup.Linux.PC) ForgeNav.hide() else ForgeNav.open()
        scope.launch {
            // the pet, the second launcher icon and the other start-up questions stay off until chosen in Settings
            prefs.setGemmyEnabled(false)
            prefs.setHasSeenGemmyIntro(true)
            prefs.setTerminalLauncherEnabled(false)
            prefs.setHasSeenTerminalLauncherOnboarding(true)
            TerminalLauncherManager.applyLauncherSetting(context, false, FirstSetup.terminalStyle)
            prefs.setHasCompletedSecurityReview(true)
            FirstSetup.finish()
            onFinished(linux)
        }
    }

    BackHandler(enabled = step != SetupStep.WELCOME && !installing) {
        step = if (step == SetupStep.SERVER) SetupStep.LINUX else SetupStep.PERMISSIONS
    }

    when (step) {
        SetupStep.PERMISSIONS -> ForgePage("Notifications", { step = SetupStep.WELCOME }) {
            val state = rememberAppPermissionsState()
            Note("TealForge uses notifications to show that the server or a download is running. You can skip this.")
            Note("Storage and microphone access are asked for only when you use a feature that needs them.")
            if (!state.notification) Button(onClick = { state.requestNotification() }, modifier = Modifier.fillMaxWidth()) { Text("Allow notifications") }
            OutlinedButton(onClick = { step = SetupStep.DONE }, modifier = Modifier.fillMaxWidth()) {
                Text(if (state.notification) "Continue" else "Not now")
            }
        }

        SetupStep.DONE -> ForgePage("How do you want to start?", { step = SetupStep.PERMISSIONS }) {
            ForgeCard("Explore the app") {
                Note("Open the dashboard now. Nothing is downloaded. You can add AI providers and chat with them.")
                Button(enabled = !finishing, onClick = { finish(FirstSetup.Linux.SKIPPED) }) { Text("Explore the app") }
            }
            ForgeCard("Install Linux environment") {
                Note("Needed for the terminal, the code editor and coding agents. Downloads Linux packages.")
                OutlinedButton(enabled = !finishing, onClick = { step = SetupStep.LINUX }) { Text("Install Linux environment") }
            }
        }

        SetupStep.LINUX -> LinuxSetupStep(
            authPreferences = prefs,
            standalone = false,
            onDone = { finish(it) },
            onServerOrPc = { step = SetupStep.SERVER },
            onSkip = { finish(FirstSetup.Linux.SKIPPED) },
            onInstallingChange = { installing = it }
        )

        SetupStep.SERVER -> ServerOrPcStep(
            unsupported = remember { LocalEnvironmentManager.isUnsupported32BitDevice() },
            onChoose = { finish(it) },
            onSkip = { finish(FirstSetup.Linux.SKIPPED) }
        )

        else -> ForgePage("Welcome to TealForge") {
            AppIconImage(contentDescription = null, modifier = Modifier.size(96.dp))
            Note("An AI development workspace for Android: coding agents, a Linux terminal, a code editor and your own API providers.")
            Note("Built on the open-source AntiGem project (GPL-3.0-or-later), © 2026 Santosh Kurmi and contributors.")
            if (updateInfo != null) TextButton(onClick = onOpenUpdate) { Text("A newer version is available") }
            Button(onClick = { step = SetupStep.PERMISSIONS }, modifier = Modifier.fillMaxWidth()) { Text("Get started") }
        }
    }
}
