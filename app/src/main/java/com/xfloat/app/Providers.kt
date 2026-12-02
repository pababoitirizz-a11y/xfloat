package com.xfloat.app

import android.app.Application
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.provider.AlarmClock
import android.widget.RemoteViews

class XFloatApp : Application() {
    override fun onCreate() { super.onCreate(); Skin.load(Prefs(this)) }
}

/** Real AppWidget: glass digital clock + date (TextClock inside RemoteViews updates itself every minute). */
class ClockWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(ctx: Context, mgr: AppWidgetManager, ids: IntArray) {
        for (id in ids) {
            val rv = RemoteViews(ctx.packageName, R.layout.widget_clock)
            val pi = PendingIntent.getActivity(ctx, 0, Intent(AlarmClock.ACTION_SHOW_ALARMS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE)
            rv.setOnClickPendingIntent(R.id.root, pi)
            mgr.updateAppWidget(id, rv)
        }
    }
}

/** Real AppWidget: battery level read from the sticky broadcast on each update (system refresh ≥ 30 min). */
class BatteryWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(ctx: Context, mgr: AppWidgetManager, ids: IntArray) {
        val i = ctx.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val l = i?.getIntExtra(BatteryManager.EXTRA_LEVEL, 0) ?: 0
        val s = i?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        val pct = if (s > 0) l * 100 / s else 0
        val st = i?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val chg = st == BatteryManager.BATTERY_STATUS_CHARGING || st == BatteryManager.BATTERY_STATUS_FULL
        for (id in ids) {
            val rv = RemoteViews(ctx.packageName, R.layout.widget_battery)
            rv.setTextViewText(R.id.pct, "$pct%")
            rv.setTextViewText(R.id.sub, if (chg) "Charging" else "${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL}")
            rv.setProgressBar(R.id.bar, 100, pct, false)
            mgr.updateAppWidget(id, rv)
        }
    }
}
