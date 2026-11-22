@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class)

package app.uniplaner.shared.client

/** Browser localStorage; each setItem is atomic. Keys are prefixed so other apps on the origin don't clash. */
class LocalStorageBlobStore(
    private val prefix: String = "uniplaner.",
) : BlobStore {
    override suspend fun read(name: String): String? = lsGet(prefix + name)

    override suspend fun write(
        name: String,
        value: String?,
    ) {
        if (value == null) lsRemove(prefix + name) else lsSet(prefix + name, value)
    }
}

private fun lsGet(key: String): String? = js("localStorage.getItem(key)")

private fun lsSet(
    key: String,
    value: String,
): Unit = js("localStorage.setItem(key, value)")

private fun lsRemove(key: String): Unit = js("localStorage.removeItem(key)")
