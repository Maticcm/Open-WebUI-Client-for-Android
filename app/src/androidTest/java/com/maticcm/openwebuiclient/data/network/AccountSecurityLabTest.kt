package com.maticcm.openwebuiclient.data.network

import android.os.Build
import androidx.test.platform.app.InstrumentationRegistry
import com.maticcm.openwebuiclient.core.*
import java.nio.ByteBuffer
import java.util.UUID
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec
import kotlinx.coroutines.runBlocking
import org.junit.Assume.assumeTrue
import org.junit.Test

/** Only against a fresh, disposable MFA-enabled lab. No existing account or stored app state. */
class AccountSecurityLabTest {
    @Test fun enrollRecoverReplaceAndRevokeKey() = runBlocking {
        assumeTrue(InstrumentationRegistry.getArguments().getString("freshAccountLab") == "true")
        check(Build.HARDWARE.startsWith("ranchu") || Build.HARDWARE.startsWith("goldfish"))
        val server = ServerEndpoint("http://10.0.2.2:18083", allowInsecure = true)
        val api = OpenWebUiApi()
        check(api.signInCapabilities(server).registration.initialSetup)
        val registration = RegistrationRequest("Lab", "lab-${UUID.randomUUID()}@example.com", UUID.randomUUID().toString() + "Ax7!")
        val enrollment = try {
            api.register(server, registration)
            error("Expected enrollment at registration")
        } catch (required: MfaRequired) { required.challenge }
        fun factors(owner: Account? = null) = MfaRepository { path, body, delete ->
            api.request(server, path, owner?.token, body = body, delete = delete)
        }
        suspend fun enroll(challenge: MfaChallenge): MfaEnrollment {
            val setup = factors().start(challenge)
            return factors().confirm(challenge, fixtureCode(setup))
        }
        suspend fun recover(code: String): Account {
            val challenge = try {
                api.signIn(server, registration.email, registration.password)
                error("Expected an authenticator challenge")
            } catch (required: MfaRequired) { required.challenge }
            return factors().verify(challenge, code, recovery = true)
        }
        val enrolled = enroll(enrollment)
        val owner = checkNotNull(enrolled.account)
        val initial = factors(owner).status()
        check(initial.enabled && initial.recoveryCodesRemaining == enrolled.recoveryCodes.size)
        val keys = AccountApiKeys { path, body, delete ->
            api.request(server, path, owner.token, body = body, delete = delete)
        }
        check(keys.current() == null)
        val key = keys.generate(null)
        check(key.secret != null && keys.current()?.hint == key.hint)
        keys.revoke(key.hint)
        check(keys.current() == null)
        val recovered = recover(enrolled.recoveryCodes.first())
        check(factors(recovered).status().recoveryCodesRemaining == initial.recoveryCodesRemaining - 1)
        val replacement = factors(recovered).replace(enrolled.recoveryCodes[1], recovery = true)
        val replaced = enroll(replacement)
        check(replaced.account == null)
        val next = recover(replaced.recoveryCodes.first())
        val regenerated = factors(next).regenerate(replaced.recoveryCodes[1], recovery = true)
        check(regenerated.size == initial.recoveryCodesRemaining)
        check(factors(recover(regenerated.first())).status().enabled)
    }

    // Only the just-issued disposable setup key is used. No real user credentials enter this test.
    private fun fixtureCode(setup: MfaSetup): String {
        val secret = ByteArray(setup.manualKey.length * 5 / 8)
        var buffer = 0
        var bits = 0
        var index = 0
        for (c in setup.manualKey) {
            buffer = (buffer shl 5) or "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567".indexOf(c)
            bits += 5
            if (bits >= 8) {
                bits -= 8
                secret[index++] = (buffer ushr bits).toByte()
            }
        }
        val mac = Mac.getInstance("HmacSHA1")
        mac.init(SecretKeySpec(secret, "HmacSHA1"))
        val digest = mac.doFinal(ByteBuffer.allocate(8).putLong(System.currentTimeMillis() / 30_000).array())
        val offset = digest.last().toInt() and 15
        val number = ByteBuffer.wrap(digest, offset, 4).int and Int.MAX_VALUE
        return (number % 1_000_000).toString().padStart(6, '0')
    }
}
