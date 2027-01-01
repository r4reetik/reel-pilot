package com.r4reetik.reelpilot.instagram

/**
 * Every Instagram view-id Reel Pilot relies on, grouped by the ROLE it plays.
 *
 * ── When Instagram changes its layout, this is the file to edit ───────────────────────
 * Each role is a list of candidate ids, tried in order: the id seen in the newest
 * Instagram build first, then older ones that are kept so users who haven't updated
 * Instagram yet keep working. To support a rename, add the new id at the FRONT of the
 * role's list, add a sanitized capture of the new screen to the test fixtures, and run
 * the tests. The full workflow is in docs/INSTAGRAM_UI.md.
 *
 * Versions noted below are the Instagram builds a screen was captured on
 * ("v4xx" = versionName 4xx.0.0.x). Nothing here is guessed: every id comes from a capture.
 */
object IgIds {

    const val PACKAGE = "com.instagram.android"

    /** A role's candidate view-ids, fully qualified, newest first. */
    class Role internal constructor(vararg shortIds: String) {
        val short: List<String> = shortIds.toList()
        val full: List<String> = shortIds.map { "$PACKAGE:id/$it" }
        val primary: String get() = short.first()
        override fun toString(): String = short.joinToString("|")
    }

    // ---- DM thread (the chat) ----------------------------------------------------------
    // v458 drew the chat's HEADER with Jetpack Compose: its title and subtitle had no ids, and
    // the avatar was called floating_header_avatar. v460 has the older header, ids and all.

    /** The scrollable list of messages (a RecyclerView; newest message = row 0). */
    val MESSAGE_LIST = Role("message_list")

    /**
     * The rebuilt chat Instagram is testing on some accounts (seen on v458, alongside the
     * classic chat on other accounts with the same build): the message list is drawn with
     * Compose inside this host view, so the list and everything in it has no ids and no row
     * numbers. [ComposeChat] reads it by its structure instead.
     */
    val MESSAGE_LIST_COMPOSE = Role("direct_thread_lazy_column_host")

    /** The bar across the top of a chat (back button, name, call buttons). */
    val THREAD_HEADER = Role("direct_thread_header")

    /** The "Message…" text field. */
    val COMPOSER_INPUT = Role("row_thread_composer_edittext")

    /** The composer bar, which overlaps the bottom of the message list (v458 wraps it in message_composer_bar). */
    val COMPOSER_BAR = Role("row_thread_composer_container", "message_composer_bar")

    /** The chat's name. v458's Compose header has no id for it (see [Matcher.threadTitle]). */
    val HEADER_TITLE = Role("header_title")

    /** Top-of-chat "load older messages" row, present only while older history is still to fetch. */
    val LOAD_MORE = Role("row_load_more_button")

    // ---- Shared media cards inside the chat -----------------------------------------------

    /** Portrait card: a shared reel (or a story reaction, see [STORY_REACTION]). */
    val CARD_PORTRAIT = Role("message_content_portrait_xma_container")

    /** Wide card: a shared post (or a link, profile, deleted "Message unavailable"…). */
    val CARD_GENERIC = Role("message_content_generic_xma_container")

    /** Present inside a card only when the card is a reel. */
    val REEL_ITEM = Role("reel_share_item_view")

    /** The media frame / picture inside a card (what a finger taps to open it). */
    val MEDIA_CONTAINER = Role("media_container")
    val MEDIA_IMAGE = Role("image")

    /** Creator avatar + name drawn across the top of a reel card (tapping it may open the profile). */
    val REEL_LABEL = Role("profile_attribution_container")

    /** Sticker on a "reacted to your story" card — looks like a reel card but opens a story. */
    val STORY_REACTION = Role("reel_reaction")

    /** Identity text: a reel card's creator, a post card's author, a post's caption. */
    val REEL_AUTHOR = Role("title_text")
    val POST_AUTHOR = Role("title")
    val POST_CAPTION = Role("caption_title")

    /** Quoted reply preview: a card inside it is a quote of an earlier share, not a new one. */
    val REPLY_CONTEXT = Role("context_reply_context_message_container")

    /** Per-message container holding both the card and its reaction pill. */
    val MESSAGE_ROW = Role("message_placeholder_container")

    // ---- Reactions --------------------------------------------------------------------------

    /** The pill under a message: either reactions, or the "add a reaction" affordance. */
    val REACTIONS_PILL = Role("message_reactions_pill_container")

    /** Present only when the message has a reaction; the emoji is its (or its parent's) description. */
    val REACTION_EMOJI = Role("emoji_image")

    // ---- Group-chat tells (a one-to-one chat shows none of these) ----------------------------

    /** Sender name row above a member's message, directly inside the message list. */
    val SENDER_NAME = Role("username")

    /** Reactor avatars on a reaction pill. */
    val REACTORS = Role("reactors", "reactor_avatar")

    /** "Seen by <names>" receipt. */
    val GROUP_SEEN = Role("seen_state_bubble_group_layout")

    /**
     * The header's avatar: its frame and every picture in it share the id. A group without a
     * photo of its own shows two members' pictures, one offset from the other.
     */
    val HEADER_AVATAR = Role("header_avatar", "floating_header_avatar")

    // ---- Full-screen viewer opened from a chat (reels; since v458 also posts) --------------

    /** The "Reply to <name>" bar — what tells the DM viewer apart from the feed's reel viewer. */
    val VIEWER_REPLY_BAR = Role("reply_bar_edittext")
    val VIEWER_COMPOSER = Role("reel_viewer_message_composer")

    /** Instagram's clips pager (present in every reel viewer, DM or not). */
    val CLIPS_PAGER = Role("clips_viewer_view_pager")

    /** Who made the open reel/post (text), and the media whose description reads "Reel by <name>. …". */
    val VIEWER_AUTHOR = Role("clips_author_username")
    val VIEWER_MEDIA = Role("clips_media_component")

    // ---- Story viewer (opened by a story-reaction card; must never count as the DM viewer) ---

    val STORY_VIEWER = Role("reel_viewer_progress_bar", "reel_viewer_root")
}
