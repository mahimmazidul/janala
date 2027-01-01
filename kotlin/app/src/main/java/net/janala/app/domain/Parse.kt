// Port of packages/core/src/parse.ts: turns messy BDIX file / folder names into clean metadata.
package net.janala.app.domain

data class ParsedName(
    val title: String,
    val year: Int? = null,
    val quality: String? = null,
    val season: Int? = null,
    val episode: Int? = null,
    val isSeries: Boolean = false,
    val tags: List<String> = emptyList(),
)

private val QUALITY = Regex("""\b(2160p|4k|uhd|1080p|720p|576p|480p|360p)\b""", RegexOption.IGNORE_CASE)
private val NOISE = Regex(
    """\b(bluray|blu-ray|brrip|bdrip|web-?dl|web-?rip|webrip|hdrip|dvdrip|dvdscr|hdtv|hdcam|cam-?rip|camrip|hdts|predvd|amzn|nf|dsnp|hmax|zee5|hotstar|x264|x265|h\.?264|h\.?265|hevc|avc|10bit|8bit|aac|ac3|eac3|ddp?\d?\.?\d?|dts|atmos|esub|msub|subs?|dual[ .-]?audio|multi[ .-]?audio|hindi|english|bangla|bengali|tamil|telugu|korean|org|uncut|extended|remastered|proper|repack|completed?|tv[ .-]?series|tv[ .-]?mini[ .-]?series|web[ .-]?series)\b""",
    RegexOption.IGNORE_CASE,
)
private val CAM_NAME = Regex(
    """\b((hd|hq)[ -]?cam|cam[ -]?rip|hd[ -]?t[sc]|telesync|predvd|(2160|1080|720|480)p (hindi |bangla |english )?cam)\b""",
    RegexOption.IGNORE_CASE,
)
private val EXT = Regex("""\.(mkv|mp4|m4v|avi|mov|wmv|webm|ts|m2ts|mpg|mpeg|flv|3gp)$""", RegexOption.IGNORE_CASE)
private val SEASON_EPISODE = Regex("""\bS(\d{1,2})[ ._-]?E(\d{1,3})\b|\b(\d{1,2})x(\d{2,3})\b""", RegexOption.IGNORE_CASE)
private val SEASON_ONLY = Regex("""\bSeason[ ._-]?(\d{1,2})\b|\bS(\d{1,2})\b(?![ ._-]?E)""", RegexOption.IGNORE_CASE)
private val EPISODE_ONLY = Regex("""\b(?:Episode|Ep|E)[ ._-]?(\d{1,3})\b""", RegexOption.IGNORE_CASE)
private val YEAR_PAREN = Regex("""[(\[]\s*(?:TV (?:Mini )?Series\s*)?((?:19|20)\d{2})\s*(?:[–-]\s*(?:(?:19|20)\d{2})?\s*)?[)\]]""", RegexOption.IGNORE_CASE)
private val YEAR_FREE = Regex("""(?:^|[\s._-])((?:19|20)\d{2})(?=$|[\s._)\]-])""")
private val LANGS = mapOf(
    "hindi" to "Hindi", "english" to "English", "bangla" to "Bangla", "bengali" to "Bangla",
    "tamil" to "Tamil", "telugu" to "Telugu", "korean" to "Korean", "japanese" to "Japanese",
    "chinese" to "Chinese", "malayalam" to "Malayalam", "kannada" to "Kannada",
)
private val SERIES_HINT = Regex("""\b(tv[ .-]?series|tv[ .-]?mini[ .-]?series|web[ .-]?series|season)\b""", RegexOption.IGNORE_CASE)

private val CATEGORY_RULES: List<Pair<Regex, String>> = listOf(
    Regex("""\b(anime)\b""", RegexOption.IGNORE_CASE) to "Anime",
    Regex("""\b(animation|animated|cartoon|kids|kidz)\b""", RegexOption.IGNORE_CASE) to "Animation",
    Regex("""\b(documentar(y|ies)|documentry)\b""", RegexOption.IGNORE_CASE) to "Documentary",
    Regex("""\b(wwe|aew|wrestling|ufc)\b""", RegexOption.IGNORE_CASE) to "Wrestling",
    Regex("""\b(award|tv shows?|reality)\b""", RegexOption.IGNORE_CASE) to "TV Shows",
    Regex("""\b(kolkata|bangla|bengali|bangladeshi|indian bangla)\b""", RegexOption.IGNORE_CASE) to "Bangla",
    Regex("""\b(hindi|bollywood)\b""", RegexOption.IGNORE_CASE) to "Hindi",
    Regex("""\b(south|tamil|telugu|malayalam|kannada)\b""", RegexOption.IGNORE_CASE) to "South Indian",
    Regex("""\b(korean|k-?drama)\b""", RegexOption.IGNORE_CASE) to "Korean",
    Regex("""\b(chinese|japanese|turkish|turkey|indonesian|foreign|other|italy|pakistani|punjabi)\b""", RegexOption.IGNORE_CASE) to "Foreign",
    Regex("""\b(english|hollywood)\b""", RegexOption.IGNORE_CASE) to "English",
    Regex("""\b(dual audio|dubbed)\b""", RegexOption.IGNORE_CASE) to "Dual Audio",
    Regex("""\b(4k|2160p|uhd)\b""", RegexOption.IGNORE_CASE) to "4K",
    Regex("""\b(3d)\b""", RegexOption.IGNORE_CASE) to "3D",
    Regex("""\b(imdb[ ._-]*top|top[ ._-]*250)\b""", RegexOption.IGNORE_CASE) to "IMDb Top",
)

private val GROUPING_FOLDER = Regex("""^\(?\s*(19|20)\d{2}\s*\)?\s*(1080p|720p|480p|2160p|4k)?\s*(&\s*before|and\s*before)?$""", RegexOption.IGNORE_CASE)
private val YEAR_RANGE = Regex("""^(19|20)\d{2}\s*[-–]\s*(19|20)\d{2}$""")
private val SEASON_FOLDER = Regex("""^(season|s)\s*\d{1,2}$""", RegexOption.IGNORE_CASE)
private val SINGLE_CHAR = Regex("""^[a-z0-9]$""", RegexOption.IGNORE_CASE)
private val LETTER_RANGE = Regex("""^(#|0-9|a-z|[a-z]\s*-\s*[a-z])$""", RegexOption.IGNORE_CASE)
private val QUALITY_FOLDER = Regex("""^(1080p|720p|480p|2160p|4k|hd|uhd|full ?hd)$""", RegexOption.IGNORE_CASE)
private val JUNK_1 = Regex("""^(pc |android |console |computer |kids |racing |strategy )?(games?|softwares?|apps?|applications?)$""", RegexOption.IGNORE_CASE)
private val JUNK_2 = Regex(
    """^(e-?books?|comics?|tutorials?|tutorials? (&|and) training|training|music|audiophile music|drivers?|os|windows|linux|mac ?os|smart ?phone|z?pending|_h5ai|cgi-bin|node_modules|vendor|assets|css|js|wp-content|wp-includes|\.git|icons?|lost\+found|subtitles?|islamic content)$""",
    RegexOption.IGNORE_CASE,
)
private val JUNK_3 = Regex("""\b(software|e-?books?)\b""", RegexOption.IGNORE_CASE)
private val SERIES_CONTAINER = Regex("""\b(tv|web)[ &-]*(series|shows?)\b|\bseries\b|\bserials?\b|\bseason\b|\bdrama\b|\banime & cartoon tv\b""", RegexOption.IGNORE_CASE)
private val DIACRITICS = Regex("""[\u0300-\u036f]""")
private val NON_KEY = Regex("""[^a-z0-9\u0980-\u09ff]+""")

fun isCamName(raw: String): Boolean {
    val s = if (raw.contains('%')) runCatching { java.net.URLDecoder.decode(raw, "UTF-8") }.getOrDefault(raw.replace(Regex("""%[0-9a-f]{2}""", RegexOption.IGNORE_CASE), " ")) else raw
    return CAM_NAME.containsMatchIn(s.replace(Regex("""[._+]"""), " "))
}

fun isCamItem(title: String, ref: String, tags: List<String> = emptyList()): Boolean =
    tags.contains("CAM") || isCamName(title) || isCamName(ref)

fun parseName(rawInput: String): ParsedName {
    var s = rawInput.trimEnd('/', ' ')
    s = EXT.replace(s, "")
    val tags = LinkedHashSet<String>()
    if (Regex("""dual[ .-]?audio""", RegexOption.IGNORE_CASE).containsMatchIn(s)) tags.add("Dual Audio")
    if (Regex("""\b(hevc|x265|h\.?265)\b""", RegexOption.IGNORE_CASE).containsMatchIn(s)) tags.add("HEVC")
    if (Regex("""\b(cam-?rip|hdcam|hdts|camrip|predvd)\b""", RegexOption.IGNORE_CASE).containsMatchIn(s)) tags.add("CAM")
    for ((k, v) in LANGS) if (Regex("""\b$k\b""", RegexOption.IGNORE_CASE).containsMatchIn(s)) tags.add(v)

    val q = QUALITY.find(s)?.value?.lowercase()
    val quality = when (q) {
        "4k", "uhd" -> "2160p"
        else -> q
    }

    var season: Int? = null
    var episode: Int? = null
    val se = SEASON_EPISODE.find(s)
    if (se != null) {
        season = (se.groupValues[1].ifEmpty { se.groupValues[3] }).toIntOrNull()
        episode = (se.groupValues[2].ifEmpty { se.groupValues[4] }).toIntOrNull()
    } else {
        season = SEASON_ONLY.find(s)?.let { it.groupValues[1].ifEmpty { it.groupValues[2] }.toIntOrNull() }
        episode = EPISODE_ONLY.find(s)?.groupValues?.get(1)?.toIntOrNull()
    }
    val isSeries = season != null || SERIES_HINT.containsMatchIn(s)

    val yParen = YEAR_PAREN.find(s)
    val yFree = YEAR_FREE.findAll(s).map { it.groupValues[1].toIntOrNull() }.toList()
    val year = yParen?.groupValues?.get(1)?.toIntOrNull() ?: yFree.lastOrNull()

    var cut = s.length
    val markers = listOfNotNull(
        yParen?.range?.first,
        year?.let { Regex("""(?:^|[\s._-])\(?$it\b""").find(s)?.range?.first },
        QUALITY.find(s)?.range?.first,
        Regex("""\bS\d{1,2}[ ._-]?E\d{1,3}\b""", RegexOption.IGNORE_CASE).find(s)?.range?.first,
        Regex("""\bSeason[ ._-]?\d""", RegexOption.IGNORE_CASE).find(s)?.range?.first,
        s.indexOf('[').takeIf { it >= 0 },
        Regex("""\((?:TV|Web)\b""", RegexOption.IGNORE_CASE).find(s)?.range?.first,
    )
    for (m in markers) if (m > 0 && m < cut) cut = m
    var title = s.substring(0, cut)
        .replace(Regex("""[._]+"""), " ")
        .let { NOISE.replace(it, " ") }
        .replace(Regex("""[({\[]\s*[)\]}]"""), " ")
        .replace(Regex("""\s*-\s*$"""), "")
        .replace(Regex("""\s{2,}"""), " ")
        .trim()
    title = title.replace(Regex("""(\w)-([A-Z])"""), "$1: $2")
    if (title.isEmpty()) title = s.replace(Regex("""[._]+"""), " ").trim()
    return ParsedName(title, year, quality, season, episode, isSeries, tags.toList())
}

/** Normalised key used to merge the same title across servers. */
fun titleKey(title: String, year: Int?, type: String): String {
    val t = NON_KEY.replace(
        DIACRITICS.replace(title.lowercase().replace('&', ' '), "").replace(Regex("""\b(the|a|an)\b"""), " "),
        "",
    )
    return "$type:$t:${year ?: ""}"
}

fun isGroupingFolder(name: String): Boolean {
    val n = name.trim()
    return GROUPING_FOLDER.matches(n) || YEAR_RANGE.matches(n) || SEASON_FOLDER.matches(n) ||
        SINGLE_CHAR.matches(n) || LETTER_RANGE.matches(n) || QUALITY_FOLDER.matches(n)
}

fun isJunkFolder(name: String): Boolean {
    val n = name.trim()
    return JUNK_1.matches(n) || JUNK_2.matches(n) || JUNK_3.containsMatchIn(n)
}

fun categorize(vararg texts: String?): List<String> {
    val joined = texts.filterNotNull().joinToString(" / ")
    return CATEGORY_RULES.filter { it.first.containsMatchIn(joined) }.map { it.second }.distinct()
}

fun looksLikeSeriesContainer(path: String): Boolean = SERIES_CONTAINER.containsMatchIn(path)
