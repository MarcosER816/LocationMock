package com.mockroute.app.mock

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.SystemClock
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.mockroute.app.MainActivity
import com.mockroute.app.R
import com.mockroute.app.sim.SimError
import com.mockroute.app.sim.SimStatus
import com.mockroute.app.sim.SimulationRepository
import com.mockroute.app.sim.SimulationState
import com.mockroute.app.sim.TrajectorySpec
import com.mockroute.core.Units
import com.mockroute.core.trajectory.KinematicState
import com.mockroute.core.trajectory.RepeatingTrajectory
import com.mockroute.core.trajectory.ReversedTrajectory
import com.mockroute.core.trajectory.Trajectory
import com.mockroute.app.data.Arrival
import com.mockroute.app.ui.I18n
import com.mockroute.app.ui.UiUnits
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.Locale

/**
 * Foreground service (type "location") that plays a [Trajectory] into the mock providers at 1 Hz.
 * Only ever started from a visible UI action via [start]. Pause keeps re-sending the current point
 * (at rest) so consumers don't see a stale fix; Stop removes all test providers.
 */
class MockLocationService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var tickJob: Job? = null
    private var injector: MockInjector? = null

    private var spec: TrajectorySpec? = null
    private var trajectory: Trajectory? = null
    /** Simulation time accumulated before the current run segment (seconds). */
    private var accumulatedSeconds = 0.0
    /** elapsedRealtime when the current run segment started; null while paused. */
    private var runningSinceMs: Long? = null
    private var lastState: KinematicState? = null
    /** Simulation time when it first got to the end; null until then. */
    private var arrivedAt: Double? = null
    /** The user's choice for the end of the way (it can change while running). */
    @Volatile private var arrival = Arrival.Stay

    override fun onCreate() {
        super.onCreate()
        scope.launch { (application as com.mockroute.app.MockRouteApp).settings.settings.collect { arrival = it.arrival } }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> {
                val newSpec = TrajectorySpec.readFrom(intent)
                if (newSpec == null) {
                    stopSimulation()
                } else if (goForeground(newSpec)) {
                    startSimulation(newSpec, intent.getBooleanExtra(EXTRA_USE_GMS, true), intent.getLongExtra(EXTRA_START_AT, 0))
                }
            }
            ACTION_PAUSE -> pause()
            ACTION_RESUME -> resume()
            ACTION_STOP -> stopSimulation()
            ACTION_SKIP -> skip()
            ACTION_GO_NOW -> goNow()
            else -> stopSimulation() // null intent = system restart; never resume on our own
        }
        return START_NOT_STICKY
    }

    /** Returns false (and stops) if Android refuses the foreground start, e.g. missing location permission. */
    private fun goForeground(spec: TrajectorySpec): Boolean {
        createChannel(this)
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION else 0
        return try {
            ServiceCompat.startForeground(this, NOTIFICATION_ID, buildNotification(spec, null, SimStatus.Running), type)
            true
        } catch (e: Exception) {
            Log.e(TAG, "startForeground refused", e)
            fail(SimError.Other("Android refused to start the location service (${e.javaClass.simpleName})"))
            false
        }
    }

    private fun startSimulation(newSpec: TrajectorySpec, useGms: Boolean, startAtMs: Long) {
        com.mockroute.app.sim.handControl.release()
        arrivedAt = null
        tickJob?.cancel()
        spec = newSpec
        trajectory = newSpec.build()
        // Stage 8: "Start from here" starts the global clock at that step.
        accumulatedSeconds = (newSpec as? TrajectorySpec.Timeline)?.startOffsetS ?: 0.0
        // "Leave at 08:30": the clock starts in the future; until then it stands at the start.
        runningSinceMs = SystemClock.elapsedRealtime() + (startAtMs - System.currentTimeMillis()).coerceIn(0, MAX_WAIT_MS)
        lastState = null
        lastReported = null
        tickJob = scope.launch {
            if (injector == null) {
                val inj = MockInjector(this@MockLocationService, useGms)
                try {
                    inj.start()
                    injector = inj
                } catch (e: SecurityException) {
                    Log.w(TAG, "Not selected as mock location app", e)
                    fail(SimError.NotMockApp)
                    return@launch
                } catch (e: Exception) {
                    Log.e(TAG, "Could not register test providers", e)
                    fail(SimError.Other(e.message ?: e.javaClass.simpleName))
                    return@launch
                }
            }
            // Stage 9: GPS noise for this run (settings read once at start; seed 0 = random).
            val ns = runCatching { (application as com.mockroute.app.MockRouteApp).settings.current().noise }.getOrNull()
            noise = if (ns != null && ns.enabled) com.mockroute.core.noise.GpsNoiseModel(ns, if (ns.seed != 0L) ns.seed else System.nanoTime()) else null
            com.mockroute.app.sim.NoiseDebug.clear()
            com.mockroute.app.sim.TickMonitor.reset()
            lastTickMs = 0
            tickCount = 0
            tickLoop()
        }
    }

    private var lastTickMs = 0L
    private var tickCount = 0
    private var wakeLock: android.os.PowerManager.WakeLock? = null
    private val playbackStore by lazy { com.mockroute.app.data.PlaybackStore(this) }

    /**
     * Keeps the CPU awake with the screen off, however long the trip is: each call holds it for [WAKE_LOCK_MS] more,
     * and the tick loop renews it every minute. Released on stop.
     */
    private fun holdWakeLock() {
        runCatching {
            val lock = wakeLock ?: getSystemService(android.os.PowerManager::class.java)
                .newWakeLock(android.os.PowerManager.PARTIAL_WAKE_LOCK, "MockRoute:simulation")
                .apply { setReferenceCounted(false) }
                .also { wakeLock = it }
            lock.acquire(WAKE_LOCK_MS)
        }
    }

    private fun releaseWakeLock() {
        runCatching { wakeLock?.takeIf { it.isHeld }?.release() }
        wakeLock = null
    }

    /** Tells the user how to re-select MockRoute when it was deselected as mock location app mid-run. */
    private fun notifyDeselected() {
        createChannel(this)
        val open = PendingIntent.getActivity(
            this, 9,
            Intent(android.provider.Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val n = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(getString(R.string.notif_deselected_title))
            .setContentText(getString(R.string.notif_deselected_text))
            .setStyle(NotificationCompat.BigTextStyle().bigText(getString(R.string.notif_deselected_text)))
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        runCatching { getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID + 1, n) }
    }

    private var noise: com.mockroute.core.noise.GpsNoiseModel? = null
    private var lastReported: KinematicState? = null

    private suspend fun CoroutineScope.tickLoop() {
        while (isActive) {
            repeatIfWanted()
            val traj = trajectory ?: return
            val t = simTimeSeconds()
            // Tick timing (throttling detection) and resume point for trips.
            val nowMs = SystemClock.elapsedRealtime()
            if (lastTickMs != 0L) com.mockroute.app.sim.TickMonitor.tick(nowMs - lastTickMs)
            lastTickMs = nowMs
            if (tickCount % 60 == 0) holdWakeLock()
            val saveNow = tickCount++ % 5 == 0
            (spec as? TrajectorySpec.Timeline)?.let { tl ->
                if (saveNow && traj === tl.trajectory) { // not while going back
                    if (traj.isFinished(t)) playbackStore.clear()
                    else playbackStore.save(com.mockroute.app.data.PlaybackStore.Saved(tl.name, t, tl.trajectory.durationSeconds, System.currentTimeMillis()))
                }
            }
            val state = if (runningSinceMs == null) {
                (lastState ?: traj.stateAt(t)).copy(speedMps = 0.0)
            } else {
                // Standing still, a phone keeps pointing where it last moved to (a pause step has no direction).
                traj.stateAt(t).let { s -> lastState?.takeIf { s.speedMps == 0.0 }?.let { s.copy(bearingDeg = it.bearingDeg) } ?: s }
            }
            // Noise: the error keeps evolving every tick (also while paused/stationary). A null fix = a missed fix:
            // nothing is injected this second.
            val model = noise
            val fix = model?.next(state, traj.environmentAt(t))
            val reported = if (model == null) state else fix?.state
            try {
                if (reported != null) {
                    if (fix != null) {
                        delay(20L + fix.timeOffsetMs) // tick jitter ±20 ms around a fixed 20 ms offset
                        com.mockroute.app.sim.NoiseDebug.add(com.mockroute.app.sim.NoiseDebug.Sample(state.position, reported.position, fix.multipath))
                    }
                    injector?.push(reported, fix)
                    lastReported = reported
                }
            } catch (e: SecurityException) {
                // Mock app selection revoked mid-run: stop cleanly and tell the user how to re-select it. The
                // resume point is kept, so the trip can continue afterwards.
                notifyDeselected()
                fail(SimError.NotMockApp)
                return
            } catch (e: IllegalArgumentException) {
                Log.w(TAG, "push failed", e)
            }
            lastState = state
            val status = if (runningSinceMs == null) SimStatus.Paused else SimStatus.Running
            val finished = traj.isFinished(t)
            val laps = traj as? RepeatingTrajectory
            SimulationRepository.update {
                SimulationState(
                    status = status,
                    spec = spec,
                    current = lastReported ?: state,
                    exact = state,
                    elapsedSeconds = laps?.inLap(t) ?: t,
                    finished = finished,
                    lap = laps?.lapAt(t) ?: if (traj is ReversedTrajectory) 1 else 0,
                    returning = laps?.isReturning(t) ?: (traj is ReversedTrajectory),
                    startsAtMs = waitingMs()?.let { System.currentTimeMillis() + it },
                )
            }
            notify(buildNotification(spec, state, status))
            if (finished && arrivedAt == null) {
                arrivedAt = t
                // Only right on arrival: switching to it later (Settings) shouldn't end what already stays there.
                if (arrival == Arrival.Stop) {
                    stopSimulation()
                    return
                }
            }
            // Align to whole seconds of wall-clock to keep a steady 1 Hz.
            delay(TICK_MS - (SystemClock.elapsedRealtime() % TICK_MS))
        }
    }

    private fun simTimeSeconds(): Double {
        val since = runningSinceMs ?: return accumulatedSeconds
        return accumulatedSeconds + ((SystemClock.elapsedRealtime() - since) / 1000.0).coerceAtLeast(0.0)
    }

    /** Time left until it sets off, or null if it already has. */
    private fun waitingMs(): Long? = runningSinceMs?.let { it - SystemClock.elapsedRealtime() }?.takeIf { it > 0 }

    private fun goNow() {
        if (trajectory == null) return stopSimulation()
        if (waitingMs() != null) runningSinceMs = SystemClock.elapsedRealtime()
    }

    /** "Go back and repeat": at the end the clock keeps running into the way back; switched off, the way under way is finished. */
    private fun repeatIfWanted() {
        val traj = trajectory ?: return
        val t = simTimeSeconds()
        if (traj is RepeatingTrajectory) {
            if (arrival == Arrival.Repeat || runningSinceMs == null) return
            // Not any more: this way ends like the others, at its end.
            val lap = traj.lapAt(t)
            trajectory = if (traj.isReturning(t)) ReversedTrajectory(traj.base) else traj.base
            accumulatedSeconds = traj.inLap(t)
            runningSinceMs = SystemClock.elapsedRealtime()
            arrivedAt = null
            Log.i(TAG, "Stops repeating after lap $lap")
        } else if (arrival == Arrival.Repeat && spec !is TrajectorySpec.Static && traj.isFinished(t) && runningSinceMs != null) {
            val base = (traj as? ReversedTrajectory)?.base
            val repeating = RepeatingTrajectory(base ?: traj)
            // It may have stayed at the end for a while: the way back starts now, not where it would have been by then.
            // (A trip started from a later step also goes back to its very start.)
            accumulatedSeconds = if (base != null) 2 * repeating.lapS else repeating.lapS
            runningSinceMs = SystemClock.elapsedRealtime()
            trajectory = repeating
            arrivedAt = null
        }
    }

    /** Timeline: jump to the start of the next segment (positions stay continuous: it starts where this one ends). */
    private fun skip() {
        if (waitingMs() != null) return goNow()
        val tl = trajectory as? com.mockroute.core.timeline.TimelineTrajectory ?: return
        val next = tl.nextStart(simTimeSeconds()) ?: return
        accumulatedSeconds = next
        if (runningSinceMs != null) runningSinceMs = SystemClock.elapsedRealtime()
    }

    private fun pause() {
        if (trajectory == null) return stopSimulation() // stale notification action, nothing running
        if (runningSinceMs == null || waitingMs() != null) return // nothing moves yet: Stop, or Go now
        accumulatedSeconds = simTimeSeconds()
        runningSinceMs = null
        SimulationRepository.update { it.copy(status = SimStatus.Paused) }
        notify(buildNotification(spec, lastState, SimStatus.Paused))
    }

    private fun resume() {
        if (trajectory == null) return stopSimulation()
        if (runningSinceMs != null) return
        runningSinceMs = SystemClock.elapsedRealtime()
        SimulationRepository.update { it.copy(status = SimStatus.Running) }
        notify(buildNotification(spec, lastState, SimStatus.Running))
    }

    private fun fail(error: SimError) {
        teardown()
        SimulationRepository.reportError(error)
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun stopSimulation() {
        playbackStore.clear() // a deliberate stop: nothing to resume
        teardown()
        SimulationRepository.update { SimulationState(error = it.error) }
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun teardown() {
        tickJob?.cancel()
        tickJob = null
        injector?.stop()
        injector = null
        trajectory = null
        spec = null
        lastState = null
        lastReported = null
        arrivedAt = null
        com.mockroute.app.sim.handControl.release()
        noise = null
        releaseWakeLock()
        runningSinceMs = null
    }

    /** Swiped away from Recents: stop cleanly so the phone isn't left with a frozen mock location. */
    override fun onTaskRemoved(rootIntent: Intent?) {
        Log.i(TAG, "Task removed — stopping simulation")
        stopSimulation()
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        teardown()
        StartupCleaner.clean(this, reason = "service destroyed")
        SimulationRepository.update { SimulationState(error = it.error) }
        scope.cancel()
        super.onDestroy()
    }

    // ---- notification ----------------------------------------------------------------------

    private fun notify(n: Notification) {
        runCatching { getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, n) }
    }

    private fun buildNotification(spec: TrajectorySpec?, state: KinematicState?, status: SimStatus): Notification {
        val traj = trajectory
        val laps = traj as? RepeatingTrajectory
        val timeline = traj as? com.mockroute.core.timeline.TimelineTrajectory
        val t = simTimeSeconds()
        val elapsedS = laps?.inLap(t) ?: t
        val durationS = laps?.lapS ?: traj?.durationSeconds
        val finished = traj?.isFinished(t) == true
        val waiting = waitingMs()
        val title = when {
            status == SimStatus.Paused -> I18n.tr("Paused")
            waiting != null -> I18n.f("Leaves at %s", com.mockroute.app.ui.clock((System.currentTimeMillis() + waiting) / 1000.0))
            finished && spec !is TrajectorySpec.Static -> I18n.tr("Arrived")
            traj is ReversedTrajectory || laps?.isReturning(t) == true -> I18n.tr("On the way back")
            laps != null -> I18n.tr("Once more")
            timeline != null -> "${spec?.label ?: I18n.tr("Trip")} · ${I18n.tr(timeline.labelAt(elapsedS))}"
            else -> I18n.tr(spec?.label ?: "Simulating")
        }
        val speed = UiUnits.speed(state?.speedMps ?: 0.0)
        val text = when {
            state == null -> I18n.tr("Starting…")
            waiting != null -> I18n.tr("Waiting at the start")
            finished -> I18n.tr("You stay here until you tap Stop.")
            durationS != null && durationS > 0 -> {
                val left = Units.formatDuration((durationS - elapsedS).coerceAtLeast(0.0))
                "$speed · ${(100 * elapsedS / durationS).toInt().coerceIn(0, 100)} % · ${I18n.f("%s left", left)}"
            }
            else -> String.format(Locale.US, "%s · %.5f, %.5f", speed, state.lat, state.lon)
        }
        val open = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val b = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("MockRoute · $title")
            .setContentText(text)
            .setContentIntent(open)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
        if (durationS != null && durationS > 0 && !finished && waiting == null) {
            b.setProgress(1000, (1000 * elapsedS / durationS).toInt().coerceIn(0, 1000), false)
        }
        if (waiting != null) {
            b.addAction(0, I18n.tr("Go now"), actionIntent(ACTION_GO_NOW, 5))
        } else if (status == SimStatus.Paused) {
            b.addAction(0, getString(R.string.notif_resume), actionIntent(ACTION_RESUME, 2))
        } else if (spec !is TrajectorySpec.Static && !finished) {
            b.addAction(0, getString(R.string.notif_pause), actionIntent(ACTION_PAUSE, 1))
        }
        if (waiting == null && timeline != null && timeline.nextStart(elapsedS) != null) b.addAction(0, getString(R.string.notif_next), actionIntent(ACTION_SKIP, 4))
        b.addAction(0, getString(R.string.notif_stop), actionIntent(ACTION_STOP, 3))
        return b.build()
    }

    private fun actionIntent(action: String, requestCode: Int): PendingIntent = PendingIntent.getService(
        this, requestCode,
        Intent(this, MockLocationService::class.java).setAction(action),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    companion object {
        private const val TAG = "MockLocationService"
        private const val CHANNEL_ID = "simulation"
        private const val NOTIFICATION_ID = 42
        private const val TICK_MS = 1000L
        private const val WAKE_LOCK_MS = 10L * 60 * 1000
        private const val ACTION_START = "com.mockroute.app.START"
        private const val ACTION_PAUSE = "com.mockroute.app.PAUSE"
        private const val ACTION_RESUME = "com.mockroute.app.RESUME"
        private const val ACTION_STOP = "com.mockroute.app.STOP"
        private const val ACTION_SKIP = "com.mockroute.app.SKIP"
        private const val ACTION_GO_NOW = "com.mockroute.app.GO_NOW"
        private const val EXTRA_USE_GMS = "use_gms"
        private const val EXTRA_START_AT = "start_at"
        private const val MAX_WAIT_MS = 7L * 24 * 3600 * 1000

        /** Call only from a visible UI action (foreground-service-from-background rules). */
        fun start(context: Context, spec: TrajectorySpec, useGms: Boolean, startAtMs: Long = 0) {
            val intent = spec.writeTo(Intent(context, MockLocationService::class.java).setAction(ACTION_START))
                .putExtra(EXTRA_USE_GMS, useGms)
                .putExtra(EXTRA_START_AT, startAtMs)
            try {
                ContextCompat.startForegroundService(context, intent)
            } catch (e: IllegalStateException) {
                // ForegroundServiceStartNotAllowedException (API 31+) if not started from a visible UI.
                SimulationRepository.reportError(SimError.Other("Start the simulation from the app screen"))
            }
        }

        fun pause(context: Context) = send(context, ACTION_PAUSE)
        fun skip(context: Context) = send(context, ACTION_SKIP)
        fun goNow(context: Context) = send(context, ACTION_GO_NOW)
        fun resume(context: Context) = send(context, ACTION_RESUME)
        fun stop(context: Context) {
            if (SimulationRepository.state.value.isActive) send(context, ACTION_STOP)
            else StartupCleaner.clean(context, reason = "stop while idle")
        }

        private fun send(context: Context, action: String) {
            context.startService(Intent(context, MockLocationService::class.java).setAction(action))
        }

        fun createChannel(context: Context) {
            val nm = context.getSystemService(NotificationManager::class.java)
            val channel = NotificationChannel(
                CHANNEL_ID,
                context.getString(R.string.notif_channel_name),
                NotificationManager.IMPORTANCE_LOW,
            ).apply { description = context.getString(R.string.notif_channel_desc) }
            nm.createNotificationChannel(channel)
        }
    }
}
