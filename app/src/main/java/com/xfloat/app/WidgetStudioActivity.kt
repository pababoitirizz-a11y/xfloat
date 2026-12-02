package com.xfloat.app

import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.widget.*
import com.xfloat.app.Ui.row
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.min

/** Visual widget editor: live preview, colors, fonts, background, size; saves presets; writes straight into the Home layout. */
class WidgetStudioActivity : Activity() {
    private lateinit var prefs: Prefs
    private lateinit var kind: String
    private lateinit var props: JSONObject
    private lateinit var preview: FrameLayout
    private var editId: String? = null
    private var page = 0
    private var sc = 4
    private var sr = 2
    private var latEt: EditText? = null
    private var lonEt: EditText? = null
    private val palette = listOf(0, Color.WHITE, Color.BLACK, 0xFFFFD166.toInt(), 0xFF8AB4FF.toInt(), 0xFFFF9EC7.toInt(), 0xFF7CFFB2.toInt(), 0xFF00F0FF.toInt(), 0xFFFF5C5C.toInt())

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        prefs = Prefs(this); Skin.load(prefs); Store.load(this)
        kind = intent.getStringExtra("kind") ?: "clock"
        page = intent.getIntExtra("page", 0)
        editId = intent.getStringExtra("id")
        val ex = editId?.let { Store.byId(it) }
        if (ex != null) { props = JSONObject(ex.data.toString()); sc = ex.sc; sr = ex.sr }
        else { props = WidgetFactory.defaults(kind); sc = props.optInt("sc", 2); sr = props.optInt("sr", 2) }
        build()
    }

    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_SHORT).show()

    private fun refresh() {
        preview.removeAllViews()
        val unit = dp(72)
        val w = min(sc * unit, resources.displayMetrics.widthPixels - dp(70))
        val h = min(sr * unit, dp(180))
        preview.addView(WidgetFactory.build(this, kind, props), FrameLayout.LayoutParams(w, h, Gravity.CENTER))
    }

    private fun build() {
        Ui.chrome(this)
        val rootL = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, Skin.theme.bg)
            setPadding(dp(16), dp(40), dp(16), dp(12))
        }
        rootL.addView(Ui.text(this, "Widget Studio · ${WidgetFactory.label(kind)}", 20f, bold = true))
        preview = FrameLayout(this).apply {
            background = GradientDrawable().apply { setColor(withAlpha(Color.BLACK, 28)); cornerRadius = dpf(22f); setStroke(dp(1), withAlpha(Skin.text, 20)) }
            clipChildren = true
        }
        rootL.addView(preview, LinearLayout.LayoutParams(-1, dp(190)).apply { topMargin = dp(10) })

        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(0, 0, 0, dp(16)) }
        controls(box)
        rootL.addView(ScrollView(this).apply { addView(box) }, LinearLayout.LayoutParams(-1, 0, 1f))

        val bar = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        bar.addView(Ui.button(this, "Batal") { finish() }, LinearLayout.LayoutParams(0, -2, 1f).apply { rightMargin = dp(6) })
        bar.addView(Ui.button(this, "Simpan preset") { savePreset() }, LinearLayout.LayoutParams(0, -2, 1f).apply { rightMargin = dp(6) })
        bar.addView(Ui.button(this, "Simpan", true) { save() }, LinearLayout.LayoutParams(0, -2, 1f))
        rootL.addView(bar, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) })
        setContentView(rootL)
        refresh()
    }

    private fun controls(box: LinearLayout) {
        val saved = prefs.presets(kind)
        if (saved.length() > 0) box.row(Ui.button(this, "Preset tersimpan (${saved.length()})") { presetMenu() }, 0)

        Ui.section(box, "Ukuran di Home")
        Ui.seek(box, "Lebar (kolom)", 1, prefs.cols, { sc }) { sc = it; refresh() }
        Ui.seek(box, "Tinggi (baris)", 1, prefs.rows, { sr }) { sr = it; refresh() }

        if (kind != "png" && kind != "photo") {
            Ui.section(box, "Warna & font")
            Ui.swatches(box, palette, { props.optInt("color", 0) }) { props.put("color", it); refresh() }
            if (kind != "music" && kind != "aclock" && kind != "calendar")
                Ui.chips(box, Fonts.ids.map { it to it }, { props.optString("font", if (kind == "clock") "condensed" else "sans") }) { props.put("font", it); refresh() }
        }
        if (kind != "png") {
            Ui.section(box, "Latar & sudut")
            Ui.chips(box, listOf("none" to "Tanpa latar", "glass" to "Liquid Glass", "solid" to "Warna solid"), { props.optString("bg", "none") }) { props.put("bg", it); refresh() }
            Ui.seek(box, "Transparansi latar %", 0, 100, { props.optInt("bgAlpha", 50) }) { props.put("bgAlpha", it); refresh() }
            Ui.seek(box, "Sudut (dp)", 0, 48, { props.optInt("radius", 24) }) { props.put("radius", it); refresh() }
            Ui.swatches(box, palette.drop(1), { props.optInt("bgColor", Color.BLACK) }) { props.put("bgColor", it); refresh() }
        }

        Ui.section(box, "Pengaturan ${WidgetFactory.label(kind)}")
        when (kind) {
            "clock" -> {
                Ui.seek(box, "Tinggi huruf %", 100, 240, { props.optInt("stretch", 160) }) { props.put("stretch", it); refresh() }
                Ui.seek(box, "Isi transparan %", 0, 100, { props.optInt("fill", 35) }) { props.put("fill", it); refresh() }
                Ui.seek(box, "Garis tepi %", 0, 100, { props.optInt("stroke", 75) }) { props.put("stroke", it); refresh() }
                Ui.sw(box, "Format 24 jam", { props.optBoolean("h24", prefs.hour24) }) { props.put("h24", it); refresh() }
            }
            "aclock" -> Ui.sw(box, "Jarum detik", { props.optBoolean("seconds", true) }) { props.put("seconds", it); refresh() }
            "date" -> {
                Ui.seek(box, "Ukuran teks", 12, 48, { props.optInt("size", 20) }) { props.put("size", it); refresh() }
                Ui.chips(box, listOf("EEEE, d MMMM" to "Senin, 2 Desember", "d MMM yyyy" to "2 Des 2026", "EEE d/M" to "Sen 2/12"),
                    { props.optString("dfmt", "EEEE, d MMMM") }) { props.put("dfmt", it); refresh() }
            }
            "battery" -> {
                Ui.chips(box, listOf("bar" to "Bar + perangkat", "card" to "Kartu besar"), { props.optString("style", "bar") }) { props.put("style", it); refresh() }
                Ui.sw(box, "Info Android & RAM", { props.optBoolean("device", true) }) { props.put("device", it); refresh() }
            }
            "weather" -> {
                box.row(Ui.text(this, "Data dari Open-Meteo (butuh internet). Isi koordinat atau pakai lokasi terakhir perangkat.", 12f, Skin.sub), 4)
                latEt = Ui.field(box, "Latitude, mis. -6.2", { props.optString("lat", "") }) { props.put("lat", it) }
                lonEt = Ui.field(box, "Longitude, mis. 106.8", { props.optString("lon", "") }) { props.put("lon", it) }
                box.row(Ui.button(this, "Pakai lokasi perangkat") { useLocation() })
                box.row(Ui.button(this, "Perbarui pratinjau") { prefs.wx = ""; refresh() })
            }
            "music" -> {
                box.row(Ui.text(this, "Kontrol musik memakai MediaSession resmi. Perlu izin Akses Notifikasi untuk X-FLOAT, dan hanya mengontrol pemutar yang sedang aktif (bukan memutar katalog sendiri).", 12f, Skin.sub), 4)
                box.row(Ui.button(this, "Buka pengaturan Akses Notifikasi") {
                    try { startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) } catch (e: Exception) { toast("Tidak bisa membuka pengaturan") }
                })
            }
            "photo" -> {
                box.row(Ui.button(this, "Pilih foto dari galeri") { Media.pick(this, 1) })
                Ui.seek(box, "Sudut (dp)", 0, 48, { props.optInt("radius", 24) }) { props.put("radius", it); refresh() }
            }
            "png" -> {
                box.row(Ui.text(this, "PNG transparan dipasang sebagai lapisan dekorasi di belakang ikon & widget.", 12f, Skin.sub), 4)
                box.row(Ui.button(this, "Pilih gambar PNG") { Media.pick(this, 1) })
                Ui.seek(box, "Transparansi %", 5, 100, { props.optInt("alpha", 100) }) { props.put("alpha", it); refresh() }
                Ui.seek(box, "Ukuran %", 10, 300, { props.optInt("scale", 100) }) { props.put("scale", it); refresh() }
                Ui.seek(box, "Rotasi °", -180, 180, { props.optInt("rot", 0) }) { props.put("rot", it); refresh() }
                Ui.seek(box, "Geser X (dp)", -240, 240, { props.optInt("ox", 0) }) { props.put("ox", it); refresh() }
                Ui.seek(box, "Geser Y (dp)", -400, 400, { props.optInt("oy", 0) }) { props.put("oy", it); refresh() }
            }
            "glass" -> {
                Ui.field(box, "Judul", { props.optString("title", "") }) { props.put("title", it); refresh() }
                Ui.field(box, "Teks", { props.optString("text", "") }) { props.put("text", it); refresh() }
            }
        }
    }

    private fun useLocation() {
        if (checkSelfPermission(android.Manifest.permission.ACCESS_COARSE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(android.Manifest.permission.ACCESS_COARSE_LOCATION), 5); return
        }
        val l = Weather.lastKnown(this)
        if (l == null) { toast("Lokasi belum tersedia — isi manual"); return }
        props.put("lat", l.first.toString()).put("lon", l.second.toString())
        latEt?.setText(l.first.toString()); lonEt?.setText(l.second.toString())
        prefs.wx = ""; refresh()
    }

    override fun onRequestPermissionsResult(rc: Int, perms: Array<out String>, res: IntArray) {
        super.onRequestPermissionsResult(rc, perms, res)
        if (rc == 5 && res.isNotEmpty() && res[0] == PackageManager.PERMISSION_GRANTED) useLocation()
    }

    @Suppress("OVERRIDE_DEPRECATION")
    override fun onActivityResult(rc: Int, res: Int, d: Intent?) {
        if (rc == 1 && res == RESULT_OK && d?.data != null) {
            Media.takePerm(this, d); props.put("uri", d.data.toString()); refresh()
        }
    }

    private fun savePreset() {
        Ui.input(this, "Nama preset", WidgetFactory.label(kind)) { name ->
            if (name.isEmpty()) return@input
            val a = prefs.presets(kind)
            a.put(JSONObject().put("name", name).put("sc", sc).put("sr", sr).put("props", JSONObject(props.toString())))
            prefs.savePresets(kind, a)
            toast("Preset disimpan")
        }
    }

    private fun presetMenu() {
        val a = prefs.presets(kind)
        val items = ArrayList<Pair<String, () -> Unit>>()
        for (i in 0 until a.length()) {
            val o = a.getJSONObject(i)
            items.add(o.optString("name") to {
                Ui.menu(this, o.optString("name"), listOf(
                    "Terapkan" to {
                        props = JSONObject(o.getJSONObject("props").toString()); sc = o.optInt("sc", sc); sr = o.optInt("sr", sr)
                        build()
                    },
                    "Hapus preset" to {
                        val n = JSONArray()
                        for (j in 0 until a.length()) if (j != i) n.put(a.getJSONObject(j))
                        prefs.savePresets(kind, n); toast("Preset dihapus"); build()
                    }))
            })
        }
        Ui.menu(this, "Preset ${WidgetFactory.label(kind)}", items)
    }

    private fun save() {
        props.put("sc", sc).put("sr", sr)
        val ex = editId?.let { Store.byId(it) }
        if (ex != null) {
            ex.data = props
            if (Store.isDecor(ex)) { ex.sc = sc.coerceIn(1, prefs.cols); ex.sr = sr.coerceIn(1, prefs.rows) }
            else if (ex.sc != sc || ex.sr != sr) {
                if (Store.fits(ex.page, ex.col, ex.row, sc, sr, prefs.cols, prefs.rows, ex)) { ex.sc = sc; ex.sr = sr }
                else toast("Ukuran baru tidak muat di posisi ini; ukuran lama dipertahankan")
            }
            Store.save(this)
        } else Store.addAuto(this, Item(Store.newId(), "w:$kind", page, 0, 0, sc, sr, props), page)
        finish()
    }
}
