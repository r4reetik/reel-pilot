package com.r4reetik.reelpilot.instagram

import com.r4reetik.reelpilot.core.Bounds
import com.r4reetik.reelpilot.core.UiNode
import com.r4reetik.reelpilot.core.walk
import kotlin.math.abs

/**
 * Reads the rebuilt chat Instagram is testing on some accounts, whose message list is drawn
 * with Jetpack Compose inside [IgIds.MESSAGE_LIST_COMPOSE]. [Matcher] hands over to this
 * object whenever that list is on screen; the classic chat never comes here.
 *
 * Nothing inside the list has a view id, so it's read by structure, worked out from
 * sanitized captures of Instagram 458 (the `ig458_compose_*` test fixtures):
 *
 *  - The list is the first scrollable node in the host. It reports how many messages are
 *    loaded, but not which message each row is (no row numbers). It starts under the chat
 *    header and ends under the composer, like the classic list.
 *  - Each message is one row. A shared reel or post is a CARD: the row's biggest
 *    non-clickable child, with one or two small clickable buttons right beside it (Forward,
 *    and "Riff"). Text, replies, quoted shares, calls and links have no buttons beside them.
 *  - Received shares sit left of the window's centre, yours right of it.
 *  - A reel's video fills its card, with the creator's avatar and name in a band across the
 *    top (a tap there may open the profile). A post card has the author above its picture
 *    and the caption below it.
 *  - A reaction is a small clickable pill on the card's lower edge, holding the emoji as text.
 *
 * Instagram translates the buttons' descriptions ("Forward message"…), so nothing here
 * depends on wording: only on roles, sizes and positions.
 */
internal object ComposeChat {

    /** Is [node] a card found by this object? (Classic-chat cards always have an id.) */
    fun isCard(node: UiNode): Boolean = node.viewId == null

    /** The scrollable message list inside the Compose host. */
    fun listIn(host: UiNode): UiNode? =
        host.walk(maxNodes = MAX_HOST_NODES, maxDepth = MAX_HOST_DEPTH).map { it.first }.firstOrNull { it.isScrollable }

    /**
     * Shared reels/posts in [list], top → bottom: received ones only (left of
     * [windowCenterX]), and posts only if [detectPosts]. Card bounds are re-read fresh.
     */
    fun mediaNodes(list: UiNode, windowCenterX: Float, detectPosts: Boolean): List<MediaMatch> {
        val out = ArrayList<MediaMatch>()
        for (i in 0 until list.childCount) {
            val row = list.child(i, prefetch = false) ?: continue
            val card = cardIn(row) ?: continue
            card.refresh()
            val bounds = card.bounds()
            if (bounds.width <= 0 || bounds.height <= 0) continue
            if (bounds.exactCenterX > windowCenterX) continue // sent by me
            val type = read(card).type
            if (type == MediaType.POST && !detectPosts) continue
            out.add(MediaMatch(card, type, bounds))
        }
        return out
    }

    /**
     * The card in [row], if the row is a shared reel/post: its biggest non-clickable child
     * that is wide enough to be a card, with at least one clickable, described image beside it.
     */
    fun cardIn(row: UiNode): UiNode? {
        val kids = (0 until row.childCount).mapNotNull { row.child(it, prefetch = false) }
        if (kids.size < 2) return null
        val rowWidth = row.bounds().width
        val card = kids
            .filter { !it.isClickable && it.bounds().let { b -> !b.isEmpty && b.width * CARD_MIN_ROW_SHARE >= rowWidth } }
            .maxByOrNull { it.bounds().let { b -> b.width.toLong() * b.height } }
            ?: return null
        val cb = card.bounds()
        return card.takeIf { kids.any { it !== card && isSideButton(it, cb) } }
    }

    /** A clickable image with a description, level with the card and just outside it. */
    private fun isSideButton(node: UiNode, card: Bounds): Boolean {
        if (!node.isClickable || node.contentDescription.isNullOrBlank()) return false
        if (node.className?.endsWith("ImageView") != true) return false
        val b = node.bounds()
        if (b.isEmpty) return false
        val beside = b.left >= card.right - SIDE_SLACK_PX || b.right <= card.left + SIDE_SLACK_PX
        return beside && b.centerY >= card.top && b.centerY <= card.bottom
    }

    /** What a card holds, read from its subtree. */
    class Card(
        val type: MediaType,
        /** The creator (reel) or author (post), or "" if it's scrolled out of view. */
        val author: String,
        /** A post's caption, or "". */
        val caption: String,
        /** A reel's creator band across its top, where a tap may open the profile. */
        val label: Bounds?,
        /** The part a tap opens the share from: a reel's whole card, a post's picture. */
        val media: Bounds,
    )

    fun read(card: UiNode): Card {
        val cb = card.bounds()
        val nodes = card.walk(maxNodes = MAX_CARD_NODES, maxDepth = MAX_CARD_DEPTH).drop(1).map { it.first }.toList()
        val texts = nodes.filter { !it.text.isNullOrBlank() }
        // A reel's video fills its card; a post's picture sits between its header and caption.
        val fills = nodes.filter { it.text.isNullOrBlank() && sameBounds(it.bounds(), cb) }
        if (fills.isNotEmpty()) {
            val name = texts.firstOrNull()
            val label = if (name != null) labelBand(name.bounds(), nodes, fills, cb) else bandAtTop(nodes, fills, cb)
            return Card(MediaType.REEL, name?.text?.trim().orEmpty(), "", label, cb)
        }
        val media = nodes.filter { it.text.isNullOrBlank() && !it.isClickable }
            .map { it.bounds() }
            .filter { !it.isEmpty && it.width.toLong() * it.height * MEDIA_MIN_CARD_SHARE >= cb.width.toLong() * cb.height }
            .maxByOrNull { it.width.toLong() * it.height }
            ?.intersect(cb)
        // Without the picture on screen there's nothing safe to tap, nor a way to tell the
        // author from the caption: an empty tap target, so the card is shown first.
            ?: return Card(MediaType.POST, "", "", null, Bounds(cb.left, cb.top, cb.right, cb.top))
        val author = texts.firstOrNull { it.bounds().exactCenterY < media.top }?.text?.trim().orEmpty()
        val caption = texts.lastOrNull { it.bounds().exactCenterY > media.bottom }?.text?.trim().orEmpty()
        return Card(MediaType.POST, author, caption, null, media)
    }

    /**
     * A reel's creator band: the full-width node holding the creator's name (not the video
     * that fills the card), else the strip from the card's top to just below the name.
     */
    private fun labelBand(name: Bounds, nodes: List<UiNode>, fills: List<UiNode>, card: Bounds): Bounds {
        val band = nodes.asSequence()
            .filter { it.text.isNullOrBlank() && fills.none { f -> f === it } }
            .map { it.bounds() }
            .filter { b -> !b.isEmpty && b.width * 10 >= card.width * 9 && b.contains(name.centerX, name.centerY) && b.height < card.height }
            .minByOrNull { it.height }
        return band ?: Bounds(card.left, card.top, card.right, name.bottom + (name.top - card.top).coerceAtLeast(0))
    }

    /** The creator band when its name is cut off: a full-width strip across the card's top. */
    private fun bandAtTop(nodes: List<UiNode>, fills: List<UiNode>, card: Bounds): Bounds? = nodes.asSequence()
        .filter { it.text.isNullOrBlank() && fills.none { f -> f === it } }
        .map { it.bounds() }
        .filter { b -> !b.isEmpty && b.width * 10 >= card.width * 9 && abs(b.top - card.top) <= 2 && b.height * 2 < card.height }
        .minByOrNull { it.height }

    fun signature(card: UiNode, type: MediaType): String {
        val c = read(card)
        return "$type|${c.author}|${if (type == MediaType.POST) c.caption.take(24) else ""}"
    }

    /**
     * The reaction on [card]: an emoji in a small clickable pill beside it in the same row.
     * A pill without an emoji (the "add a reaction" button) is no reaction.
     */
    fun reaction(card: UiNode): Reaction {
        val row = card.parent() ?: return Reaction.None
        val cb = card.bounds()
        for (i in 0 until row.childCount) {
            val kid = row.child(i) ?: continue
            if (!kid.isClickable || isSideButton(kid, cb)) continue
            val emoji = kid.walk(maxNodes = MAX_PILL_NODES, maxDepth = MAX_PILL_DEPTH)
                .map { it.first }
                .flatMap { sequenceOf(it.text, it.contentDescription) }
                .mapNotNull { it?.trim()?.takeUnless(String::isEmpty) }
                .firstOrNull(Matcher::looksLikeEmoji)
            if (emoji != null) return Reaction.Emoji(emoji)
        }
        return Reaction.None
    }

    /**
     * Group-chat tells (the Compose chat has no ids to go by), like the classic chat's
     * reactors and seen-state ids: a reaction pill that shows who reacted — an avatar beside
     * the emoji, where a one-to-one chat's pill holds only the emoji — or a "seen" row with
     * two or more stacked avatars. A group with neither on screen reads as one-to-one.
     */
    fun looksLikeGroup(list: UiNode): Boolean {
        for (i in 0 until list.childCount) {
            val row = list.child(i, prefetch = false) ?: continue
            for (j in 0 until row.childCount) {
                val kid = row.child(j, prefetch = false)?.takeIf { it.isClickable } ?: continue
                val parts = (0 until kid.childCount).mapNotNull { kid.child(it, prefetch = false) }
                val emoji = parts.any { p -> p.text?.trim()?.let { it.length <= MAX_PILL_TEXT && Matcher.looksLikeEmoji(it) } == true }
                val pictures = parts.filter {
                    it.text.isNullOrBlank() && it.contentDescription.isNullOrBlank() && it.className?.endsWith("Button") != true
                }
                if (emoji && pictures.isNotEmpty()) return true
                if (stacked(pictures.map { it.bounds() })) return true
            }
        }
        return false
    }

    /** Two or more same-size, small, overlapping pictures side by side: stacked avatars. */
    private fun stacked(pictures: List<Bounds>): Boolean {
        val avatars = pictures.filter { !it.isEmpty && it.width <= MAX_AVATAR_PX && kotlin.math.abs(it.width - it.height) <= 4 }
        return avatars.indices.any { a ->
            avatars.indices.any { b ->
                a != b && kotlin.math.abs(avatars[a].width - avatars[b].width) <= 4 &&
                    avatars[a].left < avatars[b].left && avatars[b].left < avatars[a].right &&
                    kotlin.math.abs(avatars[a].top - avatars[b].top) <= 4
            }
        }
    }

    private fun sameBounds(a: Bounds, b: Bounds) =
        !a.isEmpty && kotlin.math.abs(a.left - b.left) <= 2 && kotlin.math.abs(a.top - b.top) <= 2 &&
            kotlin.math.abs(a.right - b.right) <= 2 && kotlin.math.abs(a.bottom - b.bottom) <= 2

    /** A reaction pill's text: an emoji or a few (and a count). */
    private const val MAX_PILL_TEXT = 16

    /** A seen-by avatar is small: well under a fifth of a phone's width. */
    private const val MAX_AVATAR_PX = 200

    private const val MAX_HOST_NODES = 16
    private const val MAX_HOST_DEPTH = 4
    private const val MAX_CARD_NODES = 32
    private const val MAX_CARD_DEPTH = 5
    private const val MAX_PILL_NODES = 8
    private const val MAX_PILL_DEPTH = 3

    /** A card is at least 1/5 of the row's width (avatars and pills are far narrower). */
    private const val CARD_MIN_ROW_SHARE = 5

    /** A post's picture covers at least 1/3 of its card. */
    private const val MEDIA_MIN_CARD_SHARE = 3

    /** Side buttons touch the card's edge; allow a few px of overlap. */
    private const val SIDE_SLACK_PX = 8
}
