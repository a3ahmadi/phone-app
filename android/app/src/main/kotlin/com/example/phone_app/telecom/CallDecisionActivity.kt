package com.example.phone_app.telecom

import android.app.Activity
import android.app.NotificationManager
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.Ringtone
import android.media.RingtoneManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.view.WindowManager
import android.widget.Button
import android.widget.ProgressBar
import android.widget.TextView
import com.example.phone_app.R

/**
 * The "answer this call?" screen that appears before the phone rings.
 *
 * It is a plain platform Activity on purpose: it must be fully interactive within the
 * screening window (5 seconds total), so starting a Flutter engine here would be too slow.
 * It plays the default ringtone and vibrates so the 5 seconds feel like an actual ring,
 * then hands the accept/decline decision back to the screening service.
 */
class CallDecisionActivity : Activity() {
    private val handler = Handler(Looper.getMainLooper())
    private var session: CallDecisionBridge.Session? = null
    private var ringtone: Ringtone? = null
    private var vibrator: Vibrator? = null
    private var closed = false
    private var totalWindowMs = DEFAULT_WINDOW_MS

    private lateinit var countdown: TextView
    private lateinit var progress: ProgressBar

    private val ticker = object : Runnable {
        override fun run() {
            val current = session ?: return close()
            if (current.decision.isDone) return close()
            val remaining = current.remainingMs()
            if (remaining <= 0L) return close()
            val fraction = (remaining * 1000 / totalWindowMs.coerceAtLeast(1L)).toInt()
            progress.progress = fraction.coerceIn(0, 1000)
            countdown.text = persianDigits(((remaining + 999) / 1000).toInt())
            handler.postDelayed(this, 60L)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val current = CallDecisionBridge.current()
        if (current == null || current.decision.isDone) {
            finish()
            return
        }
        session = current
        totalWindowMs = intent.getLongExtra(EXTRA_WINDOW_MS, DEFAULT_WINDOW_MS)
            .coerceIn(MIN_WINDOW_MS, MAX_WINDOW_MS)
        showOverLockScreen()
        setContentView(R.layout.activity_call_decision)

        countdown = findViewById(R.id.decision_countdown)
        progress = findViewById(R.id.decision_progress)

        val caller = findViewById<TextView>(R.id.decision_caller)
        val number = intent.getStringExtra(EXTRA_NUMBER) ?: current.number
        caller.text = number?.takeIf { it.isNotBlank() }
            ?: getString(R.string.decision_unknown_caller)

        findViewById<Button>(R.id.decision_decline).setOnClickListener { decide(false) }
        findViewById<Button>(R.id.decision_accept).setOnClickListener { decide(true) }

        startEffects()
        handler.post(ticker)
    }

    override fun onResume() {
        super.onResume()
        // Only now can we claim the user is able to see the prompt. The service uses this
        // flag to decide between "user ignored it" (block) and "prompt never appeared" (allow).
        session?.promptShown = true
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        stopEffects()
        super.onDestroy()
    }

    private fun decide(accept: Boolean) {
        session?.decide(accept)
        close()
    }

    private fun close() {
        if (closed) return
        closed = true
        handler.removeCallbacksAndMessages(null)
        stopEffects()
        if (!isFinishing) finish()
    }

    private fun showOverLockScreen() {
        if (Build.VERSION.SDK_INT >= 27) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                    WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON or
                    WindowManager.LayoutParams.FLAG_DISMISS_KEYGUARD,
            )
        }
    }

    private fun startEffects() {
        // Respect the phone's sound settings: no ringtone in silent mode and no ringtone while
        // Do Not Disturb is suppressing alerts. Otherwise the prompt would be louder than the
        // call it is asking about.
        val audio = getSystemService(AudioManager::class.java)
        val ringerMode = audio?.ringerMode ?: AudioManager.RINGER_MODE_NORMAL
        val dndSuppressing = getSystemService(NotificationManager::class.java)
            ?.currentInterruptionFilter == NotificationManager.INTERRUPTION_FILTER_NONE

        if (ringerMode == AudioManager.RINGER_MODE_NORMAL && !dndSuppressing) {
            runCatching {
                val uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
                ringtone = RingtoneManager.getRingtone(this, uri)?.apply {
                    audioAttributes = AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_NOTIFICATION_RINGTONE)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                    play()
                }
            }
        }
        if (ringerMode == AudioManager.RINGER_MODE_SILENT) return
        runCatching {
            val pattern = longArrayOf(0, 700, 400, 700, 400, 700)
            if (Build.VERSION.SDK_INT >= 31) {
                val manager = getSystemService(VibratorManager::class.java)
                manager?.defaultVibrator?.let { device ->
                    device.vibrate(VibrationEffect.createWaveform(pattern, 0))
                    vibrator = device
                }
            } else {
                @Suppress("DEPRECATION")
                val device = getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator ?: return@runCatching
                if (Build.VERSION.SDK_INT >= 26) {
                    device.vibrate(VibrationEffect.createWaveform(pattern, 0))
                } else {
                    @Suppress("DEPRECATION")
                    device.vibrate(pattern, 0)
                }
                vibrator = device
            }
        }
    }

    private fun stopEffects() {
        runCatching { ringtone?.stop() }
        ringtone = null
        runCatching { vibrator?.cancel() }
        vibrator = null
    }

    private fun persianDigits(value: Int): String = value.toString().map { digit ->
        if (digit in '0'..'9') ('۰'.code + (digit - '0')).toChar() else digit
    }.joinToString("")

    companion object {
        const val EXTRA_NUMBER = "com.example.phone_app.extra.DECISION_NUMBER"
        const val EXTRA_WINDOW_MS = "com.example.phone_app.extra.DECISION_WINDOW_MS"

        private const val DEFAULT_WINDOW_MS = 4300L
        private const val MIN_WINDOW_MS = 800L
        private const val MAX_WINDOW_MS = 5000L
    }
}