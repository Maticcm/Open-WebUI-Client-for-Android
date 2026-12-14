# iPhone evidence ledger

Use the IDs in [Native requirements](NATIVE_REQUIREMENTS.md). Missing rows are unassessed and receive zero credit. I means implemented, P partial, V verified and a dash indicates no evidence. UI, motion, automation and matched Android comparisons require separate proof. Compilation alone earns no credit.

| ID | Function | UI | Motion | Automation | Matched | Evidence |
|---|---|---|---|---|---|---|
| AUTH-01.01 | I | P | - | - | - | DarwinChat.connect and Connect. [13 December lab](PLATFORMS.md) used the isolated HTTP variant only. |
| AUTH-01.02 | P | P | - | - | - | SessionStore and restore. Keychain access unavailable on vphone. |
| MODEL-01.01 | I | P | - | - | - | DarwinChat.open, 13 December fixture catalog. |
| MODEL-01.02 | V | P | - | - | - | Run 20261214-090300 models.jpg, temp-reply.jpg and back.jpg. Selected fixture-notes, sent a turn and reopened a saved chat with fixture-model. |
| CHAT-03.01 | I | P | - | - | - | DarwinChat.readReplies. Incremental delivery needs device evidence. |
| CHAT-01.01 | V | P | - | V | - | [Run 20261214-090300](PLATFORMS.md), second.jpg and verify_history.py with a fresh server session. Four unique linked nodes. |
| CHAT-01.02 | V | P | - | - | - | Run 20261214-090300 restart.jpg and reopened.jpg after process termination and fresh sign-in. |
| CHAT-01.03 | V | P | - | - | - | Run 20261214-090300 draft.jpg, temporary.jpg and back.jpg. In-memory switching only. |
