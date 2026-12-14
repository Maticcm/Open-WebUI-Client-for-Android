@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

import kotlinx.cinterop.*
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import platform.CoreFoundation.*
import platform.Security.*

internal class KeychainEntitlementUnavailable : Exception()

@Serializable
internal class PhoneSession(val server: String, val token: String, val name: String, val draftsId: String? = null)

/** No access group, syncing, or migration to other devices. */
internal object SessionStore {
    private inline fun <T> query(action: (CFMutableDictionaryRef) -> T): T {
        val fields = checkNotNull(CFDictionaryCreateMutable(
            null, 0, kCFTypeDictionaryKeyCallBacks.ptr, kCFTypeDictionaryValueCallBacks.ptr
        ))
        try {
            CFDictionarySetValue(fields, kSecClass, kSecClassGenericPassword)
            fields.putString(kSecAttrService, "com.maticcm.openwebuiclient.session.v1")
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

    fun save(session: PhoneSession): Boolean = query { fields ->
        val bytes = Json.encodeToString(PhoneSession.serializer(), session).encodeToByteArray()
        val data = bytes.usePinned { CFDataCreate(null, it.addressOf(0).reinterpret(), bytes.size.toLong()) }
            ?: return@query false
        CFDictionarySetValue(fields, kSecValueData, data)
        CFRelease(data)
        CFDictionarySetValue(fields, kSecAttrAccessible, kSecAttrAccessibleWhenUnlockedThisDeviceOnly)
        SecItemAdd(fields, null) == errSecSuccess
    }

    /** Add a storage scope to sessions created before draft recovery shipped. */
    fun upgrade(session: PhoneSession): Boolean = query { fields ->
        val changes = checkNotNull(CFDictionaryCreateMutable(
            null, 0, kCFTypeDictionaryKeyCallBacks.ptr, kCFTypeDictionaryValueCallBacks.ptr
        ))
        try {
            val bytes = Json.encodeToString(PhoneSession.serializer(), session).encodeToByteArray()
            val data = checkNotNull(bytes.usePinned { CFDataCreate(null, it.addressOf(0).reinterpret(), bytes.size.toLong()) })
            CFDictionarySetValue(changes, kSecValueData, data)
            CFRelease(data)
            SecItemUpdate(fields, changes) == errSecSuccess
        } finally {
            CFRelease(changes)
        }
    }

    fun load(): PhoneSession? = query { fields ->
        CFDictionarySetValue(fields, kSecReturnData, kCFBooleanTrue)
        memScoped {
            val result = alloc<CFTypeRefVar>()
            when (SecItemCopyMatching(fields, result.ptr)) {
                errSecItemNotFound -> null
                -34018 -> throw KeychainEntitlementUnavailable() // errSecMissingEntitlement
                errSecSuccess -> {
                    val data: CFDataRef = checkNotNull(result.value).reinterpret()
                    try {
                        val bytes = checkNotNull(CFDataGetBytePtr(data)).readBytes(CFDataGetLength(data).toInt())
                        Json.decodeFromString(PhoneSession.serializer(), bytes.decodeToString())
                    } finally {
                        CFRelease(data)
                    }
                }
                else -> error("Keychain unavailable")
            }
        }
    }

    fun clear(): Boolean = query { fields ->
        when (SecItemDelete(fields)) {
            errSecSuccess, errSecItemNotFound -> true
            else -> false
        }
    }
}
