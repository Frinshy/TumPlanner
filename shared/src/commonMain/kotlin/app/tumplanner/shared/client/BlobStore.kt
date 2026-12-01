package app.tumplanner.shared.client

/**
 * Small named text blobs on the device: the sync snapshot and the auth session.
 * Implementations must make [write] atomic: after a crash a reader sees the old or the new value, never a mix.
 */
interface BlobStore {
    suspend fun read(name: String): String?

    /** `null` deletes the blob. */
    suspend fun write(
        name: String,
        value: String?,
    )
}
