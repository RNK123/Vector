package org.matrix.vector.ui.store

import java.io.StringReader
import kotlinx.coroutines.test.runTest
import okhttp3.CacheControl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StoreApiTest {

    private fun newApi(
        client: OkHttpClient = OkHttpClient(),
        warnings: MutableList<String> = mutableListOf(),
    ): StoreApi =
        StoreApi(
            client = client,
            log = StoreLog { _, message, _ -> warnings.add(message) },
        )

    @Test
    fun parseSnapshot_skipsNonObjectAndMalformedEntries() {
        val warnings = mutableListOf<String>()
        val api = newApi(warnings = warnings)
        val json =
            """
            [
              null,
              "not-an-object",
              42,
              true,
              ["nested", "array"],
              {"description": "missing-name"},
              {"name": "com.example.badtype", "stargazerCount": "not-a-number"},
              {
                "name": "com.example.good1",
                "description": "First Module",
                "latestRelease": "10-1.0.0",
                "additionalAuthors": [{"name": "Alice", "link": "https://example.com", "type": "github"}]
              },
              {"name": "com.example.good2", "description": "Second Module", "latestRelease": "20-2.0.0"}
            ]
            """
                .trimIndent()

        val parsed = api.parseSnapshot(StringReader(json))

        assertEquals(listOf("com.example.good1", "com.example.good2"), parsed.map { it.name })
        assertEquals("Alice", parsed[0].additionalAuthors?.single()?.name)
        assertTrue(warnings.any { it.contains("skipped 7 unreadable entries") })
    }

    @Test
    fun parseSnapshot_handlesEmptyArray() {
        val warnings = mutableListOf<String>()
        val api = newApi(warnings = warnings)

        val parsed = api.parseSnapshot(StringReader("[]"))

        assertTrue(parsed.isEmpty())
        assertTrue(warnings.isEmpty())
    }

    @Test
    fun catalog_fetchesMultiplePagesViaCoroutineScopeAndSkipsNonObjectPageEntries() = runTest {
        val jsonType = "application/json".toMediaType()
        val now = 1_700_000_000_000L
        val client =
            OkHttpClient.Builder()
                .addInterceptor { chain ->
                    val url = chain.request().url.toString()
                    val (code, body) =
                        when {
                            url.endsWith("modules.json") -> 404 to ""
                            url.endsWith("module-list/1.json") ->
                                200 to
                                    """
                                    {
                                      "pageCount": 2,
                                      "modules": [
                                        null,
                                        123,
                                        {"name": "com.example.one", "latestRelease": "1-1.0"}
                                      ]
                                    }
                                    """
                                        .trimIndent()
                            url.endsWith("module-list/2.json") ->
                                200 to
                                    """
                                    {
                                      "pageCount": 2,
                                      "modules": [
                                        "bad",
                                        {"name": "com.example.two", "latestRelease": "2-2.0"}
                                      ]
                                    }
                                    """
                                        .trimIndent()
                            else -> 404 to ""
                        }
                    Response.Builder()
                        .request(chain.request())
                        .protocol(Protocol.HTTP_1_1)
                        .code(code)
                        .message(if (code == 200) "OK" else "Not Found")
                        .receivedResponseAtMillis(now)
                        .body(body.toResponseBody(jsonType))
                        .build()
                }
                .build()

        val api = newApi(client = client)
        val catalog = api.catalog(CacheControl.FORCE_NETWORK, everyPage = true)

        assertNotNull(catalog)
        assertEquals(listOf("com.example.one", "com.example.two"), catalog!!.modules.map { it.name })
    }
}
