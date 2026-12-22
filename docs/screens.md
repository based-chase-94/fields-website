# In-store menu boards (`site/screens/`)

The three TVs in the store each have a player that opens a URL: a XOGO Mini today, and
the Fields Boards app on an onn 4K Pro box once that pilot works (`player/README.md`). The
URL is a page here that draws the board live: the grass loop as a background
video, the menu on top. It replaces the baked 4K videos from fields-digital-menu,
so a menu change is a JSON edit and a push, not a re-bake and a hand-off.

| Board | TV | URL |
|---|---|---|
| House Bowls | left | `https://fieldsbowls.com/screens/7upeczte/house-bowls/` |
| Grain Bowls + Grow Your Own (steps 1–2) | centre | `https://fieldsbowls.com/screens/7upeczte/grow-your-own/` |
| Proteins + Upgrades (steps 3–4) | right | `https://fieldsbowls.com/screens/7upeczte/proteins-upgrades/` |

`7upeczte` is just an unlisted path segment. It isn't a secret (this repo is
public): `X-Robots-Tag: noindex` in `site/_headers` and the robots meta tag keep the
pages out of search. They aren't in `sitemap.xml`, and deliberately not in
`robots.txt` either: a `Disallow` would advertise the path and hide the noindex
from crawlers. To change the code: `CODE` in `tools/build-screens.py`, the
`/screens/<code>/*` block in `site/_headers`, and the URLs in XOGO (or `BASE` in
`player/src/com/fieldsbowls/boards/Boards.java`, then a new APK on each box).

## Changing the menu

1. Edit `source/menu/menu.json`. The website menu reads the same file.
   - `boardLines` are each description's lines on the board (we break lines by
     hand, as Figma does). They must spell out `ingredients` exactly: the build
     stops if they don't.
   - `boardKicker` is House Bowls' top-right line, `note` its footer. `buildYourOwn.boardHours`
     is the hours line under the House Bowls.
   - `grainBowls` (4 fit, centre TV) work like the House Bowls (6 fit). The website menu
     doesn't show Grain Bowls yet.
   - Steps: `boardTitle` / `boardDetail` are the board's wording ("Pick 2 field bases"), which
     can differ from the website's `title` / `detail`; `*stars*` mark the words set in Sunshine.
     Step 2's `aside` is the "+$0.85 each for extras" line.
   - Greens + Grains: `boardRows` is the board's 2 rows of 3, with its own wording ("Romaine").
     Field Ingredients: `boardColumns` is its 2 columns of up to 8; a cell can hold two names
     that share a row (`["Cilantro", "Chives"]`). Both must have as many names as `items`.
   - Proteins and Upgrades come straight from their lists (7 rows each fit). Prices are
     formatted for you.
   - Dressings: `boardColumns` is the board's 5 + 6 layout with its own wording
     ("Honey Vinaigrette", "Lime or Lemon Wedge"); `|` breaks a name over two lines.
     It must have as many names as `items`.
   - `footnotes` close the Proteins + Upgrades board.
   - Some lettering is Figma's, exported as vectors in `source/screens/vectors/`:
     "Grow your Own", "Starts at **$9.95**", the step numbers, and
     "Order online @ fieldsbowls.com". Changing `startsAt` stops the build until a
     new price is exported from Figma.
2. `python3 tools/build-screens.py` (and `python3 tools/build-menu.py` for the website).
   The build stops if a line runs out of its column.
3. Commit and push to `main`. Cloudflare deploys in about a minute. Each TV checks
   for a new build every 2 minutes and reloads at the loop's seam, so the change is
   on screen within about 3 minutes. Nobody touches XOGO.

## What the page does

- **Layout:** a fixed 3840×2160 stage with Figma's numbers (file "Menus - Other Print",
  page "Lunch Boards - Latest", frames "LEFT - House", "CENTER - Grain + GYO 1+2" and
  "RIGHT - GYO 3"), scaled to whatever the player's browser reports.
- **Lettering:** Midstar and Heart of the Land are licensed and can't be served,
  so they ship as SVG outlines (`tools/scripttype.py`). The build lays the board out
  with the real fonts in headless Chromium (`tools/screens-measure.mjs`) and puts
  each outline exactly where the text was. Fredoka (OFL) is a self-hosted webfont.
- **Vertical metrics:** every face is pinned to its hhea metrics with
  `ascent-override`/`descent-override`. Chromium on Linux/Android otherwise uses
  Midstar's OS/2 typo metrics, which moves the title about 100 px. The boards were
  matched to Figma on a Mac (hhea), so this keeps every player identical to that.
- **Background:** `source/video/screens/<board>-1080.mp4` (default, about 14 MB) and
  `-2160.mp4` (`?video=4k`, about 22 MB), from `bash tools/encode-screen-loops.sh`.
  Same look as the TV masters (brightness 0.85, blur σ3, frame-exact crossfaded
  loop), no text, each rotated to start at its board's moment. Cloudflare caps a
  static file at 25 MiB; the build refuses anything bigger. The still
  (`source/screens/grass-<board>.jpg`) sits underneath, so a video that fails
  never leaves a black screen.
- **Updates:** `site/screens/<code>/version.json` holds the build id. The page polls
  it (no-store), fetches the new page to be sure it's complete, then reloads when
  the loop wraps. It also reloads itself at 4 AM daily.
- **Offline:** `sw.js` precaches the pages, font, stills and loops. Pages are
  network-first (4 s timeout), assets cache-first, with byte ranges answered from
  the cache so video keeps playing. A small dot bottom-right is faint green
  online, amber when running from cache.
- **Caching:** HTML, `version.json` and `sw.js` are `no-cache`. Everything in
  `site/screens/assets/` has a content hash in its name and is immutable for a year.

## Testing on a TV

- `?check` shows the build id, the player's real screen and viewport size, which
  loop is playing, whether the offline cache is active, and the 5% title-safe
  margin. (The Figma design runs past that margin by design; if a TV crops the
  edges, set its picture size to "Fit to screen".)
- `?video=4k` plays the 4K loop; `?video=off` shows the still only.

## Building

Needs `source/fonts/` (Midstar.otf, Heart-of-the-Land-Regular.otf,
Fredoka-VariableFont_wdth,wght.ttf; gitignored), `source/video/grass.mp4` for new
loops (gitignored), `pip install fonttools uharfbuzz brotli`, ffmpeg, and Node
with Playwright (`npm i -g playwright && npx playwright install chromium`).
