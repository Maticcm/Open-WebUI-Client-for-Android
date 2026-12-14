# iPhone evidence ledger

Use the IDs in [Native requirements](NATIVE_REQUIREMENTS.md). Missing rows are unassessed and receive zero credit. I means implemented, P partial, V verified and a dash indicates no evidence. UI, motion, automation and matched Android comparisons require separate proof. Compilation alone earns no credit.

| ID | Function | UI | Motion | Automation | Matched | Evidence |
|---|---|---|---|---|---|---|
| AUTH-01.01 | I | P | - | - | - | DarwinChat.connect and Connect. [13 December lab](PLATFORMS.md) used the isolated HTTP variant only. |
| AUTH-01.02 | P | P | - | - | - | SessionStore and restore. Keychain access unavailable on vphone. |
| MODEL-01.01 | I | P | - | - | - | DarwinChat.open, 13 December fixture catalog. |
| MODEL-01.02 | I | P | - | - | - | Transcript model selector, 13 December temporary chat run. |
| CHAT-03.01 | I | P | - | - | - | DarwinChat.readReplies. Incremental delivery needs device evidence. |
