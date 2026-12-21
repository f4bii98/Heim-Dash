package de.heimdash

import android.app.Application
import android.content.Context

/** Setzt die gewählte App-Sprache, bevor irgendein Text geholt wird (siehe [AppLanguage]). */
class HeimDashApplication : Application() {
    override fun attachBaseContext(base: Context) {
        super.attachBaseContext(AppLanguage.wrap(base))
    }

    override fun onCreate() {
        super.onCreate()
        AppLanguage.init(this)
    }
}
