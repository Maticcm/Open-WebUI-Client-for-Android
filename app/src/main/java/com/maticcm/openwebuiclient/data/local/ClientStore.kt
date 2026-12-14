package com.maticcm.openwebuiclient.data.local

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.datastore.core.DataMigration
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.maticcm.openwebuiclient.core.InterruptedReply
import com.maticcm.openwebuiclient.core.Account
import com.maticcm.openwebuiclient.core.Appearance
import com.maticcm.openwebuiclient.core.BrowserSessionRecord
import com.maticcm.openwebuiclient.core.BrowserSessionSnapshot
import com.maticcm.openwebuiclient.core.BrowserRefreshTransition
import com.maticcm.openwebuiclient.core.BrowserSessionIdentity
import com.maticcm.openwebuiclient.core.BrowserSessionTokens
import com.maticcm.openwebuiclient.core.prepareBrowserRefresh
import com.maticcm.openwebuiclient.core.commitBrowserRefresh
import com.maticcm.openwebuiclient.core.ReadingPreferences
import com.maticcm.openwebuiclient.core.ServerProfile
import java.io.File
import java.io.IOException
import java.security.GeneralSecurityException
import java.security.KeyStore
import java.security.ProviderException
import java.util.UUID
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl.Companion.toHttpUrl

data class StoredProfiles(
    val profiles: List<ServerProfile>,
    val activeId: String?,
    val appearance: Appearance,
    val reading: ReadingPreferences,
)

class ClientStore(context: Context) {
    private val store = ClientPreferences.get(context.applicationContext)

    suspend fun thanksAcknowledged() = store.data.first()[THANKS_ACKNOWLEDGED] == true

    suspend fun acknowledgeThanks() {
        store.edit { it[THANKS_ACKNOWLEDGED] = true }
    }

    suspend fun load(): StoredProfiles {
        val snapshot = store.data.first()
        val profiles = snapshot.profiles()
        return StoredProfiles(
            profiles = profiles,
            activeId = snapshot[ACTIVE]?.takeIf { id -> profiles.any { it.id == id } },
            appearance = Appearance.entries.firstOrNull { it.name == snapshot[APPEARANCE] } ?: Appearance.SYSTEM,
            reading = snapshot[READING]?.let { json.decodeFromString<ReadingPreferences>(it) } ?: ReadingPreferences(),
        )
    }

    suspend fun saveProfiles(profiles: List<ServerProfile>, activeId: String?) {
        val profilesById = profiles.associateBy(ServerProfile::id)
        require(profilesById.size == profiles.size && profiles.none { it.id.isBlank() })
        require(activeId == null || activeId in profilesById)
        profiles.forEach { profile ->
            val parsed = ServerAddress.parse(profile.endpoint.baseUrl, allowHttp = true)
            require(parsed.baseUrl == profile.endpoint.baseUrl && (!profile.endpoint.allowInsecure || parsed.allowInsecure))
        }

        store.edit { preferences ->
            preferences.profiles().forEach { old ->
                if (profilesById[old.id]?.endpoint != old.endpoint) {
                    preferences.remove(sessionKey(old.id))
                    preferences.remove(browserKey(old.id))
                    preferences.remove(pendingUserSaveKey(old.id))
                    preferences.remove(interruptedKey(old.id))
                    preferences.remove(streamKey(old.id))
                    preferences.remove(unsentKey(old.id))
                }
            }
            preferences[PROFILES] = json.encodeToString(profileList, profiles)
            if (activeId == null) preferences.remove(ACTIVE) else preferences[ACTIVE] = activeId
        }
    }

    suspend fun saveAppearance(appearance: Appearance, reading: ReadingPreferences? = null) {
        // Reset mode and palette in the same transaction so a restart never observes half a reset.
        store.edit {
            it[APPEARANCE] = appearance.name
            if (reading != null) it[READING] = json.encodeToString(reading)
        }
    }

    suspend fun saveReading(reading: ReadingPreferences) {
        store.edit { it[READING] = json.encodeToString(reading) }
    }

    suspend fun loadSession(profile: ServerProfile): Account? {
        if (!profile.canUseSession()) return null
        val snapshot = store.data.first()
        if (!snapshot.containsProfile(profile)) return null
        val encoded = snapshot[sessionKey(profile.id)] ?: return null
        return withContext(Dispatchers.IO) {
            try {
                val key = SessionKeys.get(create = false) ?: return@withContext null
                val decrypted = SessionCipher.decrypt(Base64.decode(encoded, Base64.NO_WRAP), profile, key)
                // The fingerprint is derived from randomized ciphertext, never from the token.
                // It changes on sign-in and remains stable while this encrypted session is restored.
                val fingerprint = sessionFingerprint(encoded)
                Account(decrypted.token, decrypted.displayName, fingerprint)
            } catch (_: GeneralSecurityException) {
                null
            } catch (_: ProviderException) {
                null
            } catch (_: IllegalArgumentException) {
                null
            } catch (_: IOException) {
                null
            }
        }
    }

    suspend fun saveSession(profile: ServerProfile, account: Account?) {
        val encrypted = if (account == null) null else withContext(Dispatchers.IO) {
            require(profile.canUseSession() && account.token.isNotBlank())
            val key = checkNotNull(SessionKeys.get(create = true))
            Base64.encodeToString(SessionCipher.encrypt(account, profile, key), Base64.NO_WRAP)
        }
        store.edit { preferences ->
            if (!preferences.containsProfile(profile)) {
                check(account == null) { "This server profile changed while saving your sign-in." }
                return@edit
            }
            val key = sessionKey(profile.id)
            if (encrypted == null) preferences.remove(key) else preferences[key] = encrypted
            preferences.remove(browserKey(profile.id))
            // A new encrypted session is a new security boundary even for the same profile.
            preferences.remove(pendingUserSaveKey(profile.id))
            preferences.remove(interruptedKey(profile.id))
            preferences.remove(streamKey(profile.id))
            preferences.remove(unsentKey(profile.id))
        }
    }

    internal suspend fun beginBrowserSession(profile: ServerProfile, record: BrowserSessionRecord) {
        require(profile.canUseSession() && record.preparedRefresh == null)
        val encrypted = withContext(Dispatchers.IO) {
            val key = checkNotNull(SessionKeys.get(create = true))
            Base64.encodeToString(BrowserSessionCipher.encrypt(record, profile, key), Base64.NO_WRAP)
        }
        store.edit { prefs ->
            check(prefs.containsProfile(profile) && prefs[sessionKey(profile.id)] == null &&
                prefs[browserKey(profile.id)] == null)
            prefs[browserKey(profile.id)] = encrypted
        }
    }

    internal suspend fun browserSession(profile: ServerProfile): BrowserSessionSnapshot? {
        val prefs = store.data.first()
        if (!profile.canUseSession() || !prefs.containsProfile(profile)) return null
        val envelope = prefs[browserKey(profile.id)] ?: return null
        return decodeBrowserSession(profile, envelope)
    }

    private suspend fun decodeBrowserSession(profile: ServerProfile, envelope: String) = withContext(Dispatchers.IO) {
        BrowserSessionCipher.decryptSnapshot(Base64.decode(envelope, Base64.NO_WRAP), profile,
            checkNotNull(SessionKeys.get(create = false)))
    }

    internal suspend fun prepareRotation(profile: ServerProfile, revision: Long, identity: BrowserSessionIdentity,
        requestId: String) = rotate(profile) { prepareBrowserRefresh(it, revision, identity, requestId) }

    internal suspend fun commitRotation(profile: ServerProfile, revision: Long, identity: BrowserSessionIdentity,
        requestId: String, tokens: BrowserSessionTokens, verifiedUserId: String) = rotate(profile) {
        commitBrowserRefresh(it, revision, identity, requestId, tokens, verifiedUserId)
    }

    // DataStore serializes the whole read/validate/write. Never perform network I/O in this transaction.
    private suspend fun rotate(profile: ServerProfile,
        transition: (BrowserSessionSnapshot) -> BrowserRefreshTransition): BrowserRefreshTransition {
        val key = browserKey(profile.id)
        var result: BrowserRefreshTransition = BrowserRefreshTransition.Rejected.IDENTITY_CHANGED
        store.edit { prefs ->
            if (!profile.canUseSession() || !prefs.containsProfile(profile)) return@edit
            val previous = prefs[key] ?: return@edit
            val next = transition(decodeBrowserSession(profile, previous))
            if (next is BrowserRefreshTransition.Ready && next.writeRequired) {
                prefs[key] = withContext(Dispatchers.IO) {
                    val secret = checkNotNull(SessionKeys.get(create = false))
                    Base64.encodeToString(BrowserSessionCipher.encryptSnapshot(next.snapshot, profile, secret), Base64.NO_WRAP)
                }
            }
            result = next
        }
        return result
    }

    // Check the same immutable snapshot used to read or mutate recovery data. A rotated
    // browser envelope has new ciphertext but retains its original random owner.
    private suspend fun Preferences.ownsRecovery(profile: ServerProfile, expected: String): Boolean {
        if (!profile.canUseSession() || !containsProfile(profile)) return false
        val password = this[sessionKey(profile.id)]
        val browser = this[browserKey(profile.id)]
        if (password != null) return browser == null && sessionFingerprint(password) == expected
        if (browser == null) return false
        return decodeBrowserSession(profile, browser).record.ownerId == expected
    }

    internal suspend fun saveInterrupted(profile: ServerProfile, account: Account, reply: InterruptedReply, live: Boolean = false) {
        val session = requireNotNull(account.captureSessionId)
        val encrypted = withContext(Dispatchers.IO) {
            val key = checkNotNull(SessionKeys.get(create = false))
            Base64.encodeToString(InterruptedReplyCipher.encrypt(reply, profile, session, key), Base64.NO_WRAP)
        }
        store.edit { preferences ->
            check(preferences.ownsRecovery(profile, session))
            if (live) {
                preferences[streamKey(profile.id)] = encrypted
            } else {
                preferences[interruptedKey(profile.id)] = encrypted
                preferences.remove(streamKey(profile.id))
            }
        }
    }

    /** Compare the ciphertext before clearing so a delayed reload cannot remove a newer reply. */
    internal suspend fun interrupted(profile: ServerProfile, account: Account, chatId: String,
                                     discard: (InterruptedReply) -> Boolean = { false }): InterruptedReply? {
        val session = account.captureSessionId ?: return null
        val snapshot = store.data.first()
        if (!snapshot.ownsRecovery(profile, session)) return null
        for (key in listOf(streamKey(profile.id), interruptedKey(profile.id))) {
            val envelope = snapshot[key] ?: continue
            val reply = withContext(Dispatchers.IO) {
                InterruptedReplyCipher.decrypt(Base64.decode(envelope, Base64.NO_WRAP), profile, session,
                    checkNotNull(SessionKeys.get(create = false)))
            }
            if (reply.chatId != chatId) continue
            if (!discard(reply)) return reply
            store.edit { if (it[key] == envelope) it.remove(key) }
        }
        return null
    }

    private suspend fun encodeUnsent(profile: ServerProfile, session: String, values: List<UnsentText>): String? {
        if (values.isEmpty()) return null
        return withContext(Dispatchers.IO) {
            val key = checkNotNull(SessionKeys.get(create = false))
            Base64.encodeToString(UnsentCipher.encrypt(values, profile, session, key), Base64.NO_WRAP)
        }
    }

    internal suspend fun saveUnsent(
        profile: ServerProfile, account: Account, values: List<UnsentText>, expectedPending: String? = null,
    ) {
        val session = account.captureSessionId ?: return
        val envelope = encodeUnsent(profile, session, values)
        store.edit { prefs ->
            // A delayed checkpoint must never cross the start, replacement or
            // resolution of a pending write, even within the same account.
            if (!prefs.ownsRecovery(profile, session) ||
                prefs[pendingUserSaveKey(profile.id)] != expectedPending) return@edit
            val key = unsentKey(profile.id)
            if (envelope == null) prefs.remove(key) else prefs[key] = envelope
        }
    }

    internal suspend fun loadUnsent(profile: ServerProfile, account: Account): List<UnsentText> {
        val session = account.captureSessionId ?: return emptyList()
        val snapshot = store.data.first()
        val encoded = snapshot[unsentKey(profile.id)] ?: return emptyList()
        if (!snapshot.ownsRecovery(profile, session)) return emptyList()
        return withContext(Dispatchers.IO) {
            val key = checkNotNull(SessionKeys.get(create = false))
            UnsentCipher.decrypt(Base64.decode(encoded, Base64.NO_WRAP), profile, session, key)
        }
    }

    internal suspend fun savePendingUserSave(
        profile: ServerProfile, account: Account, pending: PendingUserSaveRecord,
        remaining: List<UnsentText> = emptyList(),
    ): String {
        val session = requireNotNull(account.captureSessionId) { "No saved account identity for pending message." }
        val otherDrafts = encodeUnsent(profile, session, remaining.filterNot(pending::owns))
        val encrypted = withContext(Dispatchers.IO) {
            val key = checkNotNull(SessionKeys.get(create = true))
            Base64.encodeToString(PendingUserSaveCipher.encrypt(pending, profile, session, key), Base64.NO_WRAP)
        }
        store.edit { preferences ->
            check(preferences.ownsRecovery(profile, session)) {
                "The signed-in account changed while saving the message."
            }
            check(preferences[pendingUserSaveKey(profile.id)] == null) {
                "A previous message is awaiting recovery."
            }
            // Atomically transfer ownership of the sent text to the recovery record.
            if (otherDrafts == null) preferences.remove(unsentKey(profile.id))
            else preferences[unsentKey(profile.id)] = otherDrafts
            preferences[pendingUserSaveKey(profile.id)] = encrypted
        }
        return encrypted
    }

    internal suspend fun loadPendingUserSaveEnvelope(profile: ServerProfile, account: Account): String? {
        val session = requireNotNull(account.captureSessionId)
        val snapshot = store.data.first()
        if (!snapshot.ownsRecovery(profile, session)) return null
        return snapshot[pendingUserSaveKey(profile.id)]
    }

    internal suspend fun decryptPendingUserSave(profile: ServerProfile, account: Account, pending: String): PendingUserSaveRecord {
        val session = requireNotNull(account.captureSessionId)
        return withContext(Dispatchers.IO) {
            val key = checkNotNull(SessionKeys.get(create = false))
            PendingUserSaveCipher.decrypt(Base64.decode(pending, Base64.NO_WRAP), profile, session, key)
        }
    }

    internal suspend fun loadPendingUserSave(profile: ServerProfile, account: Account): PendingUserSaveRecord? =
        loadPendingUserSaveEnvelope(profile, account)?.let { decryptPendingUserSave(profile, account, it) }

    internal suspend fun clearPendingUserSave(profile: ServerProfile, account: Account, expectedEnvelope: String) {
        val session = requireNotNull(account.captureSessionId)
        store.edit { preferences ->
            check(preferences.ownsRecovery(profile, session)) {
                "The signed-in account changed while clearing the pending message."
            }
            check(preferences[pendingUserSaveKey(profile.id)] == expectedEnvelope) {
                "The pending message changed while it was being checked."
            }
            preferences.remove(pendingUserSaveKey(profile.id))
        }
    }
}

private val PROFILES = stringPreferencesKey("profiles")
private val ACTIVE = stringPreferencesKey("active_profile")
private val APPEARANCE = stringPreferencesKey("appearance")
private val READING = stringPreferencesKey("reading")
private val THANKS_ACKNOWLEDGED = booleanPreferencesKey("supporter_thanks_acknowledged")
private val LEGACY_MIGRATED = booleanPreferencesKey("legacy_profile_migrated")
private val json = Json { ignoreUnknownKeys = true }
private val profileList = ListSerializer(ServerProfile.serializer())

private fun sessionKey(id: String) = stringPreferencesKey("session:$id")
private fun browserKey(id: String) = stringPreferencesKey("browser-session:$id")
private fun unsentKey(id: String) = stringPreferencesKey("unsent-text:$id")
private fun streamKey(id: String) = stringPreferencesKey("live-reply:$id")
private fun interruptedKey(id: String) = stringPreferencesKey("interrupted-reply:$id")
private fun pendingUserSaveKey(id: String) = stringPreferencesKey("pending-user-save:$id")
private fun sessionFingerprint(encoded: String): String = java.security.MessageDigest.getInstance("SHA-256")
    .digest(encoded.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }

private fun Preferences.profiles(): List<ServerProfile> =
    this[PROFILES]?.let { json.decodeFromString(profileList, it) }.orEmpty()

private fun Preferences.containsProfile(profile: ServerProfile): Boolean =
    profiles().any { it.id == profile.id && it.endpoint == profile.endpoint }

private fun ServerProfile.canUseSession(): Boolean =
    endpoint.baseUrl.startsWith("https://") || endpoint.allowInsecure

private object ClientPreferences {
    @Volatile
    private var instance: DataStore<Preferences>? = null

    fun get(appContext: Context): DataStore<Preferences> = instance ?: synchronized(this) {
        instance ?: PreferenceDataStoreFactory.create(
            migrations = listOf(LegacyProfileMigration(appContext)),
            // Network destinations and account ciphertext are local to this device.
            produceFile = { File(appContext.noBackupFilesDir, "openwebui.preferences_pb") },
        ).also { instance = it }
    }
}

private class LegacyProfileMigration(private val context: Context) : DataMigration<Preferences> {
    override suspend fun shouldMigrate(currentData: Preferences): Boolean =
        currentData[LEGACY_MIGRATED] != true

    override suspend fun migrate(currentData: Preferences): Preferences {
        val result = currentData.toMutablePreferences()
        if (result.profiles().isEmpty()) {
            val legacy = context.getSharedPreferences("AppPrefs", Context.MODE_PRIVATE).all["SAVED_URL"] as? String
            legacyProfile(legacy)?.let { profile ->
                result[PROFILES] = json.encodeToString(profileList, listOf(profile))
                result[ACTIVE] = profile.id
            }
        }
        result[LEGACY_MIGRATED] = true
        return result
    }

    override suspend fun cleanUp() = Unit
}

internal fun legacyProfile(address: String?): ServerProfile? {
    if (address == null) return null
    val endpoint = try {
        ServerAddress.parse(address, allowHttp = true).copy(allowInsecure = false)
    } catch (_: IllegalArgumentException) {
        return null
    }
    return ServerProfile(
        id = UUID.randomUUID().toString(),
        name = endpoint.baseUrl.toHttpUrl().host,
        endpoint = endpoint,
    )
}

private object SessionKeys {
    private const val STORE = "AndroidKeyStore"
    private const val ALIAS = "openwebui.session.v1"

    @Synchronized
    fun get(create: Boolean): SecretKey? {
        val store = KeyStore.getInstance(STORE).apply { load(null) }
        val existing = store.getKey(ALIAS, null) as? SecretKey
        if (existing != null || !create) return existing
        val parameters = KeyGenParameterSpec.Builder(
            ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
        )
            .setKeySize(256)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setRandomizedEncryptionRequired(true)
            .build()
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, STORE).apply {
            init(parameters)
        }.generateKey()
    }
}
