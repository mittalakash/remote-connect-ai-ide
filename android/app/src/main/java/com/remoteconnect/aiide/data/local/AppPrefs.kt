package com.remoteconnect.aiide.data.local

import android.content.Context

class AppPrefs(context: Context) {
    private val prefs = context.getSharedPreferences("rc_ai_ide_prefs", Context.MODE_PRIVATE)

    companion object {
        const val BOOTSTRAP_RELAY_URL = "https://remoteconnect-airelay.mgshealthandwellness.com"
    }

    var relayUrl: String
        get() = prefs.getString("relay_url", BOOTSTRAP_RELAY_URL)
            ?.takeIf { it.startsWith("https://") }
            ?: BOOTSTRAP_RELAY_URL
        set(value) {
            val clean = value.trim().trimEnd('/')
            if (clean.startsWith("https://")) {
                prefs.edit().putString("relay_url", clean).apply()
            }
        }

    var activeAccountEmail: String?
        get() = prefs.getString("active_email", null)
        set(value) { prefs.edit().putString("active_email", value).apply() }

    var autoSpeakReplies: Boolean
        get() = prefs.getBoolean("auto_speak", false)
        set(value) { prefs.edit().putBoolean("auto_speak", value).apply() }

    var onlyRunningFilter: Boolean
        get() = prefs.getBoolean("only_running", false)
        set(value) { prefs.edit().putBoolean("only_running", value).apply() }

    var keepScreenAwake: Boolean
        get() = prefs.getBoolean("keep_screen_awake", false)
        set(value) { prefs.edit().putBoolean("keep_screen_awake", value).apply() }
}
