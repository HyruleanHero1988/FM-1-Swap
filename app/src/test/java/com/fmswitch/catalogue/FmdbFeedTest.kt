package com.fmswitch.catalogue

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FmdbFeedTest {
    private val sample = """
        {
          "format": "relay-fm1-feed",
          "version": 1,
          "updated_at": "2026-12-09T11:28:35.094Z",
          "firmwares": [
            {
              "name": "Test Synth",
              "repo": "alice/test-synth",
              "by": "alice",
              "about": "A test firmware.",
              "types": ["synth"],
              "experimental": false,
              "release": {
                "tag": "v1.2.0",
                "date": "2026-11-01",
                "url": "https://github.com/alice/test-synth/releases/tag/v1.2.0",
                "assets": [
                  {
                    "name": "test-1.2.0.fwsc",
                    "url": "https://example.com/test-1.2.0.fwsc",
                    "size": 1000,
                    "sha256": "${"a".repeat(64)}",
                    "check": {
                      "ok": true,
                      "identity": "FM-1_123"
                    }
                  },
                  {
                    "name": "test-1.2.0-smk37.fwsc",
                    "url": "https://example.com/test-smk.fwsc",
                    "size": 1000,
                    "sha256": "${"b".repeat(64)}",
                    "check": { "ok": true, "identity": "SMK-37 Pro_001" }
                  }
                ]
              }
            },
            {
              "name": "SMK Only",
              "repo": "bob/smk-tool",
              "by": "bob",
              "board": "smk37",
              "types": ["tool"],
              "release": {
                "tag": "v0.1",
                "assets": [
                  {
                    "name": "tool-smk37.fwsc",
                    "url": "https://example.com/tool-smk37.fwsc",
                    "sha256": "${"c".repeat(64)}",
                    "check": { "ok": true }
                  }
                ]
              }
            },
            {
              "name": "Link Only",
              "repo": "carol/no-release",
              "by": "carol",
              "about": "No package yet."
            }
          ]
        }
    """.trimIndent()

    @Test
    fun decodesFm1PackageAndSkipsSmkFilenameOnFm1Row() {
        val parsed = FmdbFeed.decode(sample)
        val row = parsed.entries.single { it.name == "Test Synth" }
        assertEquals("fmdb-alice-test-synth", row.id)
        assertEquals("FM-1_123", row.product)
        assertEquals("https://example.com/test-1.2.0.fwsc", row.packageURL)
        assertEquals(listOf("fm1"), row.platforms)
        assertEquals(listOf("synth"), row.kinds)
    }

    @Test
    fun smkBoardRowsStayOutOfFm1Catalogue() {
        val parsed = FmdbFeed.decode(sample)
        val fm1 = FmdbFeed.fm1Entries(parsed.entries)
        assertTrue(fm1.none { it.id == "fmdb-bob-smk-tool" })
        val smk = FmdbFeed.smkEntries(parsed.entries)
        assertEquals(1, smk.size)
        assertEquals("smk37", smk.single().platforms.single())
    }

    @Test
    fun mergeEnrichesHubRowWithoutReplacingItsPackage() {
        val hub = CatalogueEntry(
            id = "testsynth",
            name = "Test Synth",
            author = "alice",
            packageURL = "https://hub.example/hub.fwsc",
            product = "FM-1_999",
            sha256 = "d".repeat(64),
            links = listOf(CatalogueLink("Source code", "https://github.com/alice/test-synth")),
        )
        val fmdb = FmdbFeed.decode(sample).entries.single { it.name == "Test Synth" }
        val merged = FmdbFeed.merge(listOf(hub), listOf(fmdb)).single()
        assertEquals("https://hub.example/hub.fwsc", merged.packageURL)
        assertEquals("FM-1_999", merged.product)
        assertEquals("A test firmware.", merged.what)
        assertTrue(merged.links.any { it.label == FmdbFeed.CREDIT_LABEL })
    }

    @Test
    fun mergeNeverAssignsSmkPackageToFm1HubRow() {
        val hub = CatalogueEntry(
            id = "dinghy",
            name = "Dinghy",
            product = "FM-1_995",
            packageURL = "https://hub.example/dinghy.fwsc",
            sha256 = "d".repeat(64),
            links = listOf(CatalogueLink("Source", "https://github.com/zvenson/dinghy")),
        )
        val fmdbRow = CatalogueEntry(
            id = "fmdb-zvenson-dinghy-smk37",
            name = "Dinghy (SMK-37)",
            packageURL = "https://example.com/dinghy-smk37.fwsc",
            product = "SMK-37 Pro_001",
            sha256 = "e".repeat(64),
            platforms = listOf(DevicePlatform.SMK37),
            links = listOf(CatalogueLink("Source code", "https://github.com/zvenson/dinghy")),
        )
        val merged = FmdbFeed.merge(listOf(hub), listOf(fmdbRow)).single { it.id == "dinghy" }
        assertEquals("FM-1_995", merged.product)
        assertFalse(merged.packageURL!!.contains("smk37"))
    }

    @Test
    fun mergeNeverOverridesNewerChipMarks() {
        val hub = CatalogueEntry(
            id = "sloop",
            name = "SLOOP",
            newChip = NewChipSupport.BRICKS,
            links = listOf(CatalogueLink("Source code", "https://github.com/isod89/sloop-fm1")),
        )
        val fmdb = CatalogueEntry(
            id = "fmdb-isod89-sloop-fm1",
            name = "SLOOP",
            newChip = NewChipSupport.WORKS,
            links = listOf(CatalogueLink("Source code", "https://github.com/isod89/sloop-fm1")),
        )
        val merged = FmdbFeed.merge(listOf(hub), listOf(fmdb)).single()
        assertEquals(NewChipSupport.BRICKS, merged.newChip)
    }

    @Test
    fun appendsFmdbOnlyListingsWithPackages() {
        val fmdb = FmdbFeed.decode(sample).entries.single { it.name == "Link Only" }
        assertNull(fmdb.packageURL)
        val merged = FmdbFeed.merge(emptyList(), FmdbFeed.decode(sample).entries)
        assertTrue(merged.any { it.id == "fmdb-carol-no-release" })
        assertNotNull(merged.single { it.id == "fmdb-alice-test-synth" }.packageURL)
    }
}