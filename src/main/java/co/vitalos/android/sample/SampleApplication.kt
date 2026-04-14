package co.vitalos.android.sample

import android.app.Application
import android.util.Log

class SampleApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        Log.d("SampleApp", "VitalOS Sample App started")
    }
}
