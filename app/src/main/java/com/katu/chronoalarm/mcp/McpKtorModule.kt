package com.katu.chronoalarm.mcp

import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.Application
import io.ktor.server.application.call
import io.ktor.server.request.receiveText
import io.ktor.server.response.respondText
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.routing

fun Application.configureMcpRoutes(
    handler: McpProtocolHandler,
    tokenProvider: () -> String
) {
    routing {
        get("/health") {
            call.respondText(
                text = """{"status":"ok","server":"chrono-mcp-alarm"}""",
                contentType = ContentType.Application.Json,
                status = HttpStatusCode.OK
            )
        }

        post("/mcp") {
            val expectedToken = tokenProvider()
            val authHeader = call.request.headers[HttpHeaders.Authorization]
            if (authHeader != "Bearer $expectedToken") {
                call.respondText(
                    text = """{"jsonrpc":"2.0","error":{"code":-32001,"message":"Unauthorized: valid Bearer token required"}}""",
                    contentType = ContentType.Application.Json,
                    status = HttpStatusCode.Unauthorized
                )
                return@post
            }

            val rawBody = call.receiveText()
            val responseJson = handler.handleJsonRpc(rawBody)
            if (responseJson == null) {
                call.respondText(
                    text = "",
                    contentType = ContentType.Application.Json,
                    status = HttpStatusCode.Accepted
                )
            } else {
                call.respondText(
                    text = responseJson,
                    contentType = ContentType.Application.Json,
                    status = HttpStatusCode.OK
                )
            }
        }
    }
}
