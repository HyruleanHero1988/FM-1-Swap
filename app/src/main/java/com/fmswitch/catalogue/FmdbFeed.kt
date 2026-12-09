package com.fmswitch.catalogue

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * [FMDB](https://stanleygurvich.github.io/FMDB_FM1_FirmwareDatabase/) by u/stanleygurvich
 * (Emerald Moon Labs): a community firmware database for FM-1 and SMK-37. The live JSON is
 * `feed.json` on GitHub Pages (`format: relay-fm1-feed`). It is rebuilt from source on the
 * publisher's schedule; [CatalogueStore] re-fetches it on REFRESH like the hub.
 */
object FmdbFeed {
    const val DEFAULT_URL = "https://stanleygurvich.github.io/FMDB_FM1_FirmwareDatabase/feed.json"
    const val SITE_URL = "https://stanleygurvich.github.io/FMDB_FM1_FirmwareDatabase/"
    const val CREDIT_USER = "u/stanleygurvich"
    const val CREDIT_LABEL = "FMDB"

    private val json = Json { ignoreUnknownKeys = true }
    private val fm1Product = Regex("^FM-1_[0-9]+$", RegexOption.IGNORE_CASE)
    private val smkProduct = Regex("^SMK-37", RegexOption.IGNORE_CASE)

    data class Parsed(val updatedAt: String?, val entries: List<CatalogueEntry>)

    fun decode(text: String): Parsed {
        val root = json.parseToJsonElement(text).jsonObject
        val updated = root["updated_at"]?.jsonPrimitive?.contentOrNull
            ?: root["checked_at"]?.jsonPrimitive?.contentOrNull
        val firmwares = root["firmwares"]?.jsonArray ?: JsonArray(emptyList())
        val entries = firmwares.flatMap { element ->
            val obj = element as? JsonObject ?: return@flatMap emptyList()
            toEntries(obj)
        }
        return Parsed(updated, entries)
    }

    /**
     * Enriches and extends [into] with FMDB rows. Hub/editor rows win for downloadable packages:
     * FMDB never replaces an existing [CatalogueEntry.packageURL], [product], [platforms], or
     * [newChip]. New FMDB-only listings are appended when they target at least one platform and
     * pass package identity checks (FM-1 packages never attach to SMK-only rows and vice versa).
     */
    fun merge(into: List<CatalogueEntry>, fmdb: List<CatalogueEntry>): List<CatalogueEntry> {
        if (fmdb.isEmpty()) return into
        val out = into.toMutableList()
        val fmdbLink = CatalogueLink(CREDIT_LABEL, SITE_URL)
        for (row in fmdb) {
            val index = out.indexOfFirst { matches(it, row) }
            if (index >= 0) {
                out[index] = enrich(out[index], row, fmdbLink)
            } else if (row.isDownloadable || row.links.isNotEmpty()) {
                val id = row.id
                if (out.none { it.id == id }) {
                    out += row.copy(links = row.links + fmdbLink)
                }
            }
        }
        return out
    }

    /** SMK-37 catalogue slice: rows that list SMK and pass SMK package rules. */
    fun smkEntries(all: List<CatalogueEntry>): List<CatalogueEntry> =
        all.filter { it.targetsSmkCatalogue() }

    /** FM-1 catalogue slice after [merge]. */
    fun fm1Entries(all: List<CatalogueEntry>): List<CatalogueEntry> =
        all.filter { it.targetsFm1Catalogue() }

    private fun CatalogueEntry.targetsFm1Catalogue(): Boolean =
        targetsPlatform(com.fmswitch.fm1kit.DeviceFamilyKind.FM1) &&
            !isSmkOnlyPackage()

    private fun CatalogueEntry.targetsSmkCatalogue(): Boolean =
        platforms.any { it.equals(DevicePlatform.SMK37, ignoreCase = true) } &&
            (isSmkListing || packageURL != null || smkModels.isNotEmpty() || id.endsWith("-smk37"))

    private fun CatalogueEntry.isSmkOnlyPackage(): Boolean {
        val product = product?.trim().orEmpty()
        if (product.isNotEmpty() && smkProduct.containsMatchIn(product) && !fm1Product.matches(product)) {
            return true
        }
        val url = packageURL?.lowercase().orEmpty()
        return url.contains("smk37") && !url.contains("fm-1") && product.isEmpty()
    }

    private fun enrich(existing: CatalogueEntry, fmdb: CatalogueEntry, fmdbLink: CatalogueLink): CatalogueEntry {
        val extraLinks = (fmdb.links + fmdbLink).filter { link ->
            existing.links.none { it.comparable == link.comparable }
        }
        return existing.copy(
            author = existing.author ?: fmdb.author,
            what = existing.what ?: fmdb.what,
            about = existing.about ?: fmdb.about,
            kinds = (existing.kinds + fmdb.kinds).distinct(),
            version = existing.version ?: fmdb.version,
            date = existing.date ?: fmdb.date,
            beta = existing.beta || fmdb.beta,
            stars = listOfNotNull(existing.stars, fmdb.stars).maxOrNull(),
            photoURL = existing.photoURL ?: fmdb.photoURL,
            photoAlt = existing.photoAlt ?: fmdb.photoAlt,
            links = existing.links + extraLinks,
            packageURL = existing.packageURL ?: fmdb.packageURL,
            product = existing.product ?: fmdb.product,
            size = existing.size ?: fmdb.size,
            sha256 = existing.sha256 ?: fmdb.sha256,
        )
    }

    internal fun matches(existing: CatalogueEntry, fmdb: CatalogueEntry): Boolean {
        if (normalisedName(existing.name) == normalisedName(fmdb.name)) return true
        val ours = PackageDiscovery.gitHubRepos(existing.links).map { repoKey(it) }.toSet()
        val theirs = PackageDiscovery.gitHubRepos(fmdb.links).map { repoKey(it) }.toSet()
        return ours.isNotEmpty() && ours.any { it in theirs }
    }

    private fun repoKey(pair: Pair<String, String>): String = "${pair.first}/${pair.second}".lowercase()

    private fun toEntries(obj: JsonObject): List<CatalogueEntry> {
        val name = obj.str("name") ?: return emptyList()
        val repo = obj.str("repo")?.trim()?.removePrefix("https://github.com/")?.trim('/') ?: return emptyList()
        val baseId = catalogueId(repo)
        val board = obj.str("board")?.lowercase()
        val links = buildLinks(obj, repo)
        val release = obj["release"] as? JsonObject
        val kinds = kindsFrom(obj)
        val image = obj.str("image")
        val shared = SharedRow(
            name = name,
            author = obj.str("by"),
            kinds = kinds,
            about = obj.str("about"),
            version = release?.str("tag")?.removePrefix("v"),
            date = release?.str("date") ?: obj.str("seen") ?: obj.str("created"),
            beta = obj.bool("experimental") == true,
            links = links,
            stars = obj["stars"]?.jsonPrimitive?.intOrNull,
            photoURL = image,
            photoAlt = if (image != null) name else null,
        )
        return when (board) {
            "smk37" -> listOfNotNull(row(baseId, shared, listOf(DevicePlatform.SMK37), pickPackage(release, smkOnly = true)))
            "both" -> listOfNotNull(
                row(baseId, shared, listOf(DevicePlatform.FM1), pickPackage(release, smkOnly = false)),
                row("$baseId-smk37", shared.copy(name = "$name (SMK-37)"), listOf(DevicePlatform.SMK37), pickPackage(release, smkOnly = true)),
            )
            else -> listOfNotNull(row(baseId, shared, listOf(DevicePlatform.FM1), pickPackage(release, smkOnly = false)))
        }
    }

    private data class SharedRow(
        val name: String,
        val author: String?,
        val kinds: List<String>,
        val about: String?,
        val version: String?,
        val date: String?,
        val beta: Boolean,
        val links: List<CatalogueLink>,
        val stars: Int?,
        val photoURL: String?,
        val photoAlt: String?,
    )

    private fun row(
        id: String,
        shared: SharedRow,
        platforms: List<String>,
        pkg: PickedPackage?,
    ): CatalogueEntry? {
        if (platforms == listOf(DevicePlatform.SMK37) && pkg == null && shared.links.size <= 1) return null
        return CatalogueEntry(
            id = id,
            name = shared.name,
            author = shared.author,
            kinds = shared.kinds,
            what = shared.about,
            about = shared.about,
            version = shared.version,
            date = shared.date,
            beta = shared.beta,
            packageURL = pkg?.url,
            product = pkg?.product,
            size = pkg?.size,
            sha256 = pkg?.sha256?.lowercase(),
            links = shared.links,
            stars = shared.stars,
            photoURL = shared.photoURL,
            photoAlt = shared.photoAlt,
            platforms = platforms,
        )
    }

    private fun kindsFrom(obj: JsonObject): List<String> {
        val types = obj["types"]?.jsonArray?.mapNotNull { it.jsonPrimitive.contentOrNull?.lowercase() }.orEmpty()
        return types.mapNotNull { type ->
            when (type) {
                "groovebox" -> "groove"
                "synth", "generative", "ambient" -> "synth"
                "drums" -> "drums"
                "chords" -> "chords"
                "tracker" -> "tracker"
                "sampler" -> "groove"
                "theory", "experimental", "games" -> "other"
                else -> null
            }
        }.distinct()
    }

    private fun buildLinks(obj: JsonObject, repo: String): List<CatalogueLink> {
        val links = ArrayList<CatalogueLink>()
        links += CatalogueLink("Source code", "https://github.com/$repo")
        val site = obj.str("home")
        if (!site.isNullOrBlank()) links += CatalogueLink("Project site", site)
        val release = obj["release"] as? JsonObject
        release?.str("url")?.let { links += CatalogueLink("Release", it) }
        obj["links"]?.jsonArray?.forEach { element ->
            val pair = element.jsonArray
            if (pair.size >= 2) {
                val label = pair[0].jsonPrimitive.contentOrNull ?: return@forEach
                val url = pair[1].jsonPrimitive.contentOrNull ?: return@forEach
                links += CatalogueLink(label, url)
            }
        }
        return links.distinctBy { it.comparable }
    }

    private data class PickedPackage(val url: String, val product: String?, val size: Int?, val sha256: String?)

    private fun pickPackage(release: JsonObject?, smkOnly: Boolean): PickedPackage? {
        if (release == null) return null
        val assets = release["assets"]?.jsonArray ?: return null
        val fm1Only = !smkOnly
        val candidates = assets.mapNotNull { element ->
            val asset = element as? JsonObject ?: return@mapNotNull null
            val fileName = asset.str("name") ?: return@mapNotNull null
            if (!fileName.lowercase().endsWith(".fwsc")) return@mapNotNull null
            val check = asset["check"] as? JsonObject
            if (check?.bool("ok") == false) return@mapNotNull null
            val identity = check?.str("identity")
            if (!identityConsistent(identity, fm1Only, smkOnly)) return@mapNotNull null
            if (!filenameConsistent(fileName, fm1Only, smkOnly)) return@mapNotNull null
            asset
        }
        val asset = candidates.firstOrNull() ?: return null
        val check = asset["check"] as? JsonObject
        val url = asset.str("url") ?: return null
        return PickedPackage(
            url = url,
            product = check?.str("identity")?.takeIf { it.isNotBlank() },
            size = asset["size"]?.jsonPrimitive?.intOrNull,
            sha256 = asset.str("sha256"),
        )
    }

    private fun filenameConsistent(fileName: String, fm1Only: Boolean, smkOnly: Boolean): Boolean {
        val name = fileName.lowercase()
        return when {
            fm1Only -> !name.contains("smk37")
            smkOnly -> name.contains("smk37")
            else -> !name.contains("smk37")
        }
    }

    private fun identityConsistent(identity: String?, fm1Only: Boolean, smkOnly: Boolean): Boolean {
        if (identity.isNullOrBlank()) return true
        return when {
            fm1Only -> fm1Product.matches(identity) || !smkProduct.containsMatchIn(identity)
            smkOnly -> smkProduct.containsMatchIn(identity)
            else -> fm1Product.matches(identity) || !smkProduct.containsMatchIn(identity)
        }
    }

    fun catalogueId(repo: String): String {
        val slug = repo.lowercase()
            .removePrefix("fm-1/")
            .removePrefix("fm1/")
            .replace('/', '-')
            .replace(Regex("[^a-z0-9-]"), "")
        return "fmdb-$slug".trim('-').ifEmpty { "fmdb-unknown" }
    }

    private fun normalisedName(name: String): String =
        CatalogueBuilder.normalisedName(name)

    private fun JsonObject.str(key: String): String? {
        val value = this[key] ?: return null
        val primitive = value.jsonPrimitive
        return primitive.contentOrNull
    }

    private fun JsonObject.bool(key: String): Boolean? =
        this[key]?.jsonPrimitive?.contentOrNull?.let { it == "true" || it == "1" }
}