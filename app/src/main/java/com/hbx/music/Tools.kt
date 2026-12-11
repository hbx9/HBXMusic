package com.hbx.music

import android.app.Activity
import android.app.role.RoleManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Environment
import android.provider.Settings
import android.widget.Toast

/** Switches the launcher icon between "HBX Musix" and "Calculator". */
object Disguise {
    private const val CALC = "com.hbx.music.CalcAlias"
    private const val MUSIC = "com.hbx.music.MusicAlias"

    fun isCalc(c: Context): Boolean =
        c.packageManager.getComponentEnabledSetting(ComponentName(c, CALC)) ==
            PackageManager.COMPONENT_ENABLED_STATE_ENABLED

    fun set(c: Context, calc: Boolean) {
        val pm = c.packageManager
        val calcC = ComponentName(c, CALC)
        val musicC = ComponentName(c, MUSIC)
        pm.setComponentEnabledSetting(
            if (calc) calcC else musicC,
            PackageManager.COMPONENT_ENABLED_STATE_ENABLED, PackageManager.DONT_KILL_APP
        )
        pm.setComponentEnabledSetting(
            if (calc) musicC else calcC,
            PackageManager.COMPONENT_ENABLED_STATE_DISABLED, PackageManager.DONT_KILL_APP
        )
    }
}

/** Opens the system "make default home app" prompt. */
@Suppress("DEPRECATION")
fun Activity.askDefaultLauncher() {
    try {
        val rm = getSystemService(RoleManager::class.java)
        if (rm != null && rm.isRoleAvailable(RoleManager.ROLE_HOME)) {
            if (rm.isRoleHeld(RoleManager.ROLE_HOME)) {
                Toast.makeText(this, "HBX Launcher already default", Toast.LENGTH_SHORT).show()
            } else {
                startActivityForResult(rm.createRequestRoleIntent(RoleManager.ROLE_HOME), 77)
            }
            return
        }
    } catch (e: Exception) { }
    try {
        startActivity(Intent(Settings.ACTION_HOME_SETTINGS))
    } catch (e: Exception) {
        Toast.makeText(this, "Settings > Apps > Default apps > Home app e HBX Launcher select koro", Toast.LENGTH_LONG).show()
    }
}

/** True when the app may read/write/delete files anywhere on shared storage. */
fun hasAllFiles(c: Context): Boolean =
    if (Build.VERSION.SDK_INT >= 30) Environment.isExternalStorageManager()
    else c.checkSelfPermission(android.Manifest.permission.WRITE_EXTERNAL_STORAGE) ==
        PackageManager.PERMISSION_GRANTED
