@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class)

package app.tumplanner.shared.client

/**
 * Browser localStorage; each setItem is atomic. Keys are prefixed so other apps on the origin don't clash. Keys left
 * under [legacyPrefix] (the app was called UniPlaner before) are moved over on first use.
 */
class LocalStorageBlobStore(
    private val prefix: String = "tumplanner.",
    legacyPrefix: String? = "uniplaner.",
) : BlobStore {
    init {
        if (legacyPrefix != null) lsRenamePrefix(legacyPrefix, prefix)
    }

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

/** Moves every `from…` key to `to…`, unless a `to…` key with that name already exists. */
private fun lsRenamePrefix(
    from: String,
    to: String,
): Unit =
    js(
        """{
        var keys = [];
        for (var i = 0; i < localStorage.length; i++) { var k = localStorage.key(i); if (k && k.indexOf(from) === 0) keys.push(k); }
        keys.forEach(function (k) {
            var n = to + k.substring(from.length);
            if (localStorage.getItem(n) === null) localStorage.setItem(n, localStorage.getItem(k));
            localStorage.removeItem(k);
        });
    }""",
    )
