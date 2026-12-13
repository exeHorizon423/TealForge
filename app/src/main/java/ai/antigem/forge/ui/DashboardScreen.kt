package ai.antigem.forge.ui

import ai.antigem.data.agent.AgentPreferences
import ai.antigem.data.local.LocalEnvironmentManager
import ai.antigem.data.local.LocalServerManager
import ai.antigem.data.local.LocalServerStatus
import ai.antigem.data.preferences.AuthPreferences
import ai.antigem.domain.model.AgentKind
import ai.antigem.forge.ForgeNav
import ai.antigem.forge.env.UbuntuProot
import ai.antigem.ui.chat.ChatViewModel
import android.app.ActivityManager
import android.content.Context
import android.os.Build
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountTree
import androidx.compose.material.icons.outlined.Chat
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.SmartToy
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

private val healthClient by lazy { OkHttpClient.Builder().callTimeout(2, TimeUnit.SECONDS).build() }

/** True only when the local server itself answers; a started process alone does not count. */
private suspend fun serverAnswers(): Boolean = withContext(Dispatchers.IO) {
    runCatching {
        val url = AuthPreferences.currentBridgeHttpUrl.trimEnd('/') + "/api/health"
        healthClient.newCall(Request.Builder().url(url).build()).execute().use { it.isSuccessful }
    }.getOrDefault(false)
}

@Composable
fun DashboardScreen(viewModel: ChatViewModel) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val status by LocalServerManager.status.collectAsState()
    var installPrompt by remember { mutableStateOf<String?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    var chooseAgent by remember { mutableStateOf(false) }
    var logs by remember { mutableStateOf<List<String>?>(null) }
    var tools by remember { mutableStateOf<List<String>>(emptyList()) }
    var checking by remember { mutableStateOf(false) }

    // re-read while the page is on screen (it is only composed then)
    val installed by produceState(LocalEnvironmentManager.isInstalled(context)) {
        while (true) { delay(3000); value = LocalEnvironmentManager.isInstalled(context) }
    }
    val answers by produceState(false, status) {
        while (true) { value = serverAnswers(); delay(3000) }
    }

    fun show(mode: String) {
        viewModel.requestViewMode(mode)
        ForgeNav.hide()
    }
    fun settings(section: String) {
        viewModel.requestViewMode("CHAT")
        viewModel.requestSettingsSection(section)
        ForgeNav.hide()
    }
    fun needsLinux(what: String, action: () -> Unit) {
        if (installed) action() else installPrompt = what
    }

    fun start() {
        message = null
        when {
            AuthPreferences.currentRemoteMode -> LocalServerManager.startServer(context)
            !installed -> installPrompt = "The server"
            LocalEnvironmentManager.isUnsupported32BitDevice() -> message = "This Android is 32-bit: the local server cannot run on it."
            UbuntuProot.freeBytes(context) < 200L * 1024 * 1024 -> message = "Less than 200 MB of storage is free."
            !LocalServerManager.hasServerScript(context) -> message = "The server program is missing from this build."
            !AgentPreferences.hasChosenSync(context) -> chooseAgent = true
            else -> LocalServerManager.startServer(context)
        }
    }

    ForgePage("TealForge") {
        ForgeCard("Local server") {
            val error = status as? LocalServerStatus.Error
            val (label, color) = when {
                answers -> "Running (answering)" to MaterialTheme.colorScheme.primary
                status is LocalServerStatus.Starting -> "Starting…" to MaterialTheme.colorScheme.tertiary
                status is LocalServerStatus.Running -> "Process started, not answering yet" to MaterialTheme.colorScheme.tertiary
                status is LocalServerStatus.Stopping -> "Stopping…" to MaterialTheme.colorScheme.tertiary
                error != null -> "Error" to MaterialTheme.colorScheme.error
                !installed -> "Not installed" to MaterialTheme.colorScheme.onSurfaceVariant
                else -> "Stopped" to MaterialTheme.colorScheme.onSurfaceVariant
            }
            Text("● $label", color = color, fontWeight = FontWeight.SemiBold)
            error?.let { Note(it.message) }
            message?.let { Note(it) }
            Buttons {
                Button(onClick = ::start, enabled = !answers && status !is LocalServerStatus.Starting) { Text("Start") }
                OutlinedButton(onClick = { LocalServerManager.stopServer() }, enabled = answers || status is LocalServerStatus.Running) { Text("Stop") }
                TextButton(onClick = {
                    logs = if (logs != null) null else LocalServerManager.serverSession.value?.terminalSession?.emulator?.screen
                        ?.getTranscriptText()?.lines()?.takeLast(60) ?: listOf("No server has been started yet.")
                }) { Text(if (logs == null) "Show logs" else "Hide logs") }
            }
            logs?.let { LogBox(it) }
        }

        Tiles(
            Tile("AI chat", Icons.Outlined.Chat) { show("CHAT") },
            Tile("AI agents", Icons.Outlined.SmartToy) { settings("AGENTS") }
        )
        Tiles(
            Tile("Models & APIs", Icons.Outlined.Key) { ForgeNav.open(ForgeNav.Screen.API) },
            Tile("Environments", Icons.Outlined.Dns) { ForgeNav.open(ForgeNav.Screen.ENVIRONMENT) }
        )
        Tiles(
            Tile("Terminal", Icons.Outlined.Terminal) { needsLinux("The terminal") { show("TERMINAL") } },
            Tile("Projects", Icons.Outlined.Folder) { show("FILES") }
        )
        Tiles(
            Tile("Code editor", Icons.Outlined.Code) { needsLinux("The code editor") { show("IDE") } },
            Tile("Git", Icons.Outlined.AccountTree) { needsLinux("Git") { show("IDE") } }
        )
        Tiles(Tile("Settings", Icons.Outlined.Settings) { settings("MAIN") })

        ForgeCard("Runtime status") {
            val info = remember { deviceInfo(context) }
            info.forEach { Note(it) }
            Note("Termux environment: " + if (LocalEnvironmentManager.isTermuxInstalled(context)) "installed" else "not installed")
            Note("Ubuntu (PRoot): " + if (UbuntuProot.isInstalled(context)) "installed" else "not installed")
            tools.forEach { Note(it) }
            OutlinedButton(enabled = !checking, onClick = {
                needsLinux("Checking tools") {
                    checking = true
                    tools = emptyList()
                    scope.launch {
                        LocalEnvironmentManager.executeCommandLive(
                            context,
                            "for c in node git python claude codex opencode; do " +
                                "if v=\$(timeout 30 \$c --version 2>/dev/null); then echo \"\$c: \${v%%\$'\\n'*}\"; else echo \"\$c: not available\"; fi; done"
                        ) { tools = tools + it }
                        checking = false
                    }
                }
            }) { Text(if (checking) "Checking…" else "Check installed tools") }
        }
    }

    if (chooseAgent) AlertDialog(
        onDismissRequest = { chooseAgent = false },
        title = { Text("Which agent should the server run?") },
        text = {
            Column {
                Note("Pick one to start with. More can be turned on later under AI agents. Each agent is installed and signed in separately.")
                listOf(
                    AgentKind.CLAUDE to "Claude Code",
                    AgentKind.CODEX to "OpenAI Codex CLI",
                    AgentKind.OPENCODE to "OpenCode",
                    AgentKind.DSH to "DeepSeek Harness",
                    AgentKind.AGY to "Antigravity"
                ).forEach { (kind, name) ->
                    TextButton(onClick = {
                        chooseAgent = false
                        viewModel.applyAgents(setOf(kind))
                        LocalServerManager.startServer(context)
                    }) { Text(name) }
                }
            }
        },
        confirmButton = { TextButton(onClick = { chooseAgent = false }) { Text("Cancel") } }
    )

    installPrompt?.let { what ->
        AlertDialog(
            onDismissRequest = { installPrompt = null },
            title = { Text("Linux is not installed") },
            text = { Text("$what needs the Linux environment. Nothing is downloaded until you choose to install it.") },
            confirmButton = {
                TextButton(onClick = { installPrompt = null; ForgeNav.open(ForgeNav.Screen.ENVIRONMENT) }) { Text("Open Environments") }
            },
            dismissButton = { TextButton(onClick = { installPrompt = null }) { Text("Not now") } }
        )
    }
}

private class Tile(val label: String, val icon: ImageVector, val onClick: () -> Unit)

@Composable
private fun Tiles(vararg tiles: Tile) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        tiles.forEach { tile ->
            Surface(
                onClick = tile.onClick,
                modifier = Modifier.weight(1f).heightIn(min = 72.dp),
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(tile.icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Text(tile.label, fontWeight = FontWeight.Medium, fontSize = 14.sp)
                }
            }
        }
    }
}

private fun deviceInfo(context: Context): List<String> {
    val memory = ActivityManager.MemoryInfo()
    (context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager).getMemoryInfo(memory)
    val ram = LocalEnvironmentManager.formatFileSize(memory.totalMem)
    return listOfNotNull(
        "${Build.MODEL} · Android ${Build.VERSION.RELEASE} · ${Build.SUPPORTED_ABIS.firstOrNull()}",
        "RAM $ram · free storage ${LocalEnvironmentManager.formatFileSize(UbuntuProot.freeBytes(context))}",
        "Little RAM: run one AI agent at a time.".takeIf { memory.totalMem < 3L * 1024 * 1024 * 1024 }
    )
}
