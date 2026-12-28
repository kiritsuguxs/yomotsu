package tachiyomi.domain.release.interactor

import io.kotest.matchers.shouldBe
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test
import tachiyomi.domain.release.service.ReleaseService

class GetApplicationReleaseErrorTest {

    private val args = GetApplicationRelease.Arguments(
        isFoss = false,
        isPreview = false,
        commitCount = 0,
        versionName = "0.24.0",
        repository = "kiritsuguxs/yomotsu",
        forceCheck = true,
    )

    @Test
    fun `null release returns NO_COMPATIBLE_APK error instead of NoNewUpdate`() = runTest {
        val service = mockk<ReleaseService>()
        coEvery { service.latest(any()) } returns null

        val result = GetApplicationRelease(service).await(args)
        result shouldBe GetApplicationRelease.Result.Error(ReleaseErrorReason.NO_COMPATIBLE_APK)
    }

    @Test
    fun `ReleaseCheckException maps reason message and retryAfterSeconds`() = runTest {
        val service = mockk<ReleaseService>()
        coEvery { service.latest(any()) } throws ReleaseCheckException(
            reason = ReleaseErrorReason.RATE_LIMITED,
            message = "HTTP 403 rate limited",
            retryAfterSeconds = 120L,
        )

        val result = GetApplicationRelease(service).await(args)
        result shouldBe GetApplicationRelease.Result.Error(
            reason = ReleaseErrorReason.RATE_LIMITED,
            message = "HTTP 403 rate limited",
            retryAfterSeconds = 120L,
        )
    }

    @Test
    fun `CancellationException is rethrown`() {
        val service = mockk<ReleaseService>()
        coEvery { service.latest(any()) } throws CancellationException("cancelled")

        assertThrows(CancellationException::class.java) {
            kotlinx.coroutines.runBlocking {
                GetApplicationRelease(service).await(args)
            }
        }
    }
}
