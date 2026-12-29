package net.kigawa.exkes.api

import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsBytes
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.server.application.Application
import io.ktor.server.routing.routing
import io.ktor.server.testing.testApplication
import java.io.File
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import net.kigawa.exkes.api.routes.configureDashboardRoutes

/**
 * Verifies that the dashboard files bundled from the real
 * `wasmJsBrowserDistribution` output are served from the classpath, including
 * nested assets (e.g. `composeResources/...`) and WASM binaries referenced by
 * index.html.
 *
 * In production these resources live in the JAR built by `installDist`; the
 * test classpath contains the same files via `processResources`.
 */
class DashboardRoutesTest {
    private fun Application.dashboardModule() {
        routing {
            configureDashboardRoutes()
        }
    }

    private fun dashboardDir(): File {
        // Resolve the bundled distribution directory via a real file from the main
        // resources; the "dashboard" directory itself also exists in test resources
        // (the nested fixture), so getResource("dashboard") may point there first.
        val url = assertNotNull(
            javaClass.classLoader.getResource("dashboard/index.js"),
            "dashboard resources are missing. Run the build without BUNDLE_DASHBOARD=false.",
        )
        return File(url.toURI()).parentFile
    }

    @Test
    fun `index html is served at root and dashboard path`() = testApplication {
        application { dashboardModule() }

        for (path in listOf("/", "/dashboard")) {
            val response = client.get(path)
            assertEquals(HttpStatusCode.OK, response.status, "GET $path should serve index.html")
            assertTrue(response.contentType()!!.match(ContentType.Text.Html), "GET $path content type")
            assertTrue(
                response.bodyAsText().contains("/dashboard/index.js"),
                "index.html served at $path must reference /dashboard/index.js",
            )
        }
    }

    @Test
    fun `js and wasm referenced by the distribution are served`() = testApplication {
        application { dashboardModule() }

        val js = client.get("/dashboard/index.js")
        assertEquals(HttpStatusCode.OK, js.status)
        assertContentEquals(File(dashboardDir(), "index.js").readBytes(), js.bodyAsBytes())

        val wasmFile = dashboardDir().listFiles()
            ?.firstOrNull { it.isFile && it.name.endsWith(".wasm") }
        assertNotNull(wasmFile, "the dashboard distribution must contain at least one .wasm file")
        val wasm = client.get("/dashboard/${wasmFile.name}")
        assertEquals(HttpStatusCode.OK, wasm.status)
        assertTrue(
            wasm.contentType()!!.match(ContentType.Application.Any),
            "wasm should be served with a non-empty content type",
        )
        assertContentEquals(wasmFile.readBytes(), wasm.bodyAsBytes())
    }

    @Test
    fun `nested assets are served`() = testApplication {
        application { dashboardModule() }

        val response = client.get("/dashboard/composeResources/test/nested.txt")
        assertEquals(HttpStatusCode.OK, response.status)
        assertTrue(response.contentType()!!.match(ContentType.Text.Plain), "nested asset content type")
        assertEquals("nested-dashboard-fixture", response.bodyAsText().trim())
    }

    @Test
    fun `missing assets return 404`() = testApplication {
        application { dashboardModule() }

        assertEquals(HttpStatusCode.NotFound, client.get("/dashboard/missing.js").status)
    }
}
