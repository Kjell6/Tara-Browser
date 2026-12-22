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
        val google = ImageSearch(ImageSearchEngine.GOOGLE, byteArrayOf(1, 2, 3)).formPage()
        assertTrue(google.contains("action=\"https://lens.google.com/v3/upload?ep=ccm&amp;s=&amp;st=1\""))
        assertTrue(google.contains("'encoded_image'"))
        assertTrue(google.contains("const picture = 'AQID'"))
        assertTrue(google.contains("multipart/form-data"))

        val bing = ImageSearch(ImageSearchEngine.BING, byteArrayOf(1, 2, 3)).formPage()
        assertTrue(bing.contains("'imageBin'"))
        assertFalse(bing.contains("encoded_image"))
    }

    @Test
    fun picturesAreScaledDownButNeverUp() {
        assertEquals(1200 to 600, ImageSearchPictures.fitted(3000, 1500))
        assertEquals(600 to 1200, ImageSearchPictures.fitted(1500, 3000))
        assertEquals(200 to 100, ImageSearchPictures.fitted(200, 100))
        assertEquals(1200 to 1, ImageSearchPictures.fitted(9000, 2))
    }
}
