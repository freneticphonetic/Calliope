package dev.alex.calliope

import java.io.File
import java.security.MessageDigest

/** One native-owner executor calls this. Publish only fully copied and verified assets.
 * A previous installation survives failed staging, low storage and interrupted swaps. */
object ModelInstallation {
    fun ensure(root: File, version: String, hashes: Map<String, String>, copy: (File) -> Unit): File {
        require(hashes.isNotEmpty())
        fun present(dir: File) = hashes.keys.all { File(dir, it).let { f -> f.isFile && f.length() > 0 } }
        val previous = File(root.parentFile, root.name + ".previous")
        if (!root.exists() && previous.exists()) check(previous.renameTo(root)) { "Could not recover model installation" }
        val stamp = File(root, ".ready")
        if (stamp.isFile && stamp.readText() == version && present(root)) return root
        val stage = File(root.parentFile, root.name + ".staging")
        stage.deleteRecursively(); check(stage.mkdirs()) { "Could not prepare model storage" }
        try {
            copy(stage)
            for ((relative, expected) in hashes) {
                val file = File(stage, relative)
                check(file.canonicalPath.startsWith(stage.canonicalPath + File.separator)) { "Invalid model asset path" }
                check(file.isFile && sha256(file) == expected) { "Incomplete or damaged model asset: $relative" }
            }
            File(stage, ".ready").writeText(version)
            check(!previous.exists() || previous.deleteRecursively()) { "Could not remove old model backup" }
            if (root.exists()) check(root.renameTo(previous)) { "Could not preserve previous model" }
            if (!stage.renameTo(root)) {
                if (previous.exists()) previous.renameTo(root)
                error("Could not publish prepared model")
            }
            previous.deleteRecursively()
            return root
        } finally { stage.deleteRecursively() }
    }
    private fun sha256(file: File): String {
        val hash = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(65536)
            while (true) { val n = input.read(buffer); if (n < 0) break; hash.update(buffer, 0, n) }
        }
        return hash.digest().joinToString("") { "%02x".format(it) }
    }
}
