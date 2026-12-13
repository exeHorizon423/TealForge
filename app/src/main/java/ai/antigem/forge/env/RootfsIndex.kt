package ai.antigem.forge.env

/** One Ubuntu Base archive as listed in the release's SHA256SUMS. */
data class RootfsImage(val fileName: String, val sha256: String, val pointRelease: Int)

/** Reads cdimage.ubuntu.com's SHA256SUMS, so no file name, size or checksum is written into the app. */
object RootfsIndex {
    fun newest(sums: String, version: String, arch: String): RootfsImage? {
        val line = Regex("^([0-9a-f]{64})\\s+\\*?(ubuntu-base-${Regex.escape(version)}(?:\\.(\\d+))?-base-${Regex.escape(arch)}\\.tar\\.gz)$")
        return sums.lines().mapNotNull { line.find(it.trim()) }
            .map { RootfsImage(it.groupValues[2], it.groupValues[1], it.groupValues[3].toIntOrNull() ?: 0) }
            .maxByOrNull { it.pointRelease }
    }
}
