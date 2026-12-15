package com.keepsake.wear

import android.app.Activity
import android.app.WallpaperManager
import android.content.ComponentName
import android.content.Intent
import android.os.Bundle

/**
 * A one-tap route back to Keepsake from the watch's own app list. Wear OS gives
 * no app the right to set the active face outright, so this opens the system
 * picker with Keepsake already selected, leaving only the confirmation tap —
 * instead of hunting for it after picking a stock face.
 */
class SwitchFaceActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val face = ComponentName(this, KeepsakeWatchFaceService::class.java)
        val preview = Intent(WallpaperManager.ACTION_CHANGE_LIVE_WALLPAPER).apply {
            putExtra(WallpaperManager.EXTRA_LIVE_WALLPAPER_COMPONENT, face)
        }
        val chooser = Intent(WallpaperManager.ACTION_LIVE_WALLPAPER_CHOOSER)
        val opened = runCatching { startActivity(preview) }.isSuccess ||
            runCatching { startActivity(chooser) }.isSuccess
        if (!opened) {
            // Nothing to open: send the wearer to the settings entry instead.
            runCatching { startActivity(Intent(android.provider.Settings.ACTION_SETTINGS)) }
        }
        finish()
    }
}
