package app.tumplanner.shared.client

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.withContext
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.nio.file.attribute.PosixFilePermissions

/** One file per blob in [dir]. Writes go to a temp file first and are renamed over the old one. */
class FileBlobStore(
    private val dir: Path,
) : BlobStore {
    init {
        Files.createDirectories(dir)
        // Holds the refresh token: keep it private to this OS user where the file system supports it.
        runCatching { Files.setPosixFilePermissions(dir, PosixFilePermissions.fromString("rwx------")) }
    }

    override suspend fun read(name: String): String? =
        withContext(Dispatchers.IO) {
            val f = dir.resolve(name)
            if (Files.exists(f)) Files.readString(f) else null
        }

    override suspend fun write(
        name: String,
        value: String?,
    ) {
        withContext(Dispatchers.IO) {
            val f = dir.resolve(name)
            if (value == null) {
                Files.deleteIfExists(f)
                return@withContext
            }
            val tmp = dir.resolve("$name.tmp")
            Files.writeString(tmp, value)
            try {
                Files.move(tmp, f, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
            } catch (_: AtomicMoveNotSupportedException) {
                Files.move(tmp, f, StandardCopyOption.REPLACE_EXISTING)
            }
        }
    }
}
