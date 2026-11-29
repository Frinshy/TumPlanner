package app.tumplanner.data

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** A recording saved on this device, or on its way there. */
data class Download(
    val lectureId: String,
    val state: State,
    /** 0 to 1; 0 while unknown. */
    val progress: Float = 0f,
    val bytes: Long = 0,
) {
    enum class State { QUEUED, DOWNLOADING, DONE, FAILED }
}

/**
 * Recordings saved for watching without a network (Android: Media3 downloads into a private cache). The player
 * prefers a saved copy. Only the platform knows how; [supported] is false where it cannot.
 */
interface OfflineVideos {
    val supported: Boolean

    /** By lecture id. */
    val downloads: StateFlow<Map<String, Download>>

    /** Saves the HLS playlist at [url] for [lectureId]. [meta] is kept with it and comes back from [meta]. */
    fun download(
        lectureId: String,
        url: String,
        title: String,
        meta: String,
    )

    fun remove(lectureId: String)

    /** What [download] was given as meta, once the download is complete; else null. Any thread. */
    fun meta(lectureId: String): String?
}

object NoOfflineVideos : OfflineVideos {
    override val supported = false
    private val none = MutableStateFlow(emptyMap<String, Download>())
    override val downloads: StateFlow<Map<String, Download>> = none.asStateFlow()

    override fun download(
        lectureId: String,
        url: String,
        title: String,
        meta: String,
    ) = Unit

    override fun remove(lectureId: String) = Unit

    override fun meta(lectureId: String): String? = null
}
