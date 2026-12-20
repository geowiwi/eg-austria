package com.energiegemeinschaft.viewer

import com.energiegemeinschaft.viewer.update.Updater
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdaterTest {
    private fun release(tag: String, url: String = "https://github.com/geowiwi/eg-austria/releases/download/$tag/eg-austria.apk", pre: Boolean = false) = """
        {"tag_name":"$tag","prerelease":$pre,"draft":false,"body":"- Neu: A\n- Fix: B","html_url":"https://github.com/geowiwi/eg-austria/releases/tag/$tag",
         "assets":[{"name":"notes.txt","browser_download_url":"x","size":1},{"name":"eg-austria.apk","browser_download_url":"$url","size":2325844}]}
    """.trimIndent()

    @Test fun parses_latest_release() {
        val r = Updater.parse(release("v1.0.2"))!!
        assertEquals("1.0.2", r.version)
        assertEquals(2325844L, r.size)
        assertTrue(r.apkUrl.endsWith("/v1.0.2/eg-austria.apk"))
    }

    @Test fun rejects_foreign_download_and_prerelease() {
        assertNull(Updater.parse(release("v1.0.2", url = "https://evil.example.com/eg-austria.apk")))
        assertNull(Updater.parse(release("v1.0.2", pre = true)))
    }

    @Test fun short_notes_from_neu_section_without_markdown() {
        val body = """
            ### Neu
            - Auswertung: **Anschlussleistung ab 2027** – mit `Tipp`
            - Mehr dazu im [Forum](https://example.com/t/1)

            ### Installation
            - eg-austria-1.1.0.apk herunterladen

            ### Prüfsummen
            - APK SHA-256: `3337a8bb`
        """.trimIndent()
        assertEquals(
            listOf("Auswertung: Anschlussleistung ab 2027 – mit Tipp", "Mehr dazu im Forum"),
            Updater.shortNotes(body),
        )
    }

    @Test fun short_notes_without_heading_skip_checksums_and_stop_at_five() {
        val body = (1..7).joinToString("\n") { "- Punkt $it" } + "\n- APK SHA-256: `abc`"
        assertEquals((1..5).map { "Punkt $it" }, Updater.shortNotes(body))
        assertEquals(emptyList<String>(), Updater.shortNotes("Nur Text, keine Liste"))
    }

    @Test fun version_compare() {
        assertTrue(Updater.isNewer("1.0.1", "1.0.0"))
        assertTrue(Updater.isNewer("v1.0.10", "1.0.9"))
        assertTrue(Updater.isNewer("1.1", "1.0.5"))
        assertFalse(Updater.isNewer("1.0.0", "1.0.0"))
        assertFalse(Updater.isNewer("1.0.0", "1.0.1"))
        assertFalse(Updater.isNewer("1.0.1", "1.0.1-debug"))
    }
}
