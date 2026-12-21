package com.multigame.launcher

import com.multigame.launcher.cloud.RobloxLinks
import com.multigame.launcher.cloud.RobloxLinks.Game
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RobloxLinksTest {

    @Test fun parsesPlaceId() {
        assertEquals(Game(920587237, null), RobloxLinks.parseGame(" 920587237 "))
    }

    @Test fun parsesGameLinkWithName() {
        assertEquals(Game(920587237, "Adopt Me"), RobloxLinks.parseGame("https://www.roblox.com/games/920587237/Adopt-Me"))
        assertEquals(Game(4924922222, "Brookhaven RP"), RobloxLinks.parseGame("roblox.com/games/4924922222/Brookhaven-RP?ref=home"))
        assertEquals(Game(2753915549, null), RobloxLinks.parseGame("https://www.roblox.com/games/2753915549"))
        assertEquals(Game(606849621, "Jailbreak"), RobloxLinks.parseGame("https://www.roblox.com/ko/games/606849621/Jailbreak"))
    }

    @Test fun parsesStartLinks() {
        assertEquals(Game(2753915549, null), RobloxLinks.parseGame("https://www.roblox.com/games/start?placeId=2753915549&launchData=x"))
        assertEquals(Game(77, null), RobloxLinks.parseGame("roblox://placeId=77"))
    }

    @Test fun rejectsLinksWithoutGame() {
        assertNull(RobloxLinks.parseGame("https://www.roblox.com/share?code=abc&type=ExperienceDetails"))
        assertNull(RobloxLinks.parseGame("adopt me"))
        assertNull(RobloxLinks.parseGame(""))
        assertNull(RobloxLinks.parseGame("0"))
    }

    @Test fun appLaunchBecomesWebPlay() {
        val web = RobloxLinks.webPlay(123)
        assertEquals("https://play.roblox.com/games/start?placeId=123", web)
        assertEquals(web, RobloxLinks.appLaunchToWebPlay("roblox://placeId=123"))
        assertEquals(web, RobloxLinks.appLaunchToWebPlay("roblox://experiences/start?placeId=123"))
        assertEquals(web, RobloxLinks.appLaunchToWebPlay("https://www.roblox.com/games/start?placeId=123"))
        assertEquals(web, RobloxLinks.appLaunchToWebPlay("intent://placeId=123#Intent;scheme=roblox;package=com.roblox.client;end"))
        assertEquals(
            web,
            RobloxLinks.appLaunchToWebPlay(
                "roblox-player:1+launchmode:play+placelauncherurl:https%3A%2F%2Fassetgame.roblox.com%2Fgame%2F" +
                    "PlaceLauncher.ashx%3Frequest%3DRequestGame%26placeId%3D123",
            ),
        )
    }

    @Test fun webStartLinkKeepsItsDetails() {
        assertEquals(
            "https://play.roblox.com/games/start?placeId=5&linkCode=abc",
            RobloxLinks.appLaunchToWebPlay("https://www.roblox.com/games/start?placeId=5&linkCode=abc"),
        )
    }

    @Test fun otherLinksAreLeftAlone() {
        assertNull(RobloxLinks.appLaunchToWebPlay("https://play.roblox.com/games/start?placeId=123")) // no loop
        assertNull(RobloxLinks.appLaunchToWebPlay("https://www.roblox.com/games/123/Some-Game"))
        assertNull(RobloxLinks.appLaunchToWebPlay("roblox://navigation/home"))
        assertNull(RobloxLinks.appLaunchToWebPlay("intent://scan#Intent;package=com.example;end"))
        assertNull(RobloxLinks.appLaunchToWebPlay("https://example.com/games/start?placeId=1"))
    }

    @Test fun recognisesRobloxAddresses() {
        assertTrue(RobloxLinks.isRobloxLink("https://www.roblox.com/home"))
        assertTrue(RobloxLinks.isRobloxLink("roblox.com/games/1"))
        assertTrue(RobloxLinks.isRobloxLink("https://ro.blox.com/Ebh5?af_dp=x"))
        assertTrue(RobloxLinks.isRobloxLink("https://play.roblox.com/games/start?placeId=1"))
        assertFalse(RobloxLinks.isRobloxLink("https://now.gg/apps/roblox-corporation/5349/roblox.html"))
        assertFalse(RobloxLinks.isRobloxLink("https://notroblox.com/"))
        assertFalse(RobloxLinks.isRobloxLink("https://www.roblox.com.evil.example/"))
        assertFalse(RobloxLinks.isRobloxLink(null))
        assertTrue(RobloxLinks.isWebPlay("https://play.roblox.com/games/start?placeId=1"))
        assertFalse(RobloxLinks.isWebPlay("https://www.roblox.com/games/1"))
        assertTrue(RobloxLinks.isPrivateServerLink("https://www.roblox.com/games/1/X?privateServerLinkCode=42"))
        assertFalse(RobloxLinks.isPrivateServerLink("https://www.roblox.com/games/1/X"))
    }

    @Test fun findsGameInCellUrl() {
        assertEquals(99L, RobloxLinks.placeIdIn("https://play.roblox.com/games/start?placeId=99"))
        assertEquals(920587237L, RobloxLinks.placeIdIn("https://www.roblox.com/games/920587237/Adopt-Me"))
        assertNull(RobloxLinks.placeIdIn("https://example.com/?placeId=1"))
        assertNull(RobloxLinks.placeIdIn("https://www.roblox.com/home"))
        assertNull(RobloxLinks.placeIdIn(null))
    }

    @Test fun gameOnItsPage() {
        assertEquals(
            Game(920587237, "Adopt Me!"),
            RobloxLinks.gameOnPage("https://www.roblox.com/games/920587237/Adopt-Me", "Adopt Me! - Roblox"),
        )
        assertEquals(Game(920587237, "Adopt Me"), RobloxLinks.gameOnPage("https://www.roblox.com/games/920587237/Adopt-Me", "Roblox"))
        assertNull(RobloxLinks.gameOnPage("https://play.roblox.com/games/start?placeId=1", "Roblox"))
        assertNull(RobloxLinks.gameOnPage("https://www.roblox.com/home", "Home - Roblox"))
    }

    @Test fun titleToName() {
        assertEquals("Adopt Me!", RobloxLinks.nameFromTitle("Adopt Me! - Roblox"))
        assertNull(RobloxLinks.nameFromTitle("Roblox"))
        assertNull(RobloxLinks.nameFromTitle(null))
    }

    @Test fun recentGamesRoundTripAndOrder() {
        var recent = emptyList<Game>()
        recent = RobloxLinks.remember(recent, Game(1, "One"))
        recent = RobloxLinks.remember(recent, Game(2, null))
        recent = RobloxLinks.remember(recent, Game(1, null)) // keeps the known name, moves to front
        assertEquals(listOf(Game(1, "One"), Game(2, null)), recent)
        assertEquals(recent, RobloxLinks.decode(RobloxLinks.encode(recent)))
        assertEquals(listOf(Game(3, "a|b")), RobloxLinks.decode(RobloxLinks.encode(listOf(Game(3, "a|b")))))
        val many = (1L..20L).fold(emptyList<Game>()) { acc, id -> RobloxLinks.remember(acc, Game(id, null)) }
        assertEquals(8, many.size)
        assertEquals(20L, many.first().placeId)
        assertEquals(emptyList<Game>(), RobloxLinks.decode(null))
    }
}
