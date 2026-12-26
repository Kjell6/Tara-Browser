package de.kjell.zencompanion

import de.kjell.zencompanion.data.ImageSearch
import de.kjell.zencompanion.data.ImageSearchEngine
import de.kjell.zencompanion.data.SearchEngine
import de.kjell.zencompanion.data.SearchEngines
import de.kjell.zencompanion.ui.browser.ImageSearchPictures
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ImageSearchTests {
    @Test
    fun offeredOnlyOnceTurnedOnAndOnlyWhereItWorks() {
        SearchEngines.builtIn.forEach { assertNull(ImageSearchEngine.offered(it, enabled = false)) }

        assertEquals(ImageSearchEngine.GOOGLE, ImageSearchEngine.offered(SearchEngine.GOOGLE, enabled = true))
        assertEquals(ImageSearchEngine.BING, ImageSearchEngine.offered(SearchEngine.BING, enabled = true))
        listOf(
            SearchEngine.DUCKDUCKGO,
            SearchEngine.ECOSIA,
            SearchEngine.BRAVE,
            SearchEngine("own", "Google", "https://x.example/?q={query}", false),
        ).forEach { assertNull(ImageSearchEngine.offered(it, enabled = true)) }
    }

    @Test
    fun theFormSendsThePictureInTheFieldTheEngineReads() {
        val google = ImageSearch(ImageSearchEngine.GOOGLE, byteArrayOf(1, 2, 3))
        assertEquals("https://lens.google.com/v3/upload?ep=ccm&s=&st=1", google.url)
        val boundary = google.contentType.substringAfter("multipart/form-data; boundary=")
        val sent = google.body().decodeToString()
        assertTrue(sent.startsWith("--$boundary\r\n"))
        assertTrue(sent.contains("name=\"encoded_image\"; filename=\"image.jpg\""))
        assertTrue(sent.endsWith("\r\n\r\n\u0001\u0002\u0003\r\n--$boundary--\r\n"))

        val bing = ImageSearch(ImageSearchEngine.BING, byteArrayOf(1, 2, 3)).body().decodeToString()
        assertTrue(bing.contains("name=\"imageBin\"\r\n\r\nAQID\r\n"))
        assertFalse(bing.contains("encoded_image"))
    }

    @Test
    fun picturesAreScaledDownButNeverUp() {
        assertEquals(1200 to 600, ImageSearchPictures.fitted(3000, 1500))
        assertEquals(600 to 1200, ImageSearchPictures.fitted(1500, 3000))
        assertEquals(200 to 100, ImageSearchPictures.fitted(200, 100))
        assertEquals(1200 to 1, ImageSearchPictures.fitted(9000, 2))
    }

    /** Where the EXIF standard puts the stored top-left pixel, for all eight orientations. */
    @Test
    fun everyPhotoOrientationIsTurnedUpright() {
        val expected = mapOf(
            1 to (-1 to -1), 2 to (1 to -1), 3 to (1 to 1), 4 to (-1 to 1),
            5 to (-1 to -1), 6 to (1 to -1), 7 to (1 to 1), 8 to (-1 to 1),
        )
        // The stored top-right pixel tells a turn from a mirrored one.
        val expectedRight = mapOf(
            1 to (1 to -1), 2 to (-1 to -1), 3 to (-1 to 1), 4 to (1 to 1),
            5 to (-1 to 1), 6 to (1 to 1), 7 to (1 to -1), 8 to (-1 to -1),
        )
        fun moved(orientation: Int, x: Int, y: Int): Pair<Int, Int> {
            val (degrees, mirrored) = ImageSearchPictures.turn(orientation)
            var point = x to y
            // Clockwise, with y pointing down.
            repeat((degrees / 90).toInt()) { point = -point.second to point.first }
            return if (mirrored) -point.first to point.second else point
        }
        for (orientation in 1..8) {
            assertEquals("$orientation", expected[orientation], moved(orientation, -1, -1))
            assertEquals("$orientation", expectedRight[orientation], moved(orientation, 1, -1))
        }
    }
}
