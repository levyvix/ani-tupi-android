package dev.levyvix.anitupi

import dev.levyvix.anitupi.data.net.Http
import dev.levyvix.anitupi.data.net.HttpStatusException
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import java.io.IOException

class HttpClientTest {
    @Test
    fun doesNotRetryPermanentClientErrors() {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setResponseCode(404))
            server.start()
            val error =
                assertThrows(HttpStatusException::class.java) {
                    Http.getText(server.url("/missing").toString(), retries = 2)
                }
            assertEquals(404, error.statusCode)
            assertEquals(1, server.requestCount)
        }
    }

    @Test
    fun retriesTransientServerErrors() {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setResponseCode(503))
            server.enqueue(MockResponse().setResponseCode(200).setBody("ok"))
            server.start()
            assertEquals("ok", Http.getText(server.url("/flaky").toString(), retries = 2))
            assertEquals(2, server.requestCount)
        }
    }

    @Test
    fun reportsCloudflareChallengesWithoutRetrying() {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setResponseCode(403).setHeader("cf-mitigated", "challenge"))
            server.start()
            assertThrows(IOException::class.java) {
                Http.getText(server.url("/blocked").toString(), retries = 2)
            }
            assertEquals(1, server.requestCount)
        }
    }
}
