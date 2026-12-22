package com.dos4all

import android.content.Context
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.FrameLayout
import android.widget.GridLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.view.ViewGroup
import com.dos4all.providers.CatalogEntry
import com.dos4all.providers.ClassicDosGame
import com.dos4all.providers.ExoDosEntry

internal enum class CatalogCardDetailTone { STANDARD, WARNING, ACCENT }

/**
 * Provider data projected into the small set of fields needed by catalogue cards.
 * The projection is pure and unit-testable; callbacks and Android views stay in the UI layer.
 */
internal data class ProviderCatalogCardPresentation(
    val title: String,
    val contentDescription: String,
    val thumbnailKey: String?,
    val artworkDescription: String?,
    val artworkFallback: String?,
    val primaryDetail: String?,
    val primaryDetailTone: CatalogCardDetailTone = CatalogCardDetailTone.STANDARD,
    val dateDetail: String? = null,
    val secondaryDetail: String? = null,
    val actionLabel: String? = null
)

internal object ProviderCatalogCardPresenter {
    fun exoDos(entry: ExoDosEntry, formatSize: (Long) -> String): ProviderCatalogCardPresentation {
        val unavailable = entry.unavailable
        val detail = unavailable ?: entry.size.takeIf { it > 0 }?.let(formatSize) ?: "Size unknown"
        return ProviderCatalogCardPresentation(
            title = entry.year?.let { entry.title.removeSuffix(" ($it)") } ?: entry.title,
            contentDescription = "Check ${entry.title} in eXoDOS",
            thumbnailKey = "exodos-art:${entry.id}",
            artworkDescription = "Artwork for ${entry.title}",
            artworkFallback = "Loading artwork…",
            primaryDetail = detail,
            primaryDetailTone = if (unavailable == null) CatalogCardDetailTone.STANDARD
                else CatalogCardDetailTone.WARNING,
            dateDetail = entry.year?.toString()
        )
    }

    fun internetArchive(
        entry: CatalogEntry,
        formatCount: (Long) -> String
    ): ProviderCatalogCardPresentation {
        val metadata = listOfNotNull(entry.creator, entry.year).joinToString(" · ").ifBlank { null }
        val downloads = entry.downloadCount?.let { " · ${formatCount(it)} downloads" }.orEmpty()
        return ProviderCatalogCardPresentation(
            title = entry.title,
            contentDescription = "Check ${entry.title} on Internet Archive",
            thumbnailKey = "archive-screenshot:${entry.id}",
            artworkDescription = null,
            artworkFallback = "Loading screenshot…",
            primaryDetail = metadata,
            secondaryDetail = "Internet Archive$downloads"
        )
    }

    fun classicDos(game: ClassicDosGame): ProviderCatalogCardPresentation =
        ProviderCatalogCardPresentation(
            title = game.title,
            contentDescription = "Play ${game.title}",
            thumbnailKey = game.thumbnailUrl,
            artworkDescription = "Screenshot of ${game.title}",
            artworkFallback = null,
            primaryDetail = "▶ Play · ${game.licenseClass}",
            primaryDetailTone = CatalogCardDetailTone.ACCENT,
            actionLabel = "Save to device"
        )
}

/**
 * Android view factory for provider catalogue cards. It receives the Activity's
 * existing typography, spacing, button and controller-navigation policies so the
 * extraction preserves the established visual and focus behaviour.
 */
internal class ProviderCatalogCardFactory(
    private val context: Context,
    private val dp: (Int) -> Int,
    private val makeText: (String, Float, Int, Boolean) -> TextView,
    private val margin: (Int, Int) -> LinearLayout.LayoutParams,
    private val makeButton: (String) -> Button,
    private val pendingThumbnail: (String) -> Any,
    private val bindGridRightNavigation: (GridLayout, View, View, Int?) -> Unit,
    private val compatibilityColor: (GameCompatibility) -> Int,
    private val compatibilityBackground: () -> Int
) {
    fun exoDosCard(
        presentation: ProviderCatalogCardPresentation,
        grid: GridLayout,
        compatibility: GameCompatibility,
        onCompatibilityClick: (onSelected: (GameCompatibility) -> Unit) -> Unit,
        onClick: () -> Unit
    ): View {
        val row = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(8), dp(12), dp(8))
            setBackgroundColor(0xFF1C232D.toInt())
            isClickable = true
            isFocusable = true
            contentDescription = presentation.contentDescription
            setOnClickListener { onClick() }
        }
        val artwork = FrameLayout(context).apply { setBackgroundColor(0xFF27343E.toInt()) }
        val fallback = makeText(presentation.artworkFallback.orEmpty(), 12f, 0xFF9CA8B7.toInt(), false).apply {
            gravity = Gravity.CENTER
        }
        val image = ImageView(context).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            contentDescription = presentation.artworkDescription
            tag = presentation.thumbnailKey?.let(pendingThumbnail)
        }
        artwork.addView(fallback, FrameLayout.LayoutParams(-1, -1))
        artwork.addView(image, FrameLayout.LayoutParams(-1, -1))
        row.addView(artwork, LinearLayout.LayoutParams(-1, dp(120)).apply { bottomMargin = dp(8) })
        row.addView(makeText(presentation.title, 15f, 0xFFF4F6FA.toInt(), true).apply {
            maxLines = 2
            ellipsize = android.text.TextUtils.TruncateAt.END
            gravity = Gravity.CENTER_VERTICAL
            includeFontPadding = false
        }, LinearLayout.LayoutParams(-1, dp(42)))

        val compatibilityBadge = makeText("", 11f, compatibility.foregroundColor, true).apply {
            gravity = Gravity.CENTER
            setPadding(dp(7), dp(3), dp(7), dp(3))
            isFocusable = true
            isClickable = true
            setOnClickListener { onCompatibilityClick { selected -> bindCompatibilityBadge(this, selected) } }
        }
        compatibilityBadge.tag = "game-compatibility-badge"
        bindCompatibilityBadge(compatibilityBadge, compatibility)

        // Fixed three-column metadata row: the compatibility pill stays on the card's
        // true horizontal centre, independent of title length, year or file-size width.
        val metadataRow = FrameLayout(context).apply {
            minimumHeight = dp(26)
        }
        presentation.dateDetail?.let { date ->
            metadataRow.addView(makeText(date, 11f, 0xFF9CA8B7.toInt(), false).apply {
                gravity = Gravity.CENTER_VERTICAL or Gravity.START
            }, FrameLayout.LayoutParams(dp(58), dp(26), Gravity.START or Gravity.CENTER_VERTICAL))
        }
        metadataRow.addView(compatibilityBadge, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, dp(24), Gravity.CENTER
        ))
        presentation.primaryDetail?.let { detail ->
            val color = if (presentation.primaryDetailTone == CatalogCardDetailTone.WARNING) {
                0xFFFFB4A9.toInt()
            } else 0xFF9CA8B7.toInt()
            metadataRow.addView(makeText(detail, 11f, color, false).apply {
                maxWidth = dp(76)
                gravity = Gravity.CENTER_VERTICAL or Gravity.END
                maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.END
            }, FrameLayout.LayoutParams(dp(76), dp(26), Gravity.END or Gravity.CENTER_VERTICAL))
        }
        if (presentation.dateDetail != null || presentation.primaryDetail != null) {
            row.addView(metadataRow, LinearLayout.LayoutParams(-1, dp(26)).apply {
                topMargin = dp(3)
            })
        }
        bindGridRightNavigation(grid, row, row, null)
        return row
    }

    fun updateCompatibilityBadge(view: TextView, status: GameCompatibility) {
        bindCompatibilityBadge(view, status)
    }

    private fun bindCompatibilityBadge(view: TextView, status: GameCompatibility) {
        val statusColor = compatibilityColor(status)
        view.tag = "compatibility-pixel-badge"
        view.text = when (status) {
            GameCompatibility.WORKING -> "OK"
            GameCompatibility.NOT_WORKING -> "NO"
            GameCompatibility.UNKNOWN -> "?"
        }
        view.textSize = 11f
        view.typeface = android.graphics.Typeface.create("monospace", android.graphics.Typeface.BOLD)
        view.gravity = Gravity.CENTER
        view.minimumWidth = dp(38)
        view.setPadding(dp(4), 0, dp(4), 0)
        view.setTextColor(0xFF071326.toInt())
        view.contentDescription = "Game compatibility: " + status.label + ". Select to change the compatibility status."
        view.background = GradientDrawable().apply {
            cornerRadius = 0f
            setColor(statusColor)
            setStroke(dp(1), 0xFF071326.toInt())
        }
    }
    fun internetArchiveCard(
        presentation: ProviderCatalogCardPresentation,
        grid: GridLayout,
        cardWidth: Int,
        onClick: (View) -> Unit
    ): View {
        val card = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(6), dp(6), dp(6), dp(8))
            setBackgroundColor(0xFF1C232D.toInt())
            isClickable = true
            isFocusable = true
            contentDescription = presentation.contentDescription
            setOnClickListener { onClick(this) }
        }
        val image = ImageView(context).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            setBackgroundColor(0xFF27343E.toInt())
            tag = presentation.thumbnailKey?.let(pendingThumbnail)
        }
        card.addView(image, LinearLayout.LayoutParams(-1, (cardWidth - dp(12)) * 3 / 4))
        card.addView(makeText(presentation.artworkFallback.orEmpty(), 11f, 0xFF9CA8B7.toInt(), false), margin(2, 0))
        card.addView(makeText(presentation.title, 14f, 0xFFF4F6FA.toInt(), true).apply {
            maxLines = 2
            ellipsize = android.text.TextUtils.TruncateAt.END
        }, margin(6, 0))

        presentation.primaryDetail?.let { detail ->
            card.addView(makeText(detail, 11f, 0xFF9CA8B7.toInt(), false).apply {
                maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.END
            }, margin(4, 0))
        }
        presentation.secondaryDetail?.let { detail ->
            card.addView(makeText(detail, 11f, 0xFF75D6C1.toInt(), false), margin(2, 0))
        }
        bindGridRightNavigation(grid, card, card, null)
        return card
    }

    fun classicDosCard(
        presentation: ProviderCatalogCardPresentation,
        grid: GridLayout,
        cardWidth: Int,
        onPlay: () -> Unit,
        onInstall: () -> Unit
    ): View {
        val card = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(6), dp(6), dp(6), dp(8))
            setBackgroundColor(0xFF1C232D.toInt())
            isClickable = true
            isFocusable = true
            contentDescription = presentation.contentDescription
            setOnClickListener { onPlay() }
        }
        val image = ImageView(context).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            setBackgroundColor(0xFF27343E.toInt())
            contentDescription = presentation.artworkDescription
            tag = presentation.thumbnailKey?.let(pendingThumbnail)
        }
        card.addView(image, LinearLayout.LayoutParams(-1, (cardWidth - dp(12)) * 3 / 4))
        card.addView(makeText(presentation.title, 14f, 0xFFF4F6FA.toInt(), true).apply {
            maxLines = 2
            ellipsize = android.text.TextUtils.TruncateAt.END
        }, margin(6, 0))

        presentation.primaryDetail?.let { detail ->
            card.addView(makeText(detail, 11f, 0xFF75D6C1.toInt(), false), margin(2, 0))
        }
        presentation.actionLabel?.let { label ->
            val save = makeButton(label)
            save.setOnClickListener { onInstall() }
            card.addView(save, margin(6, 0))
        }
        bindGridRightNavigation(grid, card, card, null)
        return card
    }
}
