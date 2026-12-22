package mir.oslav.adrevenue.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.util.SizeF
import android.widget.RemoteViews
import androidx.core.os.BundleCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import mir.oslav.adrevenue.ui.MainActivity

internal const val OpenToday = "mir.oslav.adrevenue.widget.OPEN_TODAY"
private const val Refresh = "mir.oslav.adrevenue.widget.REFRESH"

class RevenueWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        WidgetWork.schedule(context)
        WidgetWork.refresh(context)
        redraw(context)
    }

    override fun onAppWidgetOptionsChanged(
        context: Context,
        manager: AppWidgetManager,
        appWidgetId: Int,
        newOptions: Bundle,
    ) {
        // A resize should not cost an AdMob request.
        redraw(context)
    }

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Refresh) {
            WidgetWork.refresh(context)
        } else {
            super.onReceive(context, intent)
        }
    }

    override fun onDisabled(context: Context) {
        WidgetWork.cancel(context)
        widgetController(context).stop()
    }

    private fun redraw(context: Context) {
        val controller = widgetController(context)
        controller.observe()
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                controller.render()
            } finally {
                pending?.finish()
            }
        }
    }
}

internal fun Context.revenueWidgetIds(): IntArray =
    AppWidgetManager.getInstance(this)?.getAppWidgetIds(ComponentName(this, RevenueWidgetProvider::class.java))
        ?: intArrayOf()

internal fun revenueWidgetViews(context: Context, state: WidgetState, options: Bundle): RemoteViews {
    val flags = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
    val open = PendingIntent.getActivity(
        context, 0,
        Intent(context, MainActivity::class.java).apply {
            action = OpenToday
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        },
        flags,
    )
    val refresh = PendingIntent.getBroadcast(
        context, 0, Intent(context, RevenueWidgetProvider::class.java).setAction(Refresh), flags,
    )
    fun views(width: Int, height: Int) = widgetViews(context, state, width, height, open, refresh)

    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        val sizes = BundleCompat.getParcelableArrayList(
            options, AppWidgetManager.OPTION_APPWIDGET_SIZES, SizeF::class.java,
        )?.filter { it.width > 0 && it.height > 0 }.orEmpty()
        if (sizes.size in 1..16) {
            return RemoteViews(sizes.associateWith { views(it.width.toInt(), it.height.toInt()) })
        }
    }

    // Older launchers give the bounds across both orientations, including when
    // the widget is split across very different portrait and landscape grids.
    fun size(key: String) = options.getInt(key).takeIf { it > 0 } ?: 110
    val minWidth = size(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH)
    val minHeight = size(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT)
    val maxWidth = size(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH)
    val maxHeight = size(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT)
    return RemoteViews(views(maxWidth, minHeight), views(minWidth, maxHeight))
}
