Build a complete, production-ready Minecraft dialog layout engine, Paper plugin, CraftEngine integration, Skript addon, and browser-based visual editor.

The project should make creating sophisticated Minecraft dialogs as approachable as writing simple HTML, while retaining enough flexibility to build complex interactive interfaces.

Do not merely scaffold the project or produce a proposal. Implement, test, document, and finish it.

==================================================
1. DESIGN PHILOSOPHY
==================================================

Follow KISS, YAGNI, DRY, and separation of concerns.

Primary goals:

- Simple things should be trivial to author.
- Complex things should be possible without modifying the engine.
- Prefer composition over specialized implementations.
- Sensible defaults everywhere.
- Progressive complexity.
- Preserve Minecraft's visual identity by default.
- No client-side mods.
- No external rendering services.
- No accounts, telemetry, subscriptions, analytics, or AI integrations.
- No vendor lock-in.
- No unnecessary runtime dependencies.
- All authoring formats should normalize into the same component tree.
- The browser editor must work entirely client-side.
- Authors should never need to understand Minecraft's font rendering hacks to build a dialog.
- Everything generated should be inspectable, editable, and exportable.
- Do not introduce a full programming language, CSS implementation, reactive framework, or virtual DOM.

Target Paper and Minecraft Java Edition 26.3 initially.

Verify the actual installed/latest applicable APIs before implementation. Do not assume that previous versions' APIs, mappings, capabilities, or examples remain correct.

CraftEngine and Skript are important integrations but should not be mandatory for the standalone core to function.

==================================================
2. RESEARCH EXISTING IMPLEMENTATIONS
==================================================

Before implementing the renderer, investigate the following projects, verifying their existence, current source, documentation, licenses, and actual capabilities:

- https://github.com/flyingfinger1/Glyphwork
- https://github.com/Chubbyduck1/Canvas
- https://github.com/resourcepack-ai/dialog-engine
- https://github.com/qheilmann/Calinea
- https://github.com/ch99q/skdialogs
- https://github.com/Xiao-MoMi/CraftEngine
- Paper's dialog APIs
- Minecraft's native dialog, text component, and font specifications

Learn from their implementations rather than blindly recreating solved problems.

Specifically investigate:

- Positive and negative spacing glyphs
- Vertical positioning using bitmap font ascent
- Glyph-level hit testing
- Transparent clickable glyphs
- Layer ordering
- Native item atlas sprites
- Custom item rendering
- Reusable nine-slice or tiled UI textures
- Pixel-accurate text measurement
- Dialog replacement without closing the GUI
- Native input collection
- State preservation between dialog replacements
- Dropdowns and toggle implementations
- Resource-pack generation and merging
- CraftEngine extension hooks
- Skript custom sections and expressions
- Datapack resource discovery and reload behavior

Reuse compatible, appropriately licensed code where doing so meaningfully reduces maintenance.

Preserve attribution and applicable licenses.

Do not copy proprietary or unlicensed code. Do not depend on hosted layout compilation services.

Treat all previously discussed rendering capabilities as hypotheses until verified against actual Minecraft behavior.

==================================================
3. PROJECT STRUCTURE
==================================================

Use a clean repository structure approximately like:

/
  core/
  paper/
  integrations/
    craftengine/
    skript/
  studio/
  assets/
  schema/
  examples/
  tests/
  docs/

Adjust this structure when justified by actual implementation needs. Avoid unnecessary Gradle modules or abstraction layers.

The logical architecture is:

Authoring formats
    |
    v
Normalized component tree
    |
    v
Data resolution
    |
    v
Layout calculation
    |
    v
Render primitives
    |
    v
Minecraft dialog components

The browser preview should consume the same layout specification and produce equivalent geometry.

Prefer a shared implementation where practical. Otherwise, maintain explicit cross-language conformance fixtures to ensure Java and JavaScript produce equivalent results.

Avoid implementing different layout semantics independently for each authoring interface.

==================================================
4. AUTHORING FORMATS
==================================================

Support:

1. JSON definitions inside datapacks.
2. YAML definitions for convenient human authoring.
3. Programmatic Java API.
4. Natural, indentation-based Skript syntax.
5. Browser-based visual editor.

All formats must normalize into the same canonical representation.

Support both concise shorthand and expanded syntax.

Simple example:

title: Server settings

body:
  - text: Configure your experience.
  - toggle: Particles
    bind: particles
    default: true
  - select: Difficulty
    bind: difficulty
    options: [Easy, Normal, Hard]
  - slider: Render distance
    bind: distance
    range: [2, 16]

actions:
  - button: Save
    submit: settings
  - button: Close

Advanced example:

- type: button
  id: purchase_button
  width: fill
  enabled: "{{ balance >= price }}"
  tooltip: Purchase this item
  children:
    - row:
        - icon: minecraft:emerald
        - text: Buy for {{ price }} emeralds
  on:
    click:
      emit: purchase
      args:
        item: oak_sapling
        quantity: "{{ quantity }}"

These are proposed authoring semantics, not rigid syntax requirements. Refine ambiguities and inconsistencies before implementation.

Establish a canonical schema and document it.

Do not create multiple overlapping ways to express the same thing unless the shorter version provides substantial authoring convenience.

Validate definitions and provide useful errors, including source file, component path, property name, and expected value.

Unknown properties should produce useful diagnostics instead of silently failing.

==================================================
5. FONT AND TEXT SYSTEM
==================================================

Reliable font metrics are foundational.

Do not assume players are using Minecraft's default font. They may have other resource packs, Unicode settings, or custom client fonts.

Ship a controlled, namespaced font family through the resource pack.

Use a suitably licensed, readable pixel font.

Monogram is a candidate. Investigate it and other appropriately licensed pixel fonts. Prefer something visually compatible with Minecraft.

Do not redistribute Mojangles or derivatives unless redistribution rights have been established.

Provide:

- Regular text
- Bold text
- Italic text if practical
- A spacing font
- Necessary vertically offset font variants

A fixed-width font is acceptable and may simplify the initial renderer. However, support proportional metrics when possible without introducing unnecessary complexity.

Important:

Minecraft bitmap font advances are not necessarily equal to the source atlas cell width. Verify the actual advance calculation.

Do not assume that using a monospace source atlas guarantees fixed-width Minecraft rendering.

Account for:

- Actual glyph advance
- Glyph bounds
- Line height
- Baseline
- Bold formatting
- Spaces
- Missing characters
- Unicode fallback
- Explicit newlines
- Styled text segments
- Word wrapping
- Long unbroken words

The browser editor must render using the same atlas and actual metrics used by the Minecraft client.

Avoid approximating the font with an unrelated browser font.

Implement positive and negative spacing glyphs using powers of two:

±1, ±2, ±4, ±8, ±16, ±32, ±64,
±128, ±256, ±512

Extend this range only if necessary.

Support composing arbitrary integer offsets.

Use the controlled font for all layout-critical text.

Document any unavoidable limitations involving unsupported characters, Unicode fallback, bidirectional text, and external resource packs.

==================================================
6. RENDERER
==================================================

The renderer should ultimately operate on a small number of primitives:

- Text
- Sprite
- Rectangle
- Border
- Hitbox
- Native input
- Positioned render group

Everything else should be built from these primitives.

Implement and validate:

- Horizontal positioning
- Vertical positioning
- Multiline rendering
- Overlapping elements
- Backgrounds
- Layer ordering
- Clickable regions
- Hover tooltips
- Transparent hitboxes
- Consistent row heights
- Predictable text wrapping
- Bounds checking
- Dialog replacement

Prefer a shader-free implementation.

Do not introduce custom core shaders unless a required capability cannot reasonably be implemented otherwise.

Native Minecraft item sprites should be used where possible.

Investigate the actual capabilities and limitations of atlas-based object text components, including:

- Vanilla items
- Animated textures
- Model-based items
- Custom CraftEngine items
- Custom sprites
- Sprite scaling
- Tooltips

Do not promise arbitrary native item rendering if the client only supports atlas sprites.

Provide a controlled fallback mechanism for unsupported items.

Avoid generating new font providers or textures for every dialog interaction.

Generate reusable assets in advance and represent dynamic content using those assets.

==================================================
7. LAYOUT ENGINE
==================================================

Build a small, predictable, Flexbox-inspired layout engine.

Required layout primitives:

- Row
- Column
- Grid
- Stack
- Wrap
- Spacer
- Canvas

Row and column:

- Gap
- Padding
- Alignment
- Justification
- Flexible child sizing
- Automatic dimensions

Grid:

- Number of columns
- Explicit column widths
- Equal-width columns
- Row and column gaps
- Column spans
- Row spans if reliable and reasonably simple

Stack:

- Layered children
- Alignment
- Explicit layer ordering

Wrap:

- Children flow horizontally and wrap onto new lines.

Spacer:

- Fixed size or fills remaining space.

Canvas:

- Absolute positioning.
- Optional layering.
- Allows advanced interfaces that do not fit ordinary layouts.

Shared layout properties where applicable:

- width
- height
- minWidth
- maxWidth
- minHeight
- maxHeight
- padding
- margin
- gap
- align
- justify
- grow
- shrink
- background
- border
- visible
- enabled
- tooltip
- id
- style

Support:

- Fixed pixel sizes
- Automatic sizing
- Fill available space
- Percentage dimensions where the parent dimension is known

Use integer GUI-pixel coordinates.

Do not expose several competing positioning systems.

Implement measurement and arrangement as distinct operations.

Resolve sizing predictably and document behavior when constraints conflict.

Handle overflow deliberately. Do not silently overlap, truncate, or wrap into adjacent columns.

Absolute positioning must be available but never necessary for ordinary dialogs.

==================================================
8. BUILT-IN COMPONENTS
==================================================

Implement the following component vocabulary using composable primitives.

DISPLAY:

- Text
- Heading
- Paragraph
- Icon
- Image
- Item
- Entry (icon, heading, description)
- Divider
- Spacer
- Panel
- Card
- Badge
- Progress bar
- Repeated icon meter

INPUT:

- Button
- Toggle
- Checkbox
- Select / dropdown
- Cycling selector
- Radio group
- Segmented selector
- Slider
- Numeric stepper
- Text input
- Multiline text input

NAVIGATION:

- Tabs
- List
- Pagination
- Breadcrumbs
- Back
- Close

ADVANCED:

- Canvas
- Reusable component
- Conditional component
- Repeated component

Most built-in components should be compositions or templates, rather than separate rendering engines.

Authors should be able to use any component inside any appropriate container.

For example:

- A button can contain an icon and text.
- A card can contain a grid.
- A dropdown option can contain text and an icon.
- A tab can contain another dialog layout.

Do not create specialized shop, skill-tree, inventory, quest, or leaderboard engines. Those should emerge naturally from general-purpose components.

Do not implement drag-and-drop item movement or arbitrary inventory manipulation unless necessary for a generic dialog capability.

==================================================
9. INTERACTIVE CONTROLS
==================================================

Support both native Minecraft inputs and custom-rendered controls.

Choose the appropriate implementation based on actual client capabilities.

Native dialog input types should be used when they provide meaningful advantages, including text editing, keyboard navigation, and genuine slider dragging.

Custom-rendered controls should support:

- Independently positioned buttons
- Toggle switches
- Checkboxes
- Dropdowns
- Radio buttons
- Segmented selectors
- Numeric steppers
- Tabs
- Pagination
- Discrete click-position sliders

Do not pretend that custom glyph controls can receive arbitrary mouse movement, drag events, or keyboard input unless those capabilities are actually available.

For dropdowns:

- Separate labels from stored values.
- Support disabled options.
- Support selected-state styling.
- Open above or below when appropriate within known layout bounds.
- Use explicit open/closed state.
- Close after selection.
- Support pagination or a secondary selection dialog for long option lists.

For text inputs:

Use native Minecraft text input.

If native inputs cannot be positioned inside the custom-rendered body, open a small native input dialog, collect the result, and return to the previous dialog while preserving state.

Use the same approach for genuinely draggable sliders when necessary.

Investigate whether native inputs and custom glyph interactions can coexist without losing unsubmitted client-side values.

Never silently discard text edits during a redraw.

Support both:

- Immediate-change controls
- Draft values with explicit submit/cancel

Use native buttons and controls when doing so improves accessibility or reliability.

Document limitations involving keyboard navigation and screen readers for custom-rendered controls.

==================================================
10. STATE AND EVENT SYSTEM
==================================================

Use an event-driven architecture.

Do not continuously redraw or poll the client.

Basic lifecycle:

Player interaction
    -> Validate event
    -> Update state
    -> Notify listeners
    -> Recalculate layout if needed
    -> Render updated dialog

Each open dialog has a session containing:

- Player identity
- Dialog identifier
- Session identifier
- Revision
- Context data
- Committed values
- Draft values when applicable
- UI-only state
- Navigation history
- Registered handlers

Clearly separate:

1. Application data
2. Form values
3. Transient UI state

For example, a dropdown's expanded state should not become a persistent player preference.

Required events:

- open
- close
- click
- change
- submit
- cancel

Support control IDs and stable values.

Use Paper's custom click callback mechanisms where supported.

Investigate the exact available payload and callback APIs.

Do not construct privileged commands by interpolating untrusted input.

Validate:

- Player identity
- Active dialog session
- Dialog revision
- Control ID
- Allowed event
- Allowed value
- Data type
- Permissions
- Relevant gameplay state

Reject stale, fabricated, duplicated, or unauthorized actions appropriately.

Support inexpensive rate limiting and prevent accidental double submissions.

Clean up sessions when players disconnect, dialogs close, plugins reload, or sessions expire.

Where close events are not reliably available, use appropriate lifecycle handling without claiming impossible guarantees.

Keep server-side state as the source of truth.

Do not implement a general-purpose reactive framework.

A simple state update followed by a deterministic redraw should be sufficient for most dialogs.

==================================================
11. ACTIONS
==================================================

Support a consistent declarative action vocabulary:

- close
- open
- back
- set
- toggle
- emit
- submit
- cancel
- command
- function
- refresh

Examples:

- button: Settings
  open: example:settings

- button: Enable particles
  toggle: particles

- button: Purchase
  emit: purchase

- button: Save
  submit: settings

- button: Close

Support structured event arguments:

on:
  click:
    emit: purchase
    args:
      item: "{{ item.id }}"
      quantity: "{{ quantity }}"

Avoid arbitrary code execution.

Commands and datapack functions must use an explicit and documented execution context.

Never accidentally elevate a player's permissions.

Allow server operators to control which command-based actions are permitted.

Treat event arguments as untrusted until validated by the associated gameplay handler.

==================================================
12. DATA BINDING
==================================================

Support simple declarative bindings:

state:
  particles: true
  difficulty: normal
  distance: 8

body:
  - toggle: Particles
    bind: particles

  - select: Difficulty
    bind: difficulty
    options:
      peaceful: Peaceful
      easy: Easy
      normal: Normal
      hard: Hard

  - slider: View distance
    bind: distance
    range: [2, 16]

Support simple interpolation:

- text: "Balance: {{ player.balance }} emeralds"

Support conditional visibility:

- text: You cannot afford this item.
  visible: "{{ balance < price }}"

Support repetition:

- grid: 3
  children:
    - repeat: items
      as: item
      template:
        card:
          - icon: "{{ item.material }}"
          - text: "{{ item.name }}"
          - text: "{{ item.price }} emeralds"
          - button: Buy
            enabled: "{{ balance >= item.price }}"
            on:
              click:
                emit: purchase
                args:
                  item: "{{ item.id }}"

Use a deliberately restricted expression evaluator.

Allow:

- Property access
- Literal values
- Arithmetic
- Comparisons
- Boolean operations
- Basic conditional expressions if useful

Do not allow:

- Arbitrary JavaScript
- Arbitrary Java calls
- Reflection
- File access
- Network access
- General-purpose scripting

Preserve underlying value types instead of converting every expression result into a string.

Handle missing values with useful diagnostics and explicitly documented defaults.

Prevent recursive templates, excessive expansion, and pathological expressions from consuming unreasonable resources.

==================================================
13. REUSABLE COMPONENTS AND THEMES
==================================================

Allow authors to define reusable components without Java.

Example:

components:
  changelog_entry:
    params: [icon, title, description]
    body:
      - row:
          - icon: "{{ icon }}"
            size: 16
          - column:
              - text: "{{ title }}"
                style: heading
              - text: "{{ description }}"
                style: muted

Usage:

- use: changelog_entry
  icon: minecraft:bucket
  title: Critter buckets
  description: Carry small animals in buckets.

Support:

- Local components
- Namespaced reusable components
- Component parameters
- Parameter defaults
- Optional child content where useful

Implement themes using a simple token and named-style system.

Example:

theme: vanilla

styles:
  heading:
    color: yellow
    bold: true

  muted:
    color: gray

  danger:
    color: red

  card:
    padding: 6
    background: panel

Theme tokens should control:

- Colors
- Fonts
- Spacing
- Backgrounds
- Borders
- Button appearance
- Selected states
- Disabled states
- Widget appearance

Ship an understated vanilla-inspired default theme.

Avoid reproducing CSS selectors, cascading specificity, inheritance complexity, or browser layout rules.

Use a simple and documented precedence order:

Engine defaults
    -> Theme defaults
    -> Named styles
    -> Explicit component properties

==================================================
14. DATAPACK INTEGRATION
==================================================

Datapacks are a first-class authoring mechanism.

Introduce namespaced resources in a dedicated directory, separate from Minecraft's native dialog registry.

For example:

data/
  everhaven/
    dialog/
    layouts/
      whatsnew.json
      settings.json
      merchant.json
    components/
      changelog_entry.json
    themes/
      default.json
    function/

Choose final resource directory names carefully and document them.

The plugin should discover custom layout definitions from active datapacks.

Support:

- Folder datapacks
- ZIP datapacks
- Namespaces
- Pack precedence
- Resource overrides
- Reloading
- Reusable components
- Themes
- Validation

Use appropriate supported server APIs where available.

If custom resource discovery requires a compatibility layer or controlled filesystem access, isolate and document it.

Do not assume a custom directory will automatically become a native Minecraft registry.

Provide commands approximately like:

/layout show <player> <namespace:id>
/layout reload
/layout validate <namespace:id>
/layout list
/layout inspect <namespace:id>

Commands should use permissions and provide useful completion and error messages.

Support invoking datapack functions through validated actions.

Where useful, support scoreboard and command-storage data as explicit binding sources.

Do not introduce hidden global variables or unsafe implicit execution contexts.

A static dialog example:

{
  "title": "What's new on Everhaven",
  "width": 360,
  "body": [
    {
      "grid": 2,
      "gap": 8,
      "children": [
        {
          "entry": "Critter buckets",
          "icon": "minecraft:bucket",
          "text": "Carry small animals in buckets."
        },
        {
          "entry": "Mob cards",
          "icon": "minecraft:name_tag",
          "text": "View mob health, age and equipment."
        }
      ]
    }
  ],
  "actions": [
    {
      "button": "Close"
    }
  ]
}

Opening this should require no knowledge of font spacing, pixel placement, or native dialog internals.

==================================================
15. STANDALONE VANILLA EXPORT
==================================================

The compiler and editor should support exporting static dialogs that do not require the runtime plugin.

Export:

- Native Minecraft dialog JSON
- Required font definitions
- Required font textures
- Required UI glyph assets
- Resource-pack metadata where applicable
- Optional complete datapack/resource-pack ZIP archives

Use Minecraft-supported click events, command actions, and dialog references wherever possible.

Native vanilla export cannot reproduce arbitrary runtime behavior.

Clearly distinguish between:

- Fully portable static layouts
- Layouts with native vanilla interactions
- Layouts requiring the Paper runtime

Validate export compatibility.

If a layout requires a runtime feature, explain exactly which component or action requires it.

Do not silently export a broken approximation.

==================================================
16. CRAFTENGINE INTEGRATION
==================================================

Provide an official CraftEngine integration.

CraftEngine already handles custom items, textures, fonts, and resource-pack generation.

Reuse its infrastructure where practical.

Investigate and implement against its actual supported extension APIs and pack generation lifecycle.

The integration should:

- Register or contribute required fonts.
- Register spacing glyphs.
- Contribute reusable UI textures.
- Resolve custom item IDs.
- Resolve custom sprites and textures where supported.
- Participate in resource-pack generation.
- Avoid conflicting namespaces.
- Avoid duplicating assets.
- Avoid overwriting existing resource-pack content.
- Avoid replacing CraftEngine's resource-pack delivery mechanism.

A server already using CraftEngine should not need to manage a second resource pack merely to use this engine.

Do not hardcode filesystem paths or undocumented CraftEngine internals when a supported alternative exists.

If a true native extension mechanism is not available, implement a normal Paper addon with optional CraftEngine integration and clearly document the distinction.

Provide an independent resource-pack generation path for servers without CraftEngine.

Support exporting a CraftEngine-compatible resource pack from the browser editor.

Do not introduce core shader conflicts.

==================================================
17. SKRIPT INTEGRATION
==================================================

Skript support is a primary feature.

Do not make Skript authors construct Java objects, manually create text components, concatenate spacing glyphs, or write reflection code.

Provide natural indentation-based sections for constructing dialogs.

Illustrative syntax:

command /settings:
    trigger:
        create layout dialog "Settings":
            width 320

            text "Configure your experience"

            grid with 2 columns:
                toggle "Particles":
                    bind to "particles"
                    default true

                select "Difficulty":
                    options "Easy", "Normal", "Hard"
                    default "Normal"

                slider "Render distance":
                    range from 2 to 16
                    default 8

            actions:
                button "Save" with id "save"
                button "Close"

        show last created layout to player

Determine exact syntax based on Skript's real parser, section APIs, expression APIs, and conventions.

Avoid ambiguous syntax and conflicts with existing addons.

Support ordinary Skript control flow inside layout-building sections:

- Loops
- Conditions
- Variables
- Functions
- Dynamic expressions

Example:

create layout dialog "Inventory":
    grid with 4 columns:
        loop all items in player's inventory:
            card:
                icon loop-item
                text name of loop-item
                text "%item amount of loop-item%"

Support loading externally defined layouts:

load layout "everhaven:merchant" into {_ui}

set layout data "merchant.name" of {_ui} to "Blacksmith"
set layout data "items" of {_ui} to {_items::*}

show {_ui} to player

Support:

- Opening layouts
- Closing layouts
- Loading definitions
- Constructing layouts
- Supplying context data
- Reading and writing control values
- Refreshing
- Navigation
- Receiving events
- Accessing event arguments
- Accessing the relevant player
- Identifying the dialog and control

Illustrative event syntax:

on layout change:
    if layout id is "settings":
        set {settings::%player's uuid%::%control id%} to new value

on layout submit:
    if layout id is "settings":
        set {settings::%player's uuid%::particles} to layout value "particles"
        set {settings::%player's uuid%::difficulty} to layout value "difficulty"

Provide an idiomatic, practical API for maps, lists, item stacks, entity information, and other dynamic values.

Prefer existing Skript types where possible.

Ensure generated dialog builders are isolated per execution. Do not use an unsafe global "last created dialog" implementation.

Support a documented fallback expression-based builder API if some advanced section syntax is not practical.

==================================================
18. JAVA API
==================================================

Provide a small, stable, documented Java API.

Allow other plugins to:

- Construct component trees.
- Load namespaced layouts.
- Pass context data.
- Register event handlers.
- Open and close dialogs.
- Update state.
- Refresh dialogs.
- Register reusable components.
- Supply custom data providers.
- Supply sprite resolvers.

Use predictable naming, immutable definitions where appropriate, and explicit session ownership.

Do not expose internal NMS classes unnecessarily.

Keep Minecraft-version-specific implementation details behind a narrow compatibility boundary.

Prefer Paper APIs over direct packets or NMS.

Use NMS only where required and isolate it.

Do not prematurely create support for multiple Minecraft versions. Establish one working target version first.

==================================================
19. BROWSER STUDIO
==================================================

Build a static, entirely client-side visual editor suitable for GitHub Pages.

No backend.
No account.
No external compilation service.
No telemetry.
No AI credits.
No subscription.
No required CDN requests.

Prefer a minimal, maintainable HTML/CSS/JavaScript application.

A single-file distributable is desirable if it remains maintainable.

Use few dependencies, with explicit justification for each.

The application should remain functional offline after loading.

UI:

- Component hierarchy on the left.
- Minecraft-accurate preview in the center.
- Selected component properties on the right.
- Source editor available as a toggleable panel.
- Compact toolbar.
- Import/export controls.
- Undo/redo.
- Clear validation diagnostics.

Aesthetic:

- Clean, compact, understated.
- Light and dark modes.
- Slightly rounded editor controls.
- No gradients.
- No unnecessary shadows.
- Comfortable typography.
- Minecraft-styled preview, distinct from the editor chrome.

Support:

- Add components.
- Remove components.
- Duplicate components.
- Reorder components.
- Nest components.
- Edit properties.
- Edit component IDs.
- Edit state.
- Edit themes.
- Define reusable components.
- Preview data bindings.
- Preview conditional visibility.
- Preview repeated content.
- Interact with preview controls.
- Preview multiple GUI widths and scales.
- Inspect calculated element bounds.
- Highlight layout overflow.
- Simulate hitboxes.
- Inspect generated JSON.
- Switch between visual and source editing without losing information.

Use the component hierarchy for initial editing rather than investing heavily in drag-and-drop canvas editing.

Absolute canvas placement can expose drag handles if straightforward, but it should not become the central authoring workflow.

The preview must reflect actual Minecraft limitations rather than showing impossible browser-only controls as if they work in-game.

Clearly identify native input controls, simulated controls, and runtime-only features.

Implement local project persistence and an explicit downloadable project format.

Do not rely exclusively on localStorage. Users must be able to save, move, version-control, and recover their projects.

==================================================
20. STUDIO ASSETS AND EXPORTS
==================================================

Allow optional local import of:

- Minecraft client JAR
- Resource-pack ZIP
- CraftEngine-generated resource pack
- Custom font atlases
- Custom textures

Use these assets locally inside the browser.

Do not upload them anywhere.

Do not redistribute Mojang assets without authorization.

Protect ZIP imports against excessive expansion, malformed archives, and unsafe paths.

Exports:

1. Canonical project JSON.
2. Layout JSON.
3. Layout YAML.
4. Editable Skript definition where representable.
5. Native Minecraft dialog JSON.
6. Standalone datapack.
7. Standalone resource pack.
8. CraftEngine-compatible pack assets.

Do not claim arbitrary handwritten Skript can be losslessly imported into the visual editor.

Programmatic Skript may contain loops, gameplay logic, or expressions that are not statically representable.

Clearly distinguish supported generated Skript from arbitrary Skript code.

JSON and YAML should round-trip through the editor without losing supported properties.

Provide source-format documentation and JSON Schema.

==================================================
21. TESTING AND EXAMPLES
==================================================

Create automated tests for:

- Schema validation
- Shorthand normalization
- Component expansion
- Data binding
- Conditional visibility
- Repeat expansion
- Text measurement
- Styled text measurement
- Wrapping
- Positive spacing
- Negative spacing
- Layout calculation
- Nested containers
- Grid spans
- Overflow
- Hitbox bounds
- State updates
- Event validation
- Stale event rejection
- Session cleanup
- Datapack precedence
- Datapack loading
- ZIP handling
- Resource-pack generation
- Static exports
- Editor round trips

Create shared fixtures for Java/browser geometry parity.

Use golden render fixtures for important layouts.

Test malformed and adversarial input.

Test deeply nested definitions and large repeated collections.

Add reasonable configurable resource limits.

Provide actual working examples:

A. Two-column changelog

B. Settings menu:
   - Toggle
   - Checkbox
   - Dropdown
   - Slider
   - Text input
   - Save/cancel

C. Merchant:
   - Dynamic items
   - Icons
   - Prices
   - Conditional buy buttons
   - Pagination
   - Structured events

D. Mob inspection card:
   - Entity name
   - Health meter
   - Age
   - Owner
   - Equipment icons

E. Skill tree:
   - Absolute canvas positioning
   - Connecting lines or sprites
   - Locked/unlocked nodes
   - Tooltips
   - Selection events

F. Quest journal:
   - Tabs
   - Repeated data
   - Progress bars
   - Conditional visibility

G. Native-input round trip:
   - Open text input
   - Enter a value
   - Return to original layout
   - Preserve other values

H. Datapack and Skript interoperability:
   - Layout defined in datapack
   - Data supplied by Skript
   - Event handled by Skript

I. Vanilla-only export:
   - Two-column layout
   - No runtime plugin

The original motivating use case is a changelog with eight independent entries arranged in two columns.

Each entry has:

- Minecraft item icon
- Yellow heading
- Gray multiline description

The entries should not be buttons.

The dialog should have ordinary actions at the bottom.

Implement this early as a renderer acceptance test.

==================================================
22. IN-GAME VALIDATION
==================================================

Do not confuse passing unit tests with proving Minecraft rendering works.

Establish a local Paper test environment when available.

Validate:

- Font metrics
- Glyph positioning
- Negative spacing
- Vertical offsets
- Layer ordering
- Native item sprites
- Custom item sprites
- Clickable regions
- Tooltips
- Dialog redraw behavior
- Native input collection
- Resource-pack loading
- CraftEngine integration
- Skript parsing
- Datapack loading

Test different GUI scales and window sizes.

Investigate behavior when:

- A resource pack is declined.
- The required resource pack has not finished loading.
- Other packs are installed.
- The client uses alternative fonts.
- Text includes unsupported characters.
- A dialog exceeds available dimensions.
- A player clicks rapidly.
- A player disconnects during a dialog.
- A datapack reload occurs during a dialog.

Do not claim the server can determine the client's exact available GUI dimensions unless a supported capability has been established.

Choose sensible width defaults and document overflow behavior.

If visual client testing is unavailable, explicitly record that limitation and provide a manual acceptance checklist.

Do not mark unverified client rendering behavior as tested.

==================================================
23. PERFORMANCE
==================================================

Avoid unnecessary allocations and repeated layout calculations.

Cache:

- Font metrics
- Parsed definitions
- Normalized static component trees
- Reusable component definitions
- Static render assets

Invalidate caches when relevant resources change.

Do not cache player-specific data globally.

Do not regenerate resource packs on ordinary control interactions.

Use server-thread-safe APIs appropriately.

Perform expensive pure calculations asynchronously only when justified and safe.

Keep the implementation understandable before introducing advanced optimization.

Measure representative dialogs before optimizing.

Test layouts containing hundreds of elements, but do not promise unlimited dialog complexity.

==================================================
24. SECURITY AND RELIABILITY
==================================================

Treat every client action as untrusted.

Prevent:

- Unauthorized command execution
- Permission escalation
- Spoofed event payloads
- Stale dialog actions
- Arbitrary expression execution
- Path traversal
- ZIP bombs
- Unbounded recursive components
- Unbounded repetition
- Cross-player state leakage
- Accidental duplicate purchases or submissions

Do not embed secrets in client-visible dialog definitions or click payloads.

Never trust displayed prices, permissions, balances, or item ownership.

The gameplay handler must revalidate authoritative server state.

Use safe defaults and clear validation errors.

==================================================
25. DOCUMENTATION
==================================================

Create documentation covering:

- Installation
- Supported Minecraft/Paper versions
- CraftEngine integration
- Skript integration
- Standalone resource packs
- Quick start
- Datapack authoring
- YAML authoring
- Component reference
- Layout properties
- State
- Data binding
- Events
- Themes
- Reusable components
- Java API
- Studio usage
- Export compatibility
- Known limitations
- Troubleshooting
- Development/build instructions

Provide a five-minute quick start.

A server owner should be able to install the plugin, write a simple two-column dialog, reload, and open it without reading the architecture documentation.

Provide concise examples alongside complete reference documentation.

Generate reference documentation from the schema or component registry where reasonably practical.

==================================================
26. IMPLEMENTATION ORDER
==================================================

Work through these phases in order.

PHASE 0 — Research and repository inspection

- Inspect the existing repository and environment.
- Verify dependencies and APIs.
- Investigate relevant existing projects.
- Establish licensing decisions.
- Create a concise implementation plan.
- Record unresolved technical questions.

PHASE 1 — Rendering proof of concept

- Controlled font.
- Correct glyph metrics.
- Spacing glyphs.
- Horizontal and vertical positioning.
- Two-column layout.
- Item sprites.
- Independent clickable regions.
- Tooltips.
- Layering.

Prove the fundamental rendering approach before implementing the full component vocabulary.

PHASE 2 — Core compiler

- Canonical schema.
- Shorthand normalization.
- Measurement and arrangement.
- Rendering primitives.
- Basic layout containers.
- Static components.
- Vanilla dialog export.

PHASE 3 — Runtime

- Paper integration.
- Dialog sessions.
- Event handling.
- State.
- Data binding.
- Custom controls.
- Native input round trips.
- Navigation.

PHASE 4 — Authoring integrations

- Datapack loader.
- YAML loading.
- Java API.
- CraftEngine integration.
- Skript integration.

PHASE 5 — Advanced composition

- Reusable components.
- Themes.
- Conditional rendering.
- Repetition.
- Canvas.
- Advanced controls.
- Pagination.

PHASE 6 — Studio

- Visual editor.
- Source editor.
- Accurate preview.
- Interactive control simulation.
- Asset import.
- Export formats.
- GitHub Pages deployment.

PHASE 7 — Validation and completion

- Integration testing.
- Rendering validation.
- Security tests.
- Performance checks.
- Documentation.
- Example projects.
- Build artifacts.
- Final cleanup.

Maintain a progress file containing:

- Current phase
- Completed tasks
- Remaining tasks
- Decisions
- Technical findings
- Known limitations
- Tests performed
- Tests that could not be performed

Keep it updated as implementation progresses.

==================================================
27. DEFINITION OF DONE
==================================================

The project is complete when:

- A working Paper plugin can be built.
- The custom font and renderer work in the target Minecraft version.
- Authors can define two-column dialogs without manual positioning.
- Custom-rendered controls support validated interactions.
- Native input round trips preserve session state.
- Datapack-defined layouts can be discovered and opened.
- Skript can construct dialogs programmatically.
- Skript can load and populate datapack layouts.
- Skript can receive dialog events.
- CraftEngine can supply and distribute the required assets.
- Standalone resource-pack generation works.
- Static dialogs can be exported without runtime dependencies.
- The browser studio works entirely client-side.
- The studio exports useful, editable formats.
- Layout behavior is consistent between runtime and browser.
- Automated tests pass.
- Working examples are provided.
- Installation and authoring documentation are complete.
- Known limitations are clearly documented.
- There are no fake implementations, placeholder handlers, TODO-only features, or undocumented requirements.

==================================================
28. WORKING INSTRUCTIONS
==================================================

You are responsible for carrying the project from initial research through implementation and completion.

Do not stop after generating scaffolding.

Do not stop after proposing architecture.

Do not repeatedly ask me to approve routine technical decisions.

Make reasonable, documented decisions that follow the project philosophy.

If a proposed feature is technically impossible within vanilla clients, identify the actual constraint, implement the closest honest alternative where useful, and document the distinction.

Do not build speculative infrastructure to accommodate hypothetical future needs.

Do not compromise the simplicity of the authoring API to expose renderer internals.

Do not silently remove requested functionality merely to finish faster.

Prefer complete, cohesive implementations over broad but nonfunctional feature lists.

Commit coherent milestones if working in a Git repository.

Preserve existing unrelated work.

Do not push changes or publish releases without authorization.

At completion, provide:

- A concise architecture summary
- Build instructions
- Installation instructions
- A working datapack example
- A working Skript example
- Studio launch instructions
- Generated artifact locations
- Test results
- In-game validation results
- Known limitations
- Any remaining externally blocked work

Begin by inspecting the repository and researching the actual rendering and integration capabilities. Then proceed through implementation without waiting for further approval.
