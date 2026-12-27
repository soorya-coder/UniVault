package com.univault.app.data.media

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat

enum class MediaAccessLevel {
    FULL,
    PARTIAL,
    DENIED
}

object MediaPermissionHelper {

    fun requiredMediaPermissions(): Array<String> {
        return when {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE -> arrayOf(
                Manifest.permission.READ_MEDIA_IMAGES,
                Manifest.permission.READ_MEDIA_VIDEO,
                Manifest.permission.READ_MEDIA_AUDIO,
                Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED
            )
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU -> arrayOf(
                Manifest.permission.READ_MEDIA_IMAGES,
                Manifest.permission.READ_MEDIA_VIDEO,
                Manifest.permission.READ_MEDIA_AUDIO
            )
            else -> arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
        }
    }

    fun getVisualMediaAccess(context: Context): MediaAccessLevel {
        return when {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE -> {
                val fullImages = isGranted(context, Manifest.permission.READ_MEDIA_IMAGES)
                val fullVideos = isGranted(context, Manifest.permission.READ_MEDIA_VIDEO)
                val selected = isGranted(context, Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED)
                when {
                    fullImages && fullVideos -> MediaAccessLevel.FULL
                    selected || fullImages || fullVideos -> MediaAccessLevel.PARTIAL
                    else -> MediaAccessLevel.DENIED
                }
            }
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU -> {
                val img = isGranted(context, Manifest.permission.READ_MEDIA_IMAGES)
                val vid = isGranted(context, Manifest.permission.READ_MEDIA_VIDEO)
                when {
                    img && vid -> MediaAccessLevel.FULL
                    img || vid -> MediaAccessLevel.PARTIAL
                    else -> MediaAccessLevel.DENIED
                }
            }
            else -> {
                if (isGranted(context, Manifest.permission.READ_EXTERNAL_STORAGE)) MediaAccessLevel.FULL
                else MediaAccessLevel.DENIED
            }
        }
    }

    fun hasImagesAccess(context: Context): Boolean {
        return when {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE ->
                isGranted(context, Manifest.permission.READ_MEDIA_IMAGES) ||
                    isGranted(context, Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED)
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU ->
                isGranted(context, Manifest.permission.READ_MEDIA_IMAGES)
            else -> isGranted(context, Manifest.permission.READ_EXTERNAL_STORAGE)
        }
    }

    fun hasVideoAccess(context: Context): Boolean {
        return when {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE ->
                isGranted(context, Manifest.permission.READ_MEDIA_VIDEO) ||
                    isGranted(context, Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED)
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU ->
                isGranted(context, Manifest.permission.READ_MEDIA_VIDEO)
            else -> isGranted(context, Manifest.permission.READ_EXTERNAL_STORAGE)
        }
    }

    fun hasAudioAccess(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            isGranted(context, Manifest.permission.READ_MEDIA_AUDIO)
        } else {
            isGranted(context, Manifest.permission.READ_EXTERNAL_STORAGE)
        }
    }

    fun hasAnyMediaAccess(context: Context): Boolean =
        hasImagesAccess(context) || hasVideoAccess(context) || hasAudioAccess(context)

    fun accessExplanation(level: MediaAccessLevel): String = when (level) {
        MediaAccessLevel.FULL -> "Full access to device photos, videos, and media."
        MediaAccessLevel.PARTIAL -> "Partial access enabled (Android 14+). Grant full access or select more items to see your entire library."
        MediaAccessLevel.DENIED -> "Storage permission not granted. Allow access to browse device photos, videos, and folders without importing them."
    }

    private fun isGranted(context: Context, permission: String): Boolean =
        ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED
}
