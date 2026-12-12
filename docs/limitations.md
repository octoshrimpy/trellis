# Limitations

What Minecraft doesn't allow:

- **Dialogs can't be changed, only sent again.** Every click that changes something draws the dialog anew. What this does to the scroll
  position hasn't been checked in the game; see the [checklist](acceptance.md).
- **The drawn part gets a white outline when it's clicked**, until the redrawn dialog arrives. It marks the keyboard focus and can't be
  turned off, so every layout has a frame of its own on the same pixels, which covers it. The tokens `frameBorder` and `frameBackground`
  change its colors. `frame: false` removes it, and the outline blinks again. The frame is 10 pixels outside the layout, so a
  320 wide layout needs a window of 340 to show all of it.
- **Text is typed on a separate screen.** Nothing native fits into a drawn layout.
- **Hovering can't be noticed.** The client tells the server about clicks, never about where the mouse is. So there is no hover event and
  nothing can light up. `tooltip` works on every component, and covers its label and its field.
- **No dragging.** A slider is moved by clicking on its track.
- **The window's size is unknown** to a server. Too wide layouts are cut off.
- **Item pictures are flat.** Blocks show their side or front, not the 3D model. 47 items that Minecraft draws specially, such as
  chests, beds, shields and banners, have no picture.
- Screen readers get the drawn texts in drawing order, with no word on what is a control.

What Trellis doesn't do:

- Letters come from one built-in pixel font with Latin and Cyrillic letters and common signs. Anything else is shown as a box, with a
  warning. Other fonts can't be added, because the server, the studio and the pack all have to know their exact widths.
- A layout can be 4000 components large, after repeating. It isn't free: 400 separate buttons take about 0.1 seconds to draw and 0.7 MB to
  send at every click. Use `list`, tabs or pages for long contents.
- Layouts in datapacks that plugins bring along aren't read, only those in the world's `datapacks` folder.
- Skript: names in list variables are sorted, because Skript does that.
- CraftEngine icons need a second `/ce reload pack`.
