# Visual direction

Open WebUI Client uses a light ivory or dark graphite canvas with a restrained teal accent. Conversation text sits on the canvas, with grouped surfaces for user prompts, the composer, and structured content. The surface hierarchy leaves room for dense self-hosted model catalogs and long answers.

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

**Selected composition.** A supplies screen hierarchy and the restrained canvas. B supplies typography, paragraph spacing, and distinct treatment for code and documents. C supplies feedback and state changes through familiar Android components. The accent is reserved for actions, focus, and selection.

## Semantic tokens

| Role | Light | Dark | Use |
|---|---|---|---|
| Canvas | `#F8F9F6` | `#111614` | Conversation and primary screens |
| Surface | `#FFFFFF` | `#191F1C` | Sheets and preference panes |
| Surface muted | `#EEF2ED` | `#232A26` | Composer, code, and user prompt |
| Ink | `#1A211E` | `#EDF3EF` | Primary text |
| Ink muted | `#52605A` | `#B1BEB6` | Secondary labels |
| Divider | `#DFE6DF` | `#303A34` | Decorative separators |
| Outline | `#77867D` | `#6B7F72` | Boundaries needed for interaction |
| Action and focus | `#17634F` | `#98D8BE` | Primary filled controls, links, focus rings |
| On action | `#FFFFFF` | `#10382B` | Label and icon on a primary control |
| Selected container | `#DCEFE5` | `#214D3E` | Selected model or server |
| On selection | `#17513F` | `#BDE6D5` | Selected model or server label |
| Error | `#A33434` | `#FFB4AB` | Error states with a label |
| Warning | `#81520E` | `#EEC378` | Explicit confirmation and warning copy |
| Success | `#275B3D` | `#9CDBAF` | Verified connection with a label |

Primary text on the canvas has calculated contrast ratios of 15.52:1 in light mode and 16.25:1 in dark mode. Secondary text on the surface reaches 6.60:1 and 8.70:1. Primary action pairs reach 7.16:1 and 7.95:1. Selected label pairs reach 7.67:1 and 7.03:1. These calculations cover the base palette. Verify all additional states, including dynamic color if enabled, on-device.

Use the system settings for system light/dark mode. Begin with the branded color scheme. An optional dynamic color setting can supply Material colors on Android 12 and newer while keeping consistent semantic error and status treatment.

## Layout, interaction and accessibility

- Use the Android system sans-serif for controls and prose, with medium-weight 32/38 sp display text, 24/30 sp screen headings, and 16/25 sp conversation text. Use system monospace at 13/20 sp for code. Use 14/20 sp for secondary labels. Keep typography responsive to the user's font scaling.
- Start with a 4 dp grid using 8, 12, 16, 24, 32, and 48 dp spacing. Compact side gutters are 20 dp. Standard icons are 24 dp and interactive targets reach 48 dp in both axes. Shapes use 10 dp for code or attachment items, 16 dp for user prompts, and 24 dp for the composer.
- Keep the chat top bar at a 56 dp minimum height with visible model name and a dropdown affordance. A compact drawer carries search, new chat, recent conversations, server switching, and settings. Expanded layouts allocate 280–320 dp to history and bound the aligned composer and conversation content to 680 dp. Let controls wrap when text scales.
- Use a single multiline input with up to five visible lines before internal scrolling. The composer tracks the IME and preserves its draft through model selection, previews, and workspace changes. Keep streaming cancellation exposed while available. Streaming follows the bottom only while the user is already there.
- Use Material sheet and drawer motion. For local feedback, use approximately 120 ms for a state change and 220 ms for a short transition. Follow Android animation settings and offer direct state changes when animations are disabled. Keep focus stable and avoid moving entire messages when a token arrives.
- Give icons unique action descriptions, mark real headings using semantics, and use visible text alongside status color. Keep model selection readable under TalkBack, preserve focus on return from dialogs, and announce generation start and finish rather than every partial update. Confirm at 1.3× and 2.0× font scale, compact widths, two-pane widths, both themes, and keyboard-open states.

See the [research notes](RESEARCH.md) for supporting examples and the Android references. The diagrams establish hierarchy and motion intent. Acceptance requires implementation screenshots and interaction checks on emulator.
