import com.maticcm.openwebuiclient.core.BrowserSessionRecord
import com.maticcm.openwebuiclient.core.BrowserSessionTokens

/** Simulator host only. Synthetic accounts use their own Keychain service and draft scopes. */
object SessionProbe {
    fun checkStage(stage: String): Boolean = runCatching {
        val store = PhoneKeychain("com.maticcm.openwebuiclient.simulator.probe")
        val server = "https://example.invalid/team"
        val sessionId = "8d503765-bcbe-47df-836f-07b4abcf0001"
        val requestId = "8d503765-bcbe-47df-836f-07b4abcf0002"
        fun drafts(profile: PhoneStoredProfile) = PhoneDraftStore(checkNotNull(profile.draftsId))
        fun remove(profile: PhoneStoredProfile) {
            drafts(profile).write(emptyList())
            check(store.forget(profile.id))
        }
        when (stage) {
            "seed" -> {
                store.profiles().forEach(::remove)
                val first = checkNotNull(store.remember(PhoneSession(server, "one", "Sam"), "user-1"))
                val grant = BrowserSessionRecord("a".repeat(64), sessionId, "user-2", "Sam",
                    "two", 100, "refresh-before", 500)
                val second = checkNotNull(store.rememberBrowser(server, grant))
                val snapshot = checkNotNull(store.browserSnapshot(second.id))
                checkNotNull(store.prepareBrowser(second.id, snapshot, requestId))
                check(first.id != second.id && first.draftsId != second.draftsId)
                drafts(first).write(listOf(PhoneDraft(null, "first", null)))
                drafts(second).write(listOf(PhoneDraft(null, "second", null)))
                check(store.activate(first.id, "one"))
            }
            "restore" -> {
                val profiles = store.profiles()
                val first = profiles.single { it.isActive }
                val second = profiles.single { !it.isActive }
                check(first.userId == "user-1" && store.load()?.token == "one")
                check(drafts(first).read().single().text == "first")
                check(drafts(second).read().single().text == "second")
                val pending = checkNotNull(store.browserSnapshot(second.id))
                check(pending.record.preparedRefresh?.requestId == requestId)
                val rotated = BrowserSessionTokens(sessionId, "renewed", 200, "refresh-after", 600)
                check(store.commitBrowser(second.id, pending, rotated, "user-1") == null)
                checkNotNull(store.commitBrowser(second.id, pending, rotated, "user-2"))
                check(store.commitBrowser(second.id, pending, rotated, "user-2") == null)
                check(!store.activate(second.id, "two"))
                check(store.activate(second.id, "renewed"))
                check(store.expire(first.id, "one"))
                check(store.load()?.token == "renewed")
                val replacement = checkNotNull(store.remember(PhoneSession(server, "three", "Sam"), "user-1"))
                check(replacement.id == first.id && drafts(replacement).read().single().text == "first")
                check(!store.expire(first.id, "one"))
                check(store.load()?.token == "three")
                remove(replacement)
                check(store.credentials(second.id)?.token == "renewed")
                remove(second)
                check(store.profiles().isEmpty())
            }
            else -> error("Unknown check")
        }
        true
    }.getOrDefault(false)
}
