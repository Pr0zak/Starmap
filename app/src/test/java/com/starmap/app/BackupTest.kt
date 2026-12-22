package com.starmap.app

import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.doublePreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.mutablePreferencesOf
import androidx.datastore.preferences.core.stringSetPreferencesKey
import com.starmap.app.settings.NotificationSettingsRepository
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BackupTest {
    private val settings = "file:datastore/starmap_settings.preferences_pb"
    private val search = "sharedpref:search.xml"

    private fun includes(path: String, section: String): List<String> {
        val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(File("src/main/res/$path"))
        val parent = doc.getElementsByTagName(section).item(0) as org.w3c.dom.Element
        val nodes = parent.getElementsByTagName("include")
        return (0 until nodes.length).map { nodes.item(it) as org.w3c.dom.Element }
            .map { "${it.getAttribute("domain")}:${it.getAttribute("path")}" }
    }

    /** An exact list, so the file with the GitHub token can't slip back in. */
    @Test
    fun onlySettingsAndRecentSearchesAreBackedUp() {
        val both = setOf(settings, search)
        assertEquals(both, includes("xml/data_extraction_rules.xml", "cloud-backup").toSet())
        assertEquals(both, includes("xml/data_extraction_rules.xml", "device-transfer").toSet())
        assertEquals(both, includes("xml-v28/backup_rules.xml", "full-backup-content").toSet())
        assertEquals(setOf(search), includes("xml/backup_rules.xml", "full-backup-content").toSet())
    }

    @Test
    fun restoreKeepsChoicesAndForgetsTheOldPhone() {
        val enabled = booleanPreferencesKey("notif_enabled")
        val manualLat = doublePreferencesKey("manual_lat")
        val seen = stringSetPreferencesKey("notif_seen_ids")
        val p = mutablePreferencesOf(
            enabled to true,
            manualLat to 51.5,
            seen to setOf("a"),
            doublePreferencesKey("notif_cached_lat") to 1.0,
            doublePreferencesKey("notif_cached_lon") to 2.0,
            doublePreferencesKey("notif_cached_alt_m") to 3.0,
            longPreferencesKey("notif_cached_at") to 4L,
            longPreferencesKey("notif_last_run_at") to 5L,
            booleanPreferencesKey("notif_perm_requested") to true,
        )
        NotificationSettingsRepository.clearPhoneState(p)
        assertEquals(setOf(enabled, manualLat, seen), p.asMap().keys)
        assertTrue(p[enabled] == true)
    }
}
