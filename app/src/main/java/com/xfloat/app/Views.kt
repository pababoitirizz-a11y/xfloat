package com.xfloat.app

import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.graphics.*
import android.graphics.drawable.GradientDrawable
import android.location.LocationManager
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.os.BatteryManager
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.view.*
import android.view.inputmethod.InputMethodManager
import android.widget.*
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.text.DateFormatSymbols
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.sin

/** Needed so MediaSessionManager.getActiveSessions() is allowed (user grants notification access). */
class MediaListenerService : NotificationListenerService()

// ============================================================ Pager (swipe left/right with snapping)
class Pager(c: Context) : HorizontalScrollView(c) {
    var pageW = 1
    var onPage: ((Int) -> Unit)? = null
    private var flung = false
    private var last = -1

    init { isHorizontalScrollBarEnabled = false; overScrollMode = OVER_SCROLL_NEVER }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (e.actionMasked == MotionEvent.ACTION_DOWN) flung = false
        val r = super.onTouchEvent(e)
        if ((e.actionMasked == MotionEvent.ACTION_UP || e.actionMasked == MotionEvent.ACTION_CANCEL) && !flung) snap(0)
        return r
    }

    override fun fling(velocityX: Int) { flung = true; snap(velocityX) }

    private fun snap(vx: Int) {
        val f = scrollX.toFloat() / pageW
        val t = if (vx > 500) ceil(f).toInt() else if (vx < -500) floor(f).toInt() else Math.round(f)
        smoothScrollTo(t.coerceAtLeast(0) * pageW, 0)
    }

    override fun onScrollChanged(l: Int, t: Int, ol: Int, ot: Int) {
        super.onScrollChanged(l, t, ol, ot)
        val p = Math.round(l.toFloat() / pageW)
        if (p != last) { last = p; onPage?.invoke(p) }
    }
}

/** Frame that turns a long press into performLongClick() even when its child (widget) swallows touches. */
class LPFrame(c: Context) : FrameLayout(c) {
    private var fired = false
    private var sx = 0f
    private var sy = 0f
    private val slop = ViewConfiguration.get(c).scaledTouchSlop
    private val r = Runnable { fired = true; performLongClick() }

    override fun onInterceptTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> { fired = false; sx = e.x; sy = e.y; postDelayed(r, ViewConfiguration.getLongPressTimeout().toLong()) }
            MotionEvent.ACTION_MOVE -> if (hypot(e.x - sx, e.y - sy) > slop) removeCallbacks(r)
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> removeCallbacks(r)
        }
        return fired
    }

    override fun onTouchEvent(e: MotionEvent): Boolean = if (fired) true else super.onTouchEvent(e)
}

// ============================================================ Time-driven views
abstract class TickView(c: Context) : View(c) {
    private val rx = object : BroadcastReceiver() { override fun onReceive(c: Context?, i: Intent?) { invalidate() } }
    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        val f = IntentFilter(Intent.ACTION_TIME_TICK)
        f.addAction(Intent.ACTION_TIME_CHANGED); f.addAction(Intent.ACTION_TIMEZONE_CHANGED); f.addAction(Intent.ACTION_DATE_CHANGED)
        context.regRx(rx, f)
    }
    override fun onDetachedFromWindow() { super.onDetachedFromWindow(); try { context.unregisterReceiver(rx) } catch (_: Exception) {} }
    override fun onWindowVisibilityChanged(v: Int) { super.onWindowVisibilityChanged(v); if (v == VISIBLE) invalidate() }
}

/** Giant HH:mm clock drawn as transparent glass digits; always fits the widget width (no clipping). */
class DigitalClockView(c: Context) : TickView(c) {
    var color = Color.WHITE
    var fillPct = 35
    var strokePct = 75
    var stretch = 1.6f
    var h24 = true
    var fontId = "condensed"
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val b = Rect()

    override fun onDraw(cv: Canvas) {
        if (width <= 0 || height <= 0) return
        val cal = Calendar.getInstance()
        var h = cal.get(if (h24) Calendar.HOUR_OF_DAY else Calendar.HOUR)
        if (!h24 && h == 0) h = 12
        val s = String.format(Locale.US, "%02d:%02d", h, cal.get(Calendar.MINUTE))
        val availW = (width - paddingLeft - paddingRight).toFloat()
        paint.typeface = Fonts.get(fontId)
        paint.textSize = 100f
        paint.textSize = 100f * availW / paint.measureText(s)
        paint.getTextBounds(s, 0, s.length, b)
        if (b.height() > height * 0.94f) {
            paint.textSize = paint.textSize * height * 0.94f / b.height()
            paint.getTextBounds(s, 0, s.length, b)
        }
        val tw = paint.measureText(s)
        val sy = min(stretch, height * 0.94f / b.height())
        cv.save()
        cv.translate((width - tw) / 2f, height / 2f)
        cv.scale(1f, sy)
        val y = -(b.top + b.bottom) / 2f
        paint.style = Paint.Style.FILL
        paint.color = withAlpha(color, fillPct)
        paint.setShadowLayer(context.dpf(8f), 0f, 0f, withAlpha(Color.WHITE, 35))
        cv.drawText(s, 0f, y, paint)
        paint.clearShadowLayer()
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = context.dpf(1.4f)
        paint.color = withAlpha(color, strokePct)
        cv.drawText(s, 0f, y, paint)
        cv.restore()
    }
}

class AnalogClockView(c: Context) : View(c) {
    var color = Color.WHITE
    var seconds = true
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val tick = object : Runnable { override fun run() { invalidate(); postDelayed(this, if (seconds) 1000L else 10000L) } }
    override fun onAttachedToWindow() { super.onAttachedToWindow(); post(tick) }
    override fun onDetachedFromWindow() { super.onDetachedFromWindow(); removeCallbacks(tick) }

    private fun hand(cv: Canvas, deg: Float, len: Float, w: Float, cx: Float, cy: Float) {
        p.strokeWidth = w
        cv.save(); cv.rotate(deg, cx, cy); cv.drawLine(cx, cy, cx, cy - len, p); cv.restore()
    }

    override fun onDraw(cv: Canvas) {
        val cx = width / 2f; val cy = height / 2f
        val r = min(width, height) / 2f - context.dpf(4f)
        if (r <= 0) return
        p.style = Paint.Style.FILL; p.color = withAlpha(color, 8); cv.drawCircle(cx, cy, r, p)
        p.style = Paint.Style.STROKE; p.strokeWidth = context.dpf(1.5f); p.color = withAlpha(color, 55); cv.drawCircle(cx, cy, r, p)
        p.strokeCap = Paint.Cap.ROUND
        for (i in 0 until 12) {
            val a = Math.toRadians(i * 30.0)
            val l = if (i % 3 == 0) 0.14f else 0.07f
            p.strokeWidth = context.dpf(if (i % 3 == 0) 2.5f else 1.5f); p.color = withAlpha(color, 80)
            cv.drawLine(cx + (sin(a) * r * (1 - l)).toFloat(), cy - (cos(a) * r * (1 - l)).toFloat(),
                cx + (sin(a) * r * 0.95f).toFloat(), cy - (cos(a) * r * 0.95f).toFloat(), p)
        }
        val cal = Calendar.getInstance()
        val sec = cal.get(Calendar.SECOND)
        val mn = cal.get(Calendar.MINUTE) + sec / 60f
        val hr = (cal.get(Calendar.HOUR) % 12) + mn / 60f
        p.color = withAlpha(color, 95)
        hand(cv, hr * 30f, r * 0.5f, context.dpf(4.5f), cx, cy)
        hand(cv, mn * 6f, r * 0.75f, context.dpf(3f), cx, cy)
        if (seconds) { p.color = Skin.accent; hand(cv, sec * 6f, r * 0.82f, context.dpf(1.6f), cx, cy) }
        p.style = Paint.Style.FILL; p.color = Skin.accent; cv.drawCircle(cx, cy, context.dpf(3.5f), p)
    }
}

class CalendarView(c: Context) : TickView(c) {
    var color = Color.WHITE
    var accent = Skin.accent
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)

    override fun onDraw(cv: Canvas) {
        val w = width.toFloat(); val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        val cal = Calendar.getInstance()
        val today = cal.get(Calendar.DAY_OF_MONTH)
        val first = cal.clone() as Calendar
        first.set(Calendar.DAY_OF_MONTH, 1)
        val fdow = cal.firstDayOfWeek
        val offset = (first.get(Calendar.DAY_OF_WEEK) - fdow + 7) % 7
        val days = cal.getActualMaximum(Calendar.DAY_OF_MONTH)
        val rowsN = (offset + days + 6) / 7
        val head = h * 0.15f
        val cw = w / 7f
        val ch = (h - head * 1.7f) / rowsN
        p.textAlign = Paint.Align.LEFT
        p.typeface = Typeface.create("sans-serif", Typeface.BOLD)
        p.textSize = head * 0.62f; p.color = color
        cv.drawText(SimpleDateFormat("MMMM yyyy", Locale.getDefault()).format(Date()), 0f, head * 0.75f, p)
        p.textAlign = Paint.Align.CENTER
        p.typeface = Typeface.create("sans-serif", Typeface.NORMAL)
        p.textSize = min(cw, ch) * 0.38f
        val wd = DateFormatSymbols.getInstance().shortWeekdays
        for (i in 0 until 7) {
            p.color = withAlpha(color, 55)
            val name = wd[((fdow - 1 + i) % 7) + 1]
            cv.drawText(name.take(1).uppercase(), cw * (i + 0.5f), head * 1.45f, p)
        }
        p.textSize = min(cw, ch) * 0.45f
        for (d in 1..days) {
            val idx = offset + d - 1
            val cx = cw * ((idx % 7) + 0.5f)
            val cy = head * 1.7f + ch * ((idx / 7) + 0.5f)
            if (d == today) { p.color = accent; cv.drawCircle(cx, cy, min(cw, ch) * 0.42f, p) }
            p.color = if (d == today) (if (Color.luminance(accent) > 0.55f) Color.BLACK else Color.WHITE) else withAlpha(color, 90)
            cv.drawText(d.toString(), cx, cy + p.textSize * 0.35f, p)
        }
    }
}

class AppsIcon(c: Context) : View(c) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    override fun onDraw(cv: Canvas) {
        p.color = Skin.text
        val s = min(width, height) * 0.5f
        val gap = s / 3f
        val ox = (width - s) / 2f; val oy = (height - s) / 2f
        for (i in 0 until 3) for (j in 0 until 3) cv.drawCircle(ox + gap * (i + 0.5f), oy + gap * (j + 0.5f), gap * 0.28f, p)
    }
}

class BarView(c: Context) : View(c) {
    var color = Color.WHITE
    var frac = 0f
        set(v) { field = v; invalidate() }
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    override fun onDraw(cv: Canvas) {
        val h = height.toFloat(); val w = width.toFloat()
        p.color = withAlpha(color, 25); cv.drawRoundRect(0f, 0f, w, h, h / 2, h / 2, p)
        p.color = withAlpha(color, 85); cv.drawRoundRect(0f, 0f, w * frac.coerceIn(0f, 1f), h, h / 2, h / 2, p)
    }
}

// ============================================================ Battery / device
class BatteryView(c: Context, p: JSONObject, private val color: Int, tf: Typeface) : LinearLayout(c) {
    private val style = p.optString("style", "bar")
    private val big = Ui.text(c, "0%", if (style == "card") 40f else 18f, color, true).apply { typeface = tf; setTypeface(tf, Typeface.BOLD) }
    private val sub = Ui.text(c, "", if (style == "card") 15f else 20f, withAlpha(color, 90), true)
    private val bar = BarView(c).apply { this.color = this@BatteryView.color }
    private val info = Ui.text(c, "", 12f, withAlpha(color, 70))
    private val rx = object : BroadcastReceiver() { override fun onReceive(c: Context?, i: Intent?) { onBattery(i) } }

    init {
        orientation = VERTICAL; gravity = Gravity.CENTER_VERTICAL
        addView(big)
        if (style == "card") addView(sub)
        else {
            val name = Build.MANUFACTURER.replaceFirstChar { it.uppercase() } + " " + Build.MODEL
            sub.text = name
            addView(sub)
            addView(bar, LayoutParams(c.dp(170), c.dp(7)).apply { topMargin = c.dp(8) })
            if (p.optBoolean("device", true)) {
                val ram = android.app.ActivityManager.MemoryInfo()
                (c.getSystemService(Context.ACTIVITY_SERVICE) as android.app.ActivityManager).getMemoryInfo(ram)
                info.text = "Android ${Build.VERSION.RELEASE} · RAM ${"%.1f".format(ram.totalMem / 1073741824.0)} GB"
                addView(info, LayoutParams(-2, -2).apply { topMargin = c.dp(6) })
            }
        }
    }

    private fun onBattery(i: Intent?) {
        i ?: return
        val l = i.getIntExtra(BatteryManager.EXTRA_LEVEL, 0); val s = i.getIntExtra(BatteryManager.EXTRA_SCALE, 100)
        val pct = if (s > 0) l * 100 / s else 0
        val st = i.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
        val chg = st == BatteryManager.BATTERY_STATUS_CHARGING || st == BatteryManager.BATTERY_STATUS_FULL
        big.text = "$pct%"
        bar.frac = pct / 100f
        if (style == "card") {
            val saver = (context.getSystemService(Context.POWER_SERVICE) as PowerManager).isPowerSaveMode
            sub.text = if (chg) "Charging" else if (saver) "Battery saver" else "Battery"
        }
    }

    override fun onAttachedToWindow() { super.onAttachedToWindow(); onBattery(context.regRx(rx, IntentFilter(Intent.ACTION_BATTERY_CHANGED))) }
    override fun onDetachedFromWindow() { super.onDetachedFromWindow(); try { context.unregisterReceiver(rx) } catch (_: Exception) {} }
}

// ============================================================ Music (MediaSession through user-granted notification access)
object MusicBridge {
    var controller: MediaController? = null
    private val listeners = HashSet<() -> Unit>()
    private var started = false
    private val cb = object : MediaController.Callback() {
        override fun onPlaybackStateChanged(state: PlaybackState?) { fire() }
        override fun onMetadataChanged(metadata: MediaMetadata?) { fire() }
    }

    fun enabled(c: Context): Boolean =
        Settings.Secure.getString(c.contentResolver, "enabled_notification_listeners")?.contains(c.packageName) == true

    fun add(l: () -> Unit) { listeners.add(l) }
    fun remove(l: () -> Unit) { listeners.remove(l) }
    private fun fire() { listeners.toList().forEach { it() } }

    fun start(c: Context) {
        if (started || !enabled(c)) return
        try {
            val msm = c.getSystemService(Context.MEDIA_SESSION_SERVICE) as MediaSessionManager
            val cn = ComponentName(c, MediaListenerService::class.java)
            msm.addOnActiveSessionsChangedListener(MediaSessionManager.OnActiveSessionsChangedListener { l -> pick(l) }, cn)
            pick(msm.getActiveSessions(cn))
            started = true
        } catch (e: SecurityException) { }
    }

    private fun pick(list: List<MediaController>?) {
        val best = list?.firstOrNull { it.playbackState?.state == PlaybackState.STATE_PLAYING } ?: list?.firstOrNull()
        if (best?.sessionToken != controller?.sessionToken) {
            controller?.unregisterCallback(cb)
            controller = best
            best?.registerCallback(cb)
        }
        fire()
    }
}

class TransportBtn(c: Context, private val kind: Int) : View(c) {
    var playing = false
        set(v) { field = v; invalidate() }
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    override fun onDraw(cv: Canvas) {
        p.color = Skin.text
        p.color = tint
        val w = width.toFloat(); val h = height.toFloat(); val s = min(w, h) * 0.34f
        val cx = w / 2; val cy = h / 2
        val path = Path()
        when (kind) {
            0 -> { path.moveTo(cx + s, cy - s); path.lineTo(cx - s * 0.4f, cy); path.lineTo(cx + s, cy + s); path.close()
                cv.drawRect(cx - s, cy - s, cx - s * 0.6f, cy + s, p) }
            1 -> { path.moveTo(cx - s, cy - s); path.lineTo(cx + s * 0.4f, cy); path.lineTo(cx - s, cy + s); path.close()
                cv.drawRect(cx + s * 0.6f, cy - s, cx + s, cy + s, p) }
            else -> if (playing) { cv.drawRect(cx - s * 0.8f, cy - s, cx - s * 0.2f, cy + s, p); cv.drawRect(cx + s * 0.2f, cy - s, cx + s * 0.8f, cy + s, p) }
            else { path.moveTo(cx - s * 0.7f, cy - s); path.lineTo(cx + s, cy); path.lineTo(cx - s * 0.7f, cy + s); path.close() }
        }
        cv.drawPath(path, p)
    }
    var tint = Color.WHITE
}

class MusicView(c: Context, private val color: Int, tf: Typeface) : LinearLayout(c) {
    private val art = ImageView(c).apply { scaleType = ImageView.ScaleType.CENTER_CROP; clipToOutline = true
        background = GradientDrawable().apply { setColor(withAlpha(this@MusicView.color, 15)); cornerRadius = c.dpf(14f) }
        outlineProvider = object : ViewOutlineProvider() { override fun getOutline(v: View, o: Outline) { o.setRoundRect(0, 0, v.width, v.height, c.dpf(14f)) } } }
    private val title = Ui.text(c, "", 16f, color, true).apply { typeface = tf; maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END }
    private val artist = Ui.text(c, "", 13f, withAlpha(color, 70)).apply { maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END }
    private val bar = BarView(c).apply { this.color = this@MusicView.color }
    private val prev = TransportBtn(c, 0).apply { tint = color }
    private val play = TransportBtn(c, 2).apply { tint = color }
    private val next = TransportBtn(c, 1).apply { tint = color }
    private val h = Handler(Looper.getMainLooper())
    private val tick = object : Runnable { override fun run() { update(); h.postDelayed(this, 1000) } }
    private val listener: () -> Unit = { update() }

    init {
        orientation = HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
        addView(art, LayoutParams(c.dp(72), c.dp(72)))
        val col = LinearLayout(c).apply { orientation = VERTICAL; setPadding(c.dp(12), 0, 0, 0) }
        col.addView(title); col.addView(artist)
        col.addView(bar, LayoutParams(-1, c.dp(5)).apply { topMargin = c.dp(8) })
        val row = LinearLayout(c).apply { orientation = HORIZONTAL; gravity = Gravity.CENTER }
        row.addView(prev, LayoutParams(c.dp(48), c.dp(40))); row.addView(play, LayoutParams(c.dp(56), c.dp(40))); row.addView(next, LayoutParams(c.dp(48), c.dp(40)))
        col.addView(row)
        addView(col, LayoutParams(0, -2, 1f))
        prev.setOnClickListener { MusicBridge.controller?.transportControls?.skipToPrevious() }
        next.setOnClickListener { MusicBridge.controller?.transportControls?.skipToNext() }
        play.setOnClickListener {
            val tc = MusicBridge.controller?.transportControls
            if (play.playing) tc?.pause() else tc?.play()
        }
        title.setOnClickListener {
            if (!MusicBridge.enabled(context)) try {
                context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            } catch (_: Exception) {}
        }
    }

    private fun update() {
        val mc = MusicBridge.controller
        if (mc == null) {
            title.text = if (MusicBridge.enabled(context)) "Tidak ada media aktif" else "Ketuk: aktifkan akses notifikasi"
            artist.text = ""; art.setImageDrawable(null); bar.frac = 0f; play.playing = false
            return
        }
        val md = mc.metadata
        title.text = md?.getString(MediaMetadata.METADATA_KEY_TITLE) ?: "Tanpa judul"
        artist.text = md?.getString(MediaMetadata.METADATA_KEY_ARTIST) ?: ""
        art.setImageBitmap(md?.getBitmap(MediaMetadata.METADATA_KEY_ART) ?: md?.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART))
        val st = mc.playbackState
        val playing = st?.state == PlaybackState.STATE_PLAYING
        play.playing = playing
        val dur = md?.getLong(MediaMetadata.METADATA_KEY_DURATION) ?: 0L
        var pos = st?.position ?: 0L
        if (playing && st != null) pos += ((SystemClock.elapsedRealtime() - st.lastPositionUpdateTime) * st.playbackSpeed).toLong()
        bar.frac = if (dur > 0) pos.toFloat() / dur else 0f
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        MusicBridge.start(context); MusicBridge.add(listener); h.post(tick)
    }
    override fun onDetachedFromWindow() { super.onDetachedFromWindow(); MusicBridge.remove(listener); h.removeCallbacks(tick) }
}

// ============================================================ Weather (Open-Meteo, needs internet; location set manually or from last known fix)
object Weather {
    fun describe(code: Int): String = when (code) {
        0 -> "Cerah"; 1, 2, 3 -> "Berawan"; 45, 48 -> "Berkabut"
        in 51..57 -> "Gerimis"; in 61..67 -> "Hujan"; in 71..77 -> "Salju"; in 80..82 -> "Hujan lebat"
        in 95..99 -> "Badai petir"; else -> "—"
    }

    fun fetch(lat: Double, lon: Double, cb: (Int?, Int?) -> Unit) {
        val main = Handler(Looper.getMainLooper())
        Thread {
            var t: Int? = null; var code: Int? = null
            try {
                val u = URL("https://api.open-meteo.com/v1/forecast?latitude=$lat&longitude=$lon&current=temperature_2m,weather_code&timezone=auto")
                val conn = u.openConnection() as HttpURLConnection
                conn.connectTimeout = 8000; conn.readTimeout = 8000
                val cur = JSONObject(conn.inputStream.bufferedReader().use { it.readText() }).getJSONObject("current")
                t = Math.round(cur.getDouble("temperature_2m")).toInt(); code = cur.getInt("weather_code")
            } catch (e: Exception) { }
            main.post { cb(t, code) }
        }.start()
    }

    fun lastKnown(c: Context): Pair<Double, Double>? {
        if (c.checkSelfPermission(android.Manifest.permission.ACCESS_COARSE_LOCATION) != PackageManager.PERMISSION_GRANTED) return null
        return try {
            val lm = c.getSystemService(Context.LOCATION_SERVICE) as LocationManager
            val loc = listOf("network", "passive", "gps").mapNotNull { try { lm.getLastKnownLocation(it) } catch (e: Exception) { null } }.maxByOrNull { it.time }
            loc?.let { it.latitude to it.longitude }
        } catch (e: Exception) { null }
    }
}

class WeatherView(c: Context, private val p: JSONObject, color: Int, tf: Typeface) : LinearLayout(c) {
    private val temp = Ui.text(c, "--°", 36f, color, true).apply { typeface = tf; setTypeface(tf, Typeface.BOLD) }
    private val desc = Ui.text(c, "Memuat…", 14f, withAlpha(color, 80))
    init { orientation = VERTICAL; gravity = Gravity.CENTER_VERTICAL; addView(temp); addView(desc) }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        val ctx = context
        val prefs = Prefs(ctx)
        val cached = prefs.wx.split("|")
        if (cached.size == 3 && System.currentTimeMillis() - (cached[2].toLongOrNull() ?: 0L) < 30 * 60 * 1000L) show(cached[0].toIntOrNull(), cached[1].toIntOrNull())
        else {
            val lat = p.optString("lat").toDoubleOrNull(); val lon = p.optString("lon").toDoubleOrNull()
            val loc = if (lat != null && lon != null) lat to lon else Weather.lastKnown(ctx)
            if (loc == null) { desc.text = "Atur lokasi di Widget Studio"; return }
            Weather.fetch(loc.first, loc.second) { t, code ->
                if (t != null && code != null) prefs.wx = "$t|$code|${System.currentTimeMillis()}"
                show(t, code)
            }
        }
    }

    private fun show(t: Int?, code: Int?) {
        if (t == null || code == null) { desc.text = "Tidak ada koneksi"; return }
        temp.text = "$t°"; desc.text = Weather.describe(code)
    }
}

// ============================================================ Widget Studio factory
object WidgetFactory {
    val kinds = listOf("clock" to "Jam digital", "aclock" to "Jam analog", "date" to "Tanggal", "calendar" to "Kalender",
        "battery" to "Baterai & perangkat", "weather" to "Cuaca", "music" to "Music Player", "photo" to "Foto",
        "png" to "Dekorasi PNG transparan", "glass" to "Panel Liquid Glass")

    fun label(kind: String) = kinds.firstOrNull { it.first == kind }?.second ?: kind

    fun defaults(kind: String): JSONObject {
        val d = JSONObject()
        fun g(sc: Int, sr: Int, bg: String = "none", a: Int = 45, r: Int = 24) { d.put("sc", sc).put("sr", sr).put("bg", bg).put("bgAlpha", a).put("radius", r) }
        when (kind) {
            "clock" -> { g(4, 3); d.put("fill", 35).put("stroke", 75).put("stretch", 160).put("font", "condensed") }
            "aclock" -> { g(2, 2, "glass", 40, 28); d.put("seconds", true) }
            "date" -> { g(2, 1); d.put("size", 20) }
            "calendar" -> { g(2, 3, "glass", 45) }
            "battery" -> { g(4, 1); d.put("style", "bar").put("device", true) }
            "weather" -> { g(2, 2, "glass", 45) }
            "music" -> { g(4, 2, "glass", 55, 28) }
            "photo" -> { g(2, 2); }
            "png" -> { g(4, 4); d.put("alpha", 100).put("scale", 100).put("rot", 0).put("ox", 0).put("oy", 0) }
            "glass" -> { g(2, 1, "glass", 50); d.put("title", "Halo").put("text", "") }
        }
        return d
    }

    fun build(ctx: Context, kind: String, p: JSONObject): View {
        val color = if (p.has("color") && p.optInt("color") != 0) p.getInt("color") else Skin.text
        val rad = p.optInt("radius", 24)
        val bg = p.optString("bg", "none")
        val tf = Fonts.get(p.optString("font", "sans"))
        val box = FrameLayout(ctx).apply { clipChildren = false; clipToPadding = false }
        when (bg) {
            "glass" -> box.background = Ui.glass(ctx, rad, Ui.REG, p.optInt("bgAlpha", 50))
            "solid" -> box.background = GradientDrawable().apply {
                setColor(withAlpha(p.optInt("bgColor", Color.BLACK), p.optInt("bgAlpha", 50))); cornerRadius = ctx.dpf(rad.toFloat())
            }
        }
        val pad = if (bg != "none") ctx.dp(10) else 0
        box.setPadding(pad, pad, pad, pad)
        val inner: View = when (kind) {
            "clock" -> DigitalClockView(ctx).apply {
                this.color = color; fillPct = p.optInt("fill", 35); strokePct = p.optInt("stroke", 75)
                stretch = p.optInt("stretch", 160) / 100f; h24 = p.optBoolean("h24", Prefs(ctx).hour24)
                fontId = p.optString("font", "condensed")
            }
            "aclock" -> AnalogClockView(ctx).apply { this.color = color; seconds = p.optBoolean("seconds", true) }
            "date" -> android.widget.TextClock(ctx).apply {
                val f = p.optString("dfmt", "EEEE, d MMMM")
                format12Hour = f; format24Hour = f
                textSize = p.optInt("size", 20).toFloat(); setTextColor(color); typeface = tf; gravity = Gravity.CENTER_VERTICAL
            }
            "calendar" -> CalendarView(ctx).apply { this.color = color }
            "battery" -> BatteryView(ctx, p, color, tf)
            "weather" -> WeatherView(ctx, p, color, tf)
            "music" -> MusicView(ctx, color, tf)
            "photo" -> ImageView(ctx).apply {
                scaleType = ImageView.ScaleType.CENTER_CROP; clipToOutline = true
                outlineProvider = object : ViewOutlineProvider() { override fun getOutline(v: View, o: Outline) { o.setRoundRect(0, 0, v.width, v.height, ctx.dpf(rad.toFloat())) } }
                setBackgroundColor(withAlpha(color, 8))
                val u = p.optString("uri", "")
                if (u.isNotEmpty()) ImgLoader.load(ctx, u, 900) { b -> if (b != null) setImageBitmap(b) }
            }
            "png" -> ImageView(ctx).apply {
                scaleType = ImageView.ScaleType.FIT_CENTER
                alpha = p.optInt("alpha", 100) / 100f
                rotation = p.optInt("rot", 0).toFloat()
                scaleX = p.optInt("scale", 100) / 100f; scaleY = scaleX
                translationX = ctx.dpf(p.optInt("ox", 0).toFloat()); translationY = ctx.dpf(p.optInt("oy", 0).toFloat())
                val u = p.optString("uri", "")
                if (u.isNotEmpty()) ImgLoader.load(ctx, u, 1400) { b -> if (b != null) setImageBitmap(b) }
            }
            else -> LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_VERTICAL
                addView(Ui.text(ctx, p.optString("title", ""), 18f, color, true).apply { typeface = tf; setTypeface(tf, Typeface.BOLD) })
                val t = p.optString("text", "")
                if (t.isNotEmpty()) addView(Ui.text(ctx, t, 13f, withAlpha(color, 80)).apply { typeface = tf })
            }
        }
        box.addView(inner, FrameLayout.LayoutParams(-1, -1))
        return box
    }
}

// ============================================================ Floating tools (calculator / notes / clock)
object Tools {
    private class P(val s: String) {
        var i = 0
        fun parse(): Double { val v = expr(); if (i < s.length) throw IllegalArgumentException(); return v }
        fun expr(): Double {
            var v = term()
            while (i < s.length && (s[i] == '+' || s[i] == '-')) { val op = s[i++]; val t = term(); v = if (op == '+') v + t else v - t }
            return v
        }
        fun term(): Double {
            var v = factor()
            while (i < s.length && (s[i] == '*' || s[i] == '/')) { val op = s[i++]; val f = factor(); v = if (op == '*') v * f else v / f }
            return v
        }
        fun factor(): Double {
            if (i < s.length && s[i] == '-') { i++; return -factor() }
            val st = i
            while (i < s.length && (s[i].isDigit() || s[i] == '.')) i++
            return s.substring(st, i).toDouble()
        }
    }

    fun calculator(c: Context): View {
        val disp = Ui.text(c, "0", 30f, bold = true).apply { gravity = Gravity.END; maxLines = 1; setPadding(c.dp(10), c.dp(6), c.dp(10), c.dp(6)) }
        var expr = ""
        fun show() { disp.text = if (expr.isEmpty()) "0" else expr }
        val keys = listOf("C", "DEL", "÷", "×", "7", "8", "9", "−", "4", "5", "6", "+", "1", "2", "3", "=", "0", "00", ".", "")
        val grid = GridLayout(c).apply { columnCount = 4 }
        keys.forEach { k ->
            val b = Ui.text(c, k, 18f, bold = true).apply {
                gravity = Gravity.CENTER
                if (k.isNotEmpty()) background = GradientDrawable().apply { setColor(withAlpha(Skin.text, if (k == "=") 30 else 11)); cornerRadius = c.dpf(14f) }
                setOnClickListener {
                    when (k) {
                        "" -> {}
                        "C" -> expr = ""
                        "DEL" -> expr = expr.dropLast(1)
                        "=" -> try {
                            val r = P(expr.replace('×', '*').replace('÷', '/').replace('−', '-')).parse()
                            expr = if (r.isNaN() || r.isInfinite()) "Error" else if (r == Math.floor(r) && abs(r) < 1e12) r.toLong().toString() else "%.8f".format(Locale.US, r).trimEnd('0').trimEnd('.')
                        } catch (e: Exception) { expr = "Error" }
                        else -> { if (expr == "Error") expr = ""; expr += k }
                    }
                    show()
                }
            }
            grid.addView(b, GridLayout.LayoutParams(GridLayout.spec(GridLayout.UNDEFINED), GridLayout.spec(GridLayout.UNDEFINED, 1f))
                .apply { width = 0; height = c.dp(46); setMargins(c.dp(3), c.dp(3), c.dp(3), c.dp(3)) })
        }
        return LinearLayout(c).apply { orientation = LinearLayout.VERTICAL; addView(disp); addView(grid) }
    }

    fun notes(c: Context, setFocusable: (Boolean) -> Unit): View {
        val prefs = Prefs(c)
        val et = EditText(c).apply {
            setText(prefs.note); hint = "Tulis catatan…"; setTextColor(Skin.text); setHintTextColor(Skin.sub)
            gravity = Gravity.TOP; minLines = 4; background = Ui.card(c, 14); setPadding(c.dp(10), c.dp(8), c.dp(10), c.dp(8))
            addTextChangedListener(object : android.text.TextWatcher {
                override fun afterTextChanged(s: android.text.Editable?) { prefs.note = s.toString() }
                override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, d: Int) {}
                override fun onTextChanged(s: CharSequence?, a: Int, b: Int, d: Int) {}
            })
            setOnTouchListener { v, e ->
                if (e.actionMasked == MotionEvent.ACTION_DOWN) {
                    setFocusable(true)
                    v.postDelayed({ v.requestFocus(); (c.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager).showSoftInput(v, 0) }, 150)
                }
                false
            }
        }
        val done = Ui.button(c, "Selesai") {
            (c.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager).hideSoftInputFromWindow(et.windowToken, 0)
            et.clearFocus(); setFocusable(false)
        }
        return LinearLayout(c).apply {
            orientation = LinearLayout.VERTICAL
            addView(et, LinearLayout.LayoutParams(-1, c.dp(150)))
            addView(done, LinearLayout.LayoutParams(-1, -2).apply { topMargin = c.dp(8) })
        }
    }

    fun clock(c: Context): View = LinearLayout(c).apply {
        orientation = LinearLayout.VERTICAL
        addView(DigitalClockView(c).apply { fillPct = 55; strokePct = 90; stretch = 1.2f; h24 = Prefs(c).hour24 }, LinearLayout.LayoutParams(-1, c.dp(110)))
        addView(android.widget.TextClock(c).apply {
            format12Hour = "EEEE, d MMMM yyyy"; format24Hour = "EEEE, d MMMM yyyy"; setTextColor(Skin.text); gravity = Gravity.CENTER; textSize = 15f
        }, LinearLayout.LayoutParams(-1, -2))
    }

    fun music(c: Context): View = MusicView(c, Skin.text, Fonts.get("sans"))
}
