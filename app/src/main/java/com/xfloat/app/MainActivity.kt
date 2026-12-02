package com.xfloat.app

import android.app.Activity
import android.app.AlertDialog
import android.app.role.RoleManager
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import com.xfloat.app.Ui.row

class MainActivity : Activity() {
    private lateinit var prefs: Prefs
    private lateinit var status: TextView
    private lateinit var sideBtn: TextView

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        prefs = Prefs(this); Skin.load(prefs)
        val box = Ui.screen(this)
        box.row(Ui.text(this, "X-FLOAT", 30f, bold = true), 0)
        box.row(Ui.text(this, "Smart Launcher · Widget Studio · Floating Window", 13f, Skin.sub), 2)
        status = Ui.text(this, "", 13f).apply { setPadding(dp(16), dp(14), dp(16), dp(14)); background = Ui.card(this@MainActivity, 20) }
        box.row(status, 16)

        Ui.section(box, "Smart Launcher")
        box.row(Ui.button(this, "Jadikan X-FLOAT launcher Home (pilihan Anda)", true) { setHome() })
        box.row(Ui.button(this, "Buka Home X-FLOAT (pratinjau)") { startActivity(Intent(this, LauncherActivity::class.java)) })
        box.row(Ui.button(this, "Theme Studio & pengaturan") { startActivity(Intent(this, SettingsActivity::class.java)) })
        box.row(Ui.button(this, "Widget Studio") {
            Ui.menu(this, "Pilih widget", WidgetFactory.kinds.map { (k, n) -> n to { startActivity(Intent(this, WidgetStudioActivity::class.java).putExtra("kind", k)) } })
        })
        box.row(Ui.button(this, "Kembali ke launcher sebelumnya") {
            try { startActivity(Intent(Settings.ACTION_HOME_SETTINGS)) } catch (e: Exception) { startActivity(Intent(Settings.ACTION_SETTINGS)) }
        })

        Ui.section(box, "Floating window & pop-up")
        box.row(Ui.button(this, "1 · Beri izin overlay") {
            startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
        })
        box.row(Ui.button(this, "2 · Mulai Smart Edge Sidebar") { startSvc(FloatingService.ACTION_SIDEBAR, null) })
        box.row(Ui.button(this, "Panel jendela aplikasi baru") { startSvc(FloatingService.ACTION_PANEL, null) })
        box.row(Ui.button(this, "Pop-up: Kalkulator") { startSvc(FloatingService.ACTION_TOOL, "calc") })
        box.row(Ui.button(this, "Pop-up: Catatan") { startSvc(FloatingService.ACTION_TOOL, "notes") })
        box.row(Ui.button(this, "Pop-up: Jam") { startSvc(FloatingService.ACTION_TOOL, "clock") })
        box.row(Ui.button(this, "Pop-up: Music Player") { startSvc(FloatingService.ACTION_TOOL, "music") })
        box.row(Ui.button(this, "Izin Akses Notifikasi (kontrol musik)") {
            try { startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) } catch (e: Exception) { toast("Tidak bisa membuka pengaturan") }
        })
        box.row(Ui.button(this, "Pilih aplikasi favorit sidebar/panel") { pickFavorites() })
        sideBtn = Ui.button(this, "") {
            prefs.sidebarRight = !prefs.sidebarRight; refresh(); toast("Mulai ulang sidebar agar berlaku")
        }
        box.row(sideBtn)
        box.row(Ui.button(this, "Hentikan semua floating") {
            startService(Intent(this, FloatingService::class.java).setAction(FloatingService.ACTION_STOP))
        })

        Ui.section(box, "Kompatibilitas")
        box.row(Ui.button(this, "Developer Options Assistant & pemeriksa") { startActivity(Intent(this, DevOptionsActivity::class.java)) })
    }

    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_SHORT).show()

    override fun onResume() { super.onResume(); refresh() }

    private fun refresh() {
        val ov = Settings.canDrawOverlays(this)
        val ff = WindowLauncher.freeformSupported(this)
        val mu = MusicBridge.enabled(this)
        status.text = "Izin overlay: ${if (ov) "aktif" else "belum"}\n" +
            "Freeform window: ${if (ff) "didukung/aktif (jendela asli)" else "belum aktif (fallback: aplikasi dibuka biasa)"}\n" +
            "Akses notifikasi (musik): ${if (mu) "aktif" else "belum"}\n" +
            "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})"
        sideBtn.text = "Posisi sidebar: ${if (prefs.sidebarRight) "Kanan" else "Kiri"} (ketuk untuk ganti)"
    }

    private fun startSvc(action: String, tool: String?) {
        if (!Settings.canDrawOverlays(this)) {
            toast("Beri izin overlay dulu")
            startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
            return
        }
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != 0)
            requestPermissions(arrayOf(android.Manifest.permission.POST_NOTIFICATIONS), 1)
        startForegroundService(Intent(this, FloatingService::class.java).setAction(action).putExtra("tool", tool))
    }

    private fun pickFavorites() {
        val all = Apps.list(this)
        val cur = (prefs.floatApps ?: Apps.defaultFavorites(this)).toMutableSet()
        val checked = BooleanArray(all.size) { all[it].pkg in cur }
        AlertDialog.Builder(this).setTitle("Aplikasi favorit")
            .setMultiChoiceItems(all.map { it.label }.toTypedArray(), checked) { _, i, on -> if (on) cur.add(all[i].pkg) else cur.remove(all[i].pkg) }
            .setPositiveButton("Simpan") { _, _ -> prefs.floatApps = cur.toList() }
            .setNegativeButton("Batal", null).show()
    }

    /** Only asks; the user confirms in the system dialog. Nothing is switched automatically. */
    private fun setHome() {
        try {
            if (Build.VERSION.SDK_INT >= 29) {
                val rm = getSystemService(RoleManager::class.java)
                if (rm.isRoleAvailable(RoleManager.ROLE_HOME)) {
                    if (rm.isRoleHeld(RoleManager.ROLE_HOME)) toast("X-FLOAT sudah menjadi Home")
                    else startActivityForResult(rm.createRequestRoleIntent(RoleManager.ROLE_HOME), 7)
                    return
                }
            }
            startActivity(Intent(Settings.ACTION_HOME_SETTINGS))
        } catch (e: Exception) { startActivity(Intent(Settings.ACTION_SETTINGS)) }
    }
}
