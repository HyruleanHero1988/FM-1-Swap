package com.fmswitch.model

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FlashHistoryTest {
    private val json = Json { ignoreUnknownKeys = true }
    private val fixedNow = 1_792_800_000_000L

    @Test
    fun mergedHistorySurvivesJsonRoundTrip() {
        val item = stored("sloop", "SLOOP", "2.7.1", "FM-1_900", "sloop")
        val merged = mergeFlashRecord(emptyList(), item, fixedNow)
        val decoded = json.decodeFromString<List<FlashRecord>>(json.encodeToString(merged))
        assertEquals(merged, decoded)
        assertEquals("sloop", lastInstalledRecord(decoded, "sloop", item.sha256, item.name, item.version)?.catalogueID)
    }

    @Test
    fun lastInstallOnlyReflectsTheMostRecentFlashWhenProductMatches() {
        val records = mergeFlashRecord(
            emptyList(),
            stored("a", "Rainbow Mode", "1.1.5-rb", "FM-1_911", "rainbow"),
            fixedNow,
        )
        assertEquals("Rainbow Mode", lastInstallFromHistory(records, "FM-1_911")?.name)
        assertNull(lastInstallFromHistory(records, "FM-1_900"))
        val afterSloop = mergeFlashRecord(
            records,
            stored("b", "SLOOP", "2.7.1", "FM-1_900", "sloop"),
            fixedNow + 1,
        )
        assertEquals("SLOOP", lastInstallFromHistory(afterSloop, "FM-1_900")?.name)
        assertNull(lastInstallFromHistory(afterSloop, "FM-1_911"))
    }

    @Test
    fun fm1AndSmkFlashesShareHistoryButStaySeparateByCatalogueAndProduct() {
        val merged = mergeFlashRecord(
            mergeFlashRecord(
                emptyList(),
                stored("fm", "Felucca", "1.6.1", "FM-1_911", "felucca"),
                fixedNow,
            ),
            stored("smk", "SMK stock", "0.16", "SMK-37 Pro_016", "smk-stock"),
            fixedNow + 1,
        )
        assertEquals("SMK stock", lastInstallFromHistory(merged, "SMK-37 Pro_016")?.name)
        assertNull(lastInstallFromHistory(merged, "FM-1_911"))
        assertEquals("felucca", lastInstalledRecord(merged, "felucca", "fm", "Felucca", "1.6.1")?.catalogueID)
        assertNull(lastInstalledRecord(merged, "other", "x", "Other", "1"))
    }

    @Test
    fun retentionKeepsOnlyLatestThirtyFlashes() {
        var records = emptyList<FlashRecord>()
        repeat(35) { index ->
            records = mergeFlashRecord(
                records,
                stored("id-$index", "Name $index", "1", "FM-1_900", "cat-$index"),
                fixedNow + index,
            )
        }
        assertEquals(30, records.size)
        assertEquals("Name 34", records.first().name)
        assertEquals("Name 5", records.last().name)
        assertNull(lastInstalledRecord(records, "cat-0", null, "Name 0", "1"))
        assertEquals("Name 34", lastInstalledRecord(records, "cat-34", null, "Name 34", "1")?.name)
    }

    private fun stored(
        id: String,
        name: String,
        version: String,
        product: String,
        catalogueID: String?,
    ) = StoredFirmware(
        id = id,
        name = name,
        version = version,
        product = product,
        sha256 = id,
        size = 1,
        fileName = "$id.fwsc",
        source = "saved",
        catalogueID = catalogueID,
        savedAt = 0,
    )
}