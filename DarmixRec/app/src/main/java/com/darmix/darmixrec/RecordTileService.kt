package com.darmix.darmixrec

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.content.Intent
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

object QuickRecord {
    const val ACTION = "com.darmix.darmixrec.action.QUICK_RECORD"
    private const val PREFS = "darmixrec_settings"
    private const val KEY_ADDED = "tileAdded"
    val pending = MutableStateFlow(false)
    val tileAdded = MutableStateFlow<Boolean?>(null)

    private fun component(context: Context) = ComponentName(context, RecordTileService::class.java)

    fun isAdded(context: Context): Boolean =
        tileAdded.value ?: context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_ADDED, false).also { tileAdded.value = it }

    fun setAdded(context: Context, added: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY_ADDED, added).apply()
        tileAdded.value = added
    }

    fun isEnabled(context: Context): Boolean =
        context.packageManager.getComponentEnabledSetting(component(context)) != PackageManager.COMPONENT_ENABLED_STATE_DISABLED

    fun setEnabled(context: Context, enabled: Boolean) {
        try {
            context.packageManager.setComponentEnabledSetting(
                component(context),
                if (enabled) PackageManager.COMPONENT_ENABLED_STATE_ENABLED else PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                PackageManager.DONT_KILL_APP,
            )
        } catch (_: Throwable) {
        }
        if (!enabled) setAdded(context, false)
    }
}

class RecordTileService : TileService() {
    private var scope: CoroutineScope? = null
    private var lastSubtitle: String? = null
    private var lastState = -1

    override fun onTileAdded() {
        super.onTileAdded()
        QuickRecord.setAdded(this, true)
    }

    override fun onTileRemoved() {
        QuickRecord.setAdded(this, false)
        super.onTileRemoved()
    }

    override fun onStartListening() {
        QuickRecord.setAdded(this, true)
        super.onStartListening()
        scope?.cancel()
        lastSubtitle = null
        lastState = -1
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate).also { s ->
            s.launch { RecorderState.state.collect { render(it) } }
        }
    }

    override fun onStopListening() {
        scope?.cancel()
        scope = null
        super.onStopListening()
    }

    override fun onDestroy() {
        scope?.cancel()
        scope = null
        super.onDestroy()
    }

    override fun onClick() {
        super.onClick()
        when (RecorderState.state.value) {
            is RecState.Countdown, is RecState.Recording -> {
                try {
                    startService(Intent(this, RecorderService::class.java).setAction(RecorderService.ACTION_STOP))
                } catch (_: Throwable) {
                }
            }
            is RecState.Saving -> Unit
            else -> if (isLocked) unlockAndRun { openRecorder() } else openRecorder()
        }
    }

    @SuppressLint("StartActivityAndCollapseDeprecated")
    private fun openRecorder() {
        val intent = Intent(this, MainActivity::class.java)
            .setAction(QuickRecord.ACTION)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        try {
            if (Build.VERSION.SDK_INT >= 34) {
                val pending = PendingIntent.getActivity(
                    this,
                    0,
                    intent,
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                )
                startActivityAndCollapse(pending)
            } else {
                @Suppress("DEPRECATION")
                startActivityAndCollapse(intent)
            }
        } catch (_: Throwable) {
            try {
                startActivity(intent)
            } catch (_: Throwable) {
            }
        }
    }

    private fun idleSubtitle(): String {
        val mode = getSharedPreferences("darmixrec_settings", Context.MODE_PRIVATE).getString("captureMode", CaptureMode.GIF.name)
        return if (mode == CaptureMode.VIDEO.name) "Grabar video" else "Grabar GIF"
    }

    private fun render(state: RecState) {
        val tile = qsTile ?: return
        val (tileState, subtitle) = when (state) {
            is RecState.Countdown -> Tile.STATE_ACTIVE to if (state.paused) "Cuenta en pausa" else "Empieza en ${state.secondsLeft} s"
            is RecState.Recording -> Tile.STATE_ACTIVE to (if (state.paused) "En pausa · " else "Detener · ") + clockText(state.elapsedMs)
            is RecState.Saving -> Tile.STATE_UNAVAILABLE to "Guardando"
            else -> Tile.STATE_INACTIVE to idleSubtitle()
        }
        if (tileState == lastState && subtitle == lastSubtitle) return
        lastState = tileState
        lastSubtitle = subtitle
        tile.state = tileState
        tile.label = "DarmixRec"
        if (Build.VERSION.SDK_INT >= 29) tile.subtitle = subtitle
        tile.contentDescription = "DarmixRec, $subtitle"
        tile.updateTile()
    }
}
