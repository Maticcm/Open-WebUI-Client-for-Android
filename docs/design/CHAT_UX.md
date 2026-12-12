# Native chat design review

The primary job is to pick a model, ask a question, and read or refine the answer on a phone. Desktop Open WebUI compatibility informs available actions. Android interaction and accessibility conventions govern how those actions appear. References were checked on 12 December 2026.

## What the baseline showed

Pixel 10 emulator captures from the prior build cover empty chat in light and dark, dark history, the model picker, the keyboard, and the reading preview. The current grayscale branch needs separate runtime evidence.

| Baseline evidence | Finding | Design response |
|---|---|---|
| `20-final-welcome-light.png`, `32-final-welcome-inter-dark.png` | A framed mark, a forced two-line headline, and three equal rows read as a landing page. The repeated diagonal arrow suggests navigation while the rows actually fill the draft. | Use a smaller natural-wrap heading and bring shortcuts nearer to writing. Remove the sparkle and redundant directional arrows. Shortcuts fill an editable draft. |
| `33-final-history-inter-dark.png`, `22-final-history-search-keyboard.png` | The title, separate filled New chat button, and search occupy three strong regions before the first conversation. Every historical row adds the same speech-bubble glyph. | Put New chat in the heading or a quiet action row, place search next, and let titles lead. Preserve the visible account or server footer and the selected row’s non-color cue. |
| `18-custom-composer-keyboard.png`, `24-final-model-picker-light.png` | Send stayed reachable with the IME open. The empty chat headline still competed with writing. The warm field fills and orange selection called attention to the chrome. | Reduce empty-state chrome under keyboard pressure. Keep a single composer surface, neutral selection, and a compact model header. |
| `23-final-conversation-light.png`, `27-final-live-preview-dark.png` | The answer already has a usable reading measure and distinct code styling. The colored mark repeats by every assistant response. | Let assistant text sit on an open canvas. Retain the heading, attribution, selectable text, and syntax roles. Use one monochrome mark where attribution needs it. |

Baseline files are under `D:/Tools/Android-Codex/evidence/native-v2`.

## Mobile references

These are published mobile screenshots and product guides. Screenshots establish visible layouts on the captured build. Account flags, live interaction, and touch behavior can vary.

| Reference | Transfer to Open WebUI |
|---|---|
| ChatGPT Android, classic and December rollout | Keep a searchable history sidebar, with secondary tools behind a separate entry. The December rollout places model selection in expanded input. Open WebUI keeps the chosen model visible in its header because switching models is a common task on a self-hosted server. [New mobile guide](https://help.openai.com/en/articles/20001723-using-the-new-experience-in-the-chatgpt-mobile-app) · [Classic mobile guide](https://help.openai.com/en/articles/8142208-using-the-chatgpt-mobile-app-classic-experience) |
| Claude Android, model picker and answer | Compare models using named rows and genuine descriptions. Borrow readable reply measure and modest message actions. Keep Open WebUI’s Inter typography and monochrome identity. [Android captures](https://techdevnotes.com/apps/android/claude/com.anthropic.claude/screenshots) · [Google Play](https://play.google.com/store/apps/details?id=com.anthropic.claude) |
| Gemini Android, reply and attachment workflow | Start media selection inside the composer. Let native Android pickers provide device files, photos, and camera where those actions are supported. Keep server-dependent options out of the landing screen. [Android captures](https://techdevnotes.com/apps/android/gemini/com.google.android.apps.bard/screenshots) · [Android attachment guide](https://support.google.com/gemini/answer/14903178?co=GENIE.Platform%3DAndroid) |
| Perplexity Android, answer with sources | Give backend citations a compact entry next to the relevant answer. Expand title, domain, and excerpt when supplied. Apply provenance to ordinary chat without bringing a search mode and discovery feed into the primary flow. [Android captures](https://techdevnotes.com/apps/android/perplexity/ai.perplexity.app.android) · [Perplexity product guide](https://www.perplexity.ai/en-GB/hub/getting-started) |

## Design and interaction guidance

| Resource | Applied decision |
|---|---|
| [Signs of AI design](https://github.com/febbhav/signs-of-ai-design) | Remove stock sparkles, repeated arrows, and boxed hierarchy. Use containment for user prompts, input, and code. |
| [STACKS anti-slop UI](https://stacks.jakubdudek.com/anti-slop-ui) | Replace the hero-and-three-actions formula with real hierarchy. Tone carries ordinary states. Reserve hue for errors and syntax. |
| [The Shape of AI](https://www.shapeof.ai/) | Group attachments and tools at the input, with cancel, citations and revisions next to the turn they affect. |
| [Cloudscape Gen AI patterns](https://cloudscape.design/gen-ai/patterns/) | Pin the composer, scroll the message log independently, and preserve the reader’s position when they move away from new text. Use context-specific recovery and response actions. [Chat pattern](https://cloudscape.design/gen-ai/patterns/generative-ai-chat/) |
| [Microsoft HAX guidelines](https://www.microsoft.com/en-us/haxtoolkit/ai-guidelines/) | Apply G1, G8, G9 and G11 to capability disclosure, visible cancellation, editable recovery, and backend-grounded explanations. [HAX Design Library](https://www.microsoft.com/en-us/haxtoolkit/library/) |
| [Google PAIR Guidebook](https://pair.withgoogle.com/guidebook-v2/) | Distinguish application, server, and context failures where the cause is known. Keep prompts and partial answers available for recovery. [Errors and graceful failure](https://pair.withgoogle.com/chapter/errors-failing/) |
| [UX Patterns AI Chat](https://uxpatterns.dev/patterns/ai-intelligence/ai-chat) | Keep sending, streaming, stopped, completed, and failed states distinct. Put the simplest actionable recovery at the relevant turn. |

## Three directions compared

All three use the same phone flow and fixture. Open a chat with an available model, ask a question, read the live answer, then inspect its sources or recover after an interruption. The model remains reachable and the composer stays above the keyboard in each direction.

| Direction | Empty chat | Streaming | Completion and recovery | Trade-off |
|---|---|---|---|---|
| A · Compact Editorial Workspace | Compact model bar, short heading near the pinned composer, and flat draft shortcuts. | Open assistant column with quiet inline status and one Stop control. | Sources and actions sit directly below the relevant reply. A jump-to-latest action protects older reading. | Fits daily chat and long answers. Secondary destinations need a clear sidebar. |
| B · Conversation Notebook | A page title at the upper reading edge, with compact document-style prompt rows and a separated writing strip. | More space between turns and a stronger type hierarchy, with progress in the answer margin. | A short footer groups sources and reply actions for document-style review. | Favours sustained reading. The large measure and vertical rhythm show fewer turns with the keyboard open. |
| C · Technical Workbench | A terse header and a visible control strip above the composer. | Persistent status lane for active model, tool state, and cancellation. | A dedicated inspection surface compares actions, metadata, sources and branches. | Fits technical sessions with multiple tools. Repeated state and control chrome competes with ordinary replies on narrow phones. |

**Selected direction is A.** The brief delegated selection to the implementation. A concentrates attention on the prompt, reply, and recovery action. It keeps advanced controls reachable as needed, with a persistent history pane on wide windows.

## Interaction and visual contract

- **Conversation.** Place user prompts on a restrained tonal surface and render assistant replies in a bounded reading column on the canvas. Use Inter Variable for application text and JetBrains Mono for code by default. Preserve all type preferences and system font scaling.
- **Composer.** Keep one expandable field anchored above the IME. Pair a compact send or stop control with a minimum 48 dp target. Put supported attachments, tools and voice within reach and place rarer actions behind a sheet. Show upload progress only while a transfer is occurring. Preserve draft text and selected attachments when recovery is possible.
- **Streaming.** Render text as it arrives. Follow new content only when the view was at or near the tail before the update. A drag away disengages following, and a visible Jump to latest action restores it. Keep the viewport still while selecting or reading older text. Preserve received partial content when the request stops or fails. Announce state changes without repeatedly announcing streamed tokens.
- **Navigation.** Keep search and conversation history close to the chat. The selected model is visible with its accessible action label. Surface folders, favorites, tools and account destinations according to actual backend and client support.
- **Palette.** Light canvas `#FAFAFA`, field `#EEEEEE`, ink `#171717` and secondary ink `#5E5E5E`. Dark canvas `#121212`, field `#242424`, ink `#F5F5F5` and secondary ink `#A3A3A3`. The two text-on-canvas pairs are 17.18:1. Secondary ink on field is 5.59:1 light and 6.15:1 dark. Focus outlines at `#808080` light and `#777777` dark give 3.40:1 and 3.47:1 on the respective fields. These ratios are calculated from tokens. Focus visibility and semantics still need device checks.

Verify the implemented direction with empty chat, multi-turn Markdown, live generation with a reader scrolled upward, cancellation or error and retry, keyboard and model search, history navigation, typography at enlarged font scale, and attachment handling when supported. Run the same flow in both themes and log which states the fixture can reproduce.
