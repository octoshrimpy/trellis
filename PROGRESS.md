# Progress

**Current phase:** 1, rendering proof of concept

## Done
- Phase 0: surveyed existing projects, checked 26.3 client and Paper/CraftEngine APIs, proved the shared core.

## Decisions
- **Name:** Trellis (working title).
- **One layout engine.** `core` is dependency-free Java. The server runs it; TeaVM (build time only)
  compiles the same classes to JavaScript for the studio. No second implementation to keep in step.
- **Own code, MIT references.** Glyphwork (MIT), Canvas (MIT), Calinea (MIT) and skdialogs (MIT) may be
  reused with attribution. DialogEngine and CraftEngine are GPL-3.0: reference only, no code copied.
- **No core shader** (Canvas uses one to hide the focus outline).
- **CraftEngine:** contribute to its pack through `AsyncResourcePackGenerateEvent`, which gives the
  pack folder before it is zipped. No second pack, no hardcoded paths.

## Findings (read from the 26.3 client and server classes)
- Bitmap advance = `(int)(0.5 + actualWidth * scale) + 1`; actualWidth runs to the rightmost column with
  a non-zero alpha. Cell width is irrelevant.
- Clicks are tested per glyph; a style counts only if it has a click event. Glyphwork reports the last
  match wins and alpha-1 glyphs still count: to be confirmed in game.
- `plain_message` is a centred multi-line text widget with a max width. Lines are centred one by one,
  so all lines must end at the same x.
- A dialog body is one scrollable vertical list: body elements, then inputs. Native inputs can't be
  placed inside a custom layout, only below it.
- Paper's dialog API and Adventure's sprite object components are available.
- The CraftEngine link in the brief is dead; the repository is `Xiao-MoMi/craft-engine`.

## Open questions
- Does replacing a dialog reset unsent native input values and the scroll position?
- Do sprite object components draw in dialog bodies at the expected 8 px size?

## Tests performed
- TeaVM: records, sealed switch patterns, streams and astral characters give the same output as the JVM.

## Tests not performed
- Nothing has been looked at in a Minecraft client yet.
