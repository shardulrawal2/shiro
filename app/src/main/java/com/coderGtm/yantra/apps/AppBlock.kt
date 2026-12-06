package com.coderGtm.yantra.apps

import android.content.pm.ApplicationInfo
import android.os.Build
import com.coderGtm.yantra.data.db.AppEntity
import java.text.Normalizer
import java.util.Locale

data class AppBlock(
    val id: Long,
    val packageName: String,
    val activityName: String,
    val appLabel: String,
    val normalizedLabel: String,
    val categoryLabel: String,
    val profileSerial: Long,
    val isWorkProfile: Boolean,
    val isPrivateSpace: Boolean,
    val isCloneProfile: Boolean = false,
    val isPinnedShortcut: Boolean,
    val shortcutId: String = "",
    val launchCount: Int,
    val lastLaunchedAt: Long,
    val isHidden: Boolean,
) {
    fun uniqueKey(): String = "$packageName|$activityName|$profileSerial|$shortcutId"

    fun toEntity(): AppEntity = AppEntity(
        id = id,
        packageName = packageName,
        activityName = activityName,
        appLabel = appLabel,
        normalizedLabel = normalizedLabel,
        categoryLabel = categoryLabel,
        profileSerial = profileSerial,
        isWorkProfile = isWorkProfile,
        isPrivateSpace = isPrivateSpace,
        isCloneProfile = isCloneProfile,
        isPinnedShortcut = isPinnedShortcut,
        shortcutId = shortcutId,
        launchCount = launchCount,
        lastLaunchedAt = lastLaunchedAt,
        isHidden = isHidden,
    )

    companion object {
        fun fromEntity(entity: AppEntity): AppBlock = AppBlock(
            id = entity.id,
            packageName = entity.packageName,
            activityName = entity.activityName,
            appLabel = entity.appLabel,
            normalizedLabel = entity.normalizedLabel,
            categoryLabel = entity.categoryLabel,
            profileSerial = entity.profileSerial,
            isWorkProfile = entity.isWorkProfile,
            isPrivateSpace = entity.isPrivateSpace,
            isCloneProfile = entity.isCloneProfile,
            isPinnedShortcut = entity.isPinnedShortcut,
            shortcutId = entity.shortcutId,
            launchCount = entity.launchCount,
            lastLaunchedAt = entity.lastLaunchedAt,
            isHidden = entity.isHidden,
        )

        fun normalizeLabel(raw: String): String {
            val decomposed = Normalizer.normalize(raw.trim(), Normalizer.Form.NFD)
            val stripped = decomposed.replace(Regex("\\p{InCombiningDiacriticalMarks}+"), "")
            return stripped
                .replace(Regex("\\s+"), " ")
                .lowercase(Locale.ROOT)
        }
    }
}

/**
 * Maps ApplicationInfo.category (v11.1.0) to exact human-readable list apps headings.
 */
object AppCategoryMapper {
    val CATEGORY_ORDER: List<String> = listOf(
        "Games",
        "Audio",
        "Video",
        "Images",
        "Social",
        "News",
        "Maps",
        "Productivity",
        "Accessibility",
        "Other",
    )

    @Suppress("DEPRECATION")
    fun mapCategory(appInfo: ApplicationInfo): String {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            return when (appInfo.category) {
                ApplicationInfo.CATEGORY_GAME -> "Games"
                ApplicationInfo.CATEGORY_AUDIO -> "Audio"
                ApplicationInfo.CATEGORY_VIDEO -> "Video"
                ApplicationInfo.CATEGORY_IMAGE -> "Images"
                ApplicationInfo.CATEGORY_SOCIAL -> "Social"
                ApplicationInfo.CATEGORY_NEWS -> "News"
                ApplicationInfo.CATEGORY_MAPS -> "Maps"
                ApplicationInfo.CATEGORY_PRODUCTIVITY -> "Productivity"
                ApplicationInfo.CATEGORY_ACCESSIBILITY -> "Accessibility"
                else -> "Other"
            }
        }
        return if ((appInfo.flags and ApplicationInfo.FLAG_IS_GAME) != 0) {
            "Games"
        } else {
            "Other"
        }
    }
}
