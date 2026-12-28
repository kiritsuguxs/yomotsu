package tachiyomi.data.release

import android.os.Build
import eu.kanade.tachiyomi.network.GET
import eu.kanade.tachiyomi.network.NetworkHelper
import eu.kanade.tachiyomi.network.await
import eu.kanade.tachiyomi.network.parseAs
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import okhttp3.CacheControl
import tachiyomi.domain.release.interactor.GetApplicationRelease
import tachiyomi.domain.release.interactor.ReleaseCheckException
import tachiyomi.domain.release.interactor.ReleaseErrorReason
import tachiyomi.domain.release.model.Release
import tachiyomi.domain.release.service.ReleaseService
import java.io.IOException

class ReleaseServiceImpl(
    private val networkService: NetworkHelper,
    private val json: Json,
) : ReleaseService {

    override suspend fun latest(arguments: GetApplicationRelease.Arguments): Release? {
        val releaseUrl = "https://api.github.com/repos/${arguments.repository}/releases/latest"
        val request = if (arguments.forceCheck) {
            GET(url = releaseUrl, cache = CacheControl.FORCE_NETWORK)
        } else {
            GET(url = releaseUrl)
        }
        val release = try {
            networkService.client.newCall(request).await().use { response ->
                if (!response.isSuccessful) {
                    throw classifyHttpFailure(
                        code = response.code,
                        rateLimitRemaining = response.header("X-RateLimit-Remaining"),
                        rateLimitResetEpochSeconds = response.header("X-RateLimit-Reset")?.toLongOrNull(),
                        retryAfterHeader = response.header("Retry-After"),
                    )
                }
                with(json) {
                    response.parseAs<GithubRelease>()
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: ReleaseCheckException) {
            throw e
        } catch (e: SerializationException) {
            throw ReleaseCheckException(ReleaseErrorReason.INVALID_RESPONSE, e.message, cause = e)
        } catch (e: IllegalArgumentException) {
            throw ReleaseCheckException(ReleaseErrorReason.INVALID_RESPONSE, e.message, cause = e)
        } catch (e: IOException) {
            throw ReleaseCheckException(ReleaseErrorReason.NETWORK, e.message, cause = e)
        }

        val downloadLink = getDownloadLink(release = release, isFoss = arguments.isFoss)
            ?: throw ReleaseCheckException(ReleaseErrorReason.NO_COMPATIBLE_APK)

        return Release(
            version = release.version,
            info = release.info.substringBeforeLast("<!-->").replace(gitHubUsernameMentionRegex) { mention ->
                "[${mention.value}](https://github.com/${mention.value.substring(1)})"
            },
            releaseLink = release.releaseLink,
            downloadLink = downloadLink,
        )
    }

    fun classifyHttpFailure(
        code: Int,
        rateLimitRemaining: String?,
        rateLimitResetEpochSeconds: Long?,
        retryAfterHeader: String?,
        nowEpochSeconds: Long = System.currentTimeMillis() / 1000L,
    ): ReleaseCheckException {
        val retryAfterSeconds = parseRetryAfterSeconds(
            retryAfterHeader = retryAfterHeader,
            rateLimitResetEpochSeconds = rateLimitResetEpochSeconds,
            nowEpochSeconds = nowEpochSeconds,
        )
        return when {
            code == 429 -> ReleaseCheckException(
                reason = ReleaseErrorReason.RATE_LIMITED,
                message = "HTTP 429",
                retryAfterSeconds = retryAfterSeconds,
            )
            code == 403 && rateLimitRemaining == "0" -> ReleaseCheckException(
                reason = ReleaseErrorReason.RATE_LIMITED,
                message = "HTTP 403 rate limited",
                retryAfterSeconds = retryAfterSeconds,
            )
            code == 403 -> ReleaseCheckException(
                reason = ReleaseErrorReason.FORBIDDEN,
                message = "HTTP 403",
            )
            code in 500..599 -> ReleaseCheckException(
                reason = ReleaseErrorReason.SERVER_ERROR,
                message = "HTTP $code",
                retryAfterSeconds = retryAfterSeconds,
            )
            else -> ReleaseCheckException(
                reason = ReleaseErrorReason.UNKNOWN,
                message = "HTTP $code",
            )
        }
    }

    private fun parseRetryAfterSeconds(
        retryAfterHeader: String?,
        rateLimitResetEpochSeconds: Long?,
        nowEpochSeconds: Long,
    ): Long? {
        retryAfterHeader?.trim()?.toLongOrNull()?.takeIf { it > 0L }?.let { return it }
        rateLimitResetEpochSeconds?.let { reset ->
            val delta = reset - nowEpochSeconds
            if (delta > 0L) return delta
        }
        return null
    }

    private fun getDownloadLink(release: GithubRelease, isFoss: Boolean): String? {
        // The official release publishes the ARM64 APK both with and without its ABI suffix.
        val officialApkName = "Yomotsu-${release.version.removePrefix("v")}.apk"
        val apks = release.assets.filter { it.name.endsWith(".apk") }
        val apksByBuildType = apks.filterNot { it.name == officialApkName }.associate { asset ->
            BUILD_TYPES.find { "-$it" in asset.name } to asset.downloadLink
        }
        val officialApk = apks.firstOrNull { it.name == officialApkName }?.downloadLink

        if (isFoss) {
            apksByBuildType[FOSS]?.let { return it }
        }

        return Build.SUPPORTED_ABIS.firstNotNullOfOrNull { abi ->
            apksByBuildType[abi] ?: officialApk.takeIf { abi == "arm64-v8a" }
        } ?: apksByBuildType[null]
    }

    companion object {
        private const val FOSS = "foss"
        private val BUILD_TYPES = listOf(FOSS, "arm64-v8a", "armeabi-v7a", "x86_64", "x86")

        /**
         * Regular expression that matches a mention to a valid GitHub username, like it's
         * done in GitHub Flavored Markdown. It follows these constraints:
         *
         * - Alphanumeric with single hyphens (no consecutive hyphens)
         * - Cannot begin or end with a hyphen
         * - Max length of 39 characters
         *
         * Reference: https://stackoverflow.com/a/30281147
         */
        private val gitHubUsernameMentionRegex = """\B@([a-z0-9](?:-(?=[a-z0-9])|[a-z0-9]){0,38}(?<=[a-z0-9]))"""
            .toRegex(RegexOption.IGNORE_CASE)
    }
}
