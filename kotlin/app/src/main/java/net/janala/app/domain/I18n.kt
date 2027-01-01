// Bangla + English strings for the native UI. Mirrors apps/web/src/lib/i18n.ts for the main labels.
package net.janala.app.domain

object I18n {
    private val EN = mapOf(
        "home" to "Home", "search" to "Search", "live" to "Live TV", "downloads" to "Downloads",
        "settings" to "Settings", "myList" to "My list", "myVideos" to "My videos", "servers" to "Servers",
        "continue" to "Continue watching", "trending" to "Trending now", "added" to "Recently added",
        "play" to "Play", "resume" to "Resume", "trailer" to "Trailer", "seeAll" to "See all",
        "voice" to "Voice search", "noServers" to "No servers found yet. Add a server or wait for discovery.",
        "addServer" to "Add server", "scanning" to "Scanning servers", "discovering" to "Finding servers on your ISP",
        "searchHint" to "Movie, actor or director…", "all" to "All", "language" to "Language",
        "playerEngine" to "Player engine", "privacy" to "Privacy", "about" to "About",
        "update" to "Update", "checkUpdate" to "Check for update", "backup" to "Backup & restore",
        "clearCache" to "Clear image cache", "network" to "Network", "subtitles" to "Subtitles",
        "audio" to "Audio", "speed" to "Speed", "sleep" to "Sleep timer", "pip" to "Picture in picture",
        "openIn" to "Open in VLC / MX", "hideCam" to "Hide CAM prints", "favourites" to "Favourite servers",
        "quality" to "Quality", "episodes" to "Episodes", "files" to "Files", "size" to "Size",
        "downloaded" to "Downloaded", "download" to "Download", "working" to "working",
        "noChannels" to "No channels play on this connection yet", "serverFail" to "Server could not be reached",
        "cancel" to "Cancel", "ok" to "OK", "save" to "Save", "delete" to "Delete",
        "onboardingTitle" to "Every BDIX movie & live TV in one window",
        "onboardingText" to "Janala finds the servers your ISP can reach. Free, private, no ads.",
        "getStarted" to "Get started", "pause" to "Pause", "liveBadge" to "LIVE",
    )
    private val BN = mapOf(
        "home" to "হোম", "search" to "খুঁজুন", "live" to "লাইভ টিভি", "downloads" to "ডাউনলোড",
        "settings" to "সেটিংস", "myList" to "আমার তালিকা", "myVideos" to "আমার ভিডিও", "servers" to "সার্ভার",
        "continue" to "চালিয়ে দেখুন", "trending" to "এখন জনপ্রিয়", "added" to "নতুন যোগ হয়েছে",
        "play" to "চালান", "resume" to "আবার চালান", "trailer" to "ট্রেইলার", "seeAll" to "সব দেখুন",
        "voice" to "ভয়েস সার্চ", "noServers" to "এখনো কোনো সার্ভার পাওয়া যায়নি। সার্ভার যোগ করুন বা অপেক্ষা করুন।",
        "addServer" to "সার্ভার যোগ করুন", "scanning" to "সার্ভার স্ক্যান হচ্ছে",
        "discovering" to "আপনার ISP-তে সার্ভার খোঁজা হচ্ছে",
        "searchHint" to "মুভি, অভিনেতা বা পরিচালক লিখুন…", "all" to "সব", "language" to "ভাষা",
        "playerEngine" to "প্লেয়ার", "privacy" to "গোপনীয়তা", "about" to "পরিচিতি",
        "update" to "আপডেট", "checkUpdate" to "আপডেট খুঁজুন", "backup" to "ব্যাকআপ ও রিস্টোর",
        "clearCache" to "ছবির ক্যাশ মুছুন", "network" to "নেটওয়ার্ক", "subtitles" to "সাবটাইটেল",
        "audio" to "অডিও", "speed" to "গতি", "sleep" to "ঘুমের টাইমার", "pip" to "ছোট পর্দা",
        "openIn" to "VLC / MX-এ খুলুন", "hideCam" to "CAM কপি লুকান", "favourites" to "পছন্দের সার্ভার",
        "quality" to "মান", "episodes" to "পর্ব", "files" to "ফাইল", "size" to "আকার",
        "downloaded" to "ডাউনলোড হয়েছে", "download" to "ডাউনলোড", "working" to "কাজ করছে",
        "noChannels" to "এই ইন্টারনেটে এখনো কোনো চ্যানেল চলছে না", "serverFail" to "সার্ভারে পৌঁছানো যায়নি",
        "cancel" to "বাতিল", "ok" to "ঠিক আছে", "save" to "সংরক্ষণ", "delete" to "মুছুন",
        "onboardingTitle" to "সব BDIX মুভি আর লাইভ টিভি এক জানালায়",
        "onboardingText" to "আপনার ISP-তে যেসব সার্ভার কাজ করে জানালা নিজে খুঁজে নেয়। ফ্রি, ব্যক্তিগত, বিজ্ঞাপন নেই।",
        "getStarted" to "শুরু করুন", "pause" to "থামান", "liveBadge" to "লাইভ",
    )

    fun t(key: String, bn: Boolean): String = (if (bn) BN[key] ?: EN[key] else EN[key]) ?: key
}
