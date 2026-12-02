package com.xfloat.app

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.provider.Settings
import android.widget.LinearLayout
import android.widget.Toast
import com.xfloat.app.Ui.row

/** Theme Studio + launcher settings. All values live in SharedPreferences (survive restart). */
class SettingsActivity : Activity() {
    private lateinit var prefs: Prefs
    private lateinit var box: LinearLayout
    private val colors = listOf(Color.WHITE, Color.BLACK, 0xFF111827.toInt(), 0xFFFFD166.toInt(), 0xFF8AB4FF.toInt(),
        0xFFFF9EC7.toInt(), 0xFF7CFFB2.toInt(), 0xFF00F0FF.toInt(), 0xFFFF5C5C.toInt())
    private val bgs = listOf(0xFF1B2A41.toInt(), 0xFF5C7A9C.toInt(), 0xFF2B1055.toInt(), 0xFFE8709A.toInt(), 0xFF0B2B26.toInt(),
        0xFF3FB59A.toInt(), 0xFF000000.toInt(), 0xFF1E2128.toInt(), 0xFFEAF1FB.toInt(), 0xFFFF7E5F.toInt())

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        prefs = Prefs(this); Skin.load(prefs)
        build()
    }

    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_SHORT).show()
    private fun reskin() { Skin.load(prefs); build() }

    private fun build() {
        box = Ui.screen(this)
        box.row(Ui.text(this, "Pengaturan & Theme Studio", 24f, bold = true), 0)

        Ui.section(box, "Preset")
        Ui.chips(box, Presets.all.map { it.name to it.name }, { "" }) { n -> Presets.all.first { it.name == n }.action(prefs); reskin() }

        Ui.section(box, "Tema")
        Ui.chips(box, Themes.names, { prefs.theme }) { prefs.theme = it; reskin() }
        if (prefs.theme == "custom") {
            box.row(Ui.text(this, "Warna teks", 13f, Skin.sub), 10)
            Ui.swatches(box, colors, { prefs.cText }) { prefs.cText = it }
            box.row(Ui.text(this, "Warna aksen", 13f, Skin.sub), 6)
            Ui.swatches(box, colors.drop(3), { prefs.cAccent }) { prefs.cAccent = it }
            box.row(Ui.text(this, "Latar atas / bawah", 13f, Skin.sub), 6)
            Ui.swatches(box, bgs, { prefs.cBg1 }) { prefs.cBg1 = it }
            Ui.swatches(box, bgs, { prefs.cBg2 }) { prefs.cBg2 = it }
            Ui.sw(box, "Mode gelap (teks terang)", { prefs.cDark }) { prefs.cDark = it }
            box.row(Ui.button(this, "Terapkan warna") { reskin() })
        }

        Ui.section(box, "Wallpaper")
        box.row(Ui.button(this, "Pilih wallpaper dari galeri") { Media.pick(this, 1) })
        box.row(Ui.button(this, "Pakai gradien tema") { prefs.wallpaper = null; toast("Wallpaper direset") })
        Ui.seek(box, "Blur wallpaper (Android 12+)", 0, 25, { prefs.blur }) { prefs.blur = it }

        Ui.section(box, "Grid & ikon")
        Ui.seek(box, "Kolom", 3, 6, { prefs.cols }) { prefs.cols = it }
        Ui.seek(box, "Baris", 4, 8, { prefs.rows }) { prefs.rows = it }
        Ui.seek(box, "Ukuran ikon %", 50, 130, { prefs.iconScale }) { prefs.iconScale = it }
        Ui.seek(box, "Jarak (dp)", 0, 24, { prefs.spacing }) { prefs.spacing = it }
        Ui.sw(box, "Label nama aplikasi", { prefs.labels }) { prefs.labels = it }
        Ui.sw(box, "Kotak kaca di belakang ikon", { prefs.tileGlass }) { prefs.tileGlass = it }
        Ui.seek(box, "Kekuatan kaca ikon %", 8, 70, { prefs.glassAlpha }) { prefs.glassAlpha = it }
        Ui.sw(box, "Ikon monokrom (hanya ikon bertema Android 13+)", { prefs.mono }) { prefs.mono = it }
        Ui.sw(box, "Jam 24 jam (default widget jam)", { prefs.hour24 }) { prefs.hour24 = it }

        Ui.section(box, "Launcher")
        box.row(Ui.button(this, "Buka Home X-FLOAT", true) { startActivity(Intent(this, LauncherActivity::class.java)) })
        box.row(Ui.button(this, "Pilih / kembali ke launcher sebelumnya") {
            try { startActivity(Intent(Settings.ACTION_HOME_SETTINGS)) } catch (e: Exception) { startActivity(Intent(Settings.ACTION_SETTINGS)) }
        })
        box.row(Ui.text(this, "X-FLOAT tidak mengganti launcher otomatis. Untuk kembali, pilih launcher lain di layar tadi atau tekan tahan Home → pilih launcher bawaan.", 12f, Skin.sub), 6)
        box.row(Ui.button(this, "Reset tata letak Home") { Store.resetLayout(this); toast("Tata letak dikembalikan ke awal") })
        box.row(Ui.button(this, "Reset semua pengaturan") { prefs.resetAll(); Store.resetLayout(this); reskin(); toast("Semua pengaturan direset") })
    }

    @Suppress("OVERRIDE_DEPRECATION")
    override fun onActivityResult(rc: Int, res: Int, d: Intent?) {
        if (rc == 1 && res == RESULT_OK && d?.data != null) { Media.takePerm(this, d); prefs.wallpaper = d.data.toString(); toast("Wallpaper disimpan") }
    }
}
