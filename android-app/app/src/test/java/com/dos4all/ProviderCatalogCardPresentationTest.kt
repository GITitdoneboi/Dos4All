package com.dos4all

import com.dos4all.providers.CatalogEntry
import com.dos4all.providers.ClassicDosGame
import com.dos4all.providers.ExoDosEntry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ProviderCatalogCardPresentationTest {
    @Test
    fun exodosCardKeepsArtworkIdentitySizeAndUnavailableWarning() {
        val available = ExoDosEntry("Commander Keen (1990)", "keen.zip", "abc", 2048)
        val availableCard = ProviderCatalogCardPresenter.exoDos(available) { "${it} bytes" }

        assertEquals("Commander Keen", availableCard.title)
        assertEquals("1990", availableCard.dateDetail)
        assertEquals("Check Commander Keen (1990) in eXoDOS", availableCard.contentDescription)
        assertEquals("exodos-art:${available.id}", availableCard.thumbnailKey)
        assertEquals("Artwork for Commander Keen (1990)", availableCard.artworkDescription)
        assertEquals("Loading artwork…", availableCard.artworkFallback)
        assertEquals("2048 bytes", availableCard.primaryDetail)
        assertEquals(CatalogCardDetailTone.STANDARD, availableCard.primaryDetailTone)

        val unavailable = available.copy(unavailable = "Archive is restricted.")
        val unavailableCard = ProviderCatalogCardPresenter.exoDos(unavailable) { "unused" }
        assertEquals("Archive is restricted.", unavailableCard.primaryDetail)
        assertEquals("1990", unavailableCard.dateDetail)
        assertEquals(CatalogCardDetailTone.WARNING, unavailableCard.primaryDetailTone)
    }

    @Test
    fun archiveCardCombinesOptionalMetadataAndDownloadCount() {
        val entry = CatalogEntry(
            providerId = "internet-archive",
            id = "doom-shareware",
            title = "Doom Shareware",
            creator = "id Software",
            year = "1993",
            description = null,
            sourceUrl = "https://archive.org/details/doom-shareware",
            rightsLabel = null,
            licenseUrl = null,
            downloadCount = 1234
        )
        val card = ProviderCatalogCardPresenter.internetArchive(entry) { "1.2K" }

        assertEquals("Check Doom Shareware on Internet Archive", card.contentDescription)
        assertEquals("archive-screenshot:doom-shareware", card.thumbnailKey)
        assertEquals("Loading screenshot…", card.artworkFallback)
        assertEquals("id Software · 1993", card.primaryDetail)
        assertEquals("Internet Archive · 1.2K downloads", card.secondaryDetail)
        assertNull(card.actionLabel)
    }

    @Test
    fun archiveCardOmitsAbsentMetadataAndDownloadCount() {
        val entry = CatalogEntry(
            providerId = "internet-archive",
            id = "legacy",
            title = "Legacy",
            creator = null,
            year = null,
            description = null,
            sourceUrl = "https://archive.org/details/legacy",
            rightsLabel = null,
            licenseUrl = null
        )
        val card = ProviderCatalogCardPresenter.internetArchive(entry) { error("No count expected") }

        assertNull(card.primaryDetail)
        assertNull(card.dateDetail)
        assertEquals("Internet Archive", card.secondaryDetail)
    }

    @Test
    fun classicCardRetainsPlayAndInstallPresentationAndOptionalArtwork() {
        val game = ClassicDosGame(
            id = "alien-carnage",
            title = "Alien Carnage",
            licenseClass = "Freeware",
            gamePageUrl = "https://www.classicdosgames.com/game/Alien_Carnage.html",
            thumbnailUrl = "https://www.classicdosgames.com/images/alien-carnage.jpg",
            playerPageUrl = "https://www.classicdosgames.com/online/acfreew.html"
        )
        val card = ProviderCatalogCardPresenter.classicDos(game)

        assertEquals("Play Alien Carnage", card.contentDescription)
        assertEquals(game.thumbnailUrl, card.thumbnailKey)
        assertEquals("Screenshot of Alien Carnage", card.artworkDescription)
        assertEquals("▶ Play · Freeware", card.primaryDetail)
        assertEquals(CatalogCardDetailTone.ACCENT, card.primaryDetailTone)
        assertEquals("Save to device", card.actionLabel)

        val withoutArtwork = ProviderCatalogCardPresenter.classicDos(game.copy(thumbnailUrl = null))
        assertNull(withoutArtwork.thumbnailKey)
        assertNull(withoutArtwork.artworkFallback)
    }
}
