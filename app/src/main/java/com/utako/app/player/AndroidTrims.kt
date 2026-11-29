package com.utako.app.player

import android.content.SharedPreferences
import com.utako.app.data.asPrefs
import okhttp3.OkHttpClient

fun Trims(prefs: SharedPreferences) = Trims(prefs.asPrefs())
fun SmartTrims(prefs: SharedPreferences, client: OkHttpClient) = SmartTrims(prefs.asPrefs(), client)
