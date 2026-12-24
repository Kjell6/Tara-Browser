package de.kjell.zencompanion.data

import android.content.Context
import java.util.Base64
import java.util.UUID

/**
 * The search engines that take a picture instead of words. The others have no
 * upload, so they offer no image search at all. Mirrors the iOS
 * `ImageSearchEngine`.
 */
enum class ImageSearchEngine(
    /** The [SearchEngine] this belongs to. */
    val engineId: String,
    /** Where the engine's own page posts a picture. */
    val uploadUrl: String,
) {
    GOOGLE("google", "https://lens.google.com/v3/upload?ep=ccm&s=&st=1"),
    BING("bing", "https://www.bing.com/images/search?view=detailv2&iss=sbiupload&FORM=SBIHMP&sbisrc=ImgPicker"),
    ;

    companion object {
        /** The engine as an image search, null when it takes no pictures. */
        fun of(engine: SearchEngine): ImageSearchEngine? = entries.firstOrNull { it.engineId == engine.id }

        /**
         * What the address field offers: nothing until the reader turned image
         * search on, and nothing with an engine that takes no pictures.
         */
        fun offered(engine: SearchEngine, enabled: Boolean): ImageSearchEngine? =
            if (enabled) of(engine) else null

        fun offered(context: Context): ImageSearchEngine? =
            offered(SearchEngines.current, BrowserSettings.getImageSearch(context))
    }
}

/**
 * One picture on its way to a search engine. The tab posts it itself, like a
 * form on the engine's page, so the result belongs to the tab's own cookies
 * and a private tab stays private.
 */
class ImageSearch(val engine: ImageSearchEngine, private val jpeg: ByteArray) {
    val url: String get() = engine.uploadUrl

    private val boundary = "----TaraImageSearch" + UUID.randomUUID().toString().replace("-", "")

    val contentType: String get() = "multipart/form-data; boundary=$boundary"

    /** What a browser sends for the engine's own form: the picture in the one field it reads. */
    fun body(): ByteArray {
        val (disposition, content) = when (engine) {
            ImageSearchEngine.GOOGLE ->
                "form-data; name=\"encoded_image\"; filename=\"image.jpg\"\r\nContent-Type: image/jpeg" to jpeg
            // Bing's page sends the picture as base64 text.
            ImageSearchEngine.BING -> "form-data; name=\"imageBin\"" to Base64.getEncoder().encode(jpeg)
        }
        return "--$boundary\r\nContent-Disposition: $disposition\r\n\r\n".toByteArray() +
            content + "\r\n--$boundary--\r\n".toByteArray()
    }
}
