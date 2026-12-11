package com.hbx.music

/**
 * The hidden space. Opens after the PIN is typed in the calculator and looks like the launcher
 * screen: wallpaper, search, tiles for Gallery / Files / Videos / Music / Browser / Trash ...
 */
class HiddenHomeActivity : LauncherActivity() {
    override val vaultMode: Boolean = true
}
