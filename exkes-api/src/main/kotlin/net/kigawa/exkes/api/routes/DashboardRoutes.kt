package net.kigawa.exkes.api.routes

import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.ApplicationCall
import io.ktor.server.response.respond
import io.ktor.server.response.respondBytes
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import org.slf4j.LoggerFactory
import java.io.InputStream

private val logger = LoggerFactory.getLogger("DashboardRoutes")

private const val DASHBOARD_RESOURCE_ROOT = "dashboard"
private const val INDEX_RESOURCE = "$DASHBOARD_RESOURCE_ROOT/index.html"

/**
 * Serves the dashboard WASM static site from classpath resources.
 *
 * Ktor's `staticResources()` has issues with JAR-embedded resources (KTOR-3880),
 * so the files are read from the classloader directly. `bundleDashboard` puts
 * the `wasmJsBrowserDistribution` output under `dashboard/` in the JAR, which
 * includes nested directories such as `composeResources/...`; the route
 * therefore accepts a multi-segment path (`{path...}`) rather than a single
 * file name.
 *
 * `getResourceAsStream()` returns an open stream, so every read is wrapped in
 * `use { ... }`.
 */
fun Route.configureDashboardRoutes() {
    get("/") {
        call.respondDashboardResource("index.html", html = true)
    }
    get("/dashboard") {
        call.respondDashboardResource("index.html", html = true)
    }
    get("/dashboard/{path...}") {
        val segments = call.parameters.getAll("path").orEmpty()
        val relativePath = segments.joinToString("/")
        if (relativePath.isBlank() || segments.any { it == ".." || it == "." }) {
            call.respond(HttpStatusCode.NotFound, "File not found")
            return@get
        }
        call.respondDashboardResource(relativePath, html = false)
    }
}

private suspend fun ApplicationCall.respondDashboardResource(relativePath: String, html: Boolean) {
    val resourceName = "$DASHBOARD_RESOURCE_ROOT/$relativePath"
    val stream: InputStream? = javaClass.classLoader.getResourceAsStream(resourceName)
    if (stream == null) {
        logger.warn("dashboard resource not found on classpath: {}", resourceName)
        if (html) {
            respond(HttpStatusCode.NotFound, "Dashboard not found")
        } else {
            respond(HttpStatusCode.NotFound, "File not found: $relativePath")
        }
        return
    }
    val bytes = stream.use { it.readBytes() }
    respondBytes(bytes, contentType = contentTypeFor(relativePath))
}

private fun contentTypeFor(relativePath: String): ContentType = when {
    relativePath.endsWith(".html") -> ContentType("text", "html")
    relativePath.endsWith(".js") -> ContentType("application", "javascript")
    relativePath.endsWith(".wasm") -> ContentType("application", "wasm")
    relativePath.endsWith(".json") -> ContentType("application", "json")
    relativePath.endsWith(".map") -> ContentType("application", "json")
    relativePath.endsWith(".txt") -> ContentType("text", "plain")
    relativePath.endsWith(".css") -> ContentType("text", "css")
    relativePath.endsWith(".svg") -> ContentType("image", "svg+xml")
    else -> ContentType("application", "octet-stream")
}
