package com.eastonseidel.joyncon.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import com.eastonseidel.joyncon.MainActivity
import com.eastonseidel.joyncon.R
import com.eastonseidel.joyncon.data.AppPrefs
import com.eastonseidel.joyncon.data.MappingJson
import com.eastonseidel.joyncon.data.RemapRepository
import com.eastonseidel.joyncon.engine.Engine
import com.eastonseidel.joyncon.engine.EngineKind
import com.eastonseidel.joyncon.shizuku.ShizukuHelper
import com.eastonseidel.joyncon.shizuku.ShizukuState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Always-on foreground service with a persistent notification. It exists so Android (and Samsung's
 * app sleeping) doesn't kill JoynCon while a game is open:
 *  - started when the app opens, after a reboot and after an update (while "Keep running" is on);
 *  - START_STICKY, so Android brings it back if it does kill it;
 *  - a 5 s watchdog restarts the merge (root daemon or Shizuku bridge) if it died.
 * It merges whenever Connect is on and both Joy-Cons are there; with only one Joy-Con nothing is
 * grabbed and it works as a normal single controller.
 */
class MergeForegroundService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private lateinit var remapRepository: RemapRepository
    private val mergeLock = Mutex()
    @Volatile private var quitting = false

    override fun onCreate() {
        super.onCreate()
        _running.value = true
        remapRepository = RemapRepository(applicationContext)
        startInForeground()

        scope.launch(Dispatchers.IO) {
            Engine.resolve()
            // Ask the engine to whitelist us from Doze / background limits (root or shell can).
            Engine.keepAlive()?.let { Log.i(TAG, "keepAlive:\n$it") }
        }
        scope.launch {
            ShizukuHelper.state.collect { state ->
                if (state == ShizukuState.READY && Engine.kind.value == EngineKind.SHIZUKU) Engine.bind(applicationContext)
            }
        }
        scope.launch {
            Engine.status.map { it.bound }.distinctUntilChanged().collect { bound -> if (bound) apply() }
        }
        scope.launch {
            combine(ConnectionState.state, AppPrefs.mergeEnabled) { c, m -> Triple(c.leftSeen, c.rightSeen, m) }
                .distinctUntilChanged()
                .collect { apply() }
        }
        scope.launch {
            Engine.status.map { it.uinputActive }.distinctUntilChanged().collect { updateNotification() }
        }
        scope.launch { Engine.kind.collect { updateNotification() } }
        // Watchdog: whatever killed the merge (Shizuku restarted, daemon killed, phone froze us), bring it back.
        scope.launch {
            while (true) {
                delay(5_000)
                val c = ConnectionState.state.value
                if (!AppPrefs.mergeEnabled.value || !c.leftSeen || !c.rightSeen) continue
                if (Engine.kind.value == EngineKind.SHIZUKU && ShizukuHelper.state.value == ShizukuState.READY && !Engine.isBound) {
                    Engine.bind(applicationContext)
                }
                if (!Engine.status.value.uinputActive) startMerge()
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_CONNECT -> AppPrefs.setMergeEnabled(true)
            ACTION_DISCONNECT -> {
                AppPrefs.setMergeEnabled(false)
                scope.launch { stopMerge() }
            }
            ACTION_QUIT -> {
                quitting = true
                AppPrefs.setMergeEnabled(false)
                scope.launch {
                    stopMerge()
                    stopForeground(STOP_FOREGROUND_REMOVE)
                    stopSelf()
                }
                return START_NOT_STICKY
            }
        }
        updateNotification()
        return START_STICKY
    }

    override fun onDestroy() {
        _running.value = false
        // The root daemon / Shizuku bridge are separate processes: if Android killed only us, they keep
        // merging and we re-attach when we come back.
        scope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun apply() {
        updateNotification()
        val c = ConnectionState.state.value
        if (AppPrefs.mergeEnabled.value && c.leftSeen && c.rightSeen) {
            scope.launch { startMerge() }
        } else if (Engine.status.value.uinputActive || Engine.status.value.left.grabbed || Engine.status.value.right.grabbed) {
            // Only one Joy-Con (or Disconnect): release everything so it works as a normal controller.
            scope.launch { stopMerge() }
        }
    }

    private suspend fun startMerge() = mergeLock.withLock {
        if (quitting) return@withLock
        val config = remapRepository.configFlow.first()
        val ok = kotlinx.coroutines.withContext(Dispatchers.IO) { Engine.startMerge(MappingJson.encode(config)) }
        Log.i(TAG, "startMerge(${Engine.label}) -> $ok")
        updateNotification()
    }

    private suspend fun stopMerge() = mergeLock.withLock {
        kotlinx.coroutines.withContext(Dispatchers.IO) { Engine.stopMerge() }
        updateNotification()
    }

    private fun startInForeground() {
        val n = buildNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(NOTIFICATION_ID, n, android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(NOTIFICATION_ID, n)
        }
    }

    private fun action(action: String, requestCode: Int): PendingIntent = PendingIntent.getService(
        this, requestCode, Intent(this, MergeForegroundService::class.java).setAction(action),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private fun buildNotification(): Notification {
        val channelId = "joyncon_status"
        val nm = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            nm.createNotificationChannel(
                NotificationChannel(channelId, getString(R.string.notification_channel_name), NotificationManager.IMPORTANCE_LOW).apply {
                    setShowBadge(false)
                }
            )
        }
        val openAppIntent = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val c = ConnectionState.state.value
        val s = Engine.status.value
        val wanted = AppPrefs.mergeEnabled.value
        val title = when {
            s.uinputActive -> "Joy-Cons merged"
            wanted -> "JoynCon is waiting to merge"
            else -> "JoynCon is running"
        }
        val joycons = when {
            c.leftSeen && c.rightSeen -> "Both Joy-Cons connected"
            c.leftSeen -> "Only Joy-Con (L) connected"
            c.rightSeen -> "Only Joy-Con (R) connected"
            else -> "No Joy-Cons connected"
        }
        val text = "$joycons · ${Engine.label}" + if (!wanted) " · tap Connect to merge" else ""
        return NotificationCompat.Builder(this, channelId)
            .setContentTitle(title)
            .setContentText(text)
            .setSmallIcon(android.R.drawable.stat_sys_data_bluetooth)
            .setContentIntent(openAppIntent)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .addAction(
                0,
                if (wanted) "Disconnect" else "Connect",
                action(if (wanted) ACTION_DISCONNECT else ACTION_CONNECT, 1),
            )
            .addAction(0, "Quit", action(ACTION_QUIT, 2))
            .build()
    }

    private fun updateNotification() {
        if (quitting) return
        runCatching { getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, buildNotification()) }
    }

    companion object {
        private const val TAG = "MergeService"
        private const val NOTIFICATION_ID = 1
        const val ACTION_CONNECT = "com.eastonseidel.joyncon.CONNECT"
        const val ACTION_DISCONNECT = "com.eastonseidel.joyncon.DISCONNECT"
        const val ACTION_QUIT = "com.eastonseidel.joyncon.QUIT"

        private val _running = MutableStateFlow(false)
        /** True while the service (and its notification) is up. */
        val running: StateFlow<Boolean> = _running

        /** Starts the service if it isn't running. Safe to call from anywhere; Android may refuse from the background. */
        fun ensureRunning(context: Context): Boolean = runCatching {
            context.startForegroundService(Intent(context, MergeForegroundService::class.java))
            true
        }.getOrElse {
            Log.w(TAG, "couldn't start the service: ${it.message}")
            false
        }
    }
}
