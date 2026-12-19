package com.workineh.zippeek.data

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class SettingsStore @Inject constructor(@ApplicationContext ctx: Context) {
    private val p = ctx.getSharedPreferences("settings", Context.MODE_PRIVATE)
    val theme = MutableStateFlow(p.getString("theme", "system")!!)
    val extractDir = MutableStateFlow(p.getString("extractDir", null))
    fun setTheme(v: String) { p.edit().putString("theme", v).apply(); theme.value = v }
    fun setExtractDir(v: String?) { p.edit().putString("extractDir", v).apply(); extractDir.value = v }
    var level: Int get() = p.getInt("level", 6); set(v) { p.edit().putInt("level", v).apply() }
    var confirmOverwrite: Boolean get() = p.getBoolean("confirm", true); set(v) { p.edit().putBoolean("confirm", v).apply() }
}
