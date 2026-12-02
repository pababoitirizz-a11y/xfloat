package com.xfloat.app

import android.app.Activity
import android.app.ActivityOptions
import android.app.Dialog
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.BroadcastReceiver
import android.content.SharedPreferences
import android.graphics.*
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.provider.Settings
import android.util.LruCache
import android.view.*
import android.widget.*
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID
import java.util.concurrent.Executors
import kotlin.math.max
import kotlin.math.min

fun Context.dp(v: Int): Int = (v * resources.displayMetrics.density + 0.5f).toInt()
fun Context.dpf(v: Float): Float = v * resources.displayMetrics.density
fun withAlpha(color: Int, pct: Int): Int =
    Color.argb(pct.coerceIn(0, 100) * 255 / 100, Color.red(color), Color.green(color), Color.blue(color))

fun Context.regRx(rx: BroadcastReceiver, f: IntentFilter): Intent? =
    if (Build.VERSION.SDK_INT >= 33) registerReceiver(rx, f, Context.RECEIVER_NOT_EXPORTED) else registerReceiver(rx, f)

// ============================================================ Themes / Skin
class Theme(val id: String, val name: String, val dark: Boolean, val text: Int, val accent: Int, val bg: IntArray)

object Themes {
    private val W = 0xFFFFFFFF.toInt()
    val all = listOf(
        Theme("liquid", "Liquid Glass", true, W, 0xFF8AB4FF.toInt(), intArrayOf(0xFF1B2A41.toInt(), 0xFF5C7A9C.toInt(), 0xFF2B3A55.toInt())),
        Theme("dark", "Dark Glass", true, W, 0xFFB8C0D0.toInt(), intArrayOf(0xFF07080C.toInt(), 0xFF151822.toInt(), 0xFF000000.toInt())),
        Theme("light", "Light Glass", false, 0xFF111827.toInt(), 0xFF2563EB.toInt(), intArrayOf(0xFFEAF1FB.toInt(), 0xFFC9D8EE.toInt(), 0xFFF7F9FC.toInt())),
        Theme("neon", "Neon", true, 0xFFEAFBFF.toInt(), 0xFF00F0FF.toInt(), intArrayOf(0xFF050014.toInt(), 0xFF1B0A3C.toInt(), 0xFF000000.toInt())),
        Theme("minimal", "Minimalist", true, W, 0xFFFFFFFF.toInt(), intArrayOf(0xFF16181D.toInt(), 0xFF1E2128.toInt(), 0xFF121418.toInt())),
        Theme("anime", "Anime", true, W, 0xFFFF9EC7.toInt(), intArrayOf(0xFF2B1055.toInt(), 0xFFE8709A.toInt(), 0xFF5B2A86.toInt()))
    )
    fun get(p: Prefs): Theme =
        if (p.theme == "custom") Theme("custom", "Custom", p.cDark, p.cText, p.cAccent, intArrayOf(p.cBg1, p.cBg2, p.cBg1))
        else all.firstOrNull { it.id == p.theme } ?: all[0]
    val names: List<Pair<String, String>> get() = all.map { it.id to it.name } + ("custom" to "Custom")
}

object Skin {
    var theme: Theme = Themes.all[0]
    val dark: Boolean get() = theme.dark
    val text: Int get() = theme.text
    val accent: Int get() = theme.accent
    val sub: Int get() = withAlpha(theme.text, 70)
    fun load(p: Prefs) { theme = Themes.get(p) }
}

object Fonts {
    val ids = listOf("sans", "condensed", "thin", "serif", "mono", "cursive")
    fun get(id: String): Typeface = when (id) {
        "condensed" -> Typeface.create("sans-serif-condensed", Typeface.BOLD)
        "thin" -> Typeface.create("sans-serif-thin", Typeface.NORMAL)
        "serif" -> Typeface.create(Typeface.SERIF, Typeface.BOLD)
        "mono" -> Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        "cursive" -> Typeface.create("cursive", Typeface.NORMAL)
        else -> Typeface.create("sans-serif", Typeface.NORMAL)
    }
}

// ============================================================ UI kit (Liquid Glass material)
object Ui {
    const val THIN = 0
    const val REG = 1
    const val THICK = 2

    private fun blend(a: Int, b: Int, t: Float): Int = Color.rgb(
        (Color.red(a) * (1 - t) + Color.red(b) * t).toInt(),
        (Color.green(a) * (1 - t) + Color.green(b) * t).toInt(),
        (Color.blue(a) * (1 - t) + Color.blue(b) * t).toInt())

    /** Functional floating surface (dock, sheets, menus, panels). Legible by default: tinted fill + hairline edge + lighter top. */
    fun glass(c: Context, radius: Int, tier: Int = REG, alpha: Int = -1): GradientDrawable {
        val base = if (Skin.dark) 0xFF14161C.toInt() else Color.WHITE
        val a = if (alpha >= 0) alpha else when (tier) { THIN -> 40; REG -> 58; else -> 82 }
        val top = withAlpha(blend(base, Color.WHITE, if (Skin.dark) 0.14f else 0f), min(100, a + 8))
        return GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(top, withAlpha(base, a))).apply {
            cornerRadius = c.dpf(radius.toFloat())
            setStroke(c.dp(1), if (Skin.dark) withAlpha(Color.WHITE, 22) else withAlpha(Color.BLACK, 14))
        }
    }

    /** Light frosted tile used behind app icons (the reference look). */
    fun frost(c: Context, radius: Int, alpha: Int): GradientDrawable =
        GradientDrawable(GradientDrawable.Orientation.TL_BR,
            intArrayOf(withAlpha(Color.WHITE, min(100, (alpha * 1.7f).toInt())), withAlpha(Color.WHITE, alpha))).apply {
            cornerRadius = c.dpf(radius.toFloat())
            setStroke(c.dp(1), if (Skin.dark) withAlpha(Color.WHITE, 40) else withAlpha(Color.BLACK, 12))
        }

    /** Subtle fill used INSIDE screens (no glass-on-glass). */
    fun card(c: Context, radius: Int = 18): GradientDrawable = GradientDrawable().apply {
        setColor(withAlpha(Skin.text, 7)); cornerRadius = c.dpf(radius.toFloat()); setStroke(c.dp(1), withAlpha(Skin.text, 14))
    }

    fun text(c: Context, s: String, sp: Float = 14f, color: Int = Skin.text, bold: Boolean = false): TextView =
        TextView(c).apply { text = s; textSize = sp; setTextColor(color); if (bold) setTypeface(typeface, Typeface.BOLD) }

    private fun press(v: View) = v.setOnTouchListener { x, e ->
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> x.animate().scaleX(.96f).scaleY(.96f).setDuration(80).start()
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> x.animate().scaleX(1f).scaleY(1f).setDuration(140).start()
        }
        false
    }

    fun button(c: Context, s: String, primary: Boolean = false, onClick: () -> Unit): TextView {
        val ink = if (primary) (if (Color.luminance(Skin.accent) > 0.55f) Color.BLACK else Color.WHITE) else Skin.text
        return text(c, s, 14f, ink, true).apply {
            gravity = Gravity.CENTER
            setPadding(c.dp(16), c.dp(12), c.dp(16), c.dp(12))
            background = if (primary) GradientDrawable().apply { setColor(Skin.accent); cornerRadius = c.dpf(16f) }
            else GradientDrawable().apply { setColor(withAlpha(Skin.text, 11)); cornerRadius = c.dpf(16f); setStroke(c.dp(1), withAlpha(Skin.text, 22)) }
            setOnClickListener { onClick() }
            press(this)
        }
    }

    fun screen(a: Activity): LinearLayout {
        val sv = ScrollView(a).apply { background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, Skin.theme.bg); isFillViewport = true }
        val box = LinearLayout(a).apply { orientation = LinearLayout.VERTICAL; setPadding(a.dp(18), a.dp(44), a.dp(18), a.dp(36)) }
        sv.addView(box)
        a.setContentView(sv)
        a.window.statusBarColor = Color.TRANSPARENT
        a.window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_LAYOUT_STABLE or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or
            (if (Skin.dark) 0 else View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR)
        return box
    }

    fun LinearLayout.row(v: View, top: Int = 8) {
        addView(v, LinearLayout.LayoutParams(-1, -2).apply { topMargin = context.dp(top) })
    }

    fun section(box: LinearLayout, t: String) = box.row(text(box.context, t.uppercase(), 11f, Skin.sub, true), 22)

    fun chrome(a: Activity) {
        a.window.statusBarColor = Color.TRANSPARENT
        a.window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_LAYOUT_STABLE or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or
            (if (Skin.dark) 0 else View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR)
    }

    fun seek(box: LinearLayout, label: String, lo: Int, hi: Int, get: () -> Int, set: (Int) -> Unit) {
        val c = box.context
        val tv = text(c, "$label: ${get()}", 14f)
        box.row(tv, 12)
        box.row(SeekBar(c).apply {
            max = hi - lo; progress = (get() - lo).coerceIn(0, hi - lo)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar?, p: Int, u: Boolean) { if (u) { set(p + lo); tv.text = "$label: ${p + lo}" } }
                override fun onStartTrackingTouch(s: SeekBar?) {}
                override fun onStopTrackingTouch(s: SeekBar?) {}
            })
        }, 0)
    }

    fun sw(box: LinearLayout, label: String, get: () -> Boolean, set: (Boolean) -> Unit) {
        box.row(Switch(box.context).apply {
            text = label; setTextColor(Skin.text); isChecked = get()
            setOnCheckedChangeListener { _, v -> set(v) }
        }, 10)
    }

    fun chips(box: LinearLayout, items: List<Pair<String, String>>, cur: () -> String, set: (String) -> Unit) {
        val c = box.context
        val g = GridLayout(c).apply { columnCount = 2 }
        val btns = ArrayList<Pair<TextView, String>>()
        fun relabel() = btns.forEach { (b, id) -> b.text = (if (id == cur()) "● " else "○ ") + items.first { it.first == id }.second }
        items.forEach { (id, name) ->
            val b = button(c, name) { set(id); relabel() }
            btns.add(b to id)
            g.addView(b, GridLayout.LayoutParams(GridLayout.spec(GridLayout.UNDEFINED), GridLayout.spec(GridLayout.UNDEFINED, 1f))
                .apply { width = 0; setMargins(c.dp(3), c.dp(3), c.dp(3), c.dp(3)) })
        }
        relabel()
        box.row(g, 6)
    }

    /** Color picker: 0 means "follow theme". */
    fun swatches(box: LinearLayout, colors: List<Int>, cur: () -> Int, set: (Int) -> Unit) {
        val c = box.context
        val row = LinearLayout(c).apply { orientation = LinearLayout.HORIZONTAL }
        val views = ArrayList<Pair<TextView, Int>>()
        fun mark() = views.forEach { (v, col) ->
            v.background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL; setColor(if (col == 0) withAlpha(Skin.text, 15) else col)
                setStroke(c.dp(if (col == cur()) 3 else 1), if (col == cur()) Skin.accent else withAlpha(Skin.text, 30))
            }
        }
        colors.forEach { col ->
            val v = text(c, if (col == 0) "A" else "", 13f, Skin.text, true).apply { gravity = Gravity.CENTER; setOnClickListener { set(col); mark() } }
            views.add(v to col)
            row.addView(v, LinearLayout.LayoutParams(c.dp(36), c.dp(36)).apply { rightMargin = c.dp(8) })
        }
        mark()
        box.row(HorizontalScrollView(c).apply { isHorizontalScrollBarEnabled = false; addView(row) }, 8)
    }

    fun field(box: LinearLayout, hint: String, get: () -> String, set: (String) -> Unit): EditText {
        val et = EditText(box.context).apply {
            setText(get()); this.hint = hint; setTextColor(Skin.text); setHintTextColor(Skin.sub); setSingleLine()
            addTextChangedListener(object : android.text.TextWatcher {
                override fun afterTextChanged(s: android.text.Editable?) { set(s.toString()) }
                override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            })
        }
        box.row(et, 8)
        return et
    }

    /** Thick-glass sheet with a list of actions. */
    fun menu(a: Activity, title: String, items: List<Pair<String, () -> Unit>>) {
        val d = Dialog(a)
        d.requestWindowFeature(Window.FEATURE_NO_TITLE)
        val box = LinearLayout(a).apply {
            orientation = LinearLayout.VERTICAL; setPadding(a.dp(18), a.dp(16), a.dp(18), a.dp(10))
            background = glass(a, 28, THICK)
        }
        box.addView(text(a, title, 17f, bold = true))
        val list = LinearLayout(a).apply { orientation = LinearLayout.VERTICAL }
        items.forEach { (label, act) ->
            list.addView(text(a, label, 15f).apply {
                setPadding(0, a.dp(13), 0, a.dp(13))
                setOnClickListener { d.dismiss(); act() }
            })
        }
        box.addView(ScrollView(a).apply { addView(list) }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = a.dp(6) })
        d.setContentView(box)
        d.window?.apply {
            setBackgroundDrawable(ColorDrawable(0)); setDimAmount(0.45f)
            setLayout(min(a.dp(320), a.resources.displayMetrics.widthPixels - a.dp(40)), min(a.dp(480), a.resources.displayMetrics.heightPixels - a.dp(120)))
        }
        d.show()
    }

    fun input(a: Activity, title: String, initial: String, onOk: (String) -> Unit) {
        val d = Dialog(a)
        d.requestWindowFeature(Window.FEATURE_NO_TITLE)
        val box = LinearLayout(a).apply { orientation = LinearLayout.VERTICAL; setPadding(a.dp(18), a.dp(16), a.dp(18), a.dp(16)); background = glass(a, 28, THICK) }
        val et = EditText(a).apply { setText(initial); setSingleLine(); setTextColor(Skin.text); setHintTextColor(Skin.sub) }
        box.addView(text(a, title, 17f, bold = true))
        box.addView(et)
        box.addView(button(a, "OK", true) { d.dismiss(); onOk(et.text.toString().trim()) }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = a.dp(10) })
        d.setContentView(box)
        d.window?.apply { setBackgroundDrawable(ColorDrawable(0)); setDimAmount(0.45f); setLayout(min(a.dp(320), a.resources.displayMetrics.widthPixels - a.dp(40)), -2) }
        d.show()
    }
}

// ============================================================ Prefs
class Prefs(ctx: Context) {
    private val sp: SharedPreferences = ctx.applicationContext.getSharedPreferences("xfloat", Context.MODE_PRIVATE)
    private fun s(k: String, d: String) = sp.getString(k, d) ?: d
    private fun put(k: String, v: Any) {
        val e = sp.edit()
        when (v) { is String -> e.putString(k, v); is Int -> e.putInt(k, v); is Boolean -> e.putBoolean(k, v) }
        e.apply()
    }
    private fun list(k: String): List<String>? = sp.getString(k, null)?.let { if (it.isEmpty()) emptyList() else it.split("|") }

    var theme: String get() = s("theme", "liquid"); set(v) = put("theme", v)
    var cDark: Boolean get() = sp.getBoolean("cdark", true); set(v) = put("cdark", v)
    var cText: Int get() = sp.getInt("ctext", Color.WHITE); set(v) = put("ctext", v)
    var cAccent: Int get() = sp.getInt("caccent", 0xFF8AB4FF.toInt()); set(v) = put("caccent", v)
    var cBg1: Int get() = sp.getInt("cbg1", 0xFF1B2A41.toInt()); set(v) = put("cbg1", v)
    var cBg2: Int get() = sp.getInt("cbg2", 0xFF5C7A9C.toInt()); set(v) = put("cbg2", v)
    var glassAlpha: Int get() = sp.getInt("ga", 28); set(v) = put("ga", v)
    var blur: Int get() = sp.getInt("blur", 0); set(v) = put("blur", v)
    var mono: Boolean get() = sp.getBoolean("mono", false); set(v) = put("mono", v)
    var tileGlass: Boolean get() = sp.getBoolean("tg", true); set(v) = put("tg", v)
    var labels: Boolean get() = sp.getBoolean("lbl", true); set(v) = put("lbl", v)
    var hour24: Boolean get() = sp.getBoolean("h24", true); set(v) = put("h24", v)
    var cols: Int get() = sp.getInt("cols", 4); set(v) = put("cols", v)
    var rows: Int get() = sp.getInt("rows", 6); set(v) = put("rows", v)
    var iconScale: Int get() = sp.getInt("is", 100); set(v) = put("is", v)
    var spacing: Int get() = sp.getInt("sp", 6); set(v) = put("sp", v)
    var pages: Int get() = sp.getInt("pages", 2); set(v) = put("pages", v)
    var sidebarRight: Boolean get() = sp.getBoolean("sbr", true); set(v) = put("sbr", v)
    var note: String get() = s("note", ""); set(v) = put("note", v)
    var iconsJson: String get() = s("icons", "{}"); set(v) = put("icons", v)
    var wx: String get() = s("wx", ""); set(v) = put("wx", v)
    var wallpaper: String? get() = sp.getString("wp", null); set(v) { sp.edit().putString("wp", v).apply() }
    var itemsJson: String? get() = sp.getString("items", null); set(v) { sp.edit().putString("items", v).apply() }
    var dock: List<String>? get() = list("dock"); set(v) = put("dock", (v ?: emptyList()).joinToString("|"))
    var floatApps: List<String>? get() = list("float"); set(v) = put("float", (v ?: emptyList()).joinToString("|"))

    fun presets(kind: String): JSONArray = try { JSONArray(s("wp_$kind", "[]")) } catch (e: Exception) { JSONArray() }
    fun savePresets(kind: String, a: JSONArray) = put("wp_$kind", a.toString())
    fun overlays(): JSONArray = try { JSONArray(s("ov", "[]")) } catch (e: Exception) { JSONArray() }
    fun resetAll() { sp.edit().clear().apply() }
    fun signature(): String = listOf(theme, cDark, cText, cAccent, cBg1, cBg2, glassAlpha, blur, mono, tileGlass, labels, cols, rows, iconScale, spacing, pages, wallpaper).joinToString("|")
}

class Preset(val name: String, val action: (Prefs) -> Unit)
object Presets {
    val all = listOf(
        Preset("Cloud Dreamer") { it.theme = "liquid"; it.glassAlpha = 28; it.blur = 0; it.tileGlass = true },
        Preset("Sakura Glass") { it.theme = "anime"; it.glassAlpha = 32; it.blur = 6; it.tileGlass = true },
        Preset("Midnight Neon") { it.theme = "neon"; it.glassAlpha = 22; it.blur = 0; it.tileGlass = true },
        Preset("Minimal Clean") { it.theme = "minimal"; it.glassAlpha = 20; it.blur = 10; it.tileGlass = false }
    )
}

// ============================================================ Images / icons
object ImgLoader {
    private val cache = object : LruCache<String, Bitmap>(20 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap) = value.byteCount
    }
    private val pool = Executors.newFixedThreadPool(2)
    private val main = Handler(Looper.getMainLooper())
    fun load(ctx: Context, uri: String, maxDim: Int, cb: (Bitmap?) -> Unit) {
        val key = "$uri@$maxDim"
        cache.get(key)?.let { cb(it); return }
        val app = ctx.applicationContext
        pool.execute {
            val b = Media.load(app, Uri.parse(uri), maxDim)
            if (b != null) cache.put(key, b)
            main.post { cb(b) }
        }
    }
}

object IconStore {
    private var map: JSONObject? = null
    private fun m(ctx: Context): JSONObject {
        if (map == null) map = try { JSONObject(Prefs(ctx).iconsJson) } catch (e: Exception) { JSONObject() }
        return map!!
    }
    fun get(ctx: Context, pkg: String): String? = m(ctx).optString(pkg, "").ifEmpty { null }
    fun set(ctx: Context, pkg: String, uri: String?) {
        val o = m(ctx)
        if (uri == null) o.remove(pkg) else o.put(pkg, uri)
        Prefs(ctx).iconsJson = o.toString()
    }
}

object IconLoader {
    /** Applies app icon (custom image > themed monochrome (Android 13+, optional) > original). */
    fun set(ctx: Context, iv: ImageView, pkg: String, icon: Drawable, mono: Boolean) {
        iv.tag = pkg
        iv.clearColorFilter(); iv.scaleX = 1f; iv.scaleY = 1f
        val custom = IconStore.get(ctx, pkg)
        var d: Drawable = icon.constantState?.newDrawable()?.mutate() ?: icon
        if (custom == null && mono && Build.VERSION.SDK_INT >= 33 && d is android.graphics.drawable.AdaptiveIconDrawable) {
            val m = d.monochrome
            if (m != null) { d = m; iv.setColorFilter(Skin.text, PorterDuff.Mode.SRC_IN); iv.scaleX = 1.45f; iv.scaleY = 1.45f }
        }
        iv.setImageDrawable(d)
        if (custom != null) ImgLoader.load(ctx, custom, 256) { b -> if (b != null && iv.tag == pkg) iv.setImageBitmap(b) }
    }
}

object Media {
    fun pick(a: Activity, code: Int) {
        val i = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE); type = "image/*"
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
        }
        try { a.startActivityForResult(i, code) } catch (e: Exception) { Toast.makeText(a, "Tidak ada pemilih gambar", Toast.LENGTH_SHORT).show() }
    }
    fun takePerm(c: Context, d: Intent?) {
        val u = d?.data ?: return
        try { c.contentResolver.takePersistableUriPermission(u, Intent.FLAG_GRANT_READ_URI_PERMISSION) } catch (_: Exception) {}
    }
    fun load(c: Context, uri: Uri, maxDim: Int): Bitmap? = try {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        c.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, o) }
        var s = 1
        while (max(o.outWidth, o.outHeight) / s > maxDim) s *= 2
        val o2 = BitmapFactory.Options().apply { inSampleSize = s }
        c.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, o2) }
    } catch (e: Exception) { null }
}

// ============================================================ Apps
class AppInfo(val label: String, val pkg: String, val icon: Drawable)

object AppRepo {
    @Volatile var list: List<AppInfo> = emptyList()
    fun reload(c: Context) { list = Apps.list(c) }
    fun get(pkg: String): AppInfo? = list.firstOrNull { it.pkg == pkg }
}

object Apps {
    private val CANDIDATES = listOf("com.whatsapp", "com.zhiliaoapp.musically", "com.ss.android.ugc.trill",
        "com.android.chrome", "com.whatsapp.w4b", "com.instagram.android", "com.google.android.youtube")

    fun list(c: Context): List<AppInfo> {
        val pm = c.packageManager
        val i = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        return pm.queryIntentActivities(i, 0)
            .map { AppInfo(it.loadLabel(pm).toString(), it.activityInfo.packageName, it.loadIcon(pm)) }
            .filter { it.pkg != c.packageName }
            .distinctBy { it.pkg }
            .sortedBy { it.label.lowercase() }
    }
    fun find(c: Context, pkg: String): AppInfo? = try {
        val pm = c.packageManager
        if (pm.getLaunchIntentForPackage(pkg) == null) null
        else AppInfo(pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString(), pkg, pm.getApplicationIcon(pkg))
    } catch (e: Exception) { null }

    fun defaultFavorites(c: Context): List<String> = CANDIDATES.filter { find(c, it) != null }

    /** Phone / messages / browser / camera resolved through the system's default handlers. */
    fun systemDefaults(c: Context): List<String> {
        val pm = c.packageManager
        val intents = listOf(Intent(Intent.ACTION_DIAL, Uri.parse("tel:")), Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:")),
            Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com")), Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA))
        return intents.mapNotNull {
            try { pm.resolveActivity(it, android.content.pm.PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.packageName } catch (e: Exception) { null }
        }.filter { it != "android" && find(c, it) != null }.distinct()
    }

    fun launch(c: Context, pkg: String) {
        val i = c.packageManager.getLaunchIntentForPackage(pkg)
        if (i == null) { Toast.makeText(c, "Aplikasi tidak bisa dibuka", Toast.LENGTH_SHORT).show(); return }
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try { c.startActivity(i) } catch (e: Exception) { Toast.makeText(c, "Gagal membuka aplikasi", Toast.LENGTH_SHORT).show() }
    }
}

// ============================================================ Real window launching (freeform when the device supports it)
object WindowLauncher {
    fun freeformSupported(c: Context): Boolean {
        val feature = c.packageManager.hasSystemFeature("android.software.freeform_window_management")
        val enabled = try { Settings.Global.getInt(c.contentResolver, "enable_freeform_support", 0) == 1 } catch (e: Exception) { false }
        return feature || enabled
    }
    fun nextBounds(c: Context, n: Int): Rect {
        val dm = c.resources.displayMetrics
        val w = (dm.widthPixels * 0.88f).toInt()
        val h = (dm.heightPixels * 0.45f).toInt()
        val left = (dm.widthPixels - w) / 2
        val top = (dm.heightPixels * 0.08f).toInt() + (n % 4) * c.dp(44)
        return Rect(left, top, left + w, top + h)
    }
    fun launch(c: Context, pkg: String, bounds: Rect?): Boolean {
        val i = c.packageManager.getLaunchIntentForPackage(pkg) ?: return false
        return launch(c, i, bounds)
    }
    fun launch(c: Context, intent: Intent, bounds: Rect?): Boolean = try {
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (!freeformSupported(c)) intent.addFlags(Intent.FLAG_ACTIVITY_LAUNCH_ADJACENT)
        val opts = ActivityOptions.makeBasic()
        if (bounds != null) opts.setLaunchBounds(bounds)
        c.startActivity(intent, opts.toBundle())
        true
    } catch (e: Exception) { false }
}

// ============================================================ Home layout store (persisted JSON)
class Item(var id: String, var type: String, var page: Int, var col: Int, var row: Int, var sc: Int, var sr: Int, var data: JSONObject) {
    fun toJson(): JSONObject = JSONObject().put("id", id).put("t", type).put("p", page).put("c", col).put("r", row)
        .put("sc", sc).put("sr", sr).put("d", data)
    companion object {
        fun from(o: JSONObject) = Item(o.getString("id"), o.getString("t"), o.getInt("p"), o.getInt("c"), o.getInt("r"),
            o.getInt("sc"), o.getInt("sr"), o.optJSONObject("d") ?: JSONObject())
    }
}

object Store {
    val items = ArrayList<Item>()
    var version = 0
    private var loaded = false

    fun newId(): String = UUID.randomUUID().toString().take(8)
    fun isDecor(i: Item) = i.type == "w:png"

    @Synchronized fun load(ctx: Context) {
        if (loaded) return
        val raw = Prefs(ctx).itemsJson
        items.clear()
        if (raw == null) seed(ctx) else try {
            val a = JSONArray(raw)
            for (i in 0 until a.length()) items.add(Item.from(a.getJSONObject(i)))
        } catch (e: Exception) { items.clear(); seed(ctx) }
        loaded = true
        fit(ctx)
    }

    fun save(ctx: Context) {
        val a = JSONArray()
        items.forEach { a.put(it.toJson()) }
        Prefs(ctx).itemsJson = a.toString()
        version++
    }

    fun resetLayout(ctx: Context) { items.clear(); seed(ctx); fit(ctx); save(ctx) }

    private fun overlaps(a: Item, col: Int, row: Int, sc: Int, sr: Int) =
        a.col < col + sc && col < a.col + a.sc && a.row < row + sr && row < a.row + a.sr

    fun fits(page: Int, col: Int, row: Int, sc: Int, sr: Int, cols: Int, rows: Int, ignore: Item?): Boolean {
        if (col < 0 || row < 0 || col + sc > cols || row + sr > rows) return false
        return items.none { it !== ignore && !isDecor(it) && it.page == page && overlaps(it, col, row, sc, sr) }
    }

    fun free(page: Int, sc: Int, sr: Int, cols: Int, rows: Int): Pair<Int, Int>? {
        for (r in 0..(rows - sr)) for (c in 0..(cols - sc)) if (fits(page, c, r, sc, sr, cols, rows, null)) return c to r
        return null
    }

    fun at(page: Int, col: Int, row: Int, ignore: Item?): Item? = items.firstOrNull {
        it !== ignore && !isDecor(it) && it.page == page && col >= it.col && col < it.col + it.sc && row >= it.row && row < it.row + it.sr
    }

    fun byId(id: String): Item? = items.firstOrNull { it.id == id }

    fun addAuto(ctx: Context, item: Item, prefer: Int): Boolean {
        val p = Prefs(ctx)
        val cols = p.cols; val rows = p.rows
        item.sc = item.sc.coerceIn(1, cols); item.sr = item.sr.coerceIn(1, rows)
        if (isDecor(item)) { item.page = prefer.coerceIn(0, p.pages - 1); item.col = 0; item.row = 0; items.add(item); save(ctx); return true }
        val order = (listOf(prefer) + (0 until p.pages).filter { it != prefer }).filter { it in 0 until p.pages }
        for (pg in order) {
            val f = free(pg, item.sc, item.sr, cols, rows)
            if (f != null) { item.page = pg; item.col = f.first; item.row = f.second; items.add(item); save(ctx); return true }
        }
        p.pages = p.pages + 1
        item.page = p.pages - 1; item.col = 0; item.row = 0
        items.add(item); save(ctx)
        return true
    }

    fun remove(ctx: Context, item: Item) { items.remove(item); save(ctx) }

    /** Keeps every item inside the grid and non-overlapping after grid-size changes. */
    private fun fit(ctx: Context) {
        val p = Prefs(ctx)
        val cols = p.cols; val rows = p.rows
        val all = ArrayList(items)
        items.clear()
        var maxPage = p.pages - 1
        for (it in all) {
            it.sc = it.sc.coerceIn(1, cols); it.sr = it.sr.coerceIn(1, rows)
            if (isDecor(it)) { it.page = it.page.coerceAtLeast(0); items.add(it); maxPage = max(maxPage, it.page); continue }
            it.col = it.col.coerceIn(0, cols - it.sc); it.row = it.row.coerceIn(0, rows - it.sr)
            if (!fits(it.page, it.col, it.row, it.sc, it.sr, cols, rows, null)) {
                var placed = false
                var pg = it.page.coerceAtLeast(0)
                while (!placed && pg <= p.pages + 20) {
                    val f = free(pg, it.sc, it.sr, cols, rows)
                    if (f != null) { it.page = pg; it.col = f.first; it.row = f.second; placed = true } else pg++
                }
            }
            items.add(it); maxPage = max(maxPage, it.page)
        }
        if (maxPage + 1 > p.pages) p.pages = maxPage + 1
    }

    private fun seed(ctx: Context) {
        val p = Prefs(ctx)
        val cols = p.cols; val rows = p.rows
        val dm = ctx.resources.displayMetrics
        // migrate PNG overlays from the previous version
        val old = p.overlays()
        for (i in 0 until old.length()) {
            val o = old.getJSONObject(i)
            val d = WidgetFactory.defaults("png")
            d.put("uri", o.optString("uri")).put("alpha", o.optInt("a", 100)).put("rot", o.optDouble("r", 0.0).toInt())
                .put("scale", (o.optDouble("s", 1.0) * 100).toInt())
                .put("ox", (o.optDouble("x", 0.0) * dm.widthPixels / dm.density).toInt())
                .put("oy", (o.optDouble("y", 0.0) * dm.heightPixels / dm.density).toInt())
            items.add(Item(newId(), "w:png", 0, 0, 0, cols, min(rows, 5), d))
        }
        items.add(Item(newId(), "w:clock", 0, 0, 0, cols, min(3, rows), WidgetFactory.defaults("clock")))
        if (rows >= 5) {
            items.add(Item(newId(), "w:battery", 0, 0, 3, cols, 1, WidgetFactory.defaults("battery")))
            val card = WidgetFactory.defaults("battery").put("style", "card").put("bg", "glass").put("bgAlpha", 30).put("radius", 28)
            items.add(Item(newId(), "w:battery", 0, max(0, cols - 2), rows - 2, min(2, cols), 2, card))
            Apps.defaultFavorites(ctx).take(4).forEachIndexed { idx, pkg ->
                items.add(Item(newId(), "app", 0, idx % 2, rows - 2 + idx / 2, 1, 1, JSONObject().put("pkg", pkg)))
            }
        }
        p.pages = max(p.pages, 2)
    }
}
