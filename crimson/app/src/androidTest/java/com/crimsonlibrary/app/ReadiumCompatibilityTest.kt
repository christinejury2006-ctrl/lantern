package com.crimsonlibrary.app

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.readium.r2.navigator.epub.EpubDefaults
import org.readium.r2.navigator.epub.EpubNavigatorFactory
import org.readium.r2.navigator.epub.EpubPreferences
import org.readium.r2.shared.publication.Locator
import org.readium.r2.shared.publication.Publication
import org.readium.r2.shared.util.asset.AssetRetriever
import org.readium.r2.shared.util.http.DefaultHttpClient
import org.readium.r2.shared.util.toUrl
import org.readium.r2.shared.util.getOrElse
import org.readium.r2.streamer.PublicationOpener
import org.readium.r2.streamer.parser.DefaultPublicationParser
import java.io.File

/** Compatibility experiment, not a product reader or a reflow/force-stop acceptance test. */
@RunWith(AndroidJUnit4::class)
class ReadiumCompatibilityTest {
    @Test fun readiumOpensLocalFixtureAndRoundTripsLocator() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val file = File(context.cacheDir, "readium-evaluation.epub")
        EpubReaderJourneyTest().fixture(file, "Readium Evaluation", true, true)
        try {
            val httpClient = DefaultHttpClient()
            val retriever = AssetRetriever(context.contentResolver, httpClient)
            val parser = DefaultPublicationParser(context, httpClient, retriever, null)
            val opener = PublicationOpener(parser)
            val asset = retriever.retrieve(file.toUrl()).getOrElse { error("Readium asset error: $it") }
            val publication = opener.open(asset, allowUserInteraction = false).getOrElse { error("Readium publication error: $it") }
            try {
                assertTrue(publication.conformsTo(Publication.Profile.EPUB))
                assertEquals(2, publication.readingOrder.size)
                assertTrue(publication.tableOfContents.isNotEmpty())
                val locator = requireNotNull(publication.locatorFromLink(publication.readingOrder[1]))
                val restored = requireNotNull(Locator.fromJSON(JSONObject(locator.toJSON().toString())))
                assertEquals(locator, restored)
                val navigator = EpubNavigatorFactory(publication, EpubNavigatorFactory.Configuration(defaults = EpubDefaults(scroll = true)))
                assertNotNull(navigator.createFragmentFactory(initialLocator = restored, initialPreferences = EpubPreferences(scroll = true)))
            } finally { publication.close() }
        } finally { file.delete() }
    }
}
