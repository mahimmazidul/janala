// Shared data models for the native Kotlin Janala app.
// Most fields mirror packages/core/src/types.ts so cached data and server responses stay compatible.
package net.janala.app.data

import kotlinx.serialization.Serializable

@Serializable
enum class ServerKind { H5AI, AUTOINDEX, EMBY, JELLYFIN, LIVETV, M3U, CMS, FLIXHUB, SOFTIN, PORTAL }

@Serializable
data class ServerSecret(
    val session: String? = null,
    val username: String? = null,
    val password: String? = null,
    val token: String? = null,
    val userId: String? = null,
)

@Serializable
data class ServerEntry(
    val id: String,
    val url: String,
    val kind: ServerKind,
    val name: String,
    val roots: List<String> = emptyList(),
    val secret: ServerSecret? = null,
    val source: String = "directory", // user | directory | discovered
    var reachable: Boolean = false,
    var latencyMs: Long = 0,
    var lastScan: Long = 0,
    var lastTry: Long = 0,
    var enabled: Boolean = true,
)

@Serializable
data class SubtitleFile(val url: String, val label: String = "")

@Serializable
data class MediaFile(
    val url: String,
    val name: String = "",
    val size: Long = 0,
    val quality: String? = null,
    val format: String = "file", // hls | file | dash | web
    val subs: List<SubtitleFile> = emptyList(),
)

@Serializable
data class RawItem(
    val serverId: String,
    val ref: String,
    val title: String,
    val year: Int? = null,
    val type: String = "movie", // movie | series
    val categories: List<String> = emptyList(),
    val poster: String? = null,
    val posterCandidates: List<String> = emptyList(),
    val addedAt: Long = 0,
    val quality: String? = null,
    val tags: List<String> = emptyList(),
    val hits: Long = 0,
    val files: List<MediaFile> = emptyList(),
)

@Serializable
data class Episode(
    val season: Int,
    val episode: Int,
    val title: String = "",
    val files: List<MediaFile> = emptyList(),
)

@Serializable
data class Channel(
    val id: String,
    val serverId: String,
    val name: String,
    val logo: String? = null,
    val category: String? = null,
    val url: String,
    val group: String = "",
)

@Serializable
data class DirEntry(
    val name: String,
    val url: String,
    val isDir: Boolean,
    val size: Long = 0,
    val mtime: Long = 0,
)

@Serializable
data class Meta(
    val tmdbId: Int? = null,
    val poster: String? = null,
    val backdrop: String? = null,
    val overview: String? = null,
    val rating: Double? = null,
    val genres: List<String> = emptyList(),
    val title: String? = null,
    val year: Int? = null,
    val imdbId: String? = null,
    val cast: List<String> = emptyList(),
    val director: List<String> = emptyList(),
    val runtime: String? = null,
    val trailer: String? = null,
)

data class Title(
    val key: String,
    val title: String,
    val year: Int? = null,
    val type: String = "movie",
    var poster: String? = null,
    val posterCandidates: MutableList<String> = mutableListOf(),
    var addedAt: Long = 0,
    val categories: MutableSet<String> = mutableSetOf(),
    val tags: MutableSet<String> = mutableSetOf(),
    var quality: String? = null,
    var hits: Long = 0,
    val sources: MutableList<RawItem> = mutableListOf(),
    var meta: Meta? = null,
)

@Serializable
data class Settings(
    val lang: String = "en", // bn | en
    val shareServers: Boolean = true,
    val shareStats: Boolean = true,
    val shareProblems: Boolean = true,
    val hubUrl: String = "",
    val externalPlayer: Boolean = false,
    val onboarded: Boolean = false,
    val introSound: Boolean = true,
    val playerEngine: String = "exo", // exo | vlcapp | mx | ask
    val pinRows: List<String> = emptyList(),
    val subLang: String = "auto",
    val bgTrailer: Boolean = true,
    val tvLimit: String = "fast", // fast | more | full
    val bgMusic: Boolean = false,
    val audioLangs: List<String> = emptyList(),
    val audioBlock: List<String> = emptyList(),
    val subLangs: List<String> = emptyList(),
    val subBlock: List<String> = emptyList(),
    val favServers: List<String> = emptyList(),
    val defaultSpeed: Float = 1f,
    val defaultBrightness: String = "system", // system | max
    val hideCam: Boolean = false,
    val directoryUrl: String = "https://janala-directory.janala-bd.workers.dev",
    val updateUrl: String = "https://janala.janala-bd.workers.dev",
    val voiceLang: String = "bn-BD",
)

@Serializable
data class WatchProgress(
    val key: String,
    val title: String,
    val poster: String? = null,
    val positionMs: Long = 0,
    val durationMs: Long = 0,
    val updatedAt: Long = 0,
    val episodeRef: String? = null,
    val isLive: Boolean = false,
)

@Serializable
data class Progress(
    val current: Int = 0,
    val total: Int = 0,
    val label: String = "",
    val done: Boolean = false,
)

@Serializable
data class VersionInfo(
    val version: String = "",
    val minNative: Int = 0,
    val android: AndroidUpdate? = null,
    val notes: String? = null,
)

@Serializable
data class AndroidUpdate(val level: Int = 0, val url: String = "")

@Serializable
data class DirServer(
    val id: String = "",
    val url: String = "",
    val kind: String = "",
    val name: String = "",
    val roots: List<String> = emptyList(),
    val verified: Boolean = false,
)
