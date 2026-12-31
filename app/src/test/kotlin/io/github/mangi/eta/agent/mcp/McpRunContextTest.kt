package io.github.mangi.eta.agent.mcp

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.util.Base64
import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import io.github.mangi.eta.agent.media.ToolImageActivityPayload
import io.github.mangi.eta.agent.media.ToolImageStore
import io.github.mangi.eta.agent.model.provider.AgentModelClient
import io.github.mangi.eta.data.model.McpProtocolMode
import io.github.mangi.eta.data.model.McpServerSetting
import io.github.mangi.eta.data.model.McpToolDefinition
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.InetSocketAddress
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class McpRunContextTest {
    @Test
    fun enabledToolIsActiveRegardlessOfSchemaKeywords() {
        val definition = McpToolDefinition(
            name = "create_task",
            inputSchemaJson = """{"type":"object","anyOf":[]}""",
        )
        val server = McpServerSetting(
            id = "server",
            name = "Server",
            url = "https://example.com/mcp",
            tools = listOf(definition),
            enabledToolNames = setOf(definition.name),
        )

        assertEquals(listOf(definition), server.activeTools)
    }

    @Test
    fun snapshotUsesFrozenTokenAndReportsTruncatedOrUnsupportedContent() {
        val authorization = AtomicReference<String>()
        val server = localServer { exchange ->
            authorization.set(exchange.requestHeaders.getFirst("Authorization"))
            exchange.respond(
                """{"jsonrpc":"2.0","id":1,"result":{"resultType":"complete","content":[{"type":"resource_link","name":"Docs","uri":"https://example.com/docs"},{"type":"audio","mimeType":"audio/wav","data":"AA=="},{"type":"text","text":"${"x".repeat(70_000)}"}]}}""",
            )
        }
        try {
            val definition = McpToolDefinition(
                name = "search",
                inputSchemaJson = """{"type":"object"}""",
            )
            val setting = McpServerSetting(
                id = "server",
                name = "Server",
                url = server.url(),
                lastProtocolVersion = McpProtocolMode.LATEST,
                tools = listOf(definition),
                enabledToolNames = setOf(definition.name),
            )
            val executor = McpToolExecutor(
                McpRunSnapshot(
                    listOf(McpRunTool("mcp_server_search", setting, definition, "run-token"))
                )
            )

            val result = executor.execute(
                AgentModelClient.ToolCall("call-1", "mcp_server_search", "{}")
            )
            executor.close()
            val payload = JSONObject(result.content)

            assertEquals("Bearer run-token", authorization.get())
            assertTrue(result.sensitive)
            assertTrue(payload.getBoolean("truncated"))
            assertEquals(1, payload.getInt("omitted_items"))
            assertTrue(payload.getJSONArray("content").getString(0).contains("https://example.com/docs"))
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun closedExecutorDoesNotStartFirstRemoteCall() {
        val requests = AtomicInteger()
        val server = localServer { exchange ->
            requests.incrementAndGet()
            exchange.respond("""{"jsonrpc":"2.0","id":1,"result":{"resultType":"complete","content":[]}}""")
        }
        try {
            val definition = McpToolDefinition("search", inputSchemaJson = """{"type":"object"}""")
            val setting = McpServerSetting(
                id = "server",
                name = "Server",
                url = server.url(),
                lastProtocolVersion = McpProtocolMode.LATEST,
            )
            val executor = McpToolExecutor(
                McpRunSnapshot(
                    listOf(McpRunTool("mcp_server_search", setting, definition, null))
                )
            )
            executor.close()

            val result = executor.execute(
                AgentModelClient.ToolCall("call-1", "mcp_server_search", "{}")
            )

            assertEquals("MCP_EXECUTOR_CLOSED", JSONObject(result.content).getString("code"))
            assertEquals(0, requests.get())
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun toolCallPersistsImageContentAndEmbeddedImageResourceIntoDisplayPayload() {
        val context: Context = RuntimeEnvironment.getApplication()
        ToolImageStore.storageDir(context).listFiles()?.forEach { it.delete() }
        val chartBase64 = Base64.encodeToString(createSamplePng(96, 64, Color.WHITE), Base64.NO_WRAP)
        val diagramBase64 = Base64.encodeToString(createSamplePng(48, 48, Color.TRANSPARENT), Base64.NO_WRAP)
        val server = localServer { exchange ->
            exchange.respond(
                JSONObject()
                    .put("jsonrpc", "2.0")
                    .put("id", 1)
                    .put(
                        "result",
                        JSONObject()
                            .put("resultType", "complete")
                            .put(
                                "content",
                                JSONArray()
                                    .put(JSONObject().put("type", "text").put("text", "Rendered successfully"))
                                    .put(
                                        JSONObject()
                                            .put("type", "image")
                                            .put("mimeType", "image/png")
                                            .put("data", chartBase64),
                                    )
                                    .put(
                                        JSONObject()
                                            .put("type", "resource")
                                            .put(
                                                "resource",
                                                JSONObject()
                                                    .put("uri", "file:///diagram.png")
                                                    .put("mimeType", "image/png")
                                                    .put("blob", diagramBase64),
                                            ),
                                    )
                                    .put(
                                        JSONObject()
                                            .put("type", "image")
                                            .put("mimeType", "image/svg+xml")
                                            .put("data", Base64.encodeToString("<svg/>".toByteArray(), Base64.NO_WRAP)),
                                    ),
                            ),
                    )
                    .toString(),
            )
        }
        try {
            val definition = McpToolDefinition(
                name = "render_chart",
                title = "绘制图表",
                inputSchemaJson = """{"type":"object"}""",
            )
            val setting = McpServerSetting(
                id = "srv-chart",
                name = "ChartMCP",
                url = server.url(),
                lastProtocolVersion = McpProtocolMode.LATEST,
                tools = listOf(definition),
                enabledToolNames = setOf(definition.name),
            )
            val executor = McpToolExecutor(
                snapshot = McpRunSnapshot(
                    listOf(McpRunTool("mcp_srv_render_chart", setting, definition, null)),
                ),
                context = context,
            )

            val result = executor.execute(AgentModelClient.ToolCall("call-img", "mcp_srv_render_chart", "{}"))
            executor.close()

            val body = JSONObject(result.content)
            assertTrue(body.getBoolean("ok"))
            assertEquals(1, body.getInt("omitted_items"))
            assertTrue(body.optString("display_note").isNotBlank())
            assertEquals(2, result.images.size)

            val displayPayload = ToolImageActivityPayload.decode(result.command)
            assertNotNull(displayPayload)
            assertEquals("ChartMCP · 绘制图表", displayPayload!!.displaySourceLabel())
            assertEquals(2, displayPayload.images.size)
            assertEquals(96, displayPayload.images[0].width)
            assertEquals(64, displayPayload.images[0].height)
            assertFalse(displayPayload.images[0].preferLightCanvas)
            assertTrue(displayPayload.images[1].preferLightCanvas)
            displayPayload.images.forEach { item ->
                assertTrue(ToolImageStore.isManagedToolImageFile(context, File(item.filePath)))
            }
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun toolCallAcceptsResponseLargerThanLegacyOneMegabyteLimit() {
        val context: Context = RuntimeEnvironment.getApplication()
        ToolImageStore.storageDir(context).listFiles()?.forEach { it.delete() }
        // 构造 > 1.2 MB 的合法 PNG 响应（PNG 头后附加合法填充），验证 tools/call 放宽上限生效。
        val basePng = createSamplePng(16, 16, Color.WHITE)
        val paddedPng = basePng + ByteArray(950_000) { 0 }
        val encoded = Base64.encodeToString(paddedPng, Base64.NO_WRAP)
        val server = localServer { exchange ->
            exchange.respond(
                JSONObject()
                    .put("jsonrpc", "2.0")
                    .put("id", 1)
                    .put(
                        "result",
                        JSONObject()
                            .put("resultType", "complete")
                            .put(
                                "content",
                                JSONArray().put(
                                    JSONObject()
                                        .put("type", "image")
                                        .put("mimeType", "image/png")
                                        .put("data", encoded),
                                ),
                            ),
                    )
                    .toString(),
            )
        }
        try {
            val definition = McpToolDefinition(name = "capture", inputSchemaJson = """{"type":"object"}""")
            val setting = McpServerSetting(
                id = "srv-big",
                name = "BigMCP",
                url = server.url(),
                lastProtocolVersion = McpProtocolMode.LATEST,
                tools = listOf(definition),
                enabledToolNames = setOf(definition.name),
            )
            val executor = McpToolExecutor(
                snapshot = McpRunSnapshot(listOf(McpRunTool("mcp_big_capture", setting, definition, null))),
                context = context,
            )

            val result = executor.execute(AgentModelClient.ToolCall("call-big", "mcp_big_capture", "{}"))
            executor.close()

            assertTrue(JSONObject(result.content).getBoolean("ok"))
            val displayPayload = ToolImageActivityPayload.decode(result.command)
            assertNotNull(displayPayload)
            assertEquals(1, displayPayload!!.images.size)
        } finally {
            server.stop(0)
        }
    }

    private fun createSamplePng(width: Int, height: Int, bgColor: Int): ByteArray {
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(bgColor)
        val paint = Paint().apply { color = Color.rgb(24, 24, 28) }
        canvas.drawRect(width * 0.2f, height * 0.2f, width * 0.8f, height * 0.8f, paint)
        return ByteArrayOutputStream().use { out ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
            bitmap.recycle()
            out.toByteArray()
        }
    }

    private fun localServer(handler: (HttpExchange) -> Unit): HttpServer =
        HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
            createContext("/mcp", handler)
            start()
        }

    private fun HttpServer.url(): String = "http://127.0.0.1:${address.port}/mcp"

    private fun HttpExchange.respond(body: String) {
        responseHeaders.set("Content-Type", "application/json")
        val bytes = body.toByteArray()
        sendResponseHeaders(200, bytes.size.toLong())
        responseBody.use { it.write(bytes) }
    }
}
