package com.workineh.zippeek

import android.app.Application
import com.workineh.zippeek.core.preview.CacheManager
import dagger.hilt.android.HiltAndroidApp
import javax.inject.Inject

@HiltAndroidApp
class ZipPeekApp : Application() {
    @Inject lateinit var cache: CacheManager
    override fun onCreate() { super.onCreate(); Thread { cache.clear() }.start() }   // drop temp files from the last session
}
