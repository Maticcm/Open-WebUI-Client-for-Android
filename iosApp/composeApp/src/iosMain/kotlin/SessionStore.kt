@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

import com.maticcm.openwebuiclient.core.BrowserRefreshTransition
import com.maticcm.openwebuiclient.core.BrowserSessionIdentity
import com.maticcm.openwebuiclient.core.BrowserSessionRecord
import com.maticcm.openwebuiclient.core.BrowserSessionSnapshot
import com.maticcm.openwebuiclient.core.BrowserSessionTokens
import com.maticcm.openwebuiclient.core.commitBrowserRefresh
import com.maticcm.openwebuiclient.core.prepareBrowserRefresh
import com.maticcm.openwebuiclient.core.requireValidBrowserSessionRecord
import kotlinx.cinterop.*
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import platform.CoreFoundation.*
import platform.Foundation.NSLock
import platform.Foundation.NSUUID
import platform.Security.*

internal class KeychainEntitlementUnavailable : Exception()
private class KeychainUnavailable : Exception()

@Serializable
internal class PhoneSession(val server: String, val token: String, val name: String, val draftsId: String? = null, @kotlinx.serialization.Transient val grant: BrowserSessionSnapshot? = null)

/** Profile information safe to hand to the UI. */
internal data class PhoneStoredProfile(
    val id: String,
    val server: String,
    val name: String,
    val userId: String?,
    val draftsId: String?,
    val hasSession: Boolean,
    val isActive: Boolean,
)

@Serializable
private class StoredPhoneProfile(
    val id: String,
    val server: String,
    val name: String,
    val token: String?,
    val draftsId: String?,
    val userId: String?,
    val browser: StoredBrowserGrant? = null,
) {
    val accessToken: String? get() = browser?.record?.accessToken ?: token

    fun session(): PhoneSession? = accessToken?.let { PhoneSession(server, it, name, draftsId, browser?.snapshot()) }

    fun summary(activeId: String?) =
        PhoneStoredProfile(id, server, name, userId, draftsId, accessToken != null, activeId == id)

    fun withBrowser(snapshot: BrowserSessionSnapshot, displayName: String = name) =
        StoredPhoneProfile(id, server, displayName, null, draftsId, userId,
            StoredBrowserGrant(snapshot.revision, snapshot.record))
}

@Serializable
private class StoredBrowserGrant(val revision: Long, val record: BrowserSessionRecord) {
    fun snapshot() = BrowserSessionSnapshot(revision, record)

    fun matches(expected: BrowserSessionSnapshot): Boolean =
        revision == expected.revision && record.ownerId == expected.record.ownerId &&
            record.serverSessionId == expected.record.serverSessionId && record.userId == expected.record.userId &&
            record.displayName == expected.record.displayName &&
            record.accessToken == expected.record.accessToken && record.accessExpiresAt == expected.record.accessExpiresAt &&
            record.refreshToken == expected.record.refreshToken && record.refreshExpiresAt == expected.record.refreshExpiresAt &&
            record.preparedRefresh?.oldRefreshToken == expected.record.preparedRefresh?.oldRefreshToken &&
            record.preparedRefresh?.requestId == expected.record.preparedRefresh?.requestId
}

@Serializable
private data class PhoneProfiles(
    val version: Int,
    val activeId: String?,
    val profiles: List<StoredPhoneProfile>,
) {
    val active: StoredPhoneProfile? get() = profiles.firstOrNull { it.id == activeId }

    fun replace(profile: StoredPhoneProfile, activeId: String? = this.activeId): PhoneProfiles {
        val others = profiles.filterNot { it.id == profile.id }
        return copy(activeId = activeId, profiles = listOf(profile) + others)
    }
}

/**
 * The active selection and its isolated server/account records live in one device-only
 * Keychain item. A single write updates both together. Legacy sessions are read from
 * the same item, so migration can never leave a second copy of their credentials.
 */
internal val SessionStore = PhoneKeychain("com.maticcm.openwebuiclient.session.v1")

internal class PhoneKeychain(private val service: String) {
    private companion object {
        const val VERSION = 2
        const val LEGACY_ID = "legacy-session"
    }
    private val lock = NSLock()
    private val empty = PhoneProfiles(VERSION, null, emptyList())

    private inline fun <T> locked(action: () -> T): T {
        lock.lock()
        try {
            return action()
        } finally {
            lock.unlock()
        }
    }

    private inline fun <T> mutate(onUnavailable: T, action: () -> T): T = locked {
        try {
            action()
        } catch (_: KeychainEntitlementUnavailable) {
            onUnavailable
        } catch (_: KeychainUnavailable) {
            onUnavailable
        }
    }

    private inline fun <T> query(action: (CFMutableDictionaryRef) -> T): T {
        val fields = checkNotNull(CFDictionaryCreateMutable(
            null, 0, kCFTypeDictionaryKeyCallBacks.ptr, kCFTypeDictionaryValueCallBacks.ptr
        ))
        try {
            CFDictionarySetValue(fields, kSecClass, kSecClassGenericPassword)
            fields.putString(kSecAttrService, service)
            fields.putString(kSecAttrAccount, "active")
            return action(fields)
        } finally {
            CFRelease(fields)
        }
    }

    private fun CFMutableDictionaryRef.putString(key: CFStringRef?, value: String) {
        val string = checkNotNull(CFStringCreateWithCString(null, value, kCFStringEncodingUTF8))
        CFDictionarySetValue(this, key, string)
        CFRelease(string)
    }

    private fun decode(bytes: ByteArray): PhoneProfiles {
        val json = Json.parseToJsonElement(bytes.decodeToString())
        check(json is JsonObject)
        if ("version" !in json) {
            val legacy = Json.decodeFromJsonElement(PhoneSession.serializer(), json)
            return PhoneProfiles(VERSION, LEGACY_ID, listOf(legacy.record(LEGACY_ID)))
        }

        return Json.decodeFromJsonElement(PhoneProfiles.serializer(), json).also(::validate)
    }

    private fun validate(store: PhoneProfiles) {
        check(store.version == VERSION)
        check(store.activeId == null || store.active?.accessToken != null)
        check(store.profiles.map { it.id }.distinct().size == store.profiles.size)
        val scopes = store.profiles.mapNotNull { it.draftsId }
        check(scopes.distinct().size == scopes.size)
        val resolvedAccounts = store.profiles.mapNotNull { profile ->
            profile.userId?.let { profile.server to it }
        }
        check(resolvedAccounts.distinct().size == resolvedAccounts.size)
        for (profile in store.profiles) {
            val browser = profile.browser ?: continue
            check(profile.token == null && profile.userId == browser.record.userId &&
                profile.draftsId != null && browser.revision >= 0)
            requireSecureServer(profile.server)
            requireValidBrowserSessionRecord(browser.record)
        }
    }

    private fun read(): PhoneProfiles? = query { fields ->
        CFDictionarySetValue(fields, kSecReturnData, kCFBooleanTrue)
        memScoped {
            val result = alloc<CFTypeRefVar>()
            when (SecItemCopyMatching(fields, result.ptr)) {
                errSecItemNotFound -> null
                -34018 -> throw KeychainEntitlementUnavailable() // errSecMissingEntitlement
                errSecSuccess -> {
                    val data: CFDataRef = checkNotNull(result.value).reinterpret()
                    try {
                        decode(checkNotNull(CFDataGetBytePtr(data)).readBytes(CFDataGetLength(data).toInt()))
                    } finally {
                        CFRelease(data)
                    }
                }
                else -> throw KeychainUnavailable()
            }
        }
    }

    private fun write(previous: PhoneProfiles?, store: PhoneProfiles): Boolean = query { fields ->
        if (store.profiles.isEmpty()) {
            return@query SecItemDelete(fields) in listOf(errSecSuccess, errSecItemNotFound)
        }
        validate(store)
        val bytes = Json.encodeToString(PhoneProfiles.serializer(), store).encodeToByteArray()
        val data = bytes.usePinned { CFDataCreate(null, it.addressOf(0).reinterpret(), bytes.size.toLong()) }
            ?: return@query false
        try {
            if (previous == null) {
                CFDictionarySetValue(fields, kSecValueData, data)
                CFDictionarySetValue(fields, kSecAttrAccessible, kSecAttrAccessibleWhenUnlockedThisDeviceOnly)
                SecItemAdd(fields, null) == errSecSuccess
            } else {
                val changes = checkNotNull(CFDictionaryCreateMutable(
                    null, 0, kCFTypeDictionaryKeyCallBacks.ptr, kCFTypeDictionaryValueCallBacks.ptr
                ))
                try {
                    CFDictionarySetValue(changes, kSecValueData, data)
                    SecItemUpdate(fields, changes) == errSecSuccess
                } finally {
                    CFRelease(changes)
                }
            }
        } finally {
            CFRelease(data)
        }
    }

    private fun PhoneSession.record(id: String, userId: String? = null, scope: String? = draftsId) =
        StoredPhoneProfile(id, server, name, token, scope, userId)

    private fun requireSecureServer(server: String) {
        val endpoint = phoneEndpoint(server)
        require(endpoint.baseUrl == server && !endpoint.allowInsecure)
    }

    private fun PhoneSession.requireSecure() {
        requireSecureServer(server)
        require(token.isNotBlank())
    }

    fun profiles(): List<PhoneStoredProfile> = locked {
        val store = read() ?: return@locked emptyList()
        store.profiles.map { it.summary(store.activeId) }
    }

    fun credentials(id: String): PhoneSession? = locked {
        read()?.profiles?.firstOrNull { it.id == id }?.session()
    }

    /** The caller supplies the user ID from a completed sign-in on this exact endpoint. */
    fun remember(session: PhoneSession, userId: String): PhoneStoredProfile? = mutate<PhoneStoredProfile?>(null) {
        session.requireSecure()
        require(userId.isNotBlank())
        val previous = read()
        val store = previous ?: empty
        val match = store.profiles.firstOrNull { it.server == session.server && it.userId == userId }
            ?: store.profiles.firstOrNull {
                it.server == session.server && it.userId == null && it.token == session.token
            }
        val id = match?.id ?: NSUUID().UUIDString
        val browser = match?.browser
        val profile = if (match != null && browser != null && browser.record.accessToken == session.token) {
            match.withBrowser(browser.snapshot(), session.name)
        } else {
            session.record(id, userId, scope = match?.draftsId ?: NSUUID().UUIDString)
        }
        if (write(previous, store.replace(profile, activeId = id))) profile.summary(id) else null
    }

    /** Store the rotating grant and its account metadata together in the device-only Keychain. */
    fun rememberBrowser(server: String, record: BrowserSessionRecord): PhoneStoredProfile? = mutate<PhoneStoredProfile?>(null) {
        requireSecureServer(server)
        requireValidBrowserSessionRecord(record)
        require(record.preparedRefresh == null)
        val previous = read()
        val store = previous ?: empty
        val prior = store.profiles.firstOrNull { it.server == server && it.userId == record.userId }
        // A replay of this sign-in result must not replace a more recent rotation.
        if (store.profiles.any { it.browser?.record?.ownerId == record.ownerId }) return@mutate null
        val id = prior?.id ?: NSUUID().UUIDString
        val profile = StoredPhoneProfile(id, server, record.displayName, null,
            prior?.draftsId ?: NSUUID().UUIDString, record.userId, StoredBrowserGrant(0, record))
        if (write(previous, store.replace(profile, activeId = id))) profile.summary(id) else null
    }

    fun browserSnapshot(profileId: String): BrowserSessionSnapshot? = locked {
        read()?.profiles?.firstOrNull { it.id == profileId }?.browser?.snapshot()
    }

    /** Persist the exact request ID before sending a refresh, including recovery after process death. */
    fun prepareBrowser(
        profileId: String, expected: BrowserSessionSnapshot, requestId: String,
    ): BrowserSessionSnapshot? = updateBrowser(profileId, expected) { current, identity ->
        prepareBrowserRefresh(current, expected.revision, identity, requestId)
    }

    /** Commit only the rotation belonging to the authenticated user and still-current journal. */
    fun commitBrowser(
        profileId: String, expected: BrowserSessionSnapshot, tokens: BrowserSessionTokens, verifiedUserId: String,
    ): BrowserSessionSnapshot? {
        val requestId = expected.record.preparedRefresh?.requestId ?: return null
        return updateBrowser(profileId, expected) { current, identity ->
            commitBrowserRefresh(current, expected.revision, identity, requestId, tokens, verifiedUserId)
        }
    }

    private fun updateBrowser(
        profileId: String, expected: BrowserSessionSnapshot,
        change: (BrowserSessionSnapshot, BrowserSessionIdentity) -> BrowserRefreshTransition,
    ): BrowserSessionSnapshot? = mutate<BrowserSessionSnapshot?>(null) {
        val store = read() ?: return@mutate null
        val profile = store.profiles.firstOrNull { it.id == profileId } ?: return@mutate null
        val browser = profile.browser?.takeIf { it.matches(expected) } ?: return@mutate null
        val identity = BrowserSessionIdentity(browser.record.ownerId, browser.record.serverSessionId, browser.record.userId)
        val ready = change(browser.snapshot(), identity) as? BrowserRefreshTransition.Ready ?: return@mutate null
        if (!ready.writeRequired) return@mutate ready.snapshot
        val updated = store.copy(profiles = store.profiles.map {
            if (it.id == profileId) profile.withBrowser(ready.snapshot) else it
        })
        if (write(store, updated)) ready.snapshot else null
    }

    /** Bind a migrated record after the server verifies its existing token and identity. */
    fun bindLegacyUserId(id: String, expectedToken: String, userId: String): Boolean = mutate(false) {
        require(userId.isNotBlank())
        val store = read() ?: return@mutate false
        val profile = store.profiles.firstOrNull { it.id == id && it.token == expectedToken } ?: return@mutate false
        if (profile.userId != null) return@mutate profile.userId == userId
        if (store.profiles.any { it.server == profile.server && it.userId == userId }) return@mutate false
        val session = checkNotNull(profile.session())
        write(store, store.replace(session.record(id, userId)))
    }

    /** A validated token must still be current when the profile switch is saved. */
    fun activate(id: String, expectedToken: String): Boolean = mutate(false) {
        val store = read() ?: return@mutate false
        if (store.profiles.none { it.id == id && it.accessToken == expectedToken }) return@mutate false
        store.activeId == id || write(store, store.copy(activeId = id))
    }

    /** A delayed 401 must never clear a replacement token. */
    fun expire(id: String, expectedToken: String): Boolean = mutate(false) {
        val store = read() ?: return@mutate false
        val profile = store.profiles.firstOrNull { it.id == id && it.accessToken == expectedToken } ?: return@mutate false
        val dormant = StoredPhoneProfile(id, profile.server, profile.name, null, profile.draftsId, profile.userId)
        write(store, store.replace(dormant, activeId = store.activeId?.takeUnless { it == id }))
    }

    fun forget(id: String): Boolean = mutate(false) {
        val store = read() ?: return@mutate true
        if (store.profiles.none { it.id == id }) return@mutate true
        write(store, store.without(id))
    }

    private fun PhoneProfiles.without(id: String) =
        copy(activeId = activeId?.takeUnless { it == id }, profiles = profiles.filterNot { it.id == id })

    // Compatibility for the single-session controller during migration to profile-aware callers.
    fun load(): PhoneSession? = locked { read()?.active?.session() }

    fun save(session: PhoneSession): Boolean = mutate(false) {
        session.requireSecure()
        val previous = read()
        val store = previous ?: empty
        if (store.activeId != null) return@mutate false
        val id = NSUUID().UUIDString
        write(previous, store.replace(session.record(id), activeId = id))
    }

    fun upgrade(session: PhoneSession): Boolean = mutate(false) {
        session.requireSecure()
        val store = read() ?: return@mutate false
        val active = store.active ?: return@mutate false
        if (active.server != session.server || active.accessToken != session.token ||
            (active.draftsId != null && active.draftsId != session.draftsId)
        ) return@mutate false
        val browser = active.browser
        val updated = if (browser == null) session.record(active.id, active.userId)
            else active.withBrowser(browser.snapshot(), session.name)
        write(store, store.replace(updated))
    }

    fun clear(): Boolean = mutate(false) {
        val store = read() ?: return@mutate true
        val id = store.activeId ?: return@mutate true
        write(store, store.without(id))
    }
}
