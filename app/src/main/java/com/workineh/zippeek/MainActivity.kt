package com.workineh.zippeek

import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import com.workineh.zippeek.data.SettingsStore
import com.workineh.zippeek.navigation.AppNav
import com.workineh.zippeek.ui.ZipPeekTheme
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    @Inject lateinit var settings: SettingsStore
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val start: Uri? = intent?.takeIf { it.action == android.content.Intent.ACTION_VIEW }?.data
        setContent {
            val theme by settings.theme.collectAsState()
            ZipPeekTheme(theme) { AppNav(start) }
        }
    }
}
