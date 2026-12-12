# Historical design explorations

The active direction follows [the Open WebUI mobile reference](OPEN_WEBUI_REFERENCE.md). The earlier explorations below document superseded choices.

Open WebUI Client uses warm neutral surfaces, a graphite action color, and a restrained copper accent. Conversation text sits on the canvas, with grouped surfaces for user prompts, the composer, and structured content. The surface hierarchy leaves room for dense self-hosted model catalogs and long answers.

## Three explorations

Each column shows the same point in the flow. Text and data are illustrative fixtures for design review.

### A. Minimal Intelligence

Quiet neutral surfaces, narrow chrome, and clear action placement. It gives the conversation the most space, with limited differentiation between text-heavy destinations.

```text
Empty                 Response              Composer
┌─────────────────┐   ┌─────────────────┐   ┌─────────────────┐
│ ☰   Model  ⌄  + │   │ ☰   Model  ⌄  + │   │                 │
│                 │   │    [Explain DNS]│   │                 │
│ Where should    │   │ DNS translates  │   │ ╭─────────────╮ │
│ we start?       │   │ names into      │   │ │ Message…    │ │
│   Explain a    ↗│   │ addresses.      │   │ │ +         ↑ │ │
│   concept       │   │ Copy        ⋯   │   │ ╰─────────────╯ │
│ [Message…    ↑] │   │ [Message…    ↑] │   │                 │
└─────────────────┘   └─────────────────┘   └─────────────────┘
History               Model selector       Settings
┌─────────────────┐   ┌─────────────────┐   ┌─────────────────┐
│ Chats           │   │                 │   │ ‹ Settings      │
│ Search chats    │   │ ─────────────── │   │                 │
│ + New chat      │   │ Choose model    │   │ Appearance    › │
│                 │   │ Search models   │   │ Servers       › │
│ Today           │   │ ✓ General       │   │ Diagnostics   › │
│   Network notes │   │   Code          │   │ About         › │
│ ⚙ Settings      │   │   Vision        │   │                 │
└─────────────────┘   └─────────────────┘   └─────────────────┘
```

### B. Editorial Intelligence

Warm paper, stronger headings, and comfortable prose. This works especially well for long explanations and documents. The extra typographic weight would compete with frequent model and conversation switching if applied to every screen.

```text
Empty                 Response              Composer
┌─────────────────┐   ┌─────────────────┐   ┌─────────────────┐
│ ☰   Model  ⌄  + │   │ ☰   Model  ⌄  + │   │    Attachment   │
│                 │   │    [Explain DNS]│   │ ─────────────── │
│ Start a         │   │ What DNS does   │   │ Ask a follow-up │
│ conversation    │   │                 │   │                 │
│ ─────────────── │   │ A directory for │   │ Attach     Send │
│ Explain a topic │   │ internet names. │   │                 │
│ [Message…    ↑] │   │ Copy        ⋯   │   │                 │
└─────────────────┘   └─────────────────┘   └─────────────────┘
History               Model selector       Settings
┌─────────────────┐   ┌─────────────────┐   ┌─────────────────┐
│ Your chats      │   │ ─────────────── │   │ ‹ Preferences   │
│ [Search]        │   │ Choose a model  │   │                 │
│ ─────────────── │   │                 │   │ Reading         │
│ Today           │   │ General       ✓ │   │ Theme         › │
│ Network notes   │   │ Everyday tasks  │   │                 │
│                 │   │ Code            │   │ Connections     │
│ Settings        │   │ Technical work  │   │ Manage servers ›│
└─────────────────┘   └─────────────────┘   └─────────────────┘
```

### C. Expressive Android

Tonal controls, clearer touch feedback, and adaptive surfaces. Selected actions are easier to spot. Broad use of accent surfaces would compete with chat content in the expanded layout.

```text
Empty                 Response              Composer
┌─────────────────┐   ┌─────────────────┐   ┌─────────────────┐
│ [☰] [Model ⌄] + │   │ [☰] [Model ⌄] + │   │ [image.jpg  ×]  │
│                 │   │    [Explain DNS]│   │ ╭─────────────╮ │
│    New chat     │   │                 │   │ │ Message…    │ │
│                 │   │ DNS translates  │   │ │             │ │
│ [Explain] [Code]│   │ names into      │   │ │ [+]   [Send]│ │
│                 │   │ addresses.      │   │ ╰─────────────╯ │
│ [Message…   ⬆ ] │   │ [Copy]      [⋯] │   │                 │
└─────────────────┘   └─────────────────┘   └─────────────────┘
History               Model selector       Settings
┌─────────────────┐   ┌─────────────────┐   ┌─────────────────┐
│ Chats       [+] │   │ ─────────────── │   │ ‹ Settings      │
│ ╭Search chats╮  │   │ [Search models] │   │ ─ Appearance ─  │
│                 │   │                 │   │ [System][Dark]  │
│ Today           │   │ ╭✓ General    ╮ │   │                 │
│ ╭Network notes╮ │   │   Code          │   │ ── Servers ──   │
│                 │   │   Vision        │   │   Home        › │
│ [⚙ Settings]    │   │                 │   │   Add server  + │
└─────────────────┘   └─────────────────┘   └─────────────────┘
```

**Selected composition.** A supplies screen hierarchy and the restrained canvas. B supplies typography, paragraph spacing, and distinct treatment for code and documents. C supplies gesture and motion cues. The app draws its own controls and reserves the accent for small marks and selection cues.

## Implemented visual identity

| Role | Light | Dark | Use |
|---|---|---|---|
| Canvas | `#FBFAF7` | `#191816` | Conversation and primary screens |
| Panel | `#F6F3ED` | `#1F1E1B` | Conversation history |
| Field | `#F1EDE6` | `#24211E` | Composer, code, and form fields |
| Ink | `#262522` | `#F2EEE8` | Primary text |
| Muted ink | `#615C56` | `#BEB5AA` | Secondary labels |
| Divider | `#E4DED5` | `#37322D` | Section separators |
| Primary action | `#292725` | `#F0EBE3` | Filled buttons and send |
| Focus outline | `#827B72` | `#8A8178` | Active editor or field |
| Accent | `#8A512D` | `#D9A480` | Emblem dot, prompt icons, selection marks |
| Error | `#A33434` | `#FFB4AB` | Error messaging and destructive actions |

Calculated contrast is 14.68:1 and 15.35:1 for primary text, 5.27:1 and 6.66:1 for search placeholder text, and 3.58:1 and 4.19:1 for the editor focus outline against its fill. Values are listed light then dark.

## Layout and interaction

- The welcome view uses a custom conversation mark above an editorial Inter heading. Suggestions use quiet, full-width rows and fill the draft for editing.
- History is a distinct neutral pane with a single compact New chat button, inset search, flat results, contextual actions, and a persistent server and settings footer.
- The composer keeps a dedicated surface and a 36 dp visual send control inside a 48 dp touch target. Its layout follows the IME. It grows for multiline input and exposes cancellation while a response is streaming.
- The settings and connection screens share the same fields, compact buttons, section labels, and separators. Standard Android text selection, IME handling, drawer gestures, dialog dismissal, system insets, and accessibility roles carry through the custom UI.
- Inter Variable uses a 38/43 sp display style and 16/25 sp conversation text. JetBrains Mono uses 13/20 sp for code. Conversation preferences compose with Android font scale. Font choices render their own names and sample lines, and the settings preview uses the same user message and Markdown renderers as chat.

See the [research notes](RESEARCH.md) for the published reference review.
