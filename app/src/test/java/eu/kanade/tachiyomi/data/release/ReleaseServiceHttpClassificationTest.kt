package eu.kanade.tachiyomi.data.release

import kotlinx.serialization.json.Json
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import tachiyomi.data.release.ReleaseServiceImpl
import tachiyomi.domain.release.interactor.ReleaseErrorReason

class ReleaseServiceHttpClassificationTest {

    private val service by lazy {
        ReleaseServiceImpl(
            networkService = io.mockk.mockk(relaxed = true),
            json = Json { ignoreUnknownKeys = true },
        )
    }

    @Test
    fun `classifies 429 and 403 rate limit vs 403 forbidden vs 5xx`() {
        val r429 = service.classifyHttpFailure(
            code = 429,
            rateLimitRemaining = "0",
            rateLimitResetEpochSeconds = null,
            retryAfterHeader = "45",
            nowEpochSeconds = 1000L,
        )
        assertEquals(ReleaseErrorReason.RATE_LIMITED, r429.reason)
        assertEquals(45L, r429.retryAfterSeconds)

        val r403Limited = service.classifyHttpFailure(
            code = 403,
            rateLimitRemaining = "0",
            rateLimitResetEpochSeconds = 1300L,
            retryAfterHeader = null,
            nowEpochSeconds = 1000L,
        )
        assertEquals(ReleaseErrorReason.RATE_LIMITED, r403Limited.reason)
        assertEquals(300L, r403Limited.retryAfterSeconds)

        val r403Forbidden = service.classifyHttpFailure(
            code = 403,
            rateLimitRemaining = "50",
            rateLimitResetEpochSeconds = null,
            retryAfterHeader = null,
            nowEpochSeconds = 1000L,
        )
        assertEquals(ReleaseErrorReason.FORBIDDEN, r403Forbidden.reason)

        val r503 = service.classifyHttpFailure(
            code = 503,
            rateLimitRemaining = null,
            rateLimitResetEpochSeconds = null,
            retryAfterHeader = "90",
            nowEpochSeconds = 1000L,
        )
        assertEquals(ReleaseErrorReason.SERVER_ERROR, r503.reason)
        assertEquals(90L, r503.retryAfterSeconds)
    }
}
