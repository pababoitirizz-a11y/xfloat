package com.xfloat.app

import android.app.Activity
import android.app.Dialog
import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.BroadcastReceiver
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Color
import android.graphics.RenderEffect
import android.graphics.Shader
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.AlarmClock
import android.provider.Settings
import android.text.Editable
import android.text.TextUtils
import android.text.TextWatcher
import android.view.*
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.*
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.abs
import kotlin.math.ceil

/**
 * X-FLOAT Home (CATEGORY_HOME, singleTask): multi-page grid, drag & drop, folders, app drawer with search,
 * Widget Studio items, real AppWidgetHost widgets. Everything is persisted in SharedPreferences.
 */
class LauncherActivity : Activity() {
    companion object {
        const val REQ_WALL = 1
        const val REQ_ICON = 3
        const val REQ_BIND = 11
        const val REQ_CONFIG = 12
        const val HOST_ID = 0x7F10
        const val DOCK_H = 84
    }

    private lateinit var prefs: Prefs
    private lateinit var root: FrameLayout
    private lateinit var wall: ImageView
    private lateinit var wallBlur: ImageView
    private lateinit var scrim: View
    private lateinit var pager: Pager
    private lateinit var pagesBox: LinearLayout
    private lateinit var dots: LinearLayout
    private lateinit var dockBar: LinearLayout
    private lateinit var dragBar: LinearLayout
    private lateinit var host: AppWidgetHost
    private lateinit var awm: AppWidgetManager
    private val pageViews = ArrayList<FrameLayout>()
    private val h = Handler(Looper.getMainLooper())
    private var drawer: FrameLayout? = null
    private var insetT = 0
    private var insetB = 0
    private var lastW = 0
    private var lastH = 0
    private var cols = 4
    private var rows = 6
    private var cellW = 1
    private var cellH = 1
    private var sidePad = 0
    private var builtVersion = -1
    private var builtSig = ""
    private var dragging = false
    private var dragView: View? = null
    private var pendingIconPkg: String? = null
    private var pendingWid = -1
    private var pendingInfo: AppWidgetProviderInfo? = null
    private var edgeZone = 0
    private val edgeRun = Runnable { goEdge() }
    private var dx0 = 0f
    private var dy0 = 0f
    private var vt: VelocityTracker? = null

    private val pkgRx = object : BroadcastReceiver() {
        override fun onReceive(c: Context?, i: Intent?) {
            if (i == null) return
            if (i.action == Intent.ACTION_PACKAGE_REMOVED && !i.getBooleanExtra(Intent.EXTRA_REPLACING, false)) {
                val pkg = i.data?.schemeSpecificPart
                if (pkg != null && Store.items.removeAll { it.type == "app" && it.data.optString("pkg") == pkg }) Store.save(this@LauncherActivity)
            }
            Thread { AppRepo.reload(this@LauncherActivity); runOnUiThread { if (!isFinishing) { renderPages(); renderDock() } } }.start()
        }
    }

    // ------------------------------------------------------------ lifecycle
    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        prefs = Prefs(this)
        Skin.load(prefs)
        Store.load(this)
        awm = AppWidgetManager.getInstance(this)
        host = AppWidgetHost(this, HOST_ID)
        buildSkeleton()
        setContentView(root)
        Thread { AppRepo.reload(this); runOnUiThread { if (!isFinishing) { renderPages(); renderDock() } } }.start()
        val f = IntentFilter().apply {
            addAction(Intent.ACTION_PACKAGE_ADDED); addAction(Intent.ACTION_PACKAGE_REMOVED); addAction(Intent.ACTION_PACKAGE_REPLACED)
            addDataScheme("package")
        }
        regRx(pkgRx, f)
    }

    override fun onDestroy() { super.onDestroy(); try { unregisterReceiver(pkgRx) } catch (_: Exception) {} }

    override fun onStart() { super.onStart(); try { host.startListening() } catch (_: Exception) {} }
    override fun onStop() { super.onStop(); try { host.stopListening() } catch (_: Exception) {} }

    override fun onResume() { super.onResume(); refreshIfNeeded() }

    private fun refreshIfNeeded() {
        val sig = prefs.signature()
        if (sig != builtSig) { builtSig = sig; Skin.load(prefs); applySkin(); applyWallpaper(); renderPages(); renderDock() }
        else if (Store.version != builtVersion) renderPages()
    }

    override fun onNewIntent(i: Intent?) {
        super.onNewIntent(i)
        if (drawer != null) closeDrawer() else goPage(0)
    }

    @Suppress("OVERRIDE_DEPRECATION")
    override fun onBackPressed() {
        if (drawer != null) closeDrawer() else if (curPage() != 0) goPage(0)
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> { dx0 = ev.rawX; dy0 = ev.rawY; vt?.recycle(); vt = VelocityTracker.obtain(); vt?.addMovement(ev) }
            MotionEvent.ACTION_MOVE -> vt?.addMovement(ev)
            MotionEvent.ACTION_UP -> {
                vt?.addMovement(ev); vt?.computeCurrentVelocity(1000)
                val vy = vt?.yVelocity ?: 0f
                val dx = ev.rawX - dx0; val dy = ev.rawY - dy0
                if (dy < -dp(90) && abs(dy) > abs(dx) * 1.6f && vy < -700f && !dragging && drawer == null) openDrawer()
                vt?.recycle(); vt = null
            }
            MotionEvent.ACTION_CANCEL -> { vt?.recycle(); vt = null }
        }
        return super.dispatchTouchEvent(ev)
    }

    // ------------------------------------------------------------ skeleton
    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_SHORT).show()

    private fun buildSkeleton() {
        root = FrameLayout(this)
        wall = ImageView(this).apply { scaleType = ImageView.ScaleType.CENTER_CROP }
        wallBlur = ImageView(this).apply { scaleType = ImageView.ScaleType.CENTER_CROP; alpha = 0f }
        scrim = View(this)
        root.addView(wall, -1, -1); root.addView(wallBlur, -1, -1); root.addView(scrim, -1, -1)

        pagesBox = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; clipChildren = false }
        pager = Pager(this).apply {
            clipChildren = false
            addView(pagesBox, FrameLayout.LayoutParams(-2, -1))
            onPage = { updateDots(it) }
        }
        root.addView(pager, FrameLayout.LayoutParams(-1, -1))

        dots = LinearLayout(this).apply { gravity = Gravity.CENTER; setOnLongClickListener { homeMenu(); true } }
        root.addView(dots, FrameLayout.LayoutParams(-2, dp(18), Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL))

        dockBar = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(dp(8), 0, dp(8), 0); elevation = dpf(6f) }
        root.addView(dockBar, FrameLayout.LayoutParams(-1, dp(68), Gravity.BOTTOM))

        dragBar = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; visibility = View.GONE; elevation = dpf(8f) }
        dragBar.addView(zone("Hapus") { removeItem(it); toast("Dihapus") }, LinearLayout.LayoutParams(0, -1, 1f))
        dragBar.addView(zone("Info") { if (it.type == "app") appInfo(it.data.optString("pkg")) else toast("Hanya untuk aplikasi") }, LinearLayout.LayoutParams(0, -1, 1f))
        dragBar.addView(zone("Opsi") { itemMenu(it) }, LinearLayout.LayoutParams(0, -1, 1f))
        root.addView(dragBar, FrameLayout.LayoutParams(-1, dp(52), Gravity.TOP))

        @Suppress("DEPRECATION")
        root.setOnApplyWindowInsetsListener { _, ins ->
            val t = ins.systemWindowInsetTop; val bt = ins.systemWindowInsetBottom
            if (t != insetT || bt != insetB) { insetT = t; insetB = bt; layoutSkeleton(); renderPages() }
            ins
        }
        root.addOnLayoutChangeListener { _, l, t, r, b2, _, _, _, _ ->
            if (r - l != lastW || b2 - t != lastH) { lastW = r - l; lastH = b2 - t; renderPages() }
        }
        layoutSkeleton()
        builtSig = prefs.signature()
        applySkin()
        applyWallpaper()
        renderDock()
    }

    private fun layoutSkeleton() {
        (pager.layoutParams as FrameLayout.LayoutParams).apply { topMargin = insetT; bottomMargin = insetB + dp(DOCK_H) + dp(24) }
        (dots.layoutParams as FrameLayout.LayoutParams).bottomMargin = insetB + dp(DOCK_H) + dp(4)
        (dockBar.layoutParams as FrameLayout.LayoutParams).setMargins(dp(14), 0, dp(14), insetB + dp(10))
        (dragBar.layoutParams as FrameLayout.LayoutParams).setMargins(dp(14), insetT + dp(8), dp(14), 0)
        root.requestLayout()
    }

    private fun applySkin() {
        scrim.setBackgroundColor(Color.argb(if (Skin.dark) 55 else 18, 0, 0, 0))
        window.statusBarColor = Color.TRANSPARENT
        window.navigationBarColor = Color.TRANSPARENT
        var f = View.SYSTEM_UI_FLAG_LAYOUT_STABLE or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
        if (!Skin.dark) f = f or View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
        window.decorView.systemUiVisibility = f
        dockBar.background = Ui.glass(this, 32, Ui.REG)
        dragBar.background = Ui.glass(this, 26, Ui.THICK)
    }

    private fun applyWallpaper() {
        wall.setImageDrawable(GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, Skin.theme.bg))
        wallBlur.setImageDrawable(null)
        if (Build.VERSION.SDK_INT >= 31) {
            wall.setRenderEffect(if (prefs.blur > 0) RenderEffect.createBlurEffect(prefs.blur.toFloat(), prefs.blur.toFloat(), Shader.TileMode.CLAMP) else null)
        }
        val u = prefs.wallpaper ?: return
        ImgLoader.load(this, u, 1600) { b ->
            if (b != null) {
                wall.setImageBitmap(b)
                if (Build.VERSION.SDK_INT >= 31) {
                    wallBlur.setImageBitmap(b)
                    wallBlur.setRenderEffect(RenderEffect.createBlurEffect(40f, 40f, Shader.TileMode.CLAMP))
                }
            }
        }
    }

    // ------------------------------------------------------------ pages
    private fun curPage(): Int = if (root.width > 0) Math.round(pager.scrollX / root.width.toFloat()) else 0
    private fun goPage(i: Int) { if (root.width > 0) pager.smoothScrollTo(i.coerceIn(0, prefs.pages - 1) * root.width, 0) }

    private fun updateDots(cur: Int) {
        dots.removeAllViews()
        for (i in 0 until prefs.pages) {
            val s = dp(if (i == cur) 8 else 6)
            dots.addView(View(this).apply {
                background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(withAlpha(Skin.text, if (i == cur) 90 else 30)) }
            }, LinearLayout.LayoutParams(s, s).apply { setMargins(dp(4), 0, dp(4), 0) })
        }
    }

    private fun renderPages() {
        val w = root.width; val hh = root.height
        if (w <= 0 || hh <= 0) return
        cols = prefs.cols; rows = prefs.rows
        val pageH = hh - insetT - (insetB + dp(DOCK_H) + dp(24))
        if (pageH <= 0) return
        sidePad = dp(10) + dp(prefs.spacing) / 2
        cellW = ((w - 2 * sidePad) / cols).coerceAtLeast(1); cellH = (pageH / rows).coerceAtLeast(1)
        val keep = curPage()
        pagesBox.removeAllViews(); pageViews.clear()
        pager.pageW = w
        for (pg in 0 until prefs.pages) {
            val page = FrameLayout(this).apply { clipChildren = false; setOnLongClickListener { homeMenu(); true }; setOnDragListener(dragL) }
            Store.items.filter { it.page == pg && Store.isDecor(it) }.forEach { addItem(page, it) }
            Store.items.filter { it.page == pg && !Store.isDecor(it) }.forEach { addItem(page, it) }
            pagesBox.addView(page, LinearLayout.LayoutParams(w, pageH))
            pageViews.add(page)
        }
        updateDots(keep)
        pager.post { pager.scrollTo(keep.coerceIn(0, prefs.pages - 1) * w, 0) }
        builtVersion = Store.version
    }

    private fun addItem(page: FrameLayout, item: Item) {
        val v = itemView(item) ?: return
        page.addView(v, FrameLayout.LayoutParams(item.sc * cellW, item.sr * cellH).apply {
            gravity = Gravity.TOP or Gravity.START; leftMargin = sidePad + item.col * cellW; topMargin = item.row * cellH
        })
    }

    private fun itemView(item: Item): View? = when {
        item.type == "app" -> appTile(item)
        item.type == "folder" -> folderTile(item)
        item.type == "host" -> hostView(item)
        item.type.startsWith("w:") -> widgetView(item)
        else -> null
    }

    private fun label(text: String): TextView = Ui.text(this, text, 11f).apply {
        maxLines = 1; ellipsize = TextUtils.TruncateAt.END; gravity = Gravity.CENTER
        setShadowLayer(4f, 0f, 1f, 0x99000000.toInt())
    }

    private fun tileBox(content: View, iconPx: Int, title: String): LinearLayout {
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER }
        val wrap = FrameLayout(this)
        var size = iconPx
        if (prefs.tileGlass) { wrap.background = Ui.frost(this, 22, prefs.glassAlpha); size = (iconPx * 1.3f).toInt() }
        wrap.addView(content, FrameLayout.LayoutParams(iconPx, iconPx, Gravity.CENTER))
        col.addView(wrap, LinearLayout.LayoutParams(size, size))
        if (prefs.labels) col.addView(label(title), LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(3) })
        return col
    }

    private fun iconPx() = (minOf(cellW, cellH) * 0.56f * prefs.iconScale / 100f).toInt().coerceAtLeast(dp(24))

    private fun appTile(item: Item): View? {
        val pkg = item.data.optString("pkg")
        val app = AppRepo.get(pkg) ?: Apps.find(this, pkg) ?: return null
        val iv = ImageView(this)
        IconLoader.set(this, iv, pkg, app.icon, prefs.mono)
        val t = tileBox(iv, iconPx(), app.label)
        t.setOnClickListener { Apps.launch(this, pkg) }
        t.setOnLongClickListener { beginDrag(t, item) }
        t.setOnDragListener(dragL)
        return t
    }

    private fun folderTile(item: Item): View {
        val pk = item.data.optJSONArray("pkgs") ?: JSONArray()
        val px = iconPx()
        val g = GridLayout(this).apply { columnCount = 2 }
        for (i in 0 until minOf(4, pk.length())) {
            val pkg = pk.optString(i)
            val app = AppRepo.get(pkg) ?: Apps.find(this, pkg)
            val iv = ImageView(this)
            if (app != null) IconLoader.set(this, iv, pkg, app.icon, false)
            g.addView(iv, GridLayout.LayoutParams().apply { width = px / 2 - dp(2); height = px / 2 - dp(2); setMargins(dp(1), dp(1), dp(1), dp(1)) })
        }
        val t = tileBox(g, px, item.data.optString("title", "Folder"))
        t.setOnClickListener { openFolder(item) }
        t.setOnLongClickListener { beginDrag(t, item) }
        t.setOnDragListener(dragL)
        return t
    }

    private fun widgetView(item: Item): View {
        val kind = item.type.removePrefix("w:")
        val f = LPFrame(this)
        f.addView(WidgetFactory.build(this, kind, item.data), FrameLayout.LayoutParams(-1, -1))
        if (!Store.isDecor(item)) {
            f.setOnClickListener { widgetClick(kind) }
            f.setOnLongClickListener { beginDrag(f, item) }
            f.setOnDragListener(dragL)
        }
        return f
    }

    private fun hostView(item: Item): View? {
        val wid = item.data.optInt("wid", -1)
        val info = awm.getAppWidgetInfo(wid) ?: return null
        val hv = host.createView(this, wid, info)
        val d = resources.displayMetrics.density
        val wdp = (item.sc * cellW / d).toInt(); val hdp = (item.sr * cellH / d).toInt()
        hv.updateAppWidgetSize(Bundle(), wdp, hdp, wdp, hdp)
        val f = LPFrame(this)
        f.addView(hv, FrameLayout.LayoutParams(-1, -1))
        f.setOnLongClickListener { beginDrag(f, item) }
        f.setOnDragListener(dragL)
        return f
    }

    private fun safeStart(i: Intent) {
        try { startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (e: Exception) { toast("Tidak ada aplikasi untuk ini") }
    }

    private fun widgetClick(kind: String) {
        when (kind) {
            "clock", "aclock" -> safeStart(Intent(AlarmClock.ACTION_SHOW_ALARMS))
            "date", "calendar" -> safeStart(Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, Intent.CATEGORY_APP_CALENDAR))
            "battery" -> safeStart(Intent(Intent.ACTION_POWER_USAGE_SUMMARY))
        }
    }

    // ------------------------------------------------------------ dock
    private fun renderDock() {
        dockBar.removeAllViews()
        val list = prefs.dock ?: Apps.systemDefaults(this)
        list.take(4).forEach { pkg ->
            val app = AppRepo.get(pkg) ?: Apps.find(this, pkg) ?: return@forEach
            val iv = ImageView(this)
            IconLoader.set(this, iv, pkg, app.icon, prefs.mono)
            val cell = FrameLayout(this)
            cell.addView(iv, FrameLayout.LayoutParams(dp(46), dp(46), Gravity.CENTER))
            cell.setOnClickListener { Apps.launch(this, pkg) }
            cell.setOnLongClickListener {
                Ui.menu(this, app.label, listOf("Hapus dari Dock" to {
                    prefs.dock = (prefs.dock ?: Apps.systemDefaults(this)).filter { it != pkg }; renderDock()
                }, "Info aplikasi" to { appInfo(pkg) }))
                true
            }
            dockBar.addView(cell, LinearLayout.LayoutParams(0, -1, 1f))
        }
        val all = FrameLayout(this)
        all.addView(AppsIcon(this), FrameLayout.LayoutParams(dp(46), dp(46), Gravity.CENTER))
        all.setOnClickListener { openDrawer() }
        all.setOnLongClickListener { homeMenu(); true }
        dockBar.addView(all, LinearLayout.LayoutParams(0, -1, 1f))
    }

    // ------------------------------------------------------------ drag & drop
    private val dragL = View.OnDragListener { v, e ->
        val item = e.localState as? Item
        if (item == null) return@OnDragListener false
        when (e.action) {
            DragEvent.ACTION_DRAG_STARTED -> true
            DragEvent.ACTION_DRAG_LOCATION -> { val l = IntArray(2); v.getLocationOnScreen(l); edge(l[0] + e.x); true }
            DragEvent.ACTION_DROP -> { val l = IntArray(2); v.getLocationOnScreen(l); onDrop(item, l[0] + e.x, l[1] + e.y); true }
            DragEvent.ACTION_DRAG_ENDED -> { endDrag(); true }
            else -> true
        }
    }

    private fun zone(name: String, action: (Item) -> Unit): TextView = Ui.text(this, name, 14f, bold = true).apply {
        gravity = Gravity.CENTER; alpha = 0.75f
        setOnDragListener { v, e ->
            val item = e.localState as? Item
            when (e.action) {
                DragEvent.ACTION_DRAG_STARTED -> item != null
                DragEvent.ACTION_DRAG_ENTERED -> { v.alpha = 1f; v.scaleX = 1.12f; v.scaleY = 1.12f; true }
                DragEvent.ACTION_DRAG_EXITED -> { v.alpha = 0.75f; v.scaleX = 1f; v.scaleY = 1f; true }
                DragEvent.ACTION_DROP -> { v.scaleX = 1f; v.scaleY = 1f; if (item != null) action(item); true }
                DragEvent.ACTION_DRAG_ENDED -> { endDrag(); true }
                else -> true
            }
        }
    }

    private fun beginDrag(v: View, item: Item): Boolean {
        if (drawer != null) return false
        v.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
        val ok = v.startDragAndDrop(ClipData.newPlainText("xf", item.id), View.DragShadowBuilder(v), item, 0)
        if (ok) {
            dragging = true; dragView = v; v.alpha = 0.35f
            dragBar.alpha = 0f; dragBar.visibility = View.VISIBLE; dragBar.animate().alpha(1f).setDuration(150).start()
        }
        return ok
    }

    private fun endDrag() {
        dragging = false
        dragView?.alpha = 1f; dragView = null
        dragBar.visibility = View.GONE
        h.removeCallbacks(edgeRun); edgeZone = 0
    }

    private fun edge(sx: Float) {
        val z = if (sx < dp(34)) -1 else if (sx > root.width - dp(34)) 1 else 0
        if (z != edgeZone) { h.removeCallbacks(edgeRun); edgeZone = z; if (z != 0) h.postDelayed(edgeRun, 550) }
    }

    private fun goEdge() {
        val t = curPage() + edgeZone
        if (edgeZone > 0 && t >= prefs.pages) { prefs.pages = prefs.pages + 1; renderPages() }
        if (t in 0 until prefs.pages) { h.postDelayed({ goPage(t) }, 60) }
        edgeZone = 0
    }

    private fun onDrop(item: Item, sx: Float, sy: Float) {
        if (pageViews.isEmpty()) return
        val page = curPage().coerceIn(0, pageViews.size - 1)
        val pl = IntArray(2); pageViews[page].getLocationOnScreen(pl)
        val x = sx - pl[0] - sidePad; val y = sy - pl[1]
        if (item.type == "app" || item.type == "folder") {
            val tc = (x / cellW).toInt().coerceIn(0, cols - 1); val tr = (y / cellH).toInt().coerceIn(0, rows - 1)
            val target = Store.at(page, tc, tr, item)
            if (target != null && merge(item, target)) { Store.save(this); h.post { renderPages() }; return }
        }
        val col = Math.round((x - item.sc * cellW / 2f) / cellW).coerceIn(0, cols - item.sc)
        val row = Math.round((y - item.sr * cellH / 2f) / cellH).coerceIn(0, rows - item.sr)
        if (Store.fits(page, col, row, item.sc, item.sr, cols, rows, item)) {
            item.page = page; item.col = col; item.row = row
            Store.save(this); h.post { renderPages() }
        } else toast("Tidak muat di sini")
    }

    private fun merge(item: Item, target: Item): Boolean {
        if (item.type != "app") return false
        val pkg = item.data.optString("pkg")
        if (target.type == "app") {
            target.data = JSONObject().put("title", "Folder").put("pkgs", JSONArray().put(target.data.optString("pkg")).put(pkg))
            target.type = "folder"
        } else if (target.type == "folder") {
            val a = target.data.optJSONArray("pkgs") ?: JSONArray().also { target.data.put("pkgs", it) }
            a.put(pkg)
        } else return false
        Store.items.remove(item)
        return true
    }

    private fun removeItem(item: Item) {
        if (item.type == "host") try { host.deleteAppWidgetId(item.data.optInt("wid", -1)) } catch (_: Exception) {}
        Store.remove(this, item)
        h.post { renderPages() }
    }

    // ------------------------------------------------------------ menus
    private fun appInfo(pkg: String) = safeStart(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$pkg")))

    private fun itemMenu(item: Item) {
        val items = ArrayList<Pair<String, () -> Unit>>()
        when {
            item.type == "app" -> {
                val pkg = item.data.optString("pkg")
                items.add("Tambah ke Dock" to { addToDock(pkg) })
                items.add("Ubah ikon (gambar sendiri)" to { pendingIconPkg = pkg; Media.pick(this, REQ_ICON) })
                items.add("Reset ikon" to { IconStore.set(this, pkg, null); renderPages(); renderDock() })
                items.add("Info aplikasi" to { appInfo(pkg) })
            }
            item.type == "folder" -> {
                items.add("Ganti nama" to { Ui.input(this, "Nama folder", item.data.optString("title", "Folder")) { s -> if (s.isNotEmpty()) { item.data.put("title", s); Store.save(this); renderPages() } } })
                items.add("Bubarkan folder" to { dissolve(item) })
            }
            item.type.startsWith("w:") -> items.add("Edit di Widget Studio" to { editWidget(item) })
        }
        items.add("Hapus dari Home" to { removeItem(item) })
        Ui.menu(this, "Opsi", items)
    }

    private fun addToDock(pkg: String) {
        val cur = (prefs.dock ?: Apps.systemDefaults(this)).toMutableList()
        if (pkg in cur) { toast("Sudah ada di Dock"); return }
        if (cur.size >= 4) { toast("Dock penuh (maks 4). Tekan lama ikon dock untuk menghapus."); return }
        cur.add(pkg); prefs.dock = cur; renderDock(); toast("Ditambahkan ke Dock")
    }

    private fun addToHome(pkg: String) {
        Store.addAuto(this, Item(Store.newId(), "app", 0, 0, 0, 1, 1, JSONObject().put("pkg", pkg)), curPage())
        toast("Ditambahkan ke Home"); renderPages()
    }

    private fun dissolve(folder: Item) {
        val pk = folder.data.optJSONArray("pkgs") ?: JSONArray()
        Store.items.remove(folder)
        for (i in 0 until pk.length()) Store.addAuto(this, Item(Store.newId(), "app", 0, 0, 0, 1, 1, JSONObject().put("pkg", pk.optString(i))), folder.page)
        Store.save(this); renderPages()
    }

    private fun openFolder(item: Item) {
        val d = Dialog(this)
        d.requestWindowFeature(Window.FEATURE_NO_TITLE)
        val pk = item.data.optJSONArray("pkgs") ?: JSONArray()
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(16), dp(14), dp(16), dp(16)); background = Ui.glass(this@LauncherActivity, 30, Ui.THICK) }
        box.addView(Ui.text(this, item.data.optString("title", "Folder"), 18f, bold = true).apply {
            setPadding(0, 0, 0, dp(8))
            setOnClickListener { d.dismiss(); Ui.input(this@LauncherActivity, "Nama folder", item.data.optString("title", "Folder")) { s -> if (s.isNotEmpty()) { item.data.put("title", s); Store.save(this@LauncherActivity); renderPages() } } }
        })
        val grid = GridLayout(this).apply { columnCount = 3 }
        for (i in 0 until pk.length()) {
            val pkg = pk.optString(i)
            val app = AppRepo.get(pkg) ?: Apps.find(this, pkg) ?: continue
            val iv = ImageView(this)
            IconLoader.set(this, iv, pkg, app.icon, false)
            val cell = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER }
            cell.addView(iv, LinearLayout.LayoutParams(dp(48), dp(48)))
            cell.addView(label(app.label), LinearLayout.LayoutParams(dp(78), -2))
            cell.setOnClickListener { d.dismiss(); Apps.launch(this, pkg) }
            cell.setOnLongClickListener {
                d.dismiss()
                Ui.menu(this, app.label, listOf("Keluarkan ke Home" to { takeOut(item, pkg) }, "Info aplikasi" to { appInfo(pkg) }))
                true
            }
            grid.addView(cell, GridLayout.LayoutParams().apply { width = dp(88); height = dp(88); setMargins(dp(2), dp(2), dp(2), dp(2)) })
        }
        box.addView(grid)
        d.setContentView(box)
        d.window?.apply { setBackgroundDrawable(ColorDrawable(0)); setDimAmount(0.45f); setLayout(dp(300), -2) }
        d.show()
    }

    private fun takeOut(folder: Item, pkg: String) {
        val pk = folder.data.optJSONArray("pkgs") ?: return
        for (i in 0 until pk.length()) if (pk.optString(i) == pkg) { pk.remove(i); break }
        if (pk.length() == 0) Store.items.remove(folder)
        else if (pk.length() == 1) { folder.type = "app"; folder.data = JSONObject().put("pkg", pk.optString(0)) }
        Store.addAuto(this, Item(Store.newId(), "app", 0, 0, 0, 1, 1, JSONObject().put("pkg", pkg)), folder.page)
        Store.save(this); renderPages()
    }

    private fun homeMenu() {
        Ui.menu(this, "X-FLOAT Home", listOf(
            "Tambah widget (Widget Studio)" to { chooseKind() },
            "Widget dari aplikasi lain" to { pickHostWidget() },
            "Dekorasi PNG…" to { decorMenu() },
            "Wallpaper dari galeri" to { Media.pick(this, REQ_WALL) },
            "Tema & pengaturan" to { startActivity(Intent(this, SettingsActivity::class.java)) },
            "Tambah halaman" to { addPage() },
            "Hapus halaman kosong terakhir" to { removeLastPage() },
            "Pemeriksa kompatibilitas floating" to { startActivity(Intent(this, DevOptionsActivity::class.java)) }
        ))
    }

    private fun addPage() {
        prefs.pages = prefs.pages + 1; renderPages()
        h.postDelayed({ goPage(prefs.pages - 1) }, 100)
    }

    private fun removeLastPage() {
        val last = prefs.pages - 1
        if (last < 1) { toast("Minimal 1 halaman"); return }
        if (Store.items.any { it.page == last }) { toast("Halaman terakhir masih berisi item"); return }
        prefs.pages = last; renderPages()
    }

    private fun chooseKind() {
        Ui.menu(this, "Pilih widget", WidgetFactory.kinds.map { (k, n) -> n to { openStudio(k, null) } })
    }

    private fun openStudio(kind: String, id: String?) {
        startActivity(Intent(this, WidgetStudioActivity::class.java).putExtra("kind", kind).putExtra("page", curPage()).putExtra("id", id))
    }

    private fun editWidget(item: Item) = openStudio(item.type.removePrefix("w:"), item.id)

    private fun decorMenu() {
        val d = Store.items.filter { Store.isDecor(it) }
        if (d.isEmpty()) { toast("Belum ada dekorasi PNG. Tambah lewat Widget Studio."); return }
        Ui.menu(this, "Dekorasi PNG", d.mapIndexed { i, itm ->
            "Dekorasi ${i + 1} (halaman ${itm.page + 1})" to {
                Ui.menu(this, "Dekorasi ${i + 1}", listOf("Edit" to { editWidget(itm) }, "Hapus" to { removeItem(itm) }))
            }
        })
    }

    // ------------------------------------------------------------ real widgets from other apps (AppWidgetHost)
    private fun pickHostWidget() {
        val pm = packageManager
        val ps = awm.installedProviders.sortedBy { it.loadLabel(pm).lowercase() }
        if (ps.isEmpty()) { toast("Tidak ada widget terpasang"); return }
        Ui.menu(this, "Widget aplikasi", ps.map { info -> info.loadLabel(pm) + "  ·  " + info.provider.packageName.substringAfterLast('.') to { chooseProvider(info) } })
    }

    private fun chooseProvider(info: AppWidgetProviderInfo) {
        val wid = host.allocateAppWidgetId()
        if (awm.bindAppWidgetIdIfAllowed(wid, info.provider)) configureOrAdd(wid, info)
        else {
            pendingWid = wid; pendingInfo = info
            val i = Intent(AppWidgetManager.ACTION_APPWIDGET_BIND)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, wid)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER, info.provider)
            try { startActivityForResult(i, REQ_BIND) } catch (e: Exception) { host.deleteAppWidgetId(wid); toast("Sistem menolak penambahan widget") }
        }
    }

    private fun configureOrAdd(wid: Int, info: AppWidgetProviderInfo) {
        if (info.configure != null) {
            pendingWid = wid; pendingInfo = info
            try { host.startAppWidgetConfigureActivityForResult(this, wid, 0, REQ_CONFIG, null) }
            catch (e: Exception) { addHostItem(wid, info) }
        } else addHostItem(wid, info)
    }

    private fun addHostItem(wid: Int, info: AppWidgetProviderInfo) {
        val sc = ceil(info.minWidth / cellW.toDouble()).toInt().coerceIn(1, cols)
        val sr = ceil(info.minHeight / cellH.toDouble()).toInt().coerceIn(1, rows)
        Store.addAuto(this, Item(Store.newId(), "host", 0, 0, 0, sc, sr, JSONObject().put("wid", wid)), curPage())
        renderPages()
    }

    @Suppress("OVERRIDE_DEPRECATION")
    override fun onActivityResult(rc: Int, res: Int, d: Intent?) {
        when (rc) {
            REQ_WALL -> if (res == RESULT_OK && d?.data != null) { Media.takePerm(this, d); prefs.wallpaper = d.data.toString(); builtSig = ""; refreshIfNeeded() }
            REQ_ICON -> if (res == RESULT_OK && d?.data != null) {
                Media.takePerm(this, d)
                pendingIconPkg?.let { IconStore.set(this, it, d.data.toString()) }
                renderPages(); renderDock()
            }
            REQ_BIND -> { val i = pendingInfo; if (res == RESULT_OK && i != null) configureOrAdd(pendingWid, i) else if (pendingWid >= 0) host.deleteAppWidgetId(pendingWid) }
            REQ_CONFIG -> { val i = pendingInfo; if (res == RESULT_OK && i != null) addHostItem(pendingWid, i) else if (pendingWid >= 0) host.deleteAppWidgetId(pendingWid) }
        }
    }

    // ------------------------------------------------------------ app drawer (all apps, scrollable, searchable)
    private fun openDrawer() {
        if (drawer != null) return
        if (AppRepo.list.isEmpty()) AppRepo.reload(this)
        val all = AppRepo.list
        var shown: List<AppInfo> = all
        val d = FrameLayout(this).apply {
            setBackgroundColor(withAlpha(if (Skin.dark) 0xFF05070C.toInt() else Color.WHITE, 62))
            isClickable = true; alpha = 0f; translationY = dpf(40f)
        }
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(14), insetT + dp(14), dp(14), insetB) }
        val search = EditText(this).apply {
            hint = "Cari aplikasi"; setSingleLine(); setTextColor(Skin.text); setHintTextColor(Skin.sub)
            background = Ui.glass(this@LauncherActivity, 22, Ui.REG, 60)
            setPadding(dp(16), dp(10), dp(16), dp(10)); imeOptions = EditorInfo.IME_ACTION_SEARCH
        }
        val grid = GridView(this).apply {
            numColumns = 4; verticalSpacing = dp(14); selector = ColorDrawable(0); clipToPadding = false
            setPadding(0, dp(14), 0, dp(24)); isVerticalScrollBarEnabled = false
        }
        val adapter = object : BaseAdapter() {
            override fun getCount() = shown.size
            override fun getItem(p: Int): Any = shown[p]
            override fun getItemId(p: Int) = p.toLong()
            override fun getView(p: Int, cv: View?, parent: ViewGroup?): View {
                val a = shown[p]
                val v = (cv as? LinearLayout) ?: LinearLayout(this@LauncherActivity).apply {
                    orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL
                    addView(ImageView(context), LinearLayout.LayoutParams(dp(52), dp(52)))
                    addView(label(""), LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(4) })
                }
                IconLoader.set(this@LauncherActivity, v.getChildAt(0) as ImageView, a.pkg, a.icon, prefs.mono)
                (v.getChildAt(1) as TextView).text = a.label
                return v
            }
        }
        grid.adapter = adapter
        grid.setOnItemClickListener { _, _, p, _ -> val a = shown[p]; closeDrawer(); Apps.launch(this, a.pkg) }
        grid.setOnItemLongClickListener { _, _, p, _ -> drawerMenu(shown[p]); true }
        search.addTextChangedListener(object : TextWatcher {
            override fun afterTextChanged(s: Editable?) {
                val q = s.toString().trim()
                shown = if (q.isEmpty()) all else all.filter { it.label.contains(q, ignoreCase = true) }
                adapter.notifyDataSetChanged()
            }
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
        })
        search.setOnEditorActionListener { v, _, _ -> hideIme(v); true }
        col.addView(search, LinearLayout.LayoutParams(-1, dp(46)))
        col.addView(grid, LinearLayout.LayoutParams(-1, 0, 1f))
        d.addView(col, -1, -1)
        root.addView(d, -1, -1)
        d.animate().alpha(1f).translationY(0f).setDuration(220).start()
        wallBlur.animate().alpha(1f).setDuration(220).start()
        drawer = d
    }

    private fun hideIme(v: View) { (getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager).hideSoftInputFromWindow(v.windowToken, 0) }

    private fun closeDrawer() {
        val d = drawer ?: return
        drawer = null
        hideIme(d)
        wallBlur.animate().alpha(0f).setDuration(180).start()
        d.animate().alpha(0f).translationY(dpf(40f)).setDuration(180).withEndAction { root.removeView(d) }.start()
    }

    private fun drawerMenu(a: AppInfo) {
        Ui.menu(this, a.label, listOf(
            "Tambah ke Home" to { closeDrawer(); addToHome(a.pkg) },
            "Tambah ke Dock" to { addToDock(a.pkg) },
            "Ubah ikon (gambar sendiri)" to { pendingIconPkg = a.pkg; Media.pick(this, REQ_ICON) },
            "Reset ikon" to { IconStore.set(this, a.pkg, null); renderPages(); renderDock() },
            "Info aplikasi" to { appInfo(a.pkg) }
        ))
    }
}
