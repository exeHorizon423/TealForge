package ai.antigem.forge.ui

import ai.antigem.ui.components.PermissionUtils
import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner

/** Every permission Android lets the user grant, in the order they are asked for. */
private enum class Access(val title: String, val why: String) {
    STORAGE("Storage", "Open and save your projects and files."),
    MICROPHONE("Microphone", "Voice input and voice calls."),
    CAMERA("Camera", "Take photos for chats and web pages."),
    NOTIFICATIONS("Notifications", "Shows that the server, a terminal or a download is running."),
    BACKGROUND("Run in background", "Turns off battery optimisation, so work goes on while the app is closed (like Termux)."),
    OVERLAY("Display over other apps", "Floating windows."),
    INSTALL("Install apps", "Install APK files you build or download.");

    fun granted(context: Context): Boolean = when (this) {
        STORAGE -> PermissionUtils.hasStoragePermission(context)
        MICROPHONE -> has(context, Manifest.permission.RECORD_AUDIO)
        CAMERA -> has(context, Manifest.permission.CAMERA)
        NOTIFICATIONS -> PermissionUtils.hasNotificationPermission(context)
        BACKGROUND -> (context.getSystemService(Context.POWER_SERVICE) as PowerManager).isIgnoringBatteryOptimizations(context.packageName)
        OVERLAY -> Settings.canDrawOverlays(context)
        INSTALL -> Build.VERSION.SDK_INT < Build.VERSION_CODES.O || context.packageManager.canRequestPackageInstalls()
    }

    /** Asked with Android's own pop-up; the others need a system settings page. */
    val isRuntime: Boolean
        get() = this == MICROPHONE || this == CAMERA || (this == STORAGE && Build.VERSION.SDK_INT < Build.VERSION_CODES.R)

    fun runtimePermissions(): Array<String> = when (this) {
        STORAGE -> arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE, Manifest.permission.WRITE_EXTERNAL_STORAGE)
        MICROPHONE -> arrayOf(Manifest.permission.RECORD_AUDIO)
        CAMERA -> arrayOf(Manifest.permission.CAMERA)
        else -> emptyArray()
    }

    /** The settings pages to try, the most precise first. */
    fun settingsIntents(context: Context): List<Intent> {
        val app = Uri.parse("package:${context.packageName}")
        val details = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, app)
        val first = when {
            this == STORAGE && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R -> listOf(
                Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, app),
                Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)
            )
            this == NOTIFICATIONS && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O -> listOf(
                Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
            )
            this == BACKGROUND -> listOf(
                Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, app),
                Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
            )
            this == OVERLAY -> listOf(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, app))
            this == INSTALL && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O ->
                listOf(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, app))
            else -> emptyList()
        }
        return first + details
    }
}

private fun has(context: Context, permission: String) =
    ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED

/**
 * The first launch's permission page. It asks for everything one after another as soon as it opens; whatever is
 * refused stays in the list with its own button, and the setup can go on without it.
 */
@Composable
fun PermissionsStep(onBack: () -> Unit, onContinue: () -> Unit) {
    val context = LocalContext.current
    var refresh by remember { mutableIntStateOf(0) }
    var started by rememberSaveable { mutableStateOf(false) }
    // while everything is being asked for: the index of the last permission asked, else -1
    var cursor by rememberSaveable { mutableIntStateOf(-1) }
    val launch = remember { arrayOf<(Int) -> Unit>({}) }

    val runtimeLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
        refresh++
        // an empty result means the request was interrupted: stop asking instead of moving on
        if (result.isEmpty()) cursor = -1 else if (cursor >= 0) launch[0](cursor)
    }
    val settingsLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        refresh++
        if (cursor >= 0) launch[0](cursor)
    }

    fun openSettings(access: Access): Boolean = access.settingsIntents(context).any {
        runCatching { settingsLauncher.launch(it) }.isSuccess
    }

    // asks for the next missing permission after [after]; pop-up permissions that follow each other go in one request
    launch[0] = { after ->
        val missing = Access.entries.filter { it.ordinal > after && !it.granted(context) }
        val next = missing.firstOrNull()
        when {
            next == null -> cursor = -1
            next.isRuntime -> {
                val batch = missing.takeWhile { it.isRuntime }
                cursor = batch.last().ordinal
                runtimeLauncher.launch(batch.flatMap { it.runtimePermissions().toList() }.toTypedArray())
            }
            else -> {
                cursor = next.ordinal
                // no settings page at all on this phone: go on with the one after it
                if (!openSettings(next)) launch[0](next.ordinal)
            }
        }
    }

    fun askOne(access: Access) {
        cursor = -1
        val activity = context as? Activity
        if (!access.isRuntime) {
            openSettings(access)
        } else if (started && activity != null && access.runtimePermissions().none { activity.shouldShowRequestPermissionRationale(it) }) {
            // Android no longer shows its pop-up after "don't ask again": the app's settings page does the job
            openSettings(access)
        } else {
            runtimeLauncher.launch(access.runtimePermissions())
        }
    }

    LaunchedEffect(Unit) {
        if (!started) {
            started = true
            launch[0](-1)
        }
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_RESUME) refresh++ }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val granted = remember(refresh) { Access.entries.associateWith { it.granted(context) } }
    val allGranted = granted.values.all { it }

    ForgePage("Permissions", onBack) {
        Note("TealForge asks for its permissions now. You can refuse any of them and allow it later in Android's settings.")
        Access.entries.forEach { access ->
            ForgeCard(access.title) {
                Note(access.why)
                if (granted[access] == true) {
                    Text("✓ Allowed", color = MaterialTheme.colorScheme.primary)
                } else {
                    OutlinedButton(onClick = { askOne(access) }) { Text("Allow") }
                }
            }
        }
        Note("Some phones (Xiaomi and others) also close background apps on their own. In the phone's settings, turn on Autostart for TealForge and set its battery saver to \"No restrictions\".")
        if (!allGranted) Button(onClick = { launch[0](-1) }, modifier = Modifier.fillMaxWidth()) { Text("Allow all") }
        if (allGranted) {
            Button(onClick = onContinue, modifier = Modifier.fillMaxWidth()) { Text("Continue") }
        } else {
            OutlinedButton(onClick = onContinue, modifier = Modifier.fillMaxWidth()) { Text("Continue without the rest") }
        }
    }
}
