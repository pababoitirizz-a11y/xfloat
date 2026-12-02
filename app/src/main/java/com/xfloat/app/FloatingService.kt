package com.xfloat.app

import android.app.*
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.drawable.Icon
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.view.*
import android.widget.*
import kotlin.math.abs

/** Foreground service that owns the edge sidebar and the floating panels (TYPE_APPLICATION_OVERLAY). */
class FloatingService : Service() {
    companion object {
        const val ACTION_SIDEBAR = "xfloat.sidebar"
        const val ACTION_PANEL = "xfloat.panel"
        const val ACTION_STOP = "xfloat.stop"
        const val ACTION_TOOL = "xfloat.tool"
        private const val CH = "xfloat"
    }

    private lateinit var wm: WindowManager
    private lateinit var prefs: Prefs
    private var handle: View? = null
    private var handleLp: WindowManager.LayoutParams? = null
    private var sidebar: View? = null
    private val panels = ArrayList<Panel>()
    private var cascade = 0

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        wm = getSystemService(WINDOW_SERVICE) as WindowManager
        prefs = Prefs(this)
        startFg()
    }

    private fun startFg() {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CH, "X-FLOAT", NotificationManager.IMPORTANCE_LOW))
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val stop = PendingIntent.getService(this, 1,
            Intent(this, FloatingService::class.java).setAction(ACTION_STOP), PendingIntent.FLAG_IMMUTABLE)
        val n = Notification.Builder(this, CH)
            .setSmallIcon(R.drawable.ic_fg)
            .setContentTitle("X-FLOAT aktif")
            .setContentText("Sidebar & jendela mengambang berjalan")
            .setContentIntent(open)
            .addAction(Notification.Action.Builder(Icon.createWithResource(this, R.drawable.ic_fg), "Stop", stop).build())
            .build()
        if (Build.VERSION.SDK_INT >= 34) startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        else startForeground(1, n)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (!Settings.canDrawOverlays(this) || intent?.action == ACTION_STOP) {
            stopSelf(); return START_NOT_STICKY
        }
        when (intent?.action) {
            ACTION_PANEL -> Panel(null)
            ACTION_TOOL -> Panel(intent?.getStringExtra("tool"))
            else -> showHandle()
        }
        return START_STICKY
    }

    override fun onDestroy() {
        panels.toList().forEach { it.close() }
        sidebar?.let { try { wm.removeView(it) } catch (_: Exception) {} }
        handle?.let { try { wm.removeView(it) } catch (_: Exception) {} }
        super.onDestroy()
    }

    private fun sw() = resources.displayMetrics.widthPixels
    private fun sh() = resources.displayMetrics.heightPixels

    private fun lp(w: Int, h: Int, blur: Boolean = false): WindowManager.LayoutParams {
        val p = WindowManager.LayoutParams(w, h, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT)
        p.gravity = Gravity.TOP or Gravity.START
        if (blur && Build.VERSION.SDK_INT >= 31 && wm.isCrossWindowBlurEnabled) {
            p.flags = p.flags or WindowManager.LayoutParams.FLAG_BLUR_BEHIND
            p.blurBehindRadius = 30
        }
        return p
    }

    private fun drag(touch: View, target: View, p: WindowManager.LayoutParams, lockX: Boolean = false, onTap: (() -> Unit)? = null) {
        var sx = 0f; var sy = 0f; var ox = 0; var oy = 0; var moved = false
        val slop = ViewConfiguration.get(this).scaledTouchSlop
        touch.setOnTouchListener { _, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> { sx = e.rawX; sy = e.rawY; ox = p.x; oy = p.y; moved = false }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (e.rawX - sx).toInt(); val dy = (e.rawY - sy).toInt()
                    if (abs(dx) > slop || abs(dy) > slop) moved = true
                    if (moved) {
                        if (!lockX) p.x = ox + dx
                        p.y = (oy + dy).coerceIn(0, sh() - dp(40))
                        try { wm.updateViewLayout(target, p) } catch (_: Exception) {}
                    }
                }
                MotionEvent.ACTION_UP -> if (!moved) onTap?.invoke()
            }
            true
        }
    }

    // ------------------------------------------------------------ Smart Edge Sidebar
    private fun showHandle() {
        if (handle != null) return
        val w = dp(14)
        val v = View(this).apply { background = Ui.glass(this@FloatingService, 7, Ui.THIN) }
        val p = lp(w, dp(96))
        p.x = if (prefs.sidebarRight) sw() - w else 0
        p.y = (sh() * 0.35f).toInt()
        wm.addView(v, p)
        handle = v; handleLp = p
        drag(v, v, p, lockX = true) { toggleSidebar() }
    }

    private fun favorites(): List<AppInfo> =
        (prefs.floatApps ?: Apps.defaultFavorites(this)).mapNotNull { Apps.find(this, it) }

    private fun toggleSidebar() {
        sidebar?.let { wm.removeView(it); sidebar = null; return }
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(8), dp(10), dp(8), dp(10))
            background = Ui.glass(this@FloatingService, 28, Ui.REG)
        }
        fun item(v: View, click: () -> Unit) {
            v.setOnClickListener { click() }
            col.addView(v, LinearLayout.LayoutParams(dp(46), dp(46)).apply { topMargin = dp(4); bottomMargin = dp(4) })
        }
        favorites().forEach { a ->
            item(ImageView(this).apply { setImageDrawable(a.icon) }) { openApp(a.pkg); toggleSidebar() }
        }
        item(Ui.text(this, "＋", 26f, bold = true).apply { gravity = Gravity.CENTER }) { Panel(null); toggleSidebar() }
        listOf("calc" to "123", "notes" to "Cat", "clock" to "Jam", "music" to "Mus").forEach { (t, l) ->
            item(Ui.text(this, l, 12f, bold = true).apply { gravity = Gravity.CENTER; background = Ui.card(this@FloatingService, 14) }) { Panel(t); toggleSidebar() }
        }
        item(Ui.text(this, "⚙", 22f).apply { gravity = Gravity.CENTER }) {
            startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); toggleSidebar()
        }
        val w = dp(66)
        val hw = dp(14)
        val p = lp(w, WindowManager.LayoutParams.WRAP_CONTENT, blur = true)
        p.x = if (prefs.sidebarRight) sw() - hw - w - dp(6) else hw + dp(6)
        p.y = (handleLp?.y ?: dp(100)).coerceAtMost(sh() - dp(60) * (col.childCount + 1)).coerceAtLeast(0)
        wm.addView(col, p)
        sidebar = col
    }

    private fun openApp(pkg: String) {
        val ok = WindowLauncher.launch(this, pkg, WindowLauncher.nextBounds(this, cascade++))
        if (!ok) Toast.makeText(this, "Tidak bisa membuka aplikasi", Toast.LENGTH_SHORT).show()
        else if (!WindowLauncher.freeformSupported(this))
            Toast.makeText(this, "Freeform belum aktif — dibuka biasa. Lihat Developer Options Assistant.", Toast.LENGTH_LONG).show()
    }

    // ------------------------------------------------------------ Floating panel (draggable / resizable / minimize / close)
    private inner class Panel(private val tool: String?) {
        private val bar = dp(44)
        private val p: WindowManager.LayoutParams
        private val frame = FrameLayout(this@FloatingService)
        private val titleText: TextView
        private val body: ScrollView
        private val grip: TextView
        private val reopen: TextView
        private var fullH: Int
        private var bubble: View? = null

        init {
            val b = WindowLauncher.nextBounds(this@FloatingService, cascade++)
            fullH = b.height() + bar
            if (tool != null) fullH = dp(if (tool == "notes") 300 else if (tool == "calc") 400 else 220) + bar
            p = lp(if (tool != null) dp(300) else b.width(), fullH, blur = true).apply { x = b.left; y = b.top - bar }
            frame.background = Ui.glass(this@FloatingService, 22, Ui.THICK)

            titleText = Ui.text(this@FloatingService, titleFor(tool), 13f, bold = true)
            fun tb(t: String, c: () -> Unit) = Ui.text(this@FloatingService, t, 17f, bold = true).apply {
                setPadding(dp(12), dp(8), dp(12), dp(8)); setOnClickListener { c() }
            }
            reopen = tb("↻") { undock() }.apply { visibility = View.GONE }
            val title = LinearLayout(this@FloatingService).apply {
                orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(14), 0, dp(4), 0)
                addView(titleText, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
                addView(reopen); addView(tb("—") { minimize() }); addView(tb("✕") { close() })
            }
            val grid = GridLayout(this@FloatingService).apply { columnCount = 4; setPadding(dp(8), dp(4), dp(8), dp(24)) }
            val favs = favorites()
            if (favs.isEmpty()) grid.addView(Ui.text(this@FloatingService, "Pilih aplikasi favorit di layar utama X-FLOAT.", 13f))
            favs.forEach { a ->
                grid.addView(ImageView(this@FloatingService).apply {
                    setImageDrawable(a.icon); setOnClickListener { launchHere(a) }
                }, GridLayout.LayoutParams().apply { width = dp(56); height = dp(56); setMargins(dp(10), dp(8), dp(10), dp(8)) })
            }
            val content: View = when (tool) {
                "calc" -> Tools.calculator(this@FloatingService)
                "notes" -> Tools.notes(this@FloatingService) { f -> setFocusable(f) }
                "clock" -> Tools.clock(this@FloatingService)
                "music" -> Tools.music(this@FloatingService)
                else -> grid
            }
            body = ScrollView(this@FloatingService).apply { setPadding(dp(8), dp(4), dp(8), dp(8)); addView(content) }
            grip = Ui.text(this@FloatingService, "◢", 20f).apply { setPadding(dp(12), dp(8), dp(10), dp(6)) }

            frame.addView(title, FrameLayout.LayoutParams(-1, bar))
            frame.addView(body, FrameLayout.LayoutParams(-1, -1).apply { topMargin = bar })
            frame.addView(grip, FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM or Gravity.END))
            wm.addView(frame, p)
            panels.add(this)

            drag(title, frame, p)
            var sw0 = 0; var sh0 = 0; var sx = 0f; var sy = 0f
            grip.setOnTouchListener { _, e ->
                when (e.actionMasked) {
                    MotionEvent.ACTION_DOWN -> { sx = e.rawX; sy = e.rawY; sw0 = p.width; sh0 = p.height }
                    MotionEvent.ACTION_MOVE -> {
                        p.width = (sw0 + e.rawX - sx).toInt().coerceIn(dp(200), sw())
                        p.height = (sh0 + e.rawY - sy).toInt().coerceIn(dp(160), sh())
                        fullH = p.height
                        try { wm.updateViewLayout(frame, p) } catch (_: Exception) {}
                    }
                }
                true
            }
        }

        /** The panel's body rectangle becomes the real window's bounds. */
        private fun launchHere(a: AppInfo) {
            val r = Rect(p.x, p.y + bar, p.x + p.width, p.y + p.height)
            val ok = WindowLauncher.launch(this@FloatingService, a.pkg, r)
            if (!ok) { Toast.makeText(this@FloatingService, "Gagal membuka ${a.label}", Toast.LENGTH_SHORT).show(); return }
            if (!WindowLauncher.freeformSupported(this@FloatingService))
                Toast.makeText(this@FloatingService, "Freeform belum aktif — dibuka layar penuh. Buka Developer Options Assistant.", Toast.LENGTH_LONG).show()
            dock(a.label)
        }

        private fun dock(label: String) {
            titleText.text = label; reopen.visibility = View.VISIBLE
            body.visibility = View.GONE; grip.visibility = View.GONE
            p.height = bar
            try { wm.updateViewLayout(frame, p) } catch (_: Exception) {}
        }

        private fun undock() {
            titleText.text = titleFor(tool); reopen.visibility = View.GONE
            body.visibility = View.VISIBLE; grip.visibility = View.VISIBLE
            p.height = fullH
            try { wm.updateViewLayout(frame, p) } catch (_: Exception) {}
        }

        private fun titleFor(t: String?) = when (t) {
            "calc" -> "Kalkulator"; "notes" -> "Catatan"; "clock" -> "Jam"; "music" -> "Music Player"
            else -> "X-FLOAT • pilih aplikasi"
        }

        /** Notes needs the keyboard, so the overlay is made focusable only while editing. */
        fun setFocusable(on: Boolean) {
            p.flags = if (on) p.flags and WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE.inv() else p.flags or WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
            try { wm.updateViewLayout(frame, p) } catch (_: Exception) {}
        }

        fun minimize() {
            try { wm.removeView(frame) } catch (_: Exception) {}
            val s = dp(48)
            val bp = lp(s, s).apply { x = p.x.coerceIn(0, sw() - s); y = p.y.coerceIn(0, sh() - s) }
            val bv = Ui.text(this@FloatingService, "X", 18f, bold = true).apply {
                gravity = Gravity.CENTER; background = Ui.glass(this@FloatingService, 24, Ui.REG)
            }
            wm.addView(bv, bp); bubble = bv
            drag(bv, bv, bp) {
                try { wm.removeView(bv) } catch (_: Exception) {}
                bubble = null
                p.x = bp.x; p.y = bp.y
                wm.addView(frame, p)
            }
        }

        fun close() {
            try { wm.removeView(frame) } catch (_: Exception) {}
            bubble?.let { try { wm.removeView(it) } catch (_: Exception) {} }
            bubble = null
            panels.remove(this)
        }
    }
}
