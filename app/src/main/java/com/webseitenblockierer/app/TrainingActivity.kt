package com.webseitenblockierer.app

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.graphics.Color
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import java.util.Locale

/**
 * Start screen of the app — nur10 inside the blocker: count exercise reps
 * (squats, pull-ups and back extensions via the accelerometer, push-ups by
 * tapping). Every rep earns one second of credit for a blocked website.
 */
class TrainingActivity : AppCompatActivity(), SensorEventListener {

    companion object {
        private const val PREFS = "nur10_einstellungen"
        private const val KEY_EXERCISE = "uebung"
        private const val KEY_PICTURES = "bilderansicht"
        private const val KEY_VIEW = "ansicht"
        private const val KEY_LOGGING = "bewegungen_aufzeichnen"
        private const val KEY_RECORD = "spielrekord_"

        private const val VIEW_NUMBER = 0
        private const val VIEW_PICTURES = 1
        private const val VIEW_GAME = 2
        private const val KEY_SOUND = "tonmodus"
        private const val KEY_PIECE = "stueck"
        private const val KEY_RH_SMALL = "rueckenheber_klein"
        private const val KEY_RH_CURVE = "rueckenheber_kurve"

        private const val SOUND_OFF = "aus"
        private const val SOUND_PIECE = "stueck"
        private const val SOUND_MUSIC = "lieder"
        private val SOUND_MODES =
            listOf(SOUND_OFF, SOUND_PIECE, SOUND_MUSIC)
        /** Piece key while there is no own melody yet. */
        private const val NO_PIECE = "none"

        // Back extensions: thresholds around a slowly tracked resting position.
        private const val RH_DELTA_NORMAL = 2.0f
        private const val RH_DELTA_SMALL = 0.7f
        private const val RH_SMOOTH_TAU = 0.06f   // s, removes sensor jitter
        private const val RH_BASELINE_TAU = 5f    // s, follows the resting position
        // Squats/pull-ups: light smoothing against sensor jitter (tuned on recordings).
        private const val SMOOTH_TAU = 0.04f
        // Squats/pull-ups count the acceleration along the true vertical (from the
        // gravity sensor), so holding the phone tilted does not break counting.
        // Thresholds: g ± delta. Squats ±1.6 tuned on recordings (old fixed axis
        // 8/12 ≈ ±2 missed shallow squats); pull-ups keep ±2.
        private const val G = 9.81f
        private const val SQUAT_DELTA = 1.6f
        private const val PULLUP_DELTA = 2.0f
        // Game steering by sideways tilt (gravity across the screen, m/s²):
        // below the dead zone nothing happens, at "full" it is maximal. Recorded:
        // squats tilt sideways up to ~3.8 by themselves (jumps), back extensions
        // up to ~1; deliberate tilting reaches 4–8.
        private const val STEER_DEAD_SQUAT = 3.5f
        private const val STEER_FULL_SQUAT = 7f
        private const val STEER_DEAD_RH = 1.5f
        private const val STEER_FULL_RH = 4.5f
        // Back-extension game: tilt range follows the recent movement.
        private const val TILT_ENVELOPE_TAU = 4f  // s
        private const val TILT_MIN_RANGE = 0.8f   // m/s² of gravity, ~5°
        private const val KEY_RH_INVERT = "rueckenheber_spiel_umgekehrt"
        // Squat game: real jumps, detected as free fall (tuned on recordings).
        private const val JUMP_SMOOTH_TAU = 0.04f
        private const val JUMP_FREE_FALL = 3.5f   // m/s²
        private const val JUMP_LANDED = 6f
        private const val JUMP_MIN_FLIGHT = 0.12f // s
    }

    private lateinit var credit: CreditStore
    private lateinit var stats: ExerciseStats
    private lateinit var images: ImageStore
    private lateinit var songs: SongStore
    private lateinit var music: MusicPlayer
    private lateinit var melodies: MelodyStore
    private val synth = SynthPlayer()
    private val logger by lazy { MotionLogger(this) }
    private val prefs by lazy { getSharedPreferences(PREFS, Context.MODE_PRIVATE) }

    private lateinit var sensorManager: SensorManager
    private var accelerometer: Sensor? = null
    private val handler = Handler(Looper.getMainLooper())

    // Settings
    private var exercise = Exercise.KNIEBEUGEN
    private var viewMode = VIEW_NUMBER
    private var logging = false
    private var sound = SOUND_OFF
    private var piece = NO_PIECE
    private var rhSmall = false
    private var rhCurve = false
    private var rhInvert = false

    // Session state
    private var active = false
    private var count = 0
    private var startedAt = 0L
    private var counter: RepCounter? = null
    private var pieceNotes: List<Note> = emptyList()
    private var smoothed = Float.NaN
    private var baseline = Float.NaN
    private var lastSampleNanos = 0L
    // Range of the counting axis since the last rep: how strong the movement was.
    private var repMin = Float.MAX_VALUE
    private var repMax = -Float.MAX_VALUE
    private var lastRepAt = 0L
    // Back-extension game: envelope of the forward/back tilt (gravity z).
    private var tiltLow = Float.NaN
    private var tiltHigh = Float.NaN
    private var lastTiltNanos = 0L
    private var jumpMag = Float.NaN
    private val gravity = FloatArray(3)
    private var hasGravity = false
    private var airborneSince = 0L

    // Setup views
    private lateinit var setupRoot: View
    private lateinit var creditLabel: TextView
    private lateinit var startButton: LinearLayout
    private lateinit var startIcon: ImageView
    private lateinit var startLabel: TextView
    private lateinit var pieceSpinner: Spinner
    private var pieceKeys: List<String> = emptyList()
    private lateinit var loggingSpinner: Spinner
    private lateinit var manageImagesButton: Button
    private lateinit var manageSongsButton: Button

    // Active views
    private lateinit var activeRoot: FrameLayout
    private lateinit var backgroundImage: ImageView
    private lateinit var graph: SensorGraphView
    private lateinit var gameHolder: FrameLayout
    private var game: GameView? = null
    private lateinit var countText: TextView
    private lateinit var timerText: TextView
    private lateinit var activeCredit: TextView
    private lateinit var rhControls: LinearLayout
    private lateinit var rhSmallButton: Button
    private lateinit var rhCurveButton: Button
    private lateinit var rhInvertButton: Button

    private val timerTick = object : Runnable {
        override fun run() {
            if (!active) return
            val elapsed = (SystemClock.elapsedRealtime() - startedAt) / 1000
            timerText.text = String.format(Locale.US, "%02d:%02d", elapsed / 60, elapsed % 60)
            handler.postDelayed(this, 1000L)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        credit = CreditStore(this)
        stats = ExerciseStats(this)
        images = ImageStore(this)
        songs = SongStore(this)
        music = MusicPlayer(this, songs)
        melodies = MelodyStore(this)
        sensorManager = getSystemService(Context.SENSOR_SERVICE) as SensorManager
        accelerometer = sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)

        exercise = Exercise.fromKey(prefs.getString(KEY_EXERCISE, null))
        viewMode = prefs.getInt(
            KEY_VIEW, if (prefs.getBoolean(KEY_PICTURES, false)) VIEW_PICTURES else VIEW_NUMBER
        ).coerceIn(VIEW_NUMBER, VIEW_GAME)
        logging = prefs.getBoolean(KEY_LOGGING, false)
        sound = prefs.getString(KEY_SOUND, null)?.takeIf { it in SOUND_MODES } ?: SOUND_OFF
        piece = prefs.getString(KEY_PIECE, NO_PIECE) ?: NO_PIECE
        rhSmall = prefs.getBoolean(KEY_RH_SMALL, false)
        rhCurve = prefs.getBoolean(KEY_RH_CURVE, false)
        rhInvert = prefs.getBoolean(KEY_RH_INVERT, false)

        setupRoot = buildSetupView()
        activeRoot = buildActiveView()
        val root = FrameLayout(this).apply {
            setBackgroundColor(Ui.BACKGROUND)
            addView(setupRoot)
            addView(activeRoot)
        }
        setContentView(root)
        showSetup()

        ReminderScheduler.schedule(this)
        askForNotifications()

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (active) stopSession() else finish()
            }
        })
    }

    /** Android 13+: the 9:00 reminder needs the notification permission. */
    private fun askForNotifications() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
        }
    }

    override fun onResume() {
        super.onResume()
        if (active) registerSensor()
        if (!active) {
            // Songs or melodies may have been changed on their own screens.
            music.release()
            renderPieces()
        }
        refreshCredit()
    }

    override fun onPause() {
        super.onPause()
        sensorManager.unregisterListener(this)
        music.pause()
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        logger.stop()
        music.release()
        super.onDestroy()
    }

    // =====================================================================
    // Setup screen
    // =====================================================================

    private fun buildSetupView(): View {
        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(20), dp(16), dp(20), dp(24))
        }

        // Top row: credit and the way to the website blocker.
        val top = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, dp(16))
        }
        creditLabel = TextView(this).apply {
            setTextColor(Ui.TEXT_DIM)
            textSize = 15f
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        top.addView(creditLabel)
        top.addView(TextView(this).apply {
            text = getString(R.string.blocker_link)
            setTextColor(Ui.ACCENT)
            textSize = 15f
            setPadding(dp(8), dp(8), 0, dp(8))
            setOnClickListener {
                startActivity(Intent(this@TrainingActivity, MainActivity::class.java))
            }
        })
        column.addView(top, ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ))

        // Big start button with the exercise picture, as in nur10.
        startIcon = ImageView(this).apply {
            scaleType = ImageView.ScaleType.FIT_CENTER
            layoutParams = LinearLayout.LayoutParams(dp(170), dp(170))
        }
        startLabel = TextView(this).apply {
            setTextColor(Color.BLACK)
            textSize = 20f
            gravity = Gravity.CENTER
        }
        startButton = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(16), dp(16), dp(16), dp(16))
            layoutParams = LinearLayout.LayoutParams(dp(240), dp(240))
            isClickable = true
            addView(startIcon)
            addView(startLabel)
            setOnClickListener { startSession() }
        }
        column.addView(startButton)

        // Slider to switch between the four exercises, as in nur10.
        column.addView(SeekBar(this).apply {
            max = Exercise.values().size - 1
            progress = exercise.ordinal
            layoutParams = LinearLayout.LayoutParams(dp(260), ViewGroup.LayoutParams.WRAP_CONTENT)
                .apply { topMargin = dp(20); bottomMargin = dp(12) }
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(bar: SeekBar?, value: Int, fromUser: Boolean) {
                    exercise = Exercise.values()[value]
                    prefs.edit().putString(KEY_EXERCISE, exercise.key).apply()
                    renderExercise()
                }

                override fun onStartTrackingTouch(bar: SeekBar?) {}
                override fun onStopTrackingTouch(bar: SeekBar?) {}
            })
        })

        // View dropdown: number / pictures / game; "Bilder verwalten…" as a
        // button below it, only while "Bilder" is chosen.
        column.addView(dropdownRow(
            getString(R.string.view_label),
            listOf(getString(R.string.view_number), getString(R.string.view_pictures),
                getString(R.string.view_game)),
            viewMode
        ) { pos ->
            viewMode = pos
            prefs.edit().putInt(KEY_VIEW, viewMode).apply()
            renderManageButtons()
        })
        manageImagesButton = manageButton(getString(R.string.images_manage)) {
            startActivity(Intent(this, ImagesActivity::class.java))
        }
        column.addView(manageImagesButton)

        // Audio dropdown: off / own piano piece / songs; "Songs verwalten…" as a
        // button below it, only while "Songs" is chosen.
        column.addView(dropdownRow(
            getString(R.string.sound_label),
            listOf(getString(R.string.sound_off), getString(R.string.sound_piece),
                getString(R.string.sound_music)),
            SOUND_MODES.indexOf(sound)
        ) { pos ->
            sound = SOUND_MODES[pos]
            prefs.edit().putString(KEY_SOUND, sound).apply()
            renderPieces()
            renderManageButtons()
        })
        manageSongsButton = manageButton(getString(R.string.songs_manage)) {
            startActivity(Intent(this, SongsActivity::class.java))
        }
        column.addView(manageSongsButton)
        renderManageButtons()

        // Own piano piece dropdown, only for "Eigenes Klavierstück".
        pieceSpinner = Spinner(this)
        column.addView(labeledRow(getString(R.string.piece_label), pieceSpinner))

        column.addView(Button(this).apply {
            text = getString(R.string.stats_button)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(20) }
            setOnClickListener {
                startActivity(Intent(this@TrainingActivity, StatsActivity::class.java))
            }
        })

        // Movement recordings (for tuning counting and games), tucked into one
        // dropdown: off / on / share… / delete….
        loggingSpinner = Spinner(this)
        column.addView(labeledRow(getString(R.string.log_label), loggingSpinner).apply {
            setPadding(0, dp(20), 0, dp(6))
        })

        return ScrollView(this).apply {
            isFillViewport = true
            addView(column)
        }
    }

    /** A small button under a dropdown, aligned with the dropdown. */
    private fun manageButton(label: String, onClick: () -> Unit) = Button(this).apply {
        text = label
        isAllCaps = false
        layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { marginStart = dp(110) }
        setOnClickListener { onClick() }
    }

    private fun renderManageButtons() {
        manageImagesButton.visibility = if (viewMode == VIEW_PICTURES) View.VISIBLE else View.GONE
        manageSongsButton.visibility = if (sound == SOUND_MUSIC) View.VISIBLE else View.GONE
    }

    /** A labelled dropdown. */
    private fun dropdownRow(
        label: String,
        entries: List<String>,
        selected: Int,
        onSelect: (Int) -> Unit
    ): View {
        val spinner = Spinner(this)
        spinner.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, entries)
        var current = selected.coerceIn(0, entries.size - 1)
        spinner.setSelection(current, false)
        spinner.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(p: AdapterView<*>?, v: View?, pos: Int, id: Long) {
                if (pos != current) {
                    current = pos
                    onSelect(pos)
                }
            }

            override fun onNothingSelected(p: AdapterView<*>?) {}
        }
        return labeledRow(label, spinner)
    }

    private fun labeledRow(label: String, spinner: Spinner) = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding(0, dp(6), 0, dp(6))
        layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        )
        addView(TextView(this@TrainingActivity).apply {
            text = label
            setTextColor(Ui.TEXT_DIM)
            textSize = 14f
            layoutParams = LinearLayout.LayoutParams(dp(110), ViewGroup.LayoutParams.WRAP_CONTENT)
        })
        spinner.background = Ui.rounded(Color.argb(40, 255, 255, 255), dp(8).toFloat())
        addView(spinner, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
    }

    /** Fill the piece dropdown: own melodies, then "Melodien bearbeiten…". */
    private fun renderPieces() {
        val row = pieceSpinner.parent as View
        row.visibility = if (sound == SOUND_PIECE) View.VISIBLE else View.GONE

        val userNames = melodies.names()
        val pieceLabels: List<String>
        if (userNames.isEmpty()) {
            pieceKeys = listOf(NO_PIECE)
            pieceLabels = listOf(getString(R.string.piece_none))
        } else {
            pieceKeys = userNames.map { "u:$it" }
            pieceLabels = userNames
        }
        val labels = pieceLabels + getString(R.string.melody_edit)
        if (piece !in pieceKeys) piece = pieceKeys.first()

        pieceSpinner.onItemSelectedListener = null
        pieceSpinner.adapter =
            ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, labels)
        pieceSpinner.setSelection(pieceKeys.indexOf(piece), false)
        pieceSpinner.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(p: AdapterView<*>?, v: View?, pos: Int, id: Long) {
                if (pos >= pieceKeys.size) {
                    pieceSpinner.setSelection(pieceKeys.indexOf(piece), false)
                    val intent = Intent(this@TrainingActivity, MelodyActivity::class.java)
                    if (piece.startsWith("u:")) {
                        intent.putExtra(MelodyActivity.EXTRA_NAME, piece.removePrefix("u:"))
                    }
                    startActivity(intent)
                } else {
                    piece = pieceKeys[pos]
                    prefs.edit().putString(KEY_PIECE, piece).apply()
                }
            }

            override fun onNothingSelected(p: AdapterView<*>?) {}
        }
    }

    private fun loadPieceNotes(): List<Note> {
        if (!piece.startsWith("u:")) return emptyList()
        val text = melodies.get(piece.removePrefix("u:")) ?: return emptyList()
        return Melody.parse(text).notes
    }

    private fun showSetup() {
        setupRoot.visibility = View.VISIBLE
        activeRoot.visibility = View.GONE
        renderExercise()
        renderPieces()
        renderLogging()
        refreshCredit()
    }

    private fun renderLogging() {
        val files = MotionLogger.files(this).size
        val mb = MotionLogger.totalBytes(this) / 1_000_000.0
        val entries = listOf(
            getString(R.string.log_off), getString(R.string.log_on),
            getString(R.string.log_share_entry, files, mb), getString(R.string.log_delete_entry)
        )
        val current = if (logging) 1 else 0
        loggingSpinner.onItemSelectedListener = null
        loggingSpinner.adapter =
            ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, entries)
        loggingSpinner.setSelection(current, false)
        loggingSpinner.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(p: AdapterView<*>?, v: View?, pos: Int, id: Long) {
                when (pos) {
                    0, 1 -> if ((pos == 1) != logging) {
                        logging = pos == 1
                        prefs.edit().putBoolean(KEY_LOGGING, logging).apply()
                    }
                    2 -> {
                        loggingSpinner.setSelection(current, false)
                        val shared = try {
                            MotionLogger.share(this@TrainingActivity)
                        } catch (_: Exception) {
                            false
                        }
                        if (!shared) {
                            Toast.makeText(this@TrainingActivity, R.string.log_none, Toast.LENGTH_SHORT).show()
                        }
                    }
                    3 -> {
                        loggingSpinner.setSelection(current, false)
                        androidx.appcompat.app.AlertDialog.Builder(this@TrainingActivity)
                            .setMessage(R.string.log_delete_confirm)
                            .setPositiveButton(R.string.delete) { _, _ ->
                                MotionLogger.deleteAll(this@TrainingActivity)
                                renderLogging()
                            }
                            .setNegativeButton(R.string.cancel, null)
                            .show()
                    }
                }
            }

            override fun onNothingSelected(p: AdapterView<*>?) {}
        }
    }

    private fun renderExercise() {
        startIcon.setImageResource(exercise.iconRes)
        startLabel.text = getString(R.string.start_button, exercise.label)
        startButton.background = Ui.rounded(exercise.color, dp(24).toFloat())
    }

    // =====================================================================
    // Active session
    // =====================================================================

    private fun buildActiveView(): FrameLayout {
        val frame = FrameLayout(this)

        backgroundImage = ImageView(this).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
        }
        frame.addView(backgroundImage, matchParent())

        graph = SensorGraphView(this).apply { setBackgroundColor(Ui.BACKGROUND) }
        frame.addView(graph, matchParent())

        gameHolder = FrameLayout(this)
        frame.addView(gameHolder, matchParent())

        countText = TextView(this).apply {
            setTextColor(Color.BLACK)
            gravity = Gravity.CENTER
            setShadowLayer(12f, 0f, 0f, Color.WHITE)
            // Push-ups: tap anywhere (nose on the screen) to count; in the game the
            // spot of the tap steers the snake.
            setOnTouchListener { view, e ->
                if (e.actionMasked == android.view.MotionEvent.ACTION_DOWN && !exercise.usesSensor) {
                    game?.onTap(e.x, e.y)
                    countRep()
                    view.performClick()
                }
                true
            }
        }
        frame.addView(countText, matchParent())

        timerText = TextView(this).apply {
            setTextColor(Color.BLACK)
            textSize = 20f
            setPadding(dp(16), dp(16), dp(16), dp(16))
        }
        frame.addView(timerText, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
            Gravity.TOP or Gravity.START
        ))

        frame.addView(Button(this).apply {
            text = "x"
            textSize = 20f
            setTextColor(Color.WHITE)
            background = Ui.rounded(Color.argb(170, 0, 0, 0), dp(24).toFloat())
            setOnClickListener { stopSession() }
        }, FrameLayout.LayoutParams(dp(48), dp(48), Gravity.TOP or Gravity.END).apply {
            topMargin = dp(12); rightMargin = dp(12)
        })

        val bottom = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(16), dp(16), dp(16), dp(16))
        }

        // Back extension test switches: sensitivity and number/curve view.
        rhControls = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, dp(8))
        }
        rhSmallButton = smallButton {
            rhSmall = !rhSmall
            prefs.edit().putBoolean(KEY_RH_SMALL, rhSmall).apply()
            renderRhControls()
        }
        rhCurveButton = smallButton {
            rhCurve = !rhCurve
            prefs.edit().putBoolean(KEY_RH_CURVE, rhCurve).apply()
            renderRhControls()
        }
        rhInvertButton = smallButton {
            rhInvert = !rhInvert
            prefs.edit().putBoolean(KEY_RH_INVERT, rhInvert).apply()
            renderRhControls()
        }
        rhControls.addView(rhSmallButton)
        rhControls.addView(rhCurveButton)
        rhControls.addView(rhInvertButton)
        bottom.addView(rhControls)

        activeCredit = TextView(this).apply {
            setTextColor(Color.WHITE)
            textSize = 16f
            setPadding(dp(16), dp(8), dp(16), dp(8))
            background = Ui.rounded(Color.argb(170, 0, 0, 0), dp(16).toFloat())
        }
        bottom.addView(activeCredit)

        frame.addView(bottom, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
            Gravity.BOTTOM
        ))
        return frame
    }

    private fun smallButton(onClick: () -> Unit) = Button(this).apply {
        textSize = 13f
        isAllCaps = false
        setTextColor(Color.WHITE)
        background = Ui.rounded(Color.argb(170, 0, 0, 0), dp(16).toFloat())
        setPadding(dp(14), 0, dp(14), 0)
        layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, dp(40)
        ).apply { leftMargin = dp(4); rightMargin = dp(4) }
        setOnClickListener { onClick() }
    }

    private fun matchParent() = FrameLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
    )

    private fun startSession() {
        if (exercise.usesSensor && accelerometer == null) {
            Toast.makeText(this, R.string.no_sensor, Toast.LENGTH_LONG).show()
            return
        }
        active = true
        count = 0
        startedAt = SystemClock.elapsedRealtime()
        counter = RepCounter(squatStyle = exercise == Exercise.KNIEBEUGEN) { countRep() }.apply {
            if (exercise != Exercise.RUECKENHEBER) {
                val delta = if (exercise == Exercise.KNIEBEUGEN) SQUAT_DELTA else PULLUP_DELTA
                low = G - delta
                high = G + delta
            }
        }
        hasGravity = false
        pieceNotes = if (sound == SOUND_PIECE) loadPieceNotes() else emptyList()
        smoothed = Float.NaN
        baseline = Float.NaN
        lastSampleNanos = 0L
        repMin = Float.MAX_VALUE
        repMax = -Float.MAX_VALUE
        lastRepAt = 0L
        tiltLow = Float.NaN
        tiltHigh = Float.NaN
        lastTiltNanos = 0L
        jumpMag = Float.NaN
        airborneSince = 0L
        graph.clear()
        game = null
        gameHolder.removeAllViews()
        if (viewMode == VIEW_GAME) {
            // Each exercise has its own game.
            val g = when (exercise) {
                Exercise.RUECKENHEBER -> FlyGame(this)
                Exercise.LIEGESTUETZE -> SnakeGame(this)
                Exercise.KLIMMZUEGE -> ClimbGame(this)
                else -> JumpGame(this)
            }
            gameHolder.removeAllViews()
            gameHolder.addView(g, matchParent())
            game = g
            g.start(prefs.getInt(KEY_RECORD + exercise.key, 0))
        }
        if (logging) logger.start(exercise, sensorManager)

        setupRoot.visibility = View.GONE
        activeRoot.visibility = View.VISIBLE
        activeRoot.setBackgroundColor(exercise.color)
        backgroundImage.setImageDrawable(null)
        renderRhControls()
        renderCount()
        refreshCredit()

        // Back extensions: the phone is held sideways, so show the session in landscape.
        if (exercise == Exercise.RUECKENHEBER) {
            requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        }
        // Keep the screen on while training, like nur10's wake lock.
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        registerSensor()
        handler.post(timerTick)
    }

    private fun stopSession() {
        active = false
        counter = null
        sensorManager.unregisterListener(this)
        logger.stop()
        if (viewMode == VIEW_GAME) {
            game?.let { g ->
                g.stop()
                val key = KEY_RECORD + exercise.key
                if (g.score > prefs.getInt(key, 0)) prefs.edit().putInt(key, g.score).apply()
            }
        }
        handler.removeCallbacks(timerTick)
        window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        backgroundImage.setImageDrawable(null)
        music.pause()
        showSetup()
    }

    /** Back-extension switches are only shown for that exercise. */
    private fun renderRhControls() {
        val rh = exercise == Exercise.RUECKENHEBER
        rhControls.visibility = if (rh) View.VISIBLE else View.GONE
        rhSmallButton.text = getString(
            if (rhSmall) R.string.rh_sensitivity_small else R.string.rh_sensitivity_normal
        )
        rhCurveButton.text = getString(if (rhCurve) R.string.rh_view_curve else R.string.rh_view_number)
        rhInvertButton.text = getString(
            if (rhInvert) R.string.rh_game_inverted else R.string.rh_game_normal
        )
        rhInvertButton.visibility = if (viewMode == VIEW_GAME) View.VISIBLE else View.GONE

        val gameOn = viewMode == VIEW_GAME
        gameHolder.visibility = if (gameOn) View.VISIBLE else View.GONE
        graph.visibility = if (rh && rhCurve && !gameOn) View.VISIBLE else View.GONE
        // Curve and game: the count moves small to the top so the view stays free.
        val curve = (rh && rhCurve) || gameOn
        // In the curve view the count moves to the top so the graph stays readable.
        countText.textSize = if (curve) 40f else 120f
        countText.gravity = if (curve) Gravity.TOP or Gravity.CENTER_HORIZONTAL else Gravity.CENTER
        countText.setPadding(0, if (curve) dp(8) else 0, 0, 0)
        countText.setTextColor(if (curve) Color.WHITE else Color.BLACK)
        countText.setShadowLayer(12f, 0f, 0f, if (curve) Color.BLACK else Color.WHITE)
    }

    /** The accelerometer counts; with recording on, all logged sensors are read too. */
    private fun registerSensor() {
        if (exercise.usesSensor || logging) {
            accelerometer?.let {
                sensorManager.registerListener(this, it, SensorManager.SENSOR_DELAY_GAME)
            }
        }
        // Gravity: the true vertical for counting, and the tilt for the games.
        if (exercise.usesSensor && !logging) {
            sensorManager.getDefaultSensor(Sensor.TYPE_GRAVITY)?.let {
                sensorManager.registerListener(this, it, SensorManager.SENSOR_DELAY_GAME)
            }
        }
        if (logging) {
            for ((type, _) in MotionLogger.SENSORS) {
                if (type == Sensor.TYPE_ACCELEROMETER) continue
                sensorManager.getDefaultSensor(type)?.let {
                    sensorManager.registerListener(this, it, SensorManager.SENSOR_DELAY_GAME)
                }
            }
        }
    }

    override fun onSensorChanged(event: SensorEvent) {
        if (!active) return
        logger.sensor(event)
        if (event.sensor.type == Sensor.TYPE_GRAVITY) {
            gravity[0] = event.values[0]
            gravity[1] = event.values[1]
            gravity[2] = event.values[2]
            hasGravity = true
            if (viewMode == VIEW_GAME) {
                if (exercise == Exercise.RUECKENHEBER) steerByTilt(event)
                if (exercise == Exercise.RUECKENHEBER || exercise == Exercise.KNIEBEUGEN) steerSideways()
            }
            return
        }
        if (event.sensor.type != Sensor.TYPE_ACCELEROMETER) return
        val axis = exercise.axis ?: return
        val counter = counter ?: return
        val value = if (exercise != Exercise.RUECKENHEBER && hasGravity) {
            verticalAcceleration(event.values)
        } else {
            event.values[axis]
        }
        val now = SystemClock.elapsedRealtime()

        val dt = if (lastSampleNanos == 0L) 0.02f
        else ((event.timestamp - lastSampleNanos) / 1e9f).coerceIn(0.001f, 0.2f)
        lastSampleNanos = event.timestamp
        if (smoothed.isNaN()) {
            smoothed = value
            baseline = value
        }

        if (exercise == Exercise.KNIEBEUGEN && viewMode == VIEW_GAME) detectJump(event, dt)

        if (exercise != Exercise.RUECKENHEBER) {
            smoothed += (value - smoothed) * (dt / (SMOOTH_TAU + dt))
            repMin = minOf(repMin, smoothed)
            repMax = maxOf(repMax, smoothed)
            counter.onValue(smoothed, now)
            return
        }

        // Back extensions: the phone moves only a little while lying on the belly
        // and is held at an angle, so count around the measured resting position.
        smoothed += (value - smoothed) * (dt / (RH_SMOOTH_TAU + dt))
        baseline += (smoothed - baseline) * (dt / (RH_BASELINE_TAU + dt))

        val delta = if (rhSmall) RH_DELTA_SMALL else RH_DELTA_NORMAL
        counter.low = baseline - delta
        counter.high = baseline + delta
        counter.onValue(smoothed, now)
        if (rhCurve) graph.addSample(smoothed, baseline, counter.low, counter.high)
        logger.event("rh", smoothed, baseline, counter.low, counter.high)
    }

    /** Acceleration along the true vertical: projection onto the gravity direction. */
    private fun verticalAcceleration(a: FloatArray): Float {
        val gx = gravity[0]
        val gy = gravity[1]
        val gz = gravity[2]
        val norm = kotlin.math.sqrt(gx * gx + gy * gy + gz * gz)
        if (norm < 1f) return a[exercise.axis ?: 2]
        return (a[0] * gx + a[1] * gy + a[2] * gz) / norm
    }

    /**
     * Game "Lenkrad": tilting sideways steers right = turbo, left = brake.
     * Sideways is the gravity component across the screen: in portrait (squats,
     * phone flat) that is −x; in landscape (back extensions, x points up or
     * down) it is y, with the sign of x. Positive = right side lower.
     */
    private fun steerSideways() {
        val (raw, dead, full) = if (exercise == Exercise.RUECKENHEBER) {
            Triple(gravity[1] * kotlin.math.sign(gravity[0]), STEER_DEAD_RH, STEER_FULL_RH)
        } else {
            Triple(-gravity[0], STEER_DEAD_SQUAT, STEER_FULL_SQUAT)
        }
        val size = kotlin.math.abs(raw)
        val steer = if (size <= dead) 0f
        else kotlin.math.sign(raw) * ((size - dead) / (full - dead)).coerceAtMost(1f)
        game?.setSteer(steer)
    }

    /**
     * Squats: a real jump shows as free fall — while the phone is in the air the
     * accelerometer reads almost nothing. Recorded jumps: 0.23–0.43 s below
     * 3.5 m/s² (smoothed); normal squats never stay that low for 0.12 s. While in
     * the air the game gets the flight time so far, so it reacts at take-off.
     */
    private fun detectJump(event: SensorEvent, dt: Float) {
        val v = event.values
        val mag = kotlin.math.sqrt(v[0] * v[0] + v[1] * v[1] + v[2] * v[2])
        jumpMag = if (jumpMag.isNaN()) mag else jumpMag + (mag - jumpMag) * (dt / (JUMP_SMOOTH_TAU + dt))
        if (jumpMag < JUMP_FREE_FALL) {
            if (airborneSince == 0L) airborneSince = event.timestamp
            val flight = (event.timestamp - airborneSince) / 1e9f
            if (flight >= JUMP_MIN_FLIGHT) game?.onJump(flight)
        } else if (jumpMag >= JUMP_LANDED) {
            airborneSince = 0L
        }
    }

    /**
     * Back-extension game: the height follows the forward/back tilt of the phone
     * (gravity on its z axis). The recordings show the tilt moving smoothly by
     * ~1–2 m/s² per rep, so the range adapts to the recent movement: the lowest
     * recent tilt is the bottom, the highest the top.
     */
    private fun steerByTilt(event: SensorEvent) {
        val v = event.values[2]
        val dt = if (lastTiltNanos == 0L) 0.02f
        else ((event.timestamp - lastTiltNanos) / 1e9f).coerceIn(0.001f, 0.2f)
        lastTiltNanos = event.timestamp
        if (tiltLow.isNaN()) {
            tiltLow = v - TILT_MIN_RANGE / 2
            tiltHigh = v + TILT_MIN_RANGE / 2
        }
        // Envelope: jumps out to new extremes at once, relaxes back slowly.
        val k = dt / (TILT_ENVELOPE_TAU + dt)
        tiltHigh = if (v > tiltHigh) v else tiltHigh + (v - tiltHigh) * k
        tiltLow = if (v < tiltLow) v else tiltLow + (v - tiltLow) * k
        val range = maxOf(tiltHigh - tiltLow, TILT_MIN_RANGE)
        val mid = (tiltHigh + tiltLow) / 2
        var level = 0.5f + (v - mid) / range
        if (rhInvert) level = 1f - level
        game?.setLevel(level)
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}

    /** One rep done: count it, store it, and earn one second of credit. */
    private fun countRep() {
        if (!active) return
        count += 1
        stats.increment(exercise)
        credit.add(1)
        ReminderScheduler.cancelNotification(this)
        if (exercise == Exercise.RUECKENHEBER) graph.markRep()
        logger.event("rep", count.toFloat())
        val nowMs = SystemClock.elapsedRealtime()
        if (lastRepAt != 0L) game?.onRepInterval((nowMs - lastRepAt) / 1000f)
        lastRepAt = nowMs
        if (viewMode == VIEW_GAME) game?.onRep(jumpStrength())

        // The pull-up game plays its own scale instead of the rep sound.
        if (game?.ownsRepSound != true) playRepSound()
        if (viewMode == VIEW_PICTURES && count % 10 == 0) showRandomImage()

        renderCount()
        refreshCredit()
    }

    /**
     * How strong the last rep was, 0..1, from the range of the counting axis since
     * the rep before. Push-ups (tapping) get a medium jump.
     */
    private fun jumpStrength(): Float {
        if (!exercise.usesSensor || repMax < repMin) return 0.5f
        val range = repMax - repMin
        repMin = Float.MAX_VALUE
        repMax = -Float.MAX_VALUE
        // nur10's zones span 8..12, so a rep moves the value by at least ~4.
        return ((range - 4f) / 12f).coerceIn(0f, 1f)
    }

    private fun playRepSound() {
        when (sound) {
            SOUND_MUSIC -> music.onRep()
            SOUND_PIECE -> {
                // Every rep plays the next note of the piece, so the tempo of the
                // reps is the tempo of the music.
                val note = pieceNotes.getOrNull((count - 1) % pieceNotes.size.coerceAtLeast(1))
                if (note != null) synth.playMidi(note.midi, note.seconds)
            }
        }
    }

    private fun showRandomImage() {
        val file = images.random() ?: return
        val w = activeRoot.width.takeIf { it > 0 } ?: resources.displayMetrics.widthPixels
        val h = activeRoot.height.takeIf { it > 0 } ?: resources.displayMetrics.heightPixels
        backgroundImage.setImageBitmap(ImageStore.decode(file, w, h))
    }

    private fun renderCount() {
        countText.text = count.toString()
    }

    private fun refreshCredit() {
        val text = getString(R.string.credit_balance, credit.balance())
        creditLabel.text = text
        activeCredit.text = text
    }
}
