package app.tumplanner.shared.client

/** [BlobStore] in memory, for tests. */
class MemoryBlobStore : BlobStore {
    private val blobs = mutableMapOf<String, String>()

    override suspend fun read(name: String): String? = blobs[name]

    override suspend fun write(
        name: String,
        value: String?,
    ) {
        if (value == null) blobs.remove(name) else blobs[name] = value
    }
}
