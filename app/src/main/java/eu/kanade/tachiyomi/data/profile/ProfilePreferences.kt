package eu.kanade.tachiyomi.data.profile

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Base64
import tachiyomi.core.common.preference.PreferenceStore
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream

class ProfilePreferences(
    private val preferenceStore: PreferenceStore = Injekt.get(),
    private val context: Application = Injekt.get()
) {
    private val usernamePref = preferenceStore.getString("yomotsu_profile_username", "Veterano Yomotsu")
    private val equippedTitleIdPref = preferenceStore.getString("yomotsu_profile_equipped_title_id", "")

    private val avatarTypePref = preferenceStore.getString("yomotsu_profile_avatar_type", "preset") // "preset" or "custom"
    private val avatarPresetPref = preferenceStore.getString("yomotsu_profile_avatar_preset", "preset_sung_jinwoo")
    private val avatarCustomPathPref = preferenceStore.getString("yomotsu_profile_avatar_custom_path", "")
    private val avatarCustomBase64Pref = preferenceStore.getString("yomotsu_profile_avatar_custom_base64", "")
    private val avatarBorderPref = preferenceStore.getString("yomotsu_profile_avatar_border", "border_auto")

    private val bannerTypePref = preferenceStore.getString("yomotsu_profile_banner_type", "preset") // "preset" or "custom"
    private val bannerPresetPref = preferenceStore.getString("yomotsu_profile_banner_preset", "banner_abyss")
    private val bannerCustomPathPref = preferenceStore.getString("yomotsu_profile_banner_custom_path", "")
    private val bannerCustomBase64Pref = preferenceStore.getString("yomotsu_profile_banner_custom_base64", "")

    private val notifiedAchievementsPref = preferenceStore.getStringSet("yomotsu_profile_notified_achievements", emptySet())
    private val unlockedAchievementsPref = preferenceStore.getStringSet("yomotsu_profile_unlocked_achievements", emptySet())
    private val maxMangaDownloadsPref = preferenceStore.getInt("yomotsu_profile_max_manga_downloads", 0)
    private val maxAnimeDownloadsPref = preferenceStore.getInt("yomotsu_profile_max_anime_downloads", 0)
    private val maxNovelDownloadsPref = preferenceStore.getInt("yomotsu_profile_max_novel_downloads", 0)
    private val awardedDownloadKeysPref = preferenceStore.getStringSet("yomotsu_profile_awarded_download_keys", emptySet())

    init {
        migrateLegacyPreferences()
    }

    private fun migrateLegacyPreferences() {
        try {
            val legacyXml = File(context.applicationInfo.dataDir, "shared_prefs/yomotsu_profile_prefs.xml")
            if (!legacyXml.exists()) return
            val legacy = context.getSharedPreferences("yomotsu_profile_prefs", Context.MODE_PRIVATE)
            if (legacy.all.isEmpty()) return

            if (legacy.contains("username") && usernamePref.get() == "Veterano Yomotsu") {
                val name = legacy.getString("username", null)
                if (!name.isNullOrBlank()) usernamePref.set(name)
            }
            if (legacy.contains("equipped_title_id") && equippedTitleIdPref.get().isBlank()) {
                val title = legacy.getString("equipped_title_id", null)
                if (!title.isNullOrBlank()) equippedTitleIdPref.set(title)
            }
            if (legacy.contains("avatar_uri") && avatarCustomPathPref.get().isBlank()) {
                val uri = legacy.getString("avatar_uri", null)
                if (!uri.isNullOrBlank()) {
                    setAvatarCustom(uri)
                }
            }
            if (legacy.contains("banner_uri") && bannerCustomPathPref.get().isBlank()) {
                val uri = legacy.getString("banner_uri", null)
                if (!uri.isNullOrBlank()) {
                    setBannerCustom(uri)
                }
            }
            if (legacy.contains("notified_achievements") && notifiedAchievementsPref.get().isEmpty()) {
                val set = legacy.getStringSet("notified_achievements", null)
                if (!set.isNullOrEmpty()) {
                    notifiedAchievementsPref.set(set)
                }
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    fun getUsername(): String = usernamePref.get().ifBlank { "Veterano Yomotsu" }
    fun setUsername(name: String) = usernamePref.set(name)

    fun getEquippedTitleId(): String? = equippedTitleIdPref.get().takeIf { it.isNotBlank() }
    fun setEquippedTitleId(id: String) = equippedTitleIdPref.set(id)

    fun getAvatarType(): String = avatarTypePref.get()
    fun getAvatarPreset(): String = avatarPresetPref.get().ifBlank { "preset_sung_jinwoo" }

    fun setAvatarPreset(presetId: String) {
        avatarTypePref.set("preset")
        avatarPresetPref.set(presetId)
    }

    fun getAvatarUri(): String? {
        if (avatarTypePref.get() == "preset") return null
        val localPath = avatarCustomPathPref.get()
        if (localPath.isNotBlank() && File(localPath).exists()) {
            // Trim legacy multi-MB Base64 payloads already stored in SharedPreferences
            val existingB64 = avatarCustomBase64Pref.get()
            if (existingB64.length > MAX_BASE64_PREF_CHARS) {
                val compact = compressFileToBase64(File(localPath), maxDimension = 320, quality = 75)
                avatarCustomBase64Pref.set(compact.orEmpty())
            }
            return localPath
        }
        val base64 = avatarCustomBase64Pref.get()
        if (base64.isNotBlank()) {
            val ext = if (base64.startsWith("GIF:")) "gif" else "jpg"
            val restored = restoreBase64ToFile(base64.removePrefix("GIF:"), "avatar_restored_${System.currentTimeMillis()}.$ext")
            if (restored != null) {
                avatarCustomPathPref.set(restored.absolutePath)
                if (base64.length > MAX_BASE64_PREF_CHARS) {
                    val compact = compressFileToBase64(restored, maxDimension = 320, quality = 75)
                    avatarCustomBase64Pref.set(compact.orEmpty())
                }
                return restored.absolutePath
            }
        }
        return localPath.takeIf { it.isNotBlank() }
    }

    fun setAvatarCustom(filePath: String, base64: String? = null) {
        avatarTypePref.set("custom")
        avatarCustomPathPref.set(filePath)
        val encoded = base64?.takeIf { it.length <= MAX_BASE64_PREF_CHARS }
            ?: compressFileToBase64(File(filePath), maxDimension = 320, quality = 75)
        if (encoded != null) {
            avatarCustomBase64Pref.set(encoded)
        }
    }

    fun setAvatarUri(uriString: String?) {
        if (uriString == null) {
            avatarTypePref.set("preset")
            avatarPresetPref.set("preset_sung_jinwoo")
        } else {
            setAvatarCustom(uriString)
        }
    }

    fun getAvatarBorder(): String = avatarBorderPref.get().ifBlank { "border_auto" }
    fun setAvatarBorder(borderId: String) = avatarBorderPref.set(borderId)

    fun getBannerType(): String = bannerTypePref.get()
    fun getBannerPreset(): String = bannerPresetPref.get().ifBlank { "banner_abyss" }

    fun setBannerPreset(presetId: String) {
        bannerTypePref.set("preset")
        bannerPresetPref.set(presetId)
    }

    fun getBannerUri(): String? {
        if (bannerTypePref.get() == "preset") return null
        val localPath = bannerCustomPathPref.get()
        if (localPath.isNotBlank() && File(localPath).exists()) {
            val existingB64 = bannerCustomBase64Pref.get()
            if (existingB64.length > MAX_BASE64_PREF_CHARS) {
                val compact = compressFileToBase64(File(localPath), maxDimension = 640, quality = 72)
                bannerCustomBase64Pref.set(compact.orEmpty())
            }
            return localPath
        }
        val base64 = bannerCustomBase64Pref.get()
        if (base64.isNotBlank()) {
            val ext = if (base64.startsWith("GIF:")) "gif" else "jpg"
            val restored = restoreBase64ToFile(base64.removePrefix("GIF:"), "banner_restored_${System.currentTimeMillis()}.$ext")
            if (restored != null) {
                bannerCustomPathPref.set(restored.absolutePath)
                if (base64.length > MAX_BASE64_PREF_CHARS) {
                    val compact = compressFileToBase64(restored, maxDimension = 640, quality = 72)
                    bannerCustomBase64Pref.set(compact.orEmpty())
                }
                return restored.absolutePath
            }
        }
        return localPath.takeIf { it.isNotBlank() }
    }

    fun setBannerCustom(filePath: String, base64: String? = null) {
        bannerTypePref.set("custom")
        bannerCustomPathPref.set(filePath)
        val encoded = base64?.takeIf { it.length <= MAX_BASE64_PREF_CHARS }
            ?: compressFileToBase64(File(filePath), maxDimension = 640, quality = 72)
        if (encoded != null) {
            bannerCustomBase64Pref.set(encoded)
        }
    }

    fun setBannerUri(uriString: String?) {
        if (uriString == null) {
            bannerTypePref.set("preset")
            bannerPresetPref.set("banner_abyss")
        } else {
            setBannerCustom(uriString)
        }
    }

    fun getNotifiedAchievements(): Set<String> = notifiedAchievementsPref.get()
    fun setNotifiedAchievements(ids: Set<String>) = notifiedAchievementsPref.set(ids)

    fun getUnlockedAchievements(): Set<String> {
        val unlocked = unlockedAchievementsPref.get()
        val notified = notifiedAchievementsPref.get()
        if (notified.isEmpty()) return unlocked
        return unlocked + notified
    }

    fun mergeUnlockedAchievements(ids: Collection<String>) {
        if (ids.isEmpty()) return
        val current = unlockedAchievementsPref.get()
        val merged = current + ids
        if (merged.size != current.size) {
            unlockedAchievementsPref.set(merged)
        }
    }

    fun recordDownloadAward(mediaPrefix: String, stableItemKey: String) {
        val fullKey = "$mediaPrefix:$stableItemKey"
        val currentKeys = awardedDownloadKeysPref.get()
        if (fullKey !in currentKeys) {
            val updated = currentKeys + fullKey
            awardedDownloadKeysPref.set(updated)
            val prefix = "$mediaPrefix:"
            val prefixCount = updated.count { it.startsWith(prefix) }
            when (mediaPrefix) {
                MEDIA_MANGA -> if (prefixCount > maxMangaDownloadsPref.get()) maxMangaDownloadsPref.set(prefixCount)
                MEDIA_ANIME -> if (prefixCount > maxAnimeDownloadsPref.get()) maxAnimeDownloadsPref.set(prefixCount)
                MEDIA_NOVEL -> if (prefixCount > maxNovelDownloadsPref.get()) maxNovelDownloadsPref.set(prefixCount)
            }
        }
    }

    fun syncDownloadHighWaterMarks(
        currentManga: Int,
        currentAnime: Int,
        currentNovel: Int,
    ): ProfileDownloadMilestones {
        val keys = awardedDownloadKeysPref.get()
        val awardedManga = keys.count { it.startsWith("$MEDIA_MANGA:") }
        val awardedAnime = keys.count { it.startsWith("$MEDIA_ANIME:") }
        val awardedNovel = keys.count { it.startsWith("$MEDIA_NOVEL:") }
        val milestones = ProfileXpCalculator.resolveDownloadMilestones(
            currentManga = currentManga,
            currentAnime = currentAnime,
            currentNovel = currentNovel,
            storedMaxManga = maxMangaDownloadsPref.get(),
            storedMaxAnime = maxAnimeDownloadsPref.get(),
            storedMaxNovel = maxNovelDownloadsPref.get(),
            awardedMangaCount = awardedManga,
            awardedAnimeCount = awardedAnime,
            awardedNovelCount = awardedNovel,
        )
        if (milestones.maxMangaDownloads > maxMangaDownloadsPref.get()) {
            maxMangaDownloadsPref.set(milestones.maxMangaDownloads)
        }
        if (milestones.maxAnimeDownloads > maxAnimeDownloadsPref.get()) {
            maxAnimeDownloadsPref.set(milestones.maxAnimeDownloads)
        }
        if (milestones.maxNovelDownloads > maxNovelDownloadsPref.get()) {
            maxNovelDownloadsPref.set(milestones.maxNovelDownloads)
        }
        return milestones
    }

    fun compressFileToBase64(file: File, maxDimension: Int, quality: Int): String? {
        return try {
            if (!file.exists()) return null
            if (file.extension.equals("gif", ignoreCase = true) && file.length() <= MAX_GIF_BACKUP_BYTES) {
                return "GIF:" + Base64.encodeToString(file.readBytes(), Base64.NO_WRAP)
            }
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.absolutePath, bounds)

            var sampleSize = 1
            while (bounds.outWidth / sampleSize > maxDimension * 2 || bounds.outHeight / sampleSize > maxDimension * 2) {
                sampleSize *= 2
            }

            val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
            val bitmap = BitmapFactory.decodeFile(file.absolutePath, decodeOpts) ?: return null
            var scaled: Bitmap? = null
            try {
                val maxSide = maxOf(bitmap.width, bitmap.height)
                val scale = if (maxSide > maxDimension) maxDimension.toFloat() / maxSide else 1f
                scaled = if (scale < 1f) {
                    Bitmap.createScaledBitmap(
                        bitmap,
                        (bitmap.width * scale).toInt().coerceAtLeast(1),
                        (bitmap.height * scale).toInt().coerceAtLeast(1),
                        true,
                    )
                } else {
                    bitmap
                }

                val bos = ByteArrayOutputStream()
                scaled.compress(Bitmap.CompressFormat.JPEG, quality, bos)
                Base64.encodeToString(bos.toByteArray(), Base64.NO_WRAP)
            } finally {
                if (scaled != null && scaled !== bitmap) {
                    scaled.recycle()
                }
                bitmap.recycle()
            }
        } catch (e: Exception) {
            e.printStackTrace()
            null
        }
    }

    private fun restoreBase64ToFile(base64: String, filename: String): File? {
        return try {
            val bytes = Base64.decode(base64, Base64.NO_WRAP)
            val dir = File(context.filesDir, "profile_images")
            if (!dir.exists()) dir.mkdirs()
            val dest = File(dir, filename)
            FileOutputStream(dest).use { it.write(bytes) }
            dest
        } catch (e: Exception) {
            e.printStackTrace()
            null
        }
    }

    companion object {
        const val MEDIA_MANGA = "manga"
        const val MEDIA_ANIME = "anime"
        const val MEDIA_NOVEL = "novel"
        private const val MAX_GIF_BACKUP_BYTES = 384 * 1024L
        private const val MAX_BASE64_PREF_CHARS = 524_288
    }
}
