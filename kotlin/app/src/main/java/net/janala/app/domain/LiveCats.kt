// Live TV category rules. Port of apps/web/src/features/live_tv/domain/liveCats.ts.
// A channel can appear in two tabs (e.g. Somoy TV → Bangladesh + Bangla News).
package net.janala.app.domain

data class LiveCat(val id: String, val en: String, val bn: String)

val LIVE_CATS = listOf(
    LiveCat("Bangladesh", "Bangladesh", "বাংলাদেশ"),
    LiveCat("Bangla News", "Bangla News", "বাংলা খবর"),
    LiveCat("India Bangla", "India Bangla", "ভারতীয় বাংলা"),
    LiveCat("Sports", "Sports", "খেলা"),
    LiveCat("Kids", "Kids", "কিডস"),
    LiveCat("Bangla Movies", "Bangla Movies", "বাংলা মুভি"),
    LiveCat("Hindi Movies", "Hindi Movies", "হিন্দি মুভি"),
    LiveCat("English Movies", "English Movies", "ইংরেজি মুভি"),
    LiveCat("Hindi / India", "Hindi / India", "হিন্দি / ইন্ডিয়া"),
    LiveCat("English", "English", "ইংরেজি"),
    LiveCat("Music", "Music", "গান"),
    LiveCat("Islamic", "Islamic", "ইসলামিক"),
    LiveCat("Religious", "Religious", "ধর্মীয়"),
    LiveCat("News", "World News", "বিশ্বের খবর"),
    LiveCat("Documentary", "Documentary", "ডকুমেন্টারি"),
    LiveCat("Entertainment", "Entertainment", "বিনোদন"),
    LiveCat("Other", "Other", "অন্যান্য"),
)

fun liveCatRank(id: String): Int = LIVE_CATS.indexOfFirst { it.id == id }.let { if (it < 0) 50 else it }
fun liveCatLabel(id: String, bn: Boolean): String = LIVE_CATS.firstOrNull { it.id == id }?.let { if (bn) it.bn else it.en } ?: id

private fun names(s: String): Set<String> = s.split(',').map { it.trim() }.filter { it.isNotEmpty() }.toSet()

private val BD_NAMES = names(
    "btv,btv world,btv news,btv chattogram,sangsad,atn bangla,atn news,channel i,ntv,rtv,boishakhi,banglavision,ekushey,etv,desh,mohona," +
        "maasranga,gazi,gtv,somoy,somoy news,independent,channel 71,ekattor,jamuna,deepto,bijoy,nagorik,news24,news 24,asian,sa,channel 9," +
        "my,dbc,dbc news,bangla,global,ananda,t sports,duronto,channel 24,channel s,ekhon,ekotar,green,deshi,channel 1,channel one,ena," +
        "iqra bangla,peace tv bangla,madani bangla,banglavision news,alpona,duronto kids,ntv europe,atn music,channel s uk,deshebideshe,doyel,jonmobhumi,probashi news," +
        "ayna,b24c,bangla21,bangla europe,bayanno,channel 52,52 channel,boishakhi plus,btv national,btv chittagong,btv chottogram,btv ctg," +
        "bangladesh television,bangladesh television ctg,channel 1 news,channel a1,channel t1,cnn bangla,e ten,falguni,gaan bangla," +
        "global television,hernet,jago news 24,jagoroni,matribhumi,movie bangla,nan,news 21,news 21 bangla,nexus,nokshi,panvision," +
        "qtv bangla,rajdhani,rtv music,rupashi bangla,rupshi bangla,varendra,vokta,satv,ekushe,ekusey,shomoy,bangla vision," +
        "probashi,nrb,cbn usa,dtv usa,thikana,tbn24,ibtv usa,canbangla,cb24tv,jhankar,millennium usa,deshe bideshe,jumuna,somoi,anando,dipto,atn uk"
)
private val BD_BY_LABEL = names("n,g,r,71,me,star news,voice,mc,channel 16,channel europe,ion,nandan,time television")
private val IN_NAMES = names(
    "star jalsha,star jalsha movies,jalsha movies,zee bangla,zee bangla cinema,zee bangla sonar,colors bangla,colors bangla cinema," +
        "sony aath,sun bangla,enterr10 bangla,aakash aath,akash aath,ruposhi bangla,abp ananda,zee 24 ghanta,24 ghanta,news18 bangla," +
        "news 18 bangla,republic bangla,tv9 bangla,r plus,kolkata,calcutta news,dd bangla,sangeet bangla,khushboo bangla," +
        "aakaash aath,cine jomjomat,dd tripura,headlines tripura,akd calcutta news,ctvn akd plus,ananda barta,bhi channel,onkar news," +
        "zillarbarta news,zb bhakti,zb cartoon,zb cinema,zb music,jtbs classic,dhoom music,r plus gold,sristi,jolsha movies," +
        "enter 10 bangla,enter10 bangla,enterr 10 bangla,enterr 10,enter 10,rupasi bangla,akash aat,aakash aat,akash bangla,aakash bangla," +
        "aakaash bangla,rongeen,sananda,sanonda,bangla plus,bangla jago,ktv bangla,news live bangla,nk bangla,orange bangla,sonar bangla," +
        "u bangla,raatdin bangla,akhon kolkata,akhon kolkata plus,amar bangla,aamar bangla,aamar bangla digital,amar digital,mon bangla," +
        "b prime bangla,shree bangla,stv bangla,6 bangla,boogle bangla,bangla hunt,bangla talkies,bangla bhakti,bangla dhum," +
        "newstime bangla,news time bangla,rctv sangbad,ak bangla 24x7,srk,rana cables,balurghat,channel dinraat,kolkata news," +
        "music fatafati,samay kolkata,news bartaman 24x7,bhoomi 24x7,star ananda,dhoom music bangla,svf music,r plus news"
)
private val NEWS_NAMES = names(
    "btv news,atn news,somoy,somoy news,independent,channel 71,ekattor,jamuna,news24,news 24,dbc,dbc news,channel 24,ekhon,banglavision news," +
        "shomoy,somoi,jumuna,71,bangla jago,akhon kolkata,nk bangla,raatdin bangla,rctv sangbad,ak bangla 24x7,abp ananda,zee 24 ghanta," +
        "24 ghanta,kolkata,calcutta news,r plus,republic bangla,tv9 bangla"
)
private val SHARED_NAMES = names(
    "ntv,rtv,etv,gtv,sa,my,asian,global,green,desh,ena,independent,news24,news 24,channel 1,channel one,channel 9,channel s,ananda,bijoy,r plus,alpona"
)
private val IN_BY_ID = names("friends,globe,zodiak,tara,high news,maya,channel vision")
private val VAGUE = setOf("", "Entertainment", "English", "Hindi / India")

private val BANGLA_WORD = Regex("""bangla|bengali|kolkata|dhaka|[\u0980-\u09ff]""", RegexOption.IGNORE_CASE)
private val TAGGED = Regex("""\((\d{3,4}p|\d{3,4}i)\)|\[(geo-blocked|not 24/7)\]""", RegexOption.IGNORE_CASE)
private val FOREIGN = Regex(
    """(^|[^a-z])(austria|osterreich|österreich|germany|deutschland|switzerland|netherlands|belgium|france|spain|portugal|italy|greece|cyprus|turkey|turkiye|türkiye|russia|ukraine|belarus|poland|romania|moldova|bulgaria|serbia|croatia|slovenia|slovakia|czechia|czech|hungary|bosnia|kosovo|albania|macedonia|montenegro|kazakhstan|azerbaijan|georgia|armenia|mongolia|china|taiwan|hong kong|japan|korea|vietnam|thailand|indonesia|philippines|nepal|sri lanka|pakistan|iran|iraq|egypt|algeria|morocco|tunisia|nigeria|ghana|kenya|uganda|tanzania|rwanda|south africa|brazil|argentina|chile|peru|bolivia|colombia|ecuador|venezuela|mexico|panama|costa rica|guatemala|honduras|dominican|australia|newfoundland|cambodia|maldives|canada|n-tv)([^a-z]|$)""",
    RegexOption.IGNORE_CASE,
)
private val INDIAN = Regex(
    """(^|[^a-z])(india|indian|kolkata|calcutta|west bengal|tripura|assam|jalsha|zee|star|sony|colors|sun bangla|news live|a?akash|ruposhi|abp|24 ghanta|news ?18|dd|sangeet|khushboo|r plus|enterr ?10|tv ?9|republic|nick|sonic|pogo|disney|discovery|nat ?geo|history|cartoon network|travel ?xp|animal planet|tlc)([^a-z]|$)""",
    RegexOption.IGNORE_CASE,
)
private val BRANDS: List<Pair<String, Regex>> = listOf(
    "Islamic" to Regex("""(^|[^a-z0-9])(quran|qur'an|makkah|mecca|madinah?|madani|islam|islamic|peace tv|iqra|sunnah|qtv|azan|deen)([^a-z0-9]|$)""", RegexOption.IGNORE_CASE),
    "Sports" to Regex("""(^|[^a-z0-9])(star sports|sony sports|sony ten|ten [1-5]|eurosport|espn|willow|wwe|bein|t sports|ptv sports)([^a-z0-9]|$)""", RegexOption.IGNORE_CASE),
    "Kids" to Regex("""(^|[^a-z0-9])(cartoon network|discovery kids|nick|nickelodeon|nick jr|sonic|pogo|disney (channel|junior|jr|xd|international)|hungama|cbeebies|boomerang|baby ?tv)([^a-z0-9]|$)""", RegexOption.IGNORE_CASE),
    "Documentary" to Regex("""(^|[^a-z0-9])(discovery|nat ?geo|national geographic|animal planet|history ?tv ?18|tlc|bbc earth|love nature|travel ?xp|food ?xp|food food|fox life)([^a-z0-9]|$)""", RegexOption.IGNORE_CASE),
    "Movies" to Regex("""(^|[^a-z0-9])(star gold|star movies|sony max|sony pix|zee cinema|zee action|zee bollywood|zee classic|colors cineplex|and pictures|hbo|b4u movies|movies now|mnx|mn movies|romedy now|gold ?mines?|sony wah|utv (action|movies)|(&|and) ?pictur(e|s|es)|zee boll?ywood|movieplex|b4u kadak)([^a-z0-9]|$)""", RegexOption.IGNORE_CASE),
    "Music" to Regex("""(^|[^a-z0-9])(mtv|9xm|9x jalwa|b4u music|zee music|mastii|vh1)([^a-z0-9]|$)""", RegexOption.IGNORE_CASE),
    "News" to Regex("""(^|[^a-z0-9])(aaj ?tak|ndtv|cnn|cnbc|al ?jazeera|republic|wion|times now|france 24|trt world|bbc (world|news)|abp news|zee news)([^a-z0-9]|$)""", RegexOption.IGNORE_CASE),
    "Hindi / India" to Regex("""(^|[^a-z0-9])(star plus|star bharat|star utsav|sony (tv|sab|pal|entertainment)|zee tv|zee anmol|and tv|dangal|shemaroo tv|big magic)([^a-z0-9]|$)""", RegexOption.IGNORE_CASE),
)
private val BY_NAME: List<Pair<String, Regex>> = listOf(
    "Sports" to Regex("""(^|[^a-z])(sports?|cricket|football|sony ten|ten [1-5]|eurosport|espn|willow|wwe|bein|laliga|nba|fifa)([^a-z]|$)""", RegexOption.IGNORE_CASE),
    "Kids" to Regex("""(^|[^a-z])(kids?|cartoons?|cartoon network|nick|nickelodeon|sonic|pogo|disney|hungama|baby ?tv|cbeebies|junior|boomerang|toons?|duronto|tom (and|&) jerry|ben 10|dorae?mon|motu patlu|shin ?chan|oggy|ninja hattori|pokemon|scooby|looney tunes|mr\.? ?bean|gopal bh?ar|thakumar jhuli|nut boltu|nonta fonta|bantul|tenida|lullu bhuter)([^a-z]|$)""", RegexOption.IGNORE_CASE),
    "Music" to Regex("""(^|[^a-z])(music|mtv|9x ?m|9x jalwa|zoom|mastii|vh1|sangeet)([^a-z]|$)""", RegexOption.IGNORE_CASE),
    "Documentary" to Regex("""(^|[^a-z])(discovery|nat ?geo|national geographic|animal planet|history|tlc|bbc earth|love nature|science|travel ?xp|travel)([^a-z]|$)""", RegexOption.IGNORE_CASE),
    "Movies" to Regex("""(^|[^a-z])(movies?|cinema|cineplex|films?|hbo|star gold|sony max|sony pix|and pictures|b4u|mnx|romedy|flix|axn)([^a-z]|$)""", RegexOption.IGNORE_CASE),
    "News" to Regex("""(^|[^a-z])(news|aaj ?tak|ndtv|cnn|cnbc|bbc world|al ?jazeera|republic|dw|france 24|trt world|bloomberg|wion|times now|news ?18)([^a-z]|$)""", RegexOption.IGNORE_CASE),
    "Hindi / India" to Regex("""(^|[^a-z])(star plus|star bharat|star utsav|sony (tv|sab|pal|entertainment)|sony sab|zee tv|zee anmol|colors|and tv|dangal|shemaroo|big magic)([^a-z]|$)""", RegexOption.IGNORE_CASE),
)
private val HINDI_MOVIES = Regex("""(^|[^a-z0-9])(hindi|boll?ywood|bollygold|star gold|star utsav movies|sony (max ?2?|wah)|zee (cinema|action|classic)|anmol cinema|(&|and) ?pictur(e|s|es)|b4u|(colors|rishtey) cineplex|gold ?mines?|utv (action|movies)|all time movies|manoranjan|movieplex|dhinchaak|shubh cinema)([^a-z0-9]|$)""", RegexOption.IGNORE_CASE)
private val OTHER_INDIAN = Regex("""(^|[^a-z])(tamil|telugu|malayalam|kannada|marathi|bhojpuri|gujarati|punjabi|odia|urdu)([^a-z]|$)""", RegexOption.IGNORE_CASE)
private val ENGLISH = Regex("""(^|[^a-z0-9])(english|hbo|axn|amc|epix|hollywood|cinemax|star movies|star world|sony pix|movies now|mnx|mn movies|romedy now|zee cafe|colors infinity|comedy central|warner|fx|fox (movies|life|crime|news)|paramount|hallmark|starz|syfy|red ?bull|discovery|nat ?geo|national geographic|animal planet|tlc|love nature|bbc|cnn|cnbc|msnbc|sky news|al ?jazeera|bloomberg|euronews|france 24|dw|trt world|wion|cgtn|nhk world|abc news|cbs news|nbc news|ndtv 24x7|times now|vh1)([^a-z0-9]|$)""", RegexOption.IGNORE_CASE)
private val NOT_ENGLISH = Regex("""(^|[^a-z])(bangla|hindi|tamil|telugu|malayalam|kannada|marathi|gujarati|punjabi|urdu|arab|arabic|turk|t[uü]rk|brasil|deutsch|fran[cç]ais|espa[nñ]ol|latino|russian|indonesia|portugu[eê]s|italia|polska)([^a-z]|$)""", RegexOption.IGNORE_CASE)
private val PLAIN_PREFIX = Regex("""^\s*\d{2,3}\s*\.\s*|^\s*[A-Z]{2,5}\s*\|\s*""")
private val LIVE_KEY_NOISE = Regex("""\b(hd|fhd|uhd|sd|4k|live|bd|backup|server|ch\d*|tv)\b""")

fun liveKey(name: String): String = LIVE_KEY_NOISE.replace(
    Regex("""[^a-z0-9]+""").replace(Regex("""\([^)]*\)|\[[^\]]*\]""").replace(name.lowercase(), " "), " "),
    " ",
).trim().replace(Regex("""\s+"""), " ")

private fun idCountry(id: String?, name: String): String {
    if (id.isNullOrEmpty() || id == name) return ""
    val cc = Regex("""^[^\s.]+\.([a-z]{2})(@[^@]*)?$""").find(id)?.groupValues?.get(1) ?: ""
    return if (cc in setOf("tv", "hd", "sd", "fm", "io", "co")) "" else cc
}

private fun fromLabel(raw: String): String {
    val l = raw.lowercase()
    return when {
        Regex("sport|cricket|football").containsMatchIn(l) -> "Sports"
        Regex("news|business|weather").containsMatchIn(l) -> "News"
        Regex("movie|cinema|film").containsMatchIn(l) -> "Movies"
        Regex("kid|cartoon|anim").containsMatchIn(l) -> "Kids"
        Regex("hindi|india|bollywood").containsMatchIn(l) -> "Hindi / India"
        Regex("english|hollywood").containsMatchIn(l) -> "English"
        l.contains("music") -> "Music"
        Regex("docu|science|nature|history|travel|educat|outdoor").containsMatchIn(l) -> "Documentary"
        Regex("islam|quran").containsMatchIn(l) -> "Islamic"
        Regex("relig|devotion|bhakti").containsMatchIn(l) -> "Religious"
        Regex("entertain|general|drama|lifestyle|comedy|cultur|family|series|classic|cooking").containsMatchIn(l) -> "Entertainment"
        else -> ""
    }
}

private fun regionOf(raw: String, name: String, id: String?): Int {
    val key = liveKey(name)
    val cc = idCountry(id, name)
    if (cc == "bd") return 2
    val label = raw.trim().lowercase()
    val banglaLabel = Regex("bangla|bengali|kolkata").containsMatchIn(label) || label == "bd"
    val inBangla = IN_NAMES.contains(key) || ((cc == "in" || banglaLabel) && IN_BY_ID.contains(key))
    val bd = !inBangla && (BD_NAMES.contains(key) || (banglaLabel && BD_BY_LABEL.contains(key)))
    val indianLabel = Regex("kolkata|india|west bengal").containsMatchIn(label)
    if (!BANGLA_WORD.containsMatchIn(name)) {
        if (FOREIGN.containsMatchIn(name) || (cc.isNotEmpty() && cc !in setOf("in", "uk", "us", "ca", "au"))) return 0
        if (bd && cc == "in") return 0
        if (bd && !banglaLabel && SHARED_NAMES.contains(key) && (indianLabel || label.contains("hindi"))) return 0
        if (!inBangla && !bd) return if (banglaLabel && (indianLabel || cc == "in") && fromLabel(label) != "Sports" && !TAGGED.containsMatchIn(name)) 1 else 0
        val sure = cc == "in" || (cc == "uk" && key == "channel s")
        if (!banglaLabel && !sure && SHARED_NAMES.contains(key) && TAGGED.containsMatchIn(name)) return 0
    }
    if (cc == "in" || inBangla) return 1
    if (bd) return 2
    return if (INDIAN.containsMatchIn(name) || indianLabel) 1 else 2
}

private fun isEnglish(raw: String, type: String, name: String, id: String?): Boolean {
    if (Regex("""(^|[^a-z])english([^a-z]|$)""", RegexOption.IGNORE_CASE).containsMatchIn(name)) return true
    if (type == "Islamic" || type == "Religious" || NOT_ENGLISH.containsMatchIn(name) || FOREIGN.containsMatchIn(name)) return false
    if (Regex("english|hollywood", RegexOption.IGNORE_CASE).containsMatchIn(raw)) return true
    if (type == "Sports") return false
    val cc = idCountry(id, name)
    return (cc.isEmpty() || cc in setOf("in", "qa", "sg", "us", "uk", "ca", "au", "nz", "ie")) && ENGLISH.containsMatchIn(name)
}

private fun movieCat(raw: String, name: String, english: Boolean): String {
    if (Regex("bangla|bengali", RegexOption.IGNORE_CASE).containsMatchIn(raw) && !TAGGED.containsMatchIn(name) &&
        !FOREIGN.containsMatchIn(name) && !Regex("hindi", RegexOption.IGNORE_CASE).containsMatchIn(name)) return "Bangla Movies"
    if (!OTHER_INDIAN.containsMatchIn(name) && (HINDI_MOVIES.containsMatchIn(name) ||
                (Regex("hindi|bollywood", RegexOption.IGNORE_CASE).containsMatchIn(raw) && !english))) return "Hindi Movies"
    return if (english) "English Movies" else "Entertainment"
}

data class LiveInfo(val region: Int, val cats: List<String>)

private val memo = LruCache<String, LiveInfo>(20_000)

fun liveInfo(category: String?, fullName: String, id: String? = null): LiveInfo {
    val k = "${category ?: ""}\n$fullName\n${id ?: ""}"
    memo.get(k)?.let { return it }
    val name = PLAIN_PREFIX.replace(fullName, "")
    val cid = if (id == fullName) null else id
    val region = regionOf(category ?: "", name, cid)
    var type = fromLabel(category ?: "")
    val brand = BRANDS.firstOrNull { it.second.containsMatchIn(name) }?.first
    if (region != 0 && NEWS_NAMES.contains(liveKey(name))) type = "News"
    else if (brand != null) type = brand
    else if (type in VAGUE) type = BY_NAME.firstOrNull { it.second.containsMatchIn(name) }?.first ?: type
    if (region == 0 && (type.isEmpty() || type == "Entertainment") && idCountry(cid, name) == "in") type = "Hindi / India"
    val cats = if (region == 0) {
        val english = isEnglish(category ?: "", type, name, cid)
        if (type == "Movies") type = movieCat(category ?: "", name, english)
        if (!english || type == "Hindi Movies" || type == "Bangla Movies") listOf(type.ifEmpty { "Other" })
        else if (type.isEmpty() || type == "English" || type == "Hindi / India") listOf("English")
        else listOf(type, "English")
    } else {
        val home = if (region == 2) "Bangladesh" else "India Bangla"
        if (type in VAGUE) listOf(home)
        else listOf(home, when (type) {
            "News" -> "Bangla News"
            "Movies" -> "Bangla Movies"
            else -> type
        })
    }
    val info = LiveInfo(region, cats)
    memo.put(k, info)
    return info
}

fun isLiveHidden(cats: List<String>, hidden: Set<String>): Boolean = cats.all { hidden.contains(it) }
