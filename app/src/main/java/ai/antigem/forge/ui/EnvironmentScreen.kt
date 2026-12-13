package ai.antigem.forge.ui

import ai.antigem.data.local.LocalEnvironmentManager
import ai.antigem.data.local.LocalServerManager
import ai.antigem.data.local.LocalTerminalManager
import ai.antigem.data.local.TermuxRelocation
import ai.antigem.data.local.chroot.ChrootManager
import ai.antigem.forge.ForgeNav
import ai.antigem.forge.env.UbuntuProot
import ai.antigem.ui.chat.ChatViewModel
import androidx.activity.compose.BackHandler
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

private const val DESKTOP_INSTALL = "apt-get update && apt-get install -y xfce4 xfce4-terminal dbus-x11 tigervnc-standalone-server"

/** Download, start, stop, repair, update and remove each Linux environment. Nothing here runs on its own. */
@Composable
fun EnvironmentScreen(viewModel: ChatViewModel) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var installingTermux by remember { mutableStateOf(false) }
    var refresh by remember { mutableIntStateOf(0) }
    var removeTermux by remember { mutableStateOf(false) }
    var removeUbuntu by remember { mutableStateOf(false) }
    var rootResult by remember { mutableStateOf<String?>(null) }
    var note by remember { mutableStateOf<String?>(null) }
    var showLogs by remember { mutableStateOf(false) }
    var lookup by remember { mutableStateOf<String?>(null) }

    if (installingTermux) {
        ai.antigem.ui.onboarding.LinuxInstallScreen(
            authPreferences = viewModel.authPreferences,
            onFinished = { installingTermux = false; refresh++ },
            onLater = { installingTermux = false; refresh++ }
        )
        return
    }
    BackHandler { ForgeNav.open() }

    val ubuntu by UbuntuProot.state.collectAsState()
    val installerLogs by LocalEnvironmentManager.installerLogs.collectAsState()
    val termux = remember(refresh) { LocalEnvironmentManager.isTermuxInstalled(context) }
    val hasUbuntu = remember(refresh, ubuntu.busy) { UbuntuProot.isInstalled(context) }
    val running by produceState(0, refresh) {
        while (true) { value = withContext(Dispatchers.IO) { UbuntuProot.processes(context).size }; delay(3000) }
    }
    val termuxSize by produceState("…", refresh) {
        value = size(UbuntuProot.diskUsage(LocalEnvironmentManager.getPrefixDir(context)))
    }
    val ubuntuSize by produceState("…", refresh, ubuntu.busy) {
        value = size(UbuntuProot.diskUsage(UbuntuProot.rootfs(context)))
    }

    fun terminal(open: () -> Unit) {
        open()
        viewModel.requestViewMode("TERMINAL")
        ForgeNav.hide()
    }
    fun termuxCommand(command: String?) = terminal { LocalTerminalManager.createNewSession(context, initialCommand = command) }

    ForgePage("Environments", { ForgeNav.open() }) {
        note?.let { Note(it) }

        ForgeCard("Termux-compatible base and packages · no root") {
            if (!termux) {
                Note("Official Termux bootstrap and packages, adapted to this app. The terminal, agents and Ubuntu below need it.")
                Button(onClick = { installingTermux = true }) { Text("Download and install") }
            } else {
                Note("Installed · programs use $termuxSize")
                Buttons {
                    Button(onClick = { termuxCommand(null) }) { Text("Start terminal") }
                    OutlinedButton(onClick = {
                        LocalServerManager.stopServer()
                        LocalTerminalManager.sessions.value.map { it.id }.forEach { LocalTerminalManager.closeSession(it) }
                        note = "Server and terminals stopped."
                    }) { Text("Stop") }
                    OutlinedButton(onClick = { termuxCommand("pkg update && pkg upgrade") }) { Text("Update") }
                    OutlinedButton(onClick = {
                        scope.launch {
                            withContext(Dispatchers.IO) {
                                LocalServerManager.ensureBridgeBinary(context)
                                TermuxRelocation.ensurePackageHooks(context)
                            }
                            termuxCommand("dpkg --configure -a && apt-get -f install")
                        }
                    }) { Text("Repair") }
                    TextButton(onClick = { removeTermux = true }) { Text("Remove") }
                }
            }
            if (installerLogs.isNotEmpty()) {
                TextButton(onClick = { showLogs = !showLogs }) { Text(if (showLogs) "Hide installation log" else "Installation log") }
                if (showLogs) LogBox(installerLogs.takeLast(60))
            }
        }

        ForgeCard("Ubuntu ${UbuntuProot.VERSION} minimal · PRoot, no root") {
            Note("Official Ubuntu Base from cdimage.ubuntu.com, checked against its SHA-256. No desktop is included.")
            if (UbuntuProot.arch() == null) Note("Not available: this Android system is not 64-bit.")
            else if (hasUbuntu) Note("Installed · uses $ubuntuSize · ${if (running > 0) "running" else "stopped"}")
            else {
                Note(lookup ?: "Allow about 600 MB of free storage. Check the current download size before installing.")
                if (!termux) Note("Install the Termux base above first.")
            }
            if (ubuntu.busy) {
                val progress = ubuntu.progress
                if (progress != null) LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
                else LinearProgressIndicator(Modifier.fillMaxWidth())
            }
            if (ubuntu.message.isNotEmpty()) Note(ubuntu.message)
            if (UbuntuProot.arch() != null) Buttons {
                if (ubuntu.busy) OutlinedButton(onClick = { UbuntuProot.cancel() }) { Text("Cancel download") }
                else if (!hasUbuntu) {
                    Button(enabled = termux, onClick = { UbuntuProot.install(context) }) { Text("Download and install") }
                    OutlinedButton(onClick = {
                        lookup = "Asking cdimage.ubuntu.com…"
                        scope.launch {
                            lookup = UbuntuProot.lookup().fold(
                                { "${it.image.fileName}: ${size(it.sizeBytes)} to download, about 100 MB extracted before you add packages." },
                                { "Could not check: ${it.message}" }
                            )
                        }
                    }) { Text("Check size") }
                } else {
                    Button(onClick = { terminal { UbuntuProot.open(context) } }) { Text("Start") }
                    OutlinedButton(onClick = { UbuntuProot.stop(context); refresh++ }) { Text("Stop") }
                    OutlinedButton(onClick = { terminal { UbuntuProot.open(context, "apt-get update && apt-get upgrade") } }) { Text("Update") }
                    OutlinedButton(onClick = {
                        note = runCatching { UbuntuProot.configure(context) }
                            .fold({ "Start script and DNS rewritten." }, { "Repair failed: ${it.message}" })
                    }) { Text("Repair") }
                    TextButton(onClick = { removeUbuntu = true }) { Text("Remove") }
                }
            }
            LogBox(ubuntu.log.takeLast(12))
        }

        ForgeCard("Ubuntu desktop (XFCE) · optional, experimental") {
            Note("Never downloaded on its own. It is large (several hundred MB), slow on 2 GB RAM, and you view it with a separate VNC viewer app at 127.0.0.1:5901.")
            if (!hasUbuntu) Note("Install Ubuntu above first.")
            Buttons {
                OutlinedButton(enabled = hasUbuntu, onClick = { terminal { UbuntuProot.open(context, DESKTOP_INSTALL) } }) { Text("Install XFCE") }
                OutlinedButton(enabled = hasUbuntu, onClick = {
                    terminal { UbuntuProot.open(context, "vncserver -localhost yes -geometry 1280x720 :1 && sleep infinity") }
                }) { Text("Start desktop") }
                OutlinedButton(enabled = hasUbuntu, onClick = { UbuntuProot.stop(context); refresh++ }) { Text("Stop") }
            }
        }

        ForgeCard("Ubuntu chroot · rooted phones only") {
            Note("A real chroot using Magisk, KernelSU or APatch. It runs as root: a wrong command inside it can damage the phone. Root is asked for only when you tap here.")
            rootResult?.let { Note(it) }
            Buttons {
                OutlinedButton(onClick = {
                    rootResult = "Waiting for the root prompt…"
                    scope.launch { rootResult = if (ChrootManager.checkRoot()) "Root access is available." else "Root is not available or was denied." }
                }) { Text("Check root") }
                Button(onClick = {
                    viewModel.requestViewMode("CHAT")
                    viewModel.requestSettingsSection("UBUNTU_CHROOT")
                    ForgeNav.hide()
                }) { Text("Manage chroot") }
                TextButton(onClick = {
                    viewModel.requestViewMode("CHAT")
                    viewModel.requestSettingsSection("ADB_CONNECT")
                    ForgeNav.hide()
                }) { Text("Shizuku / ADB") }
            }
        }
    }

    if (removeTermux) Confirm(
        "Remove the Termux environment?",
        "Installed packages and tools are deleted. Your home folder and projects stay. Ubuntu cannot start until it is installed again.",
        "Remove",
        onConfirm = {
            scope.launch {
                LocalServerManager.stopServerCompletely()
                LocalTerminalManager.sessions.value.map { it.id }.forEach { LocalTerminalManager.closeSession(it) }
                UbuntuProot.stop(context)
                val ok = withContext(Dispatchers.IO) { removeTree(context.filesDir, LocalEnvironmentManager.getPrefixDir(context)) }
                LocalEnvironmentManager.resetState()
                note = if (ok) "Termux environment removed." else "Some files could not be removed."
                refresh++
            }
        },
        onDismiss = { removeTermux = false }
    )
    if (removeUbuntu) Confirm(
        "Remove Ubuntu?", "The whole Ubuntu system and its files are deleted. Your projects folder stays.", "Remove",
        onConfirm = { UbuntuProot.uninstall(context) }, onDismiss = { removeUbuntu = false }
    )
}

private fun size(bytes: Long) = if (bytes < 0) "unknown size" else LocalEnvironmentManager.formatFileSize(bytes)

/** rm does not follow symlinks, unlike a recursive delete in Java. */
private fun removeTree(parent: File, dir: File): Boolean {
    check(dir.parentFile == parent)
    ProcessBuilder("/system/bin/chmod", "-R", "u+rwX", dir.absolutePath).start().waitFor()
    ProcessBuilder("/system/bin/rm", "-rf", dir.absolutePath).start().waitFor()
    return !dir.exists()
}
