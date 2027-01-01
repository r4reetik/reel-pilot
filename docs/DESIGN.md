# Design

Reel Pilot looks like the signs beside an airport taxiway. They solve the same problem as this
app: tell someone who is busy with something else where they are and which way to go.

| Sign | Means | In the app |
|---|---|---|
| Black, yellow lettering, yellow line set in from the edge | You are here | App and screen names, the number of the current setup step |
| Yellow, black lettering, an arrow | This way | The main button on a screen, Back, the floating play button |
| Red, white lettering | Stop | Setup isn't finished, both control styles are off |

The control bar over a reel uses the black sign with yellow arrows, because it sits on top of
someone's video and should be the quieter of the two.

## Rules

- **Yellow means "press this".** One yellow button per screen. Don't use it for decoration.
- **An arrow means the button takes you somewhere else.** "Open App info" has one, "Agree"
  doesn't.
- **Red means the app can't work until you do something.** Nothing else is red. When all is
  well, say so in plain text: no green ticks or coloured badges.
- **Structure comes from rules and type.** A thick line starts a section, a thin one separates
  rows. No cards, shadows, gradients or tinted boxes.
- **Corners are 4 dp**, and 8 dp on the two controls that float over Instagram.
- **Sign lettering is the phone's own condensed bold** (`sans-serif-condensed`), in sentence
  case. Everything you read rather than glance at is the normal system font at 15 sp or more.
  Nothing is downloaded or bundled.
- **Never use colour alone.** A switch's block moves and fills. A slider is thicker on one side
  of its thumb. An arrow with nothing further that way runs into a bar as well as turning grey.
- **Keep away from purple, pink and orange.** Reel Pilot isn't connected to Instagram and
  shouldn't look as if it is.

## Colours

Defined in [`ui/theme/Color.kt`](../app/src/main/java/com/r4reetik/reelpilot/ui/theme/Color.kt)
and, for the icon and the floating controls,
[`res/values/colors.xml`](../app/src/main/res/values/colors.xml).

| | Light | Dark |
|---|---|---|
| Page | `#FFFFFF` | `#17191B` |
| Text | `#17191B` | `#F4F5F5` |
| Secondary text | `#4C5155` | `#B4BABE` |
| Outline of a control | `#6A7075` | `#8A9196` |
| Sign yellow / black / red | `#FFC61A` / `#17191B` / `#C4281C` | the same |

### Contrast

[WCAG 2.2](https://www.w3.org/TR/WCAG22/) level AA asks for 4.5:1 for text and 3:1 for the parts
of a control you need to see.

| Pair | Needs | Light | Dark |
|---|---|---|---|
| Text on the page | 4.5 | 17.6 | 16.1 |
| Secondary text on the page | 4.5 | 8.0 | 9.0 |
| Black on yellow, yellow on black | 4.5 | 11.2 | 11.2 |
| White on red | 4.5 | 5.7 | 5.7 |
| Red sign against the page | 3 | 5.7 | 3.1 |
| Switch that is off, rest of a slider | 3 | 5.0 | 5.5 |
| Focus ring | 3 | 17.6 | 11.2 |
| Bar: arrows / ✕ / arrow at the end | 3 | 11.2 / 9.0 / 5.5 | the same |

Yellow on white is only 1.6:1, so on a light page a yellow sign always has a black edge. That
edge is also why the floating play button shows up on any background: against every grey from
black to white, either the yellow or the black reaches 3:1. These figures are for solid
controls; turning down the opacity in Settings lowers them, which is why the setting previews
each control over white and black. The preview is drawn by the same view that floats over
Instagram, so change a control in `overlay/` and the setting follows.

`PaletteContrastTest` checks every pair in both themes, and that the two colour files agree. Add
a pair there when a screen starts using a new one.

Also check by hand when you change a screen: text at 200% (Settings → Display → Font size),
dark theme, TalkBack, and that everything you can press is at least 48 dp high.

## Where it comes from

- [FAA Aeronautical Information Manual, 2-3](https://www.faa.gov/air_traffic/publications/atpubs/aim_html/chap2_section_3.html):
  the signs themselves.
- [Teenage Engineering](https://teenage.engineering/) and [Ableton](https://www.ableton.com/en/):
  square corners, no shadows, flat colour, and one strong colour that always means something.
- [Vitsœ](https://www.vitsoe.com/us): bold left-aligned headings and thin lines instead of boxes.
- [GOV.UK task list](https://design-system.service.gov.uk/components/task-list/): setup as ruled
  rows, where finished steps are the quietest so the eye goes to what's left.

## Artwork

`store/play-icon-512.svg` and `store/feature-graphic.svg` are the sources of the images in
`fastlane/metadata/android/en-US/images/`. The icon is a sign array: the way back, the reel
that's playing, the way on. The launcher icon has the same geometry in
`res/drawable/ic_launcher_*.xml`, and the arrow is the outline in `ui/theme/SignArrow.kt`.
