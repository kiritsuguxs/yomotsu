package eu.kanade.tachiyomi.data.animedownload

import eu.kanade.tachiyomi.animesource.model.Track
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.test.runTest
import okhttp3.Headers.Companion.headersOf
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.jupiter.api.Test
import java.io.IOException

class AnimeDownloaderTrackFilterTest {

    @Test
    fun `empty track list returns immediately`() = runTest {
        var calls = 0
        val client = testClient { _ ->
            calls++
            error("Unexpected network request")
        }

        val result = AnimeDownloader.filterReachableTracks(emptyList(), headersOf(), client)

        result.shouldBeEmpty()
        calls shouldBe 0
    }

    @Test
    fun `keeps reachable and non-http tracks while dropping failing ones`() = runTest {
        val observedRanges = java.util.concurrent.CopyOnWriteArrayList<String?>()
        val client = testClient { request ->
            observedRanges.add(request.header("Range"))
            when (request.url.encodedPath) {
                "/ok.vtt" -> response(request, 206)
                "/missing.vtt" -> response(request, 404)
                "/error.vtt" -> throw IOException("Connection reset")
                else -> response(request, 500)
            }
        }

        val okTrack = Track("https://example.com/ok.vtt", "PT-BR")
        val missingTrack = Track("https://example.com/missing.vtt", "EN")
        val failingTrack = Track("https://example.com/error.vtt", "ES")
        val localTrack = Track("content://tracks/local.ass", "Local")

        val result = AnimeDownloader.filterReachableTracks(
            tracks = listOf(okTrack, missingTrack, failingTrack, localTrack),
            headers = headersOf("User-Agent", "YomotsuTest"),
            client = client,
        )

        result shouldContainExactly listOf(okTrack, localTrack)
        observedRanges shouldBe listOf("bytes=0-0", "bytes=0-0", "bytes=0-0")
    }

    private fun testClient(handler: (okhttp3.Request) -> Response): OkHttpClient {
        return OkHttpClient.Builder()
            .addInterceptor(Interceptor { chain -> handler(chain.request()) })
            .build()
    }

    private fun response(request: okhttp3.Request, code: Int): Response {
        return Response.Builder()
            .request(request)
            .protocol(Protocol.HTTP_1_1)
            .code(code)
            .message(if (code in 200..299) "OK" else "Error")
            .body(ByteArray(0).toResponseBody(null))
            .build()
    }
}
