# Open WebUI Client visual review

Phone review passed on the Pixel 10 Android 17 emulator in light and dark. On the Android 7 Pixel, the three Compose tests passed and the sign-in screen confirmed the dark navigation bar keeps the system buttons readable. Wider release depends on TalkBack and dedicated tablet and foldable review. The [structured review](review.json) records the findings and verification steps.

| Surface | Observed result |
|---|---|
| Welcome and composer | The canvas, hierarchy, and custom mark carry into both themes. The multiline composer stayed above the Android keyboard and switched from Send to Stop while the fixture streamed. |
| Drawer and search | The first dark search field blended into the drawer and reopening a filtered chat left the keyboard showing. The stronger neutral field fill and explicit focus dismissal corrected both issues on the emulator. |
| Conversation | Removing the duplicate title and flattening reasoning and source disclosures reduced visual chrome. The fixture rendered selectable Markdown, code, table, and source controls. |
| Settings and server screens | Form controls and server actions use the same visual treatment as the drawer and model picker. |
| Typography | The picker rendered every font as its own specimen. Source Sans 3, Fira Code, extra large text, and open line spacing survived process restart. The preview wrapped at 130% and 200% Android text scale. |

The full-size emulator captures are in `D:/Tools/Android-Codex/evidence/native-v2`. Key captures include `32-final-welcome-inter-dark.png`, `33-final-history-inter-dark.png`, `23-final-conversation-light.png`, `27-final-live-preview-dark.png`, and `31-final-typography-android-font-scale-200.png`.

## Font delivery

Inter Variable and JetBrains Mono are the defaults. The 15 bundled families use original SIL Open Font License 1.1 files with individual license notices in the app. The [font manifest](fonts.json) records and verifies 31 font and license blobs from a pinned Google Fonts revision.

Optional downloads would make the first specimen view depend on acquisition and caching. Packaging the original upright faces makes each family available at first use, including a fresh offline install. The unsigned release APK measured 5,561,429 bytes, up from 1,795,502 bytes before the redesign and font assets. Variable weights are applied on Android 8 and later. Earlier Android versions request the bundled default face and use platform font synthesis and fallback.
