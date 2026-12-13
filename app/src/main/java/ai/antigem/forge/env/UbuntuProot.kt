package ai.antigem.forge.env

import ai.antigem.data.local.LocalEnvironmentManager
import ai.antigem.data.local.LocalTerminalManager
import android.content.Context
import android.os.Build
import android.os.StatFs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

/**
 * Ubuntu Base (the minimal official root filesystem) run with PRoot: no root needed. PRoot and tar come from the
 * app's Termux environment, so that one is installed first. This is not a chroot: PRoot translates paths in user space.
 */
object UbuntuProot {
    const val VERSION = "24.04"
    private const val DIR_URL = "https://cdimage.ubuntu.com/ubuntu-base/releases/$VERSION/release/"
    /** Room for the archive, the extracted system (about 100 MB) and a first apt update. */
    const val MIN_FREE_BYTES = 600L * 1024 * 1024

    data class Info(val image: RootfsImage, val sizeBytes: Long)
    data class State(val busy: Boolean = false, val progress: Float? = null, val message: String = "", val log: List<String> = emptyList())

    private val _state = MutableStateFlow(State())
    val state = _state.asStateFlow()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var job: Job? = null
    private val http by lazy { OkHttpClient.Builder().connectTimeout(30, TimeUnit.SECONDS).readTimeout(60, TimeUnit.SECONDS).build() }

    /** Ubuntu's name for this phone's CPU, or null when Ubuntu Base is not offered for it here. */
    fun arch(): String? = when (Build.SUPPORTED_64_BIT_ABIS.firstOrNull()) {
        "arm64-v8a" -> "arm64"
        "x86_64" -> "amd64"
        else -> null
    }

    private fun base(context: Context) = File(context.filesDir, "ubuntu")
    fun rootfs(context: Context) = File(base(context), "rootfs")
    private fun marker(context: Context) = File(base(context), "installed")
    private fun script(context: Context) = File(base(context), "start.sh")
    fun isInstalled(context: Context) = marker(context).isFile
    fun freeBytes(context: Context) = StatFs(context.filesDir.absolutePath).availableBytes

    private fun log(line: String) {
        _state.value = _state.value.let { it.copy(message = line, log = (it.log + line).takeLast(200)) }
    }

    /** Asks Ubuntu's server which archive is current and how big it is. */
    suspend fun lookup(): Result<Info> = withContext(Dispatchers.IO) {
        runCatching {
            val arch = arch() ?: error("Ubuntu needs a 64-bit system; this Android is 32-bit.")
            val sums = http.newCall(Request.Builder().url(DIR_URL + "SHA256SUMS").build()).execute().use {
                if (!it.isSuccessful) error("SHA256SUMS: HTTP ${it.code}")
                it.body!!.string()
            }
            val image = RootfsIndex.newest(sums, VERSION, arch) ?: error("No Ubuntu $VERSION $arch archive is listed.")
            val size = http.newCall(Request.Builder().url(DIR_URL + image.fileName).head().build()).execute().use {
                if (!it.isSuccessful) error("${image.fileName}: HTTP ${it.code}")
                it.header("Content-Length")?.toLongOrNull() ?: -1L
            }
            Info(image, size)
        }
    }

    fun install(context: Context) {
        if (job?.isActive == true) return
        val app = context.applicationContext
        _state.value = State(busy = true)
        job = scope.launch {
            try {
                installNow(app)
                log("Ubuntu $VERSION is installed.")
            } catch (e: kotlinx.coroutines.CancellationException) {
                log("Cancelled.")
                throw e
            } catch (e: Exception) {
                log("Failed: ${e.message}")
            } finally {
                _state.value = _state.value.copy(busy = false, progress = null)
            }
        }
    }

    fun cancel() { job?.cancel() }

    private suspend fun installNow(context: Context) {
        if (!LocalEnvironmentManager.isTermuxInstalled(context)) error("Install the Termux environment first.")
        if (freeBytes(context) < MIN_FREE_BYTES) error("Not enough free storage: ${LocalEnvironmentManager.formatFileSize(MIN_FREE_BYTES)} is needed.")

        log("Installing PRoot from the Termux repository…")
        ai.antigem.data.local.LocalServerManager.ensureBridgeBinary(context)
        ai.antigem.data.local.TermuxRelocation.ensurePackageHooks(context)
        shell(context, "pkg install -y proot tar", "Could not install PRoot")

        val info = lookup().getOrThrow()
        base(context).mkdirs()
        val archive = File(base(context), info.image.fileName)
        download(info, archive)

        log("Extracting…")
        marker(context).delete()
        remove(context, rootfs(context))
        rootfs(context).mkdirs()
        // /dev is bound from Android at start; device nodes can't be created without root
        shell(
            context,
            "proot --link2symlink tar -xzf ${quote(archive)} -C ${quote(rootfs(context))} --exclude='dev/*' --no-same-owner",
            "Extraction failed"
        )
        if (!File(rootfs(context), "usr/bin/bash").exists()) error("The extracted system has no bash.")
        archive.delete()
        configure(context)
        marker(context).writeText("${info.image.fileName}\n${info.image.sha256}\n")
    }

    /** Repair: rewrites what TealForge adds to the system (DNS, start script) without touching the user's files. */
    fun configure(context: Context) {
        val root = rootfs(context)
        val resolv = File(root, "etc/resolv.conf")
        resolv.delete()
        resolv.parentFile?.mkdirs()
        resolv.writeText("nameserver 1.1.1.1\nnameserver 8.8.8.8\n")
        File(root, "root/projects").mkdirs()
        LocalEnvironmentManager.getProjectsDir(context).mkdirs()
        val prefix = LocalEnvironmentManager.getPrefixDir(context)
        script(context).writeText(
            """
            |#!${prefix.absolutePath}/bin/bash
            |# Ubuntu in PRoot (no root). With arguments it runs them inside Ubuntu, without them a login shell.
            |unset LD_PRELOAD
            |[ $# -eq 0 ] && set -- /bin/bash --login
            |exec proot --kill-on-exit --link2symlink -0 -r ${quote(root)} \
            |  -b /dev -b /proc -b /sys -b ${quote(File(prefix, "tmp"))}:/tmp \
            |  -b ${quote(LocalEnvironmentManager.getProjectsDir(context))}:/root/projects -w /root \
            |  /usr/bin/env -i HOME=/root USER=root TERM="${'$'}{TERM:-xterm-256color}" LANG=C.UTF-8 \
            |  PATH=/usr/local/sbin:/usr/local/bin:/usr/sbin:/usr/bin:/sbin:/bin "$@"
            |""".trimMargin()
        )
        script(context).setExecutable(true)
    }

    private suspend fun shell(context: Context, command: String, failure: String) {
        val result = LocalEnvironmentManager.executeCommandLive(context, command) { log(it.take(300)) }
        if (result.exitCode != 0) error("$failure (exit code ${result.exitCode}).")
    }

    private suspend fun download(info: Info, target: File) = withContext(Dispatchers.IO) {
        log("Downloading ${info.image.fileName}…")
        val digest = MessageDigest.getInstance("SHA-256")
        val part = File(target.path + ".part")
        http.newCall(Request.Builder().url(DIR_URL + info.image.fileName).build()).execute().use { response ->
            if (!response.isSuccessful) error("Download: HTTP ${response.code}")
            val total = response.body!!.contentLength()
            var done = 0L
            var shown = 0
            response.body!!.byteStream().use { input ->
                part.outputStream().use { output ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        ensureActive()
                        val n = input.read(buffer)
                        if (n < 0) break
                        output.write(buffer, 0, n)
                        digest.update(buffer, 0, n)
                        done += n
                        if (total > 0 && (done * 100 / total).toInt() > shown) {
                            shown = (done * 100 / total).toInt()
                            _state.value = _state.value.copy(progress = shown / 100f, message = "Downloading… $shown%")
                        }
                    }
                }
            }
        }
        val actual = digest.digest().joinToString("") { "%02x".format(it) }
        _state.value = _state.value.copy(progress = null)
        if (actual != info.image.sha256) {
            part.delete()
            error("Checksum mismatch: the download was damaged or changed. Nothing was installed.")
        }
        log("SHA-256 verified.")
        if (!part.renameTo(target)) error("Could not save the download.")
    }

    /** Opens a terminal session that runs [command] in Ubuntu (a login shell when null). */
    fun open(context: Context, command: String? = null) {
        val line = "exec bash ${quote(script(context))}" +
            (command?.let { " /bin/bash -lc ${quote("$it; exec /bin/bash --login")}" } ?: "")
        LocalTerminalManager.createNewSession(context, initialCommand = line, sessionTitle = "Ubuntu")
    }

    /** The app's processes that run inside this Ubuntu (PRoot and everything under it). */
    fun processes(context: Context): List<Int> {
        val mark = rootfs(context).absolutePath
        val me = android.os.Process.myPid()
        return File("/proc").listFiles().orEmpty().mapNotNull { dir ->
            val pid = dir.name.toIntOrNull()?.takeIf { it != me } ?: return@mapNotNull null
            val cmd = runCatching { File(dir, "cmdline").readText().replace('\u0000', ' ') }.getOrNull() ?: return@mapNotNull null
            pid.takeIf { cmd.contains("proot") && cmd.contains(mark) }
        }
    }

    /** --kill-on-exit makes PRoot take its children with it when it is told to end. */
    fun stop(context: Context) = processes(context).forEach {
        runCatching { android.system.Os.kill(it, android.system.OsConstants.SIGTERM) }
    }

    fun uninstall(context: Context) {
        if (job?.isActive == true) return
        val app = context.applicationContext
        _state.value = State(busy = true, message = "Removing Ubuntu…")
        job = scope.launch {
            stop(app)
            marker(app).delete()
            remove(app, base(app))
            _state.value = State(message = if (base(app).exists()) "Some files could not be removed." else "Ubuntu was removed.")
        }
    }

    /** rm, not File.deleteRecursively: a symlink inside the system must be removed, never followed. */
    private fun remove(context: Context, dir: File) {
        check(dir.canonicalPath.startsWith(context.filesDir.canonicalPath + "/"))
        if (!dir.exists()) return
        ProcessBuilder("/system/bin/chmod", "-R", "u+rwX", dir.absolutePath).start().waitFor()
        ProcessBuilder("/system/bin/rm", "-rf", dir.absolutePath).start().waitFor()
    }

    suspend fun diskUsage(dir: File): Long = withContext(Dispatchers.IO) {
        if (!dir.exists()) return@withContext 0L
        runCatching {
            val p = ProcessBuilder("/system/bin/du", "-sk", dir.absolutePath).redirectError(File("/dev/null")).start()
            val out = p.inputStream.bufferedReader().readText()
            p.waitFor()
            out.trim().split(Regex("\\s+")).first().toLong() * 1024
        }.getOrDefault(-1L)
    }

    private fun quote(file: File) = quote(file.absolutePath)
    private fun quote(s: String) = "'" + s.replace("'", "'\\''") + "'"
}
