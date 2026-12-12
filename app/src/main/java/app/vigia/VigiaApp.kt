package app.vigia

import android.app.Application

class VigiaApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Vigia.init(this)
    }
}
