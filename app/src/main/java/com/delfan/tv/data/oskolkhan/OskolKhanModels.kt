package com.delfan.tv.data.oskolkhan

/**
 * Normalized protobuf messages decoded from the OskolKhan API.
 * Field tags come from the WireField annotations verified in the reference APK.
 * Only the fields used by Nexa are decoded; unknown fields are skipped.
 */
data class OkOAuth(
    val status: Boolean = false,
    val birth: Boolean = false,
    val contentType: Int = 0,
    val id: Int = 0,
    val plan: Int = 0,
    val carry: String = "",
    val name: String = "",
    val family: String = "",
    val isGetter: Boolean = false,
    val isWatcher: Boolean = false,
    val age: Int = 0,
    val vip: Boolean = false,
    val vipLevel: Int = 0,
) {
    companion object {
        fun decode(bytes: ByteArray): OkOAuth {
            var out = OkOAuth()
            protoFields(bytes) { tag, r ->
                when (tag) {
                    1 -> out = out.copy(status = r.readBool())
                    2 -> out = out.copy(birth = r.readBool())
                    3 -> out = out.copy(contentType = r.readInt())
                    4 -> out = out.copy(id = r.readInt())
                    5 -> out = out.copy(plan = r.readInt())
                    6 -> out = out.copy(carry = r.readString())
                    7 -> out = out.copy(name = r.readString())
                    8 -> out = out.copy(family = r.readString())
                    9 -> out = out.copy(isGetter = r.readBool())
                    10 -> out = out.copy(isWatcher = r.readBool())
                    11 -> out = out.copy(age = r.readInt())
                    12 -> out = out.copy(vip = r.readBool())
                    13 -> out = out.copy(vipLevel = r.readInt())
                    else -> return@protoFields false
                }
                true
            }
            return out
        }
    }
}

data class OkKeyValue(val key: Int, val value: String) {
    companion object {
        fun decode(bytes: ByteArray): OkKeyValue {
            var key = 0
            var value = ""
            protoFields(bytes) { tag, r ->
                when (tag) {
                    1 -> key = r.readInt()
                    2 -> value = r.readString()
                    else -> return@protoFields false
                }
                true
            }
            return OkKeyValue(key, value)
        }
    }
}

data class OkNamed(val id: Int = 0, val title1: String = "", val title2: String = "", val img: String = "", val title3: String = "") {
    companion object {
        fun decode(bytes: ByteArray): OkNamed {
            var out = OkNamed()
            protoFields(bytes) { tag, r ->
                when (tag) {
                    1 -> out = out.copy(id = r.readInt())
                    2 -> out = out.copy(title1 = r.readString())
                    3 -> out = out.copy(title2 = r.readString())
                    4 -> out = out.copy(img = r.readString())
                    5 -> out = out.copy(title3 = r.readString())
                    else -> return@protoFields false
                }
                true
            }
            return out
        }
    }
}

data class OkTitle(
    val id: Long = 0,
    val persian: String = "",
    val titles: List<String> = emptyList(),
    val originalTitles: List<String> = emptyList(),
    val year: Int = 0,
    /** 2 = series; other values are movies (verified in the reference APK). */
    val contentType: Int = 0,
    val genres: List<Int> = emptyList(),
    val countries: List<Int> = emptyList(),
    val rank: Float = 0f,
    val votes: Int = 0,
    val img: String = "",
    val contentRating: Int = 0,
    val mustSee: Boolean = false,
    val metaScore: Float = 0f,
    val userScore: Float = 0f,
    val tomatoMeter: Int = 0,
    val audience: Int = 0,
    val description: String = "",
    val isDub: Boolean = false,
    val season: String = "",
    val episode: String = "",
    val quality: String = "",
    val tags: List<OkKeyValue> = emptyList(),
) {
    val isSeries: Boolean get() = contentType == 2

    val displayName: String
        get() = persian.takeIf { it.isNotBlank() }
            ?: titles.firstOrNull { it.isNotBlank() }
            ?: originalTitles.firstOrNull { it.isNotBlank() }
            ?: ""

    companion object {
        fun decode(bytes: ByteArray): OkTitle {
            var out = OkTitle()
            val titles = mutableListOf<String>()
            val original = mutableListOf<String>()
            val genres = mutableListOf<Int>()
            val countries = mutableListOf<Int>()
            val tags = mutableListOf<OkKeyValue>()
            protoFields(bytes) { tag, r ->
                when (tag) {
                    1 -> out = out.copy(id = r.readVarint())
                    2 -> out = out.copy(persian = r.readString())
                    3 -> titles.add(r.readString())
                    4 -> out = out.copy(year = r.readInt())
                    5 -> out = out.copy(contentType = r.readInt())
                    6 -> r.forEachInt { genres.add(it) }
                    7 -> r.forEachInt { countries.add(it) }
                    8 -> out = out.copy(rank = r.readFloat())
                    9 -> out = out.copy(votes = r.readInt())
                    10 -> out = out.copy(img = r.readString())
                    11 -> out = out.copy(contentRating = r.readInt())
                    12 -> out = out.copy(mustSee = r.readBool())
                    13 -> out = out.copy(metaScore = r.readFloat())
                    14 -> out = out.copy(userScore = r.readFloat())
                    15 -> out = out.copy(tomatoMeter = r.readInt())
                    16 -> out = out.copy(audience = r.readInt())
                    17 -> out = out.copy(description = r.readString())
                    19 -> {} // Language (int), not used by Nexa
                    20 -> tags.add(OkKeyValue.decode(r.readBytes()))
                    21 -> {} // BgColor
                    22 -> out = out.copy(isDub = r.readBool())
                    23 -> out = out.copy(season = r.readString())
                    24 -> out = out.copy(episode = r.readString())
                    25 -> out = out.copy(quality = r.readString())
                    26 -> original.add(r.readString())
                    else -> return@protoFields false
                }
                true
            }
            return out.copy(
                titles = titles,
                originalTitles = original,
                genres = genres,
                countries = countries,
                tags = tags,
            )
        }
    }
}

data class OkHomeSection(
    val id: Int = 0,
    val title: String = "",
    val type: Int = 0,
    val hasMore: Boolean = false,
    val moreEndpoint: String = "",
    val items: List<OkTitle> = emptyList(),
) {
    companion object {
        fun decode(bytes: ByteArray): OkHomeSection {
            var out = OkHomeSection()
            val items = mutableListOf<OkTitle>()
            protoFields(bytes) { tag, r ->
                when (tag) {
                    1 -> out = out.copy(id = r.readInt())
                    2 -> out = out.copy(title = r.readString())
                    3 -> out = out.copy(type = r.readInt())
                    4 -> out = out.copy(hasMore = r.readBool())
                    5 -> out = out.copy(moreEndpoint = r.readString())
                    6 -> items.add(OkTitle.decode(r.readBytes()))
                    else -> return@protoFields false
                }
                true
            }
            return out.copy(items = items)
        }
    }
}

data class OkHome(
    val hasMore: Boolean = false,
    val sections: List<OkHomeSection> = emptyList(),
) {
    companion object {
        fun decode(bytes: ByteArray): OkHome {
            var hasMove = false
            val sections = mutableListOf<OkHomeSection>()
            protoFields(bytes) { tag, r ->
                when (tag) {
                    1 -> sections.add(OkHomeSection.decode(r.readBytes()))
                    2 -> hasMove = r.readBool()
                    else -> return@protoFields false
                }
                true
            }
            return OkHome(hasMore = hasMove, sections = sections)
        }
    }
}

data class OkGetMore(
    val items: List<OkTitle> = emptyList(),
    val hasMore: Boolean = false,
    val total: Int = 0,
) {
    companion object {
        fun decode(bytes: ByteArray): OkGetMore {
            val items = mutableListOf<OkTitle>()
            var hasMore = false
            var total = 0
            protoFields(bytes) { tag, r ->
                when (tag) {
                    1 -> items.add(OkTitle.decode(r.readBytes()))
                    2 -> hasMore = r.readBool()
                    3 -> total = r.readInt()
                    else -> return@protoFields false
                }
                true
            }
            return OkGetMore(items = items, hasMore = hasMore, total = total)
        }
    }
}

data class OkSearch(val titles: List<OkTitle> = emptyList()) {
    companion object {
        fun decode(bytes: ByteArray): OkSearch {
            val titles = mutableListOf<OkTitle>()
            protoFields(bytes) { tag, r ->
                when (tag) {
                    1 -> titles.add(OkTitle.decode(r.readBytes()))
                    else -> return@protoFields false
                }
                true
            }
            return OkSearch(titles)
        }
    }
}

data class OkDetail(
    val countries: List<Int> = emptyList(),
    val languages: List<Int> = emptyList(),
    val genres: List<Int> = emptyList(),
    val runtime: Int = 0,
    val airDay: Int = 0,
    val creators: List<OkNamed> = emptyList(),
    val directors: List<OkNamed> = emptyList(),
    val people: List<OkNamed> = emptyList(),
    val recommended: List<OkNamed> = emptyList(),
    val networks: List<OkNamed> = emptyList(),
    val comment: String = "",
    val mustSee: Boolean = false,
    val status: Int = 0,
    val trailer: String = "",
) {
    companion object {
        fun decode(bytes: ByteArray): OkDetail {
            var out = OkDetail()
            val countries = mutableListOf<Int>()
            val languages = mutableListOf<Int>()
            val genres = mutableListOf<Int>()
            val creators = mutableListOf<OkNamed>()
            val directors = mutableListOf<OkNamed>()
            val people = mutableListOf<OkNamed>()
            val recommended = mutableListOf<OkNamed>()
            val networks = mutableListOf<OkNamed>()
            protoFields(bytes) { tag, r ->
                when (tag) {
                    1 -> r.forEachInt { countries.add(it) }
                    2 -> r.forEachInt { languages.add(it) }
                    3 -> r.forEachInt { genres.add(it) }
                    5 -> out = out.copy(runtime = r.readInt())
                    6 -> networks.add(OkNamed.decode(r.readBytes()))
                    7 -> out = out.copy(airDay = r.readInt())
                    8 -> creators.add(OkNamed.decode(r.readBytes()))
                    9 -> directors.add(OkNamed.decode(r.readBytes()))
                    10 -> people.add(OkNamed.decode(r.readBytes()))
                    11 -> recommended.add(OkNamed.decode(r.readBytes()))
                    12 -> out = out.copy(comment = r.readString())
                    15 -> out = out.copy(mustSee = r.readBool())
                    16 -> out = out.copy(status = r.readInt())
                    18 -> out = out.copy(trailer = r.readString())
                    else -> return@protoFields false
                }
                true
            }
            return out.copy(
                countries = countries,
                languages = languages,
                genres = genres,
                creators = creators,
                directors = directors,
                people = people,
                recommended = recommended,
                networks = networks,
            )
        }
    }
}

data class OkFile(
    val id: Long = 0,
    val urn: String = "",
    val description: String = "",
    val title: List<String> = emptyList(),
    val season: String = "",
    val episode: String = "",
    val size: Int = 0,
    /** FileV2 tag 16 (verified in the reference APK model). */
    val isDub: Boolean = false,
    val downloadable: Boolean = false,
    val adaptive: Boolean = false,
    val softSub: Boolean = false,
    val extraInfo: List<String> = emptyList(),
    /** FileV2 tag 10: color/type indicator. Trailer groups use non-media colors. */
    val color: Int = 0,
    /** FileV2 tag 15: thumbnail sprite urn. */
    val vurn: String = "",
    /** FileV2 tag 14. Live trailers have this flag set. */
    val social: Boolean = false,
) {
    /** Social entries and external URLs are trailers, not playable media files. */
    val isTrailer: Boolean
        get() = social || OskolKhanProtocol.isExternalHttpUrl(urn)

    val label: String
        get() = title.firstOrNull { it.isNotBlank() }
            ?: description.takeIf { it.isNotBlank() }
            ?: buildString {
                if (season.isNotBlank()) append("فصل ").append(season)
                if (episode.isNotBlank()) {
                    if (isNotEmpty()) append(" ")
                    append("قسمت ").append(episode)
                }
            }.ifBlank { "پخش" }

    companion object {
        fun decode(bytes: ByteArray): OkFile {
            var out = OkFile()
            val title = mutableListOf<String>()
            val extra = mutableListOf<String>()
            protoFields(bytes) { tag, r ->
                when (tag) {
                    1 -> out = out.copy(id = r.readVarint())
                    2 -> out = out.copy(urn = r.readString())
                    3 -> out = out.copy(description = r.readString())
                    4 -> out = out.copy(adaptive = r.readBool())
                    6 -> out = out.copy(softSub = r.readBool())
                    7 -> out = out.copy(downloadable = r.readBool())
                    8 -> out = out.copy(season = r.readString())
                    9 -> out = out.copy(episode = r.readString())
                    10 -> out = out.copy(color = r.readInt())
                    11 -> title.add(r.readString())
                    12 -> out = out.copy(size = r.readInt())
                    13 -> extra.add(r.readString())
                    14 -> out = out.copy(social = r.readBool())
                    15 -> out = out.copy(vurn = r.readString())
                    16 -> out = out.copy(isDub = r.readBool())
                    else -> return@protoFields false
                }
                true
            }
            return out.copy(title = title, extraInfo = extra)
        }
    }
}

data class OkGroup(
    val id: Long = 0,
    val title: List<String> = emptyList(),
    val description: String = "",
    val season: String = "",
    val color: Int = 0,
    val downloadable: Boolean = false,
    val files: List<OkFile> = emptyList(),
    val children: List<OkGroup> = emptyList(),
) {
    val allFiles: List<OkFile>
        get() = files + children.flatMap { it.allFiles }

    companion object {
        fun decode(bytes: ByteArray): OkGroup {
            var out = OkGroup()
            val title = mutableListOf<String>()
            val files = mutableListOf<OkFile>()
            val children = mutableListOf<OkGroup>()
            protoFields(bytes) { tag, r ->
                when (tag) {
                    // Live GetFilesV2 responses use tag 1 as the numeric group
                    // id. Older fixtures used it as a title string. Accept both
                    // by wire type so real responses never fail to parse.
                    1 -> when (r.lastWireType) {
                        0 -> out = out.copy(id = r.readVarint())
                        2 -> title.add(r.readString())
                        else -> return@protoFields false
                    }
                    2 -> children.add(decode(r.readBytes()))
                    3 -> files.add(OkFile.decode(r.readBytes()))
                    7 -> out = out.copy(description = r.readString())
                    10 -> out = out.copy(color = r.readInt())
                    14 -> out = out.copy(downloadable = r.readBool())
                    20 -> out = out.copy(season = r.readString())
                    else -> return@protoFields false
                }
                true
            }
            return out.copy(title = title, files = files, children = children)
        }
    }
}

data class OkFiles(
    val root: OkGroup? = null,
    val downloadable: Boolean = false,
    val banner: Boolean = false,
) {
    val allFiles: List<OkFile> get() = root?.allFiles.orEmpty()

    companion object {
        fun decode(bytes: ByteArray): OkFiles {
            var root: OkGroup? = null
            var downloadable = false
            var banner = false
            protoFields(bytes) { tag, r ->
                when (tag) {
                    1 -> root = OkGroup.decode(r.readBytes())
                    2 -> downloadable = r.readBool()
                    4 -> banner = r.readBool()
                    else -> return@protoFields false
                }
                true
            }
            return OkFiles(root, downloadable, banner)
        }
    }
}

data class OkTrack(
    val id: Long = 0,
    val fileId: Long = 0,
    val type: Int = 0,
    val langId: Int = 0,
    val title: String = "",
    val urn: String = "",
    val season: String = "",
    val episode: String = "",
    val delay: Int = 0,
    val timeLength: Int = 0,
) {
    companion object {
        fun decode(bytes: ByteArray): OkTrack {
            var out = OkTrack()
            protoFields(bytes) { tag, r ->
                when (tag) {
                    1 -> out = out.copy(id = r.readVarint())
                    2 -> out = out.copy(fileId = r.readVarint())
                    3 -> out = out.copy(type = r.readInt())
                    4 -> out = out.copy(langId = r.readInt())
                    6 -> out = out.copy(title = r.readString())
                    8 -> out = out.copy(urn = r.readString())
                    9 -> out = out.copy(delay = r.readInt())
                    15 -> out = out.copy(timeLength = r.readInt())
                    19 -> out = out.copy(season = r.readString())
                    20 -> out = out.copy(episode = r.readString())
                    else -> return@protoFields false
                }
                true
            }
            return out
        }
    }
}

data class OkTracks(val items: List<OkTrack> = emptyList()) {
    companion object {
        fun decode(bytes: ByteArray): OkTracks {
            val items = mutableListOf<OkTrack>()
            protoFields(bytes) { tag, r ->
                when (tag) {
                    1 -> items.add(OkTrack.decode(r.readBytes()))
                    else -> return@protoFields false
                }
                true
            }
            return OkTracks(items)
        }
    }
}

data class OkPreload(
    val revision: Int = 0,
    val genres: List<String> = emptyList(),
    val seriesStatus: List<String> = emptyList(),
    val contentRatingText: List<String> = emptyList(),
    val contentRatings: List<String> = emptyList(),
    val countries: List<String> = emptyList(),
    val languages: List<String> = emptyList(),
    val envs: String = "",
    val botUrl: String = "",
    val ns: String = "",
    val enableGuestLogin: Boolean = false,
    /** PreLoad tag 17 (Salt bytes XOR 0x45): suffix of local proxy link hosts. */
    val saltDomain: String = "",
) {
    companion object {
        fun decode(bytes: ByteArray): OkPreload {
            var out = OkPreload()
            val genres = mutableListOf<String>()
            val seriesStatus = mutableListOf<String>()
            val ratingText = mutableListOf<String>()
            val ratings = mutableListOf<String>()
            val countries = mutableListOf<String>()
            val languages = mutableListOf<String>()
            protoFields(bytes) { tag, r ->
                when (tag) {
                    1 -> out = out.copy(revision = r.readInt())
                    2 -> genres.add(r.readString())
                    3 -> seriesStatus.add(r.readString())
                    4 -> ratingText.add(r.readString())
                    5 -> ratings.add(r.readString())
                    6 -> countries.add(r.readString())
                    7 -> languages.add(r.readString())
                    14 -> out = out.copy(envs = r.readString())
                    15 -> out = out.copy(botUrl = r.readString())
                    17 -> if (r.lastWireType == 2) {
                        val salt = r.readBytes()
                        val domain = String(
                            ByteArray(salt.size) { index -> (salt[index].toInt() xor 0x45).toByte() },
                            Charsets.UTF_8,
                        )
                        out = out.copy(saltDomain = domain)
                    }
                    27 -> out = out.copy(ns = r.readString())
                    31 -> out = out.copy(enableGuestLogin = r.readBool())
                    else -> return@protoFields false
                }
                true
            }
            return out.copy(
                genres = genres,
                seriesStatus = seriesStatus,
                contentRatingText = ratingText,
                contentRatings = ratings,
                countries = countries,
                languages = languages,
            )
        }
    }
}
