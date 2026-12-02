package com.wfsproject.wetubestream.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.RemoteViews
import com.wfsproject.wetubestream.MainActivity
import com.wfsproject.wetubestream.R

class WeTubeWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        for (appWidgetId in appWidgetIds) {
            val views = RemoteViews(context.packageName, R.layout.widget_wetube_search)
            views.setOnClickPendingIntent(
                R.id.widget_search_area,
                tabPendingIntent(context, "wetube-stream://open?tab=search", 1001)
            )
            views.setOnClickPendingIntent(
                R.id.widget_shorts_btn,
                tabPendingIntent(context, "wetube-stream://open?tab=shorts", 1002)
            )
            views.setOnClickPendingIntent(
                R.id.widget_downloads_btn,
                tabPendingIntent(context, "wetube-stream://open?tab=downloads", 1003)
            )
            appWidgetManager.updateAppWidget(appWidgetId, views)
        }
    }

    private fun tabPendingIntent(context: Context, deepLink: String, reqCode: Int): PendingIntent {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(deepLink), context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        return PendingIntent.getActivity(
            context,
            reqCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }
}
