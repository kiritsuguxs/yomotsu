package eu.kanade.tachiyomi.network.interceptor

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import okhttp3.OkHttpClient
import okhttp3.Request
import org.junit.jupiter.api.Test
import java.io.IOException

class UncaughtExceptionInterceptorTest {

    @Test
    fun `An Error thrown by a later interceptor is wrapped in IOException`() {
        val client = OkHttpClient.Builder()
            .addInterceptor(UncaughtExceptionInterceptor())
            .addInterceptor { throw NotImplementedError("An operation is not implemented.") }
            .build()

        val thrown = shouldThrow<IOException> {
            client.newCall(Request.Builder().url("https://example.org/").build()).execute()
        }

        thrown.cause.shouldBeInstanceOf<NotImplementedError>()
        thrown.cause?.message shouldBe "An operation is not implemented."
    }

    @Test
    fun `An IOException thrown by a later interceptor is rethrown directly`() {
        val original = IOException("network boom")
        val client = OkHttpClient.Builder()
            .addInterceptor(UncaughtExceptionInterceptor())
            .addInterceptor { throw original }
            .build()

        val thrown = shouldThrow<IOException> {
            client.newCall(Request.Builder().url("https://example.org/").build()).execute()
        }

        thrown shouldBe original
    }
}
