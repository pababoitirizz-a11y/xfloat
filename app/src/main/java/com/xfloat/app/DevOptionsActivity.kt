package com.xfloat.app

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.graphics.Rect
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.LinearLayout
import android.widget.Toast
import com.xfloat.app.Ui.row

/** Guides the user through the official Developer Options. It only reads settings; it never changes them. */
class DevOptionsActivity : Activity() {
    private lateinit var box: LinearLayout

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        box = Ui.screen(this)
    }

    override fun onResume() { super.onResume(); render() }

    private fun g(key: String) = try { Settings.Global.getInt(contentResolver, key, 0) == 1 } catch (e: Exception) { false }

    private fun item(title: String, ok: Boolean, desc: String, btn: String? = null, act: (() -> Unit)? = null) {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(14), dp(16), dp(14)); background = Ui.card(this@DevOptionsActivity, 20)
        }
        card.addView(Ui.text(this, (if (ok) "✅ " else "⬜ ") + title, 15f, bold = true))
        card.addView(Ui.text(this, desc, 13f, Skin.sub).apply { setPadding(0, dp(4), 0, 0) })
        if (btn != null && act != null) card.row(Ui.button(this, btn) { act() }, 10)
        box.row(card, 10)
    }

    private fun open(action: String) {
        try { startActivity(Intent(action)) } catch (e: Exception) {
            try { startActivity(Intent(Settings.ACTION_SETTINGS)) } catch (_: Exception) {}
        }
    }

    private fun render() {
        box.removeAllViews()
        val dev = g(Settings.Global.DEVELOPMENT_SETTINGS_ENABLED)
        val feat = packageManager.hasSystemFeature("android.software.freeform_window_management")
        val resiz = g("force_resizable_activities")
        val free = g("enable_freeform_support")
        val desk = g("force_desktop_mode_on_external_displays")
        val ov = Settings.canDrawOverlays(this)
        val ready = (feat || free) && resiz

        box.row(Ui.text(this, "Developer Options Assistant", 24f, bold = true), 0)
        box.row(Ui.text(this, if (ready) "Siap: jendela asli freeform dapat dipakai."
        else "Belum lengkap: X-FLOAT memakai fallback overlay sampai opsi di bawah aktif.", 13f,
            if (ready) 0xFF3FB950.toInt() else 0xFFE0A100.toInt()), 6)

        item("Android 8.0+", Build.VERSION.SDK_INT >= 26, "Versi kamu: Android ${Build.VERSION.RELEASE}.")
        item("Developer options aktif", dev, "Pengaturan → Tentang ponsel → ketuk Nomor build 7×.",
            "Buka Tentang ponsel") { open(Settings.ACTION_DEVICE_INFO_SETTINGS) }
        item("Force activities to be resizable", resiz,
            "Opsi Developer → Aplikasi → nyalakan. Membuat aplikasi bisa diubah ukurannya.",
            "Buka Opsi Developer") { open(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS) }
        item("Enable freeform windows", free || feat,
            "Opsi Developer → Aplikasi → nyalakan, lalu restart perangkat. Jika opsi ini tidak ada, ROM kamu mungkin tidak mendukung freeform.",
            "Buka Opsi Developer") { open(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS) }
        item("Enable desktop mode (opsional)", desk,
            "Opsional; pada sebagian ROM memberi bilah jendela bawaan sistem.")
        item("Izin tampil di atas aplikasi lain", ov, "Dibutuhkan untuk sidebar dan panel.",
            "Beri izin") { startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName"))) }
        item("Akses notifikasi (kontrol musik)", MusicBridge.enabled(this), "Opsional: dibutuhkan hanya agar Music Player bisa membaca & mengontrol sesi media yang sedang aktif.",
            "Buka Akses Notifikasi") { open(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS) }
        item("Restart setelah mengubah opsi", false, "Perubahan freeform biasanya baru berlaku setelah perangkat dihidupkan ulang.")

        box.row(Ui.button(this, "Uji: buka Pengaturan di jendela freeform") {
            val ok = WindowLauncher.launch(this, Intent(Settings.ACTION_SETTINGS), WindowLauncher.nextBounds(this, 0))
            Toast.makeText(this, if (ok) "Jika layar penuh, freeform belum aktif di ROM ini" else "Gagal membuka", Toast.LENGTH_LONG).show()
        }, 18)
        box.row(Ui.button(this, "Cek ulang") { render() })
    }
}
