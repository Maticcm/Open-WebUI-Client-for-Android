import com.maticcm.openwebuiclient.core.ApiException
import kotlin.test.*

class PhoneEndpointTest {
    @Test
    fun httpsKeepsProxyPrefixesAndNeverFallsBack() {
        val server = authorizedEndpoint("host.example:8443/webui/")
        assertEquals("https://host.example:8443/webui", server.baseUrl)
        assertFalse(server.allowInsecure)
        assertFalse(authorizedEndpoint("192.168.1.1").allowInsecure)
    }

    @Test
    fun httpApprovalIsBoundToOneServerPortAndPrefix() {
        val address = "http://192.168.1.20:8080/webui"
        val target = phoneEndpoint(address)
        assertTrue(target.allowInsecure)
        assertFailsWith<ApiException> { authorizedEndpoint(address) }
        assertEquals(target, authorizedEndpoint(address, target))
        for (different in listOf(address + "/other", address.replace("8080", "8081"), address.replace(".20", ".21"))) {
            assertFailsWith<ApiException> { authorizedEndpoint(different, target) }
        }
    }

    @Test
    fun privateLookingNamesAndAmbiguousAddressesAreRefused() {
        for (invalid in listOf("127.0.0.1", "172.32.0.1", "10.0.0.1.example.org", "10.1",
            "10.0.0.1@8.8.8.8", "192.168.1.1?token=x", "10.0.0.1:0", "10.0.0.1/%2e%2e")) {
            assertFailsWith<ApiException>(invalid) { phoneEndpoint("http://$invalid") }
        }
    }
}
