package com.rgfs.chatui.online

import com.sun.net.httpserver.HttpServer
import java.net.InetSocketAddress

/** A tiny HTTP server for tests: each path answers with what [respond] returns, given the request body. */
class MockServer(private val respond: (path: String, body: String) -> Pair<String, String>) : AutoCloseable {
    val requests = mutableListOf<Pair<String, String>>()
    private val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
        createContext("/") { exchange ->
            val body = exchange.requestBody.readBytes().toString(Charsets.UTF_8)
            val path = exchange.requestURI.path
            synchronized(requests) { requests += path to body }
            val (type, text) = respond(path, body)
            val bytes = text.toByteArray()
            exchange.responseHeaders.add("Content-Type", type)
            exchange.sendResponseHeaders(if (type == "404") 404 else 200, bytes.size.toLong())
            exchange.responseBody.use { it.write(bytes) }
        }
        start()
    }
    val url: String get() = "http://127.0.0.1:${server.address.port}"
    override fun close() = server.stop(0)
}
