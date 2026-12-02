package com.katu.chronoalarm.mcp

import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.server.testing.testApplication
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class McpServerRouteTest {

    @Test
    fun `health endpoint responds OK and mcp endpoint enforces Bearer token`() = testApplication {
        val handler = McpProtocolHandler(FakeAlarmStore()) { LocalDate.of(2026, 12, 2) }
        application {
            configureMcpRoutes(handler = handler, tokenProvider = { "secret-token" })
        }

        val health = client.get("/health")
        assertEquals(HttpStatusCode.OK, health.status)
        assertTrue(health.bodyAsText().contains("chrono-mcp-alarm"))

        val unauth = client.post("/mcp") {
            contentType(ContentType.Application.Json)
            setBody("""{"jsonrpc":"2.0","id":1,"method":"ping"}""")
        }
        assertEquals(HttpStatusCode.Unauthorized, unauth.status)

        val authOk = client.post("/mcp") {
            header(HttpHeaders.Authorization, "Bearer secret-token")
            contentType(ContentType.Application.Json)
            setBody("""{"jsonrpc":"2.0","id":1,"method":"ping"}""")
        }
        assertEquals(HttpStatusCode.OK, authOk.status)
        assertTrue(authOk.bodyAsText().contains(""""result":{}"""))

        val notif = client.post("/mcp") {
            header(HttpHeaders.Authorization, "Bearer secret-token")
            contentType(ContentType.Application.Json)
            setBody("""{"jsonrpc":"2.0","method":"notifications/initialized"}""")
        }
        assertEquals(HttpStatusCode.Accepted, notif.status)
    }
}
