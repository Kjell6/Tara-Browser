package de.kjell.zencompanion.data

import android.content.Context
import java.util.Base64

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

    /**
     * A page that sends the picture as soon as it is read. WebView's `postUrl`
     * only sends plain form fields, never a file.
     */
    fun formPage(): String {
        val picture = Base64.getEncoder().encodeToString(jpeg)
        val field = when (engine) {
            ImageSearchEngine.GOOGLE -> """
                const bytes = Uint8Array.from(atob(picture), c => c.charCodeAt(0));
                const files = new DataTransfer();
                files.items.add(new File([bytes], 'image.jpg', { type: 'image/jpeg' }));
                field.type = 'file';
                field.name = 'encoded_image';
                field.files = files.files;
            """
            // Bing's page sends the picture as base64 text.
            ImageSearchEngine.BING -> """
                field.type = 'hidden';
                field.name = 'imageBin';
                field.value = picture;
            """
        }.trimIndent()
        return """
            <!DOCTYPE html><meta charset="utf-8"><meta name="color-scheme" content="light dark">
            <form id="search" method="post" enctype="multipart/form-data" action="${url.replace("&", "&amp;")}" hidden></form>
            <script>
            const picture = '$picture';
            const field = document.createElement('input');
        """.trimIndent() + "\n" + field + "\n" + """
            const form = document.getElementById('search');
            form.append(field);
            form.submit();
            </script>
        """.trimIndent()
    }
}
