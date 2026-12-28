package mir.oslav.adrevenue

import android.app.Application
import dagger.hilt.android.HiltAndroidApp
import mir.oslav.adrevenue.widget.revenueWidgetIds
import mir.oslav.adrevenue.widget.widgetController

@HiltAndroidApp
class AdRevenueApplication : Application() {

    override fun onCreate() {
        super.onCreate()
        if (revenueWidgetIds().isNotEmpty()) widgetController(this).observe()
    }
}
