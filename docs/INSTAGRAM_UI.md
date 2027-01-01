# Instagram's UI, as Reel Pilot reads it

Reel Pilot has no API to Instagram. It reads Instagram's **accessibility tree**: the view
ids, classes, bounds and descriptions Android exposes to accessibility services. This page
covers what it relies on, how that has changed between Instagram versions, and how to
capture a screen and turn it into a test when Instagram changes again.

- Every id lives in one file, [`instagram/IgIds.kt`](../app/src/main/java/com/r4reetik/reelpilot/instagram/IgIds.kt).
  Each **role** ("the chat's message list", "a reel card"…) lists one or more ids, newest
  first. Lookups try them in order.
- The logic that reads them is [`instagram/Matcher.kt`](../app/src/main/java/com/r4reetik/reelpilot/instagram/Matcher.kt).
- Real screens, sanitized, are in [`app/src/test/resources/fixtures/`](../app/src/test/resources/fixtures/),
  and [`MatcherFixtureTest`](../app/src/test/java/com/r4reetik/reelpilot/instagram/MatcherFixtureTest.kt)
  pins what Reel Pilot must read from each one.

Last verified against **Instagram 460.0.0.45.74** (Android 17 emulator, 1344 × 2992, an account
with the [new chat](#the-new-chat-in-testing)), 1 January 2027.

## Screens

| Screen | How it's recognised | Fixtures |
|---|---|---|
| **DM chat** | `message_list` plus at least one of the composer input (`row_thread_composer_edittext`), the chat header (`direct_thread_header`) or the composer bar (`row_thread_composer_container` / `message_composer_bar`). Two independent signals keep it from firing anywhere else, and tolerate one going missing (a chat you can't reply to has no composer). | `ig458_thread_*`, `legacy_thread_media` |
| **Viewer opened from a chat** | The viewer's reply bar: `reply_bar_edittext` or `reel_viewer_message_composer`. The feed's own reel viewer (Reels tab) has the clips pager but no reply bar, so it's never mistaken for one. | `ig458_viewer_reel`, `ig458_viewer_post`, `legacy_reel_viewer` |
| **Story viewer** | The same reply bar **plus** `reel_viewer_progress_bar` / `reel_viewer_root`. Classified separately, because a "reel" that opens a story is not one to step through. | — |
| Anything else | Feed, inbox, Reels tab, profiles… | `ig458_feed`, `ig458_inbox`, `ig458_reels_tab`, `legacy_feed`, `legacy_dm_inbox` |

## The chat

```text
direct_thread_header                      chat header
 ├─ header_avatar > header_avatar …       one picture, or two for a group without its own photo
 ├─ header_title                          the chat's name (458: Compose, texts without ids)
 └─ header_subtitle
message_list                              RecyclerView, newest message = row 0
 ├─ <row> (collectionItemInfo.rowIndex)
 │   └─ message_content
 │       └─ … message_placeholder_container            one message
 │            ├─ message_content_horizontal_placeholder_container
 │            │   └─ message_content_portrait_xma_container   REEL card
 │            │        └─ reel_share_item_view
 │            │             ├─ image                         what a tap opens
 │            │             └─ profile_attribution_container creator label (top of card)
 │            │                  └─ title_text               creator's username
 │            │   (or) message_content_generic_xma_container  POST card
 │            │        ├─ title                              creator's username
 │            │        ├─ media_container / image            the picture
 │            │        └─ caption_title
 │            └─ message_pills_container
 │                 └─ message_reactions_pill_container
 │                      └─ reactions → <view, desc = "😂"> → emoji_image
 ├─ <row> username                       a sender's name, groups only (a row of its own)
 └─ <row> row_load_more_button           "load older messages" (a row: counted in rowCount)
row_thread_composer_container / message_composer_bar   overlaps the bottom of the list
```

What Reel Pilot takes from it:

- **Shared media.** Every portrait or generic card. It's a **reel** if it contains
  `reel_share_item_view`, a **post** if it has `media_container` or `image`; anything else
  (links, profiles, "Message unavailable") is ignored. Cards are skipped if they're:
  - **sent by you.** Instagram puts your messages on the right, so a card centred right of
    the screen's centre is yours.
  - **a quoted reply.** These sit inside `context_reply_context_message_container`; that
    covers "Replied to your story" previews in 458.
  - **a story reaction.** Older builds marked these `reel_reaction`.
- **Identity.** Each item gets a key, `TYPE|creator|caption`, plus its **list row**. A reel
  card carries nothing but its creator, so two reels by the same creator differ only by
  row. Rows come from `collectionItemInfo` (newest message = row 0). Messages that arrive
  later are inserted at row 0 and shift every row; loading older history doesn't.
- **Reactions.** Climb from the card to its `message_placeholder_container`. If that
  message has an `emoji_image`, the emoji is its parent's content description. A pill
  without one (458 shows an empty "react" pill on the latest message) means no reaction.
- **Group chats.** Any of these: reactor avatars on a pill (`reactors` / `reactor_avatar`),
  the group "seen by" stack (`seen_state_bubble_group_layout`), a sender-name row directly
  in the list (`username`), or two members' pictures in the header: two same-size images with
  the avatar's id (`header_avatar`; `floating_header_avatar` in 458), one offset from the
  other. One-to-one chats have one picture, which a frame or story ring may surround. A
  group with its own photo can show none of these, so the Navigator remembers a group once
  it has seen a tell.
- **Chat title.** `header_title`. In 458 the header was Compose and had no id for it, so
  Reel Pilot falls back to the first text inside `direct_thread_header`.
- **Tappable area.** The list runs on under the composer bar, so the area Reel Pilot taps
  in is the list clamped between the header and the composer. A tap below it lands on the
  composer.

### How the list moves

All of these were measured on a device. They're what the Navigator relies on:

- `ACTION_SCROLL_BACKWARD` / `FORWARD` scroll one animated page older / newer, and fail at
  the ends. A page takes about 0.5 s to settle. Reel Pilot never swipes: at the bottom of
  a chat a swipe turns on vanish mode, and at the top it pulls to refresh.
- `ACTION_SCROLL_TO_POSITION` (row) is **instant** and puts the row at the **bottom** of the
  list, clamped at the ends. Reel Pilot pages **older** this way: jumping to the topmost
  row on screen moves one screen older with that row still in view, about 0.13 s a page
  instead of 0.5 s. If a jump ever lands differently, the Navigator stops jumping and
  scrolls instead.
- `ACTION_SHOW_ON_SCREEN` on a card scrolls just enough to show it, instantly.
- RecyclerView keeps a row or two attached just off screen. Their bounds come back
  clipped to nothing (inverted, e.g. `[0,476][1344,436]`), and Reel Pilot ignores them.
- At the top of a long chat, the load-more row appears while Instagram fetches older
  messages. The list can't scroll older until they arrive, so the Navigator waits.

### The new chat (in testing)

Since 458 some accounts get a rebuilt chat (Instagram tests it per account: on the same build,
other accounts keep the classic one). Header and composer are unchanged; the message list is
Compose, so nothing in it has an id. It's the same in 460:

```text
message_list_refresh_container
 └─ direct_thread_lazy_column_host        ComposeView; ComposeChat reads what's inside
     └─ View
         └─ View, scrollable              the list: row-count, but no row numbers
             ├─ View                      one message
             │   ├─ View                  the card: the row's biggest non-clickable child
             │   │    reel: a View exactly the card's size (the video), and a band across the
             │   │          top holding the creator's name
             │   │    post: the author, the picture, the caption, top to bottom
             │   ├─ ImageView "Forward message", ImageView "Riff cutout icon"   beside a share
             │   ├─ View, clickable > TextView "😂" (+ a View: who reacted, groups only) + Button
             │   └─ View > View, clickable           the sender's avatar (received)
             └─ View > View, clickable > View "Seen by …" + stacked avatar Views (groups)
```

What Reel Pilot takes from it:

- **Shared media.** A row whose card has the Forward / Riff buttons beside it; text
  messages and quoted replies have neither. It's a **reel** if something inside fills the
  card exactly, else a **post**. Cards right of centre are yours, as in the classic chat.
- **Identity.** The same `TYPE|creator|caption` key. A post's author is the text above its
  picture and its caption the text below; a card cut off by the screen can lose either, and
  readings that agree on what they both show count as the same card.
- **Reactions.** An emoji in a clickable pill in the card's row. An empty button is the
  "react" button: no reaction.
- **Group chats.** A pill that shows who reacted (an avatar beside the emoji: one-to-one
  pills hold only the emoji), a "seen by" row with two or more stacked avatars, or the two
  header pictures, as in the classic chat.
- **Tappable area.** The list runs on under the composer, and in 458 under the header too
  (in 460 it starts below it); taps stay between them.

How it moves, measured on the emulator:

- `ACTION_SCROLL_BACKWARD` / `FORWARD` move a page: a little more than the visible area
  (2264–2313 px, with 2295 px visible and a 2662 px list). The move is Compose's spring: it
  looks still from ~280–320 ms but eases on below a pixel until ~400 ms, and until then a
  tap only stops the list. Taps up to 400 ms after a page scroll began all missed; from
  429 ms on they all opened. So the Navigator taps once the list reads still and either
  460 ms have passed since the scroll or it has held still for 160 ms (a shorter scroll
  ends sooner). A tap right after a scroll that still misses makes it wait 80 ms longer
  from then on, up to 240 ms, in case a device's scrolls run longer.
- There's no `ACTION_SCROLL_TO_POSITION`, so older history is paged.
- `ACTION_SHOW_ON_SCREEN` brings a card inside the *list's* bounds, which run on under the
  header: a card there may not move. The Navigator then taps what's visible.
- Nodes scrolled fully out of view are left out of the tree.
- While a reel or post is open, only the viewer's window is readable: the chat behind it
  can't be read or scrolled until Back.

Without row numbers the Navigator tracks where things are. Before each of its own scrolls
it notes the rows on screen, and after, lines them up to measure the move (`ListShift`).
When nothing lines up (a page moves everything), it assumes a page, as last measured; a
page that reached the end of the chat moved anywhere up to that. An edge the list cuts off
only bounds where the card's real edge is. The one case it can't settle: two identical
cards (same creator, same reaction) a page apart right at the end of a chat.

## The viewer

Opened from a chat, reels and (since 458) posts use the same clips viewer:
`clips_viewer_view_pager` holds `clips_media_component`, described as
"Reel by &lt;username&gt;. Double tap to like." (or "Post by …"), and `clips_author_username`.
The author is how Reel Pilot re-syncs when you opened a reel yourself. Pressing Back
returns to the chat at the same scroll position.

## Things that look like bugs but aren't

- **The service must set `flagReportViewIds` and `flagIncludeNotImportantViews`**
  (`res/xml/accessibility_service_config.xml`). Without the first, every view id is null.
  Without the second, Instagram's card internals (`reel_share_item_view`, `image`…) are
  pruned from the tree. Either way detection fails silently.
- **Black screenshots.** A chat with an autoplaying reel captures as an all-black frame on
  the emulator (a video-surface quirk, not `FLAG_SECURE`). Read the tree instead.
- **`uiautomator dump` disturbs Instagram.** It briefly reconnects accessibility services
  and closes the full-screen viewer. Use Reel Pilot's own capture below.
- **Opening an unread chat marks it as seen** on the account you're testing with. Use a
  test account, or chats that are already read.

## Capturing a screen

**From the app (any build).** Settings → long-press the version label → **Diagnostics** →
**Capture Instagram screen**, then switch to Instagram within a few seconds. Back in Reel
Pilot you get:

- the **Matcher report**: what detection made of the screen, including every shared item
  it found and the signal that matched it;
- the **tree dump**;
- **For a bug report → Copy**: the layout as XML with all text removed, which is safe to
  paste into an issue.

**For a test fixture (debug build + adb).** This keeps the text, because the sanitizer
needs it to give creators stable pseudonyms:

```sh
adb shell am broadcast -a com.r4reetik.reelpilot.DEV_DUMP --es name thread_group -p com.r4reetik.reelpilot
adb shell run-as com.r4reetik.reelpilot cat files/dumps/thread_group.xml > thread_group.raw.xml
scripts/sanitize-dump.py thread_group.raw.xml -o app/src/test/resources/fixtures/ig461_thread_group.xml
rm thread_group.raw.xml
```

The dump is taken by the running service, so it works while a reel plays and doesn't
disturb Instagram. In the new chat (above) the sanitizer can't tell creators from other
text, since there are no ids, so they come out `[redacted]`; give them placeholders by hand
if a test needs them. It includes Reel Pilot's extra attributes (`row-index`, `row-count`,
`scroll-forward`, `scroll-backward`), which the tests need. `*.raw.xml` files are
git-ignored.

[`scripts/sanitize-dump.py`](../scripts/sanitize-dump.py) changes the dump like this:

- creators become `creator1`, `creator2`… (stable within a file);
- captions become `caption1`…;
- every other text and description becomes `[redacted]`, except emoji and a short allowlist
  of Instagram's own labels;
- long digit runs in ids are zeroed.

**Read the result before committing it.** No real name, username, message or photo
belongs in this repository.

Other debug-build helpers: `DEV_SCAN` (log what detection sees), `DEV_IDS` (log every id on
screen), `DEV_NAV --es dir play|fwd|back` (press a control), `DEV_ROW --ei row N` (jump the
list and log where it landed). Logs go to `adb logcat -s ReelPilot`.

## When Instagram changes something

1. Note the Instagram version (Android Settings → Apps → Instagram). Rollouts are gradual,
   so two phones on the same version can differ.
2. Capture the broken screen (above) and look at the Matcher report: which role came back
   empty?
3. Find the node that used to carry that id in the new dump. Add its new id to the **front**
   of the role in `IgIds` and keep the old one, because older versions stay in use for months.
   If the structure changed rather than just a name, the reading belongs in `Matcher`.
4. Add the sanitized capture as `igNNN_<screen>.xml`, add its expectations to
   `MatcherFixtureTest` (the "classifies every captured screen" test requires one per
   fixture), and check that the test fails without your fix.
5. Run `./gradlew testDebugUnitTest`, then try it on a device.
6. Add a **Fixed** entry to the changelog that names the Instagram version, and update the
   history below.

## History

| Instagram | What changed | What Reel Pilot does |
|---|---|---|
| 460 | The chat's header has its view ids back (`header_title`, `header_avatar`…), and the message list starts below it. Nothing else Reel Pilot reads changed. | Reads the title by its id again, and tells a group by the two pictures in its header, on 458 as well. |
| 458, some accounts | The whole message list became Compose inside `direct_thread_lazy_column_host`: no ids, no row numbers, no row jumps, spring-eased page scrolls. | Reads it by its structure (`ComposeChat`), tracks positions across its own scrolls, waits for scrolls to stop. |
| 458 | The chat header became Compose: `header_title` and `header_avatar` are gone. Shared posts open in the clips viewer like reels. The inbox became Compose. Story replies are quoted inside `context_reply_context_message_container`. | Reads the title from the header's first text, detects groups by other signals, reads the viewer author from "Post by …" too, and skips quoted cards. |
| Earlier builds (captured mid-2026) | View-based header with `header_title` / `header_avatar`. | The `legacy_*` fixtures keep these paths tested. They were taken with `uiautomator`, so they carry no row info: the Navigator then tracks positions, as in the new chat. |
