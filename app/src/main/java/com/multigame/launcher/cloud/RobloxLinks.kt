package com.multigame.launcher.cloud

import java.net.URLDecoder

/** Roblox addresses: game links, place IDs and Roblox's own browser client (Web Play). */
object RobloxLinks {

    const val HOME = "https://www.roblox.com/home"
    const val LOGIN = "https://www.roblox.com/login"

    data class Game(val placeId: Long, val name: String?)

    /** Starts the game in Roblox's official in-browser client (Web Play beta). */
    fun webPlay(placeId: Long) = "https://play.roblox.com/games/start?placeId=$placeId"

    /** The game's page on roblox.com, with Roblox's own Play button. */
    fun gamePage(placeId: Long) = "https://www.roblox.com/games/$placeId"

    private val ROBLOX_HOST = Regex(
        """^(?:https?://)?(?:(?:[a-z0-9-]+\.)*roblox\.com|ro\.blox\.com)(?:[/:?#]|$)""",
        RegexOption.IGNORE_CASE,
    )
    private val WEB_PLAY_HOST = Regex("""^https?://play\.roblox\.com(?:[/:?#]|$)""", RegexOption.IGNORE_CASE)
    private val GAME_PATH = Regex(
        """roblox\.com/(?:[a-z]{2}(?:-[a-z]{2,4})?/)?games/(\d+)(?:/([^/?#]+))?""",
        RegexOption.IGNORE_CASE,
    )
    private val PLACE_PARAM = Regex("""placeId(?:=|%3D|:)(\d+)""", RegexOption.IGNORE_CASE)
    private val WWW_GAME_START = Regex(
        """^https?://(?:www\.|web\.|m\.)?roblox\.com/games/start(?=[/?#]|$)""",
        RegexOption.IGNORE_CASE,
    )
    private val PRIVATE_SERVER = Regex("""(?:privateServerLinkCode|linkCode|accessCode)=""", RegexOption.IGNORE_CASE)

    /** roblox.com and its subdomains, and Roblox's ro.blox.com share links. */
    fun isRobloxLink(url: String?) = url != null && ROBLOX_HOST.containsMatchIn(url.trim())

    /** Roblox's browser client. */
    fun isWebPlay(url: String?) = url != null && WEB_PLAY_HOST.containsMatchIn(url)

    /** A private-server link: it is opened as a page, so Roblox keeps the server code. */
    fun isPrivateServerLink(text: String) = PRIVATE_SERVER.containsMatchIn(text)

    /** A game from what the user typed: a place ID, or a link that contains one. */
    fun parseGame(input: String): Game? {
        val text = input.trim()
        if (text.isEmpty()) return null
        if (text.all { it.isDigit() }) return text.toLongOrNull()?.takeIf { it > 0 }?.let { Game(it, null) }
        GAME_PATH.find(text)?.let { m ->
            val id = m.groupValues[1].toLongOrNull()?.takeIf { it > 0 } ?: return null
            return Game(id, slugName(m))
        }
        val id = PLACE_PARAM.find(text)?.groupValues?.get(1)?.toLongOrNull()?.takeIf { it > 0 } ?: return null
        return Game(id, null)
    }

    private fun slugName(m: MatchResult): String? {
        val slug = m.groupValues[2].takeIf { it.isNotBlank() } ?: return null
        val name = runCatching { URLDecoder.decode(slug, "UTF-8") }.getOrDefault(slug).replace('-', ' ').trim()
        return name.takeIf { it.isNotEmpty() && it.any { c -> !c.isDigit() } }
    }

    /**
     * Roblox's normal "Play" hands the game to the Roblox app (roblox:, intent: or
     * www.roblox.com/games/start). The app can't run inside a cell, so the same game
     * is started in Roblox's browser client instead. Null for any other link.
     */
    fun appLaunchToWebPlay(url: String): String? {
        val id = PLACE_PARAM.find(url)?.groupValues?.get(1)?.toLongOrNull()?.takeIf { it > 0 } ?: return null
        WWW_GAME_START.find(url)?.let { m ->
            // The same request (server, private-server code ...) on the browser client.
            return "https://play.roblox.com/games/start" + url.substring(m.range.last + 1)
        }
        val lower = url.lowercase()
        val appLink = lower.startsWith("roblox:") || lower.startsWith("roblox-player:") ||
            lower.startsWith("robloxmobile:") || (lower.startsWith("intent:") && lower.contains("roblox"))
        return if (appLink) webPlay(id) else null
    }

    /** The game a cell is showing, on a Roblox game page or in Web Play. */
    fun placeIdIn(url: String?): Long? {
        if (!isRobloxLink(url)) return null
        GAME_PATH.find(url!!)?.let { return it.groupValues[1].toLongOrNull() }
        return PLACE_PARAM.find(url)?.groupValues?.get(1)?.toLongOrNull()
    }

    /** The game whose page (www.roblox.com/games/ID/...) is open, named from the page title. */
    fun gameOnPage(url: String?, title: String?): Game? {
        if (!isRobloxLink(url) || isWebPlay(url)) return null
        val m = GAME_PATH.find(url!!) ?: return null
        val id = m.groupValues[1].toLongOrNull() ?: return null
        return Game(id, nameFromTitle(title) ?: slugName(m))
    }

    /** "Adopt Me! - Roblox" -> "Adopt Me!". */
    fun nameFromTitle(title: String?): String? {
        val name = title?.substringBeforeLast(" - Roblox")?.trim() ?: return null
        return name.takeIf { it.isNotEmpty() && !it.equals("Roblox", ignoreCase = true) && !it.startsWith("http") }
    }

    /** Recent games are stored one per line as "placeId|name". */
    fun encode(games: List<Game>) =
        games.joinToString("\n") { "${it.placeId}|${it.name.orEmpty().replace('\n', ' ')}" }

    fun decode(text: String?): List<Game> = text.orEmpty().lines().mapNotNull { line ->
        val id = line.substringBefore('|').toLongOrNull()?.takeIf { it > 0 } ?: return@mapNotNull null
        Game(id, line.substringAfter('|', "").takeIf { it.isNotBlank() })
    }

    /** Puts [game] first, keeps a name already known, drops duplicates, keeps at most [max]. */
    fun remember(recent: List<Game>, game: Game, max: Int = 8): List<Game> {
        val name = game.name ?: recent.firstOrNull { it.placeId == game.placeId }?.name
        return (listOf(Game(game.placeId, name)) + recent.filter { it.placeId != game.placeId }).take(max)
    }
}
