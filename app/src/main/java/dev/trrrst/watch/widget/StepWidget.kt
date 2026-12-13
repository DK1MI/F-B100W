package dev.trrrst.watch.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.os.Bundle
import android.util.TypedValue
import android.view.View
import android.widget.RemoteViews
import androidx.compose.ui.graphics.toArgb
import dev.trrrst.watch.MainActivity
import dev.trrrst.watch.R
import dev.trrrst.watch.TrrrstApp
import dev.trrrst.watch.ui.AccentColors
import java.time.ZoneId

/** The home-screen widget (PLAN Phase 7). Only reads what the app has saved; it never
 *  touches Bluetooth. Built on Android's own widget classes, not Jetpack Glance, which
 *  would bring in a network permission. */
class StepWidget : AppWidgetProvider() {
    /** Added, or the phone restarted, or the app was updated. */
    override fun onUpdate(ctx: Context, manager: AppWidgetManager, ids: IntArray) = update(ctx)

    override fun onAppWidgetOptionsChanged(ctx: Context, manager: AppWidgetManager, id: Int, options: Bundle) =
        update(ctx)

    companion object {
        /** Redraw every widget. Cheap without one. Never throws: a sync must not fail
         *  because of the widget. */
        fun update(ctx: Context) {
            try {
                val app = ctx.applicationContext as TrrrstApp
                val manager = AppWidgetManager.getInstance(app) ?: return
                val ids = manager.getAppWidgetIds(ComponentName(app, StepWidget::class.java))
                if (ids.isEmpty()) return
                val goal = app.getSharedPreferences("watch", Context.MODE_PRIVATE).getInt("stepGoal", 0)
                val content = WidgetContent.of(
                    app.steps.last, goal.takeIf { it > 0 }, app.syncLog.records.value, ZoneId.systemDefault())
                ids.forEach { manager.updateAppWidget(it, views(app, content, manager.getAppWidgetOptions(it))) }
            } catch (e: Exception) {
                android.util.Log.e("Trrrst", "widget update failed", e)
            }
        }

        private fun views(app: Context, c: WidgetContent?, options: Bundle): RemoteViews {
            val v = RemoteViews(app.packageName, R.layout.step_widget)
            v.setOnClickPendingIntent(R.id.widget_root, PendingIntent.getActivity(
                app, 0, Intent(app, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE))
            v.setViewVisibility(R.id.widget_empty, if (c == null) View.VISIBLE else View.GONE)
            v.setViewVisibility(R.id.widget_content, if (c == null) View.GONE else View.VISIBLE)
            if (c == null) {
                v.setTextViewText(R.id.widget_empty, WidgetContent.EMPTY)
                return v
            }
            val accentIndex = app.getSharedPreferences("ui", Context.MODE_PRIVATE).getInt("accentIndex", 0)
            val accent = AccentColors.getOrElse(accentIndex) { AccentColors[0] }.toArgb()
            // The launcher gives the size for both ways of holding the phone.
            val upright = app.resources.configuration.orientation != Configuration.ORIENTATION_LANDSCAPE
            val size = WidgetSize.of(
                options.getInt(if (upright) AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH
                    else AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH),
                options.getInt(if (upright) AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT
                    else AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT),
                lines = listOf(c.day, c.read, c.synced).count { it.isNotEmpty() },
                chars = c.steps.length, fontScale = app.resources.configuration.fontScale,
            )
            v.setImageViewBitmap(R.id.widget_ring, ring(app, size.ring, c.progress, accent))
            v.setTextViewText(R.id.widget_steps, c.steps)
            v.setTextColor(R.id.widget_steps, accent)
            // dp, not sp: these have to fit inside the ring.
            v.setTextViewTextSize(R.id.widget_steps, TypedValue.COMPLEX_UNIT_DIP, size.stepsText)
            v.setTextViewText(R.id.widget_goal, c.goal)
            v.setTextViewTextSize(R.id.widget_goal, TypedValue.COMPLEX_UNIT_DIP, size.goalText)
            line(v, R.id.widget_day, c.day)
            line(v, R.id.widget_read, c.read)
            line(v, R.id.widget_synced, c.synced)
            return v
        }

        private fun line(v: RemoteViews, id: Int, text: String) {
            v.setTextViewText(id, text)
            v.setViewVisibility(id, if (text.isEmpty()) View.GONE else View.VISIBLE)
        }

        /** The goal ring as on the Watch tab; an empty picture of the same size without a goal. */
        private fun ring(app: Context, dp: Int, progress: Float?, accent: Int): Bitmap {
            val density = app.resources.displayMetrics.density
            val px = (dp * density).toInt().coerceIn(1, 600)
            val bitmap = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888)
            if (progress == null) return bitmap
            val width = px * 0.067f
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = width
                strokeCap = Paint.Cap.ROUND
                color = accent
                alpha = 46   // 18 %, as in the app
            }
            val canvas = Canvas(bitmap)
            val r = width / 2
            canvas.drawArc(r, r, px - r, px - r, 0f, 360f, false, paint)
            paint.alpha = 255
            if (progress > 0f) canvas.drawArc(r, r, px - r, px - r, -90f, 360f * progress, false, paint)
            return bitmap
        }
    }
}
