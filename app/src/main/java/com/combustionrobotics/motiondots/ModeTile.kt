package com.combustionrobotics.motiondots

import android.annotation.SuppressLint
import android.app.Activity
import android.app.AlertDialog
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.provider.Settings.canDrawOverlays
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService

/** The Quick Settings button, our version of Apple's Control Center button. */
class ModeTile : TileService() {
    override fun onStartListening() {
        val mode = Settings(this).mode
        qsTile?.apply {
            state = if (mode == Mode.OFF) Tile.STATE_INACTIVE else Tile.STATE_ACTIVE
            if (Build.VERSION.SDK_INT >= 29) subtitle = mode.label
            updateTile()
        }
    }

    @SuppressLint("StartActivityAndCollapseDeprecated")
    override fun onClick() {
        val intent = Intent(this, ModeActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (Build.VERSION.SDK_INT >= 34) {
            startActivityAndCollapse(PendingIntent.getActivity(this, 1, intent, PendingIntent.FLAG_IMMUTABLE))
        } else {
            @Suppress("DEPRECATION")
            startActivityAndCollapse(intent)
        }
    }

    companion object {
        fun update(context: Context) =
            requestListeningState(context, ComponentName(context, ModeTile::class.java))
    }
}

/** The small On / Automatic / Off menu that the Quick Settings button opens. */
class ModeActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (!canDrawOverlays(this)) {
            startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            finish()
            return
        }
        val modes = listOf(Mode.ON, Mode.AUTOMATIC, Mode.OFF)
        AlertDialog.Builder(this)
            .setTitle(R.string.app_name)
            .setSingleChoiceItems(
                modes.map { it.label }.toTypedArray(),
                modes.indexOf(Settings(this).mode),
            ) { dialog, i ->
                if (modes[i] == Mode.AUTOMATIC && !MainActivity.canDetectVehicle(this)) {
                    startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                } else {
                    OverlayService.apply(this, modes[i])
                }
                dialog.dismiss()
            }
            .setOnDismissListener { finish() }
            .show()
    }
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        OverlayService.apply(context, Settings(context).mode)
    }
}
