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
import android.os.PowerManager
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
import kotlin.math.roundToInt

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
        // Squat game: speed by sideways tilt (gravity across the screen, m/s²):
        // below the dead zone nothing happens, at "full" it is maximal. Recorded:
        // squats tilt sideways up to ~3.8 by themselves (jumps); deliberate
        // tilting reaches 4–8. Back extensions: see FlyControl.
        private const val STEER_DEAD_SQUAT = 3.5f
        private const val STEER_FULL_SQUAT = 7f
        // Squat game: real jumps, detected as free fall along the vertical (tuned
        // on recordings). Along the vertical and not the total, because in a turn
        // jump the rotation itself presses on the sensor.
        private const val JUMP_SMOOTH_TAU = 0.04f
        private const val JUMP_FREE_FALL = 1.0f   // m/s²
        private const val JUMP_LANDED = 6f
        private const val JUMP_MIN_FLIGHT = 0.12f // s
        private const val JUMP_PAUSE = 0.5f       // s, the bounce after landing is no jump
        // Squat game: turn jumps, from the rotation about the vertical (gyroscope
        // projected on gravity). Recorded: 90° turns measure 71–104°, 180° turns
        // 156–194°, ~1 s long, peak > 3 rad/s.
        private const val TURN_TAU = 0.05f
        private const val TURN_START = 1.5f       // rad/s, peak needed
        private const val TURN_END = 0.3f         // rad/s, turn over
        private const val TURN_MIN_DEG = 60f
        // Pull-ups in the trouser pocket: count only once the phone has been still
        // for a moment, pause at the first jolt (taking it out) and take back the
        // reps of the last 1.5 s. Recorded: handling 3–8 rad/s, pull-ups < 3.
        private const val POCKET_STILL = 0.5f     // rad/s
        private const val POCKET_STILL_NANOS = 1_500_000_000L
        private const val POCKET_HANDLING = 4.5f  // rad/s
        private const val POCKET_RETRACT_MS = 1500L
        /** Records of the curve flight; the older height game had other points. */
        private const val KEY_RECORD_FLY = "spielrekord_RH_kurvenflug"
        /** Curve flight: best angle held in degrees, trembling in the last round. */
        private const val KEY_BEST_ANGLE = "rueckenheber_winkel"
        private const val KEY_TREMOR = "rueckenheber_zittern"
        private const val KEY_PHOTOS = "liegestuetz_fotos"
        private const val KEY_PHOTOS_FLY = "rueckenheber_fotos"
        private const val KEY_ARMS = "rueckenheber_armhaltung"
        private const val REQUEST_CAMERA = 2
        private const val REQUEST_CAMERA_ARMS = 3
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
    // Back-extension game: steering, posture and holding time.
    private var fly = FlyControl()
    private var flyCalibrated = false
    private var tremor = Tremor()
    private val arms = ArmPosture()
    /** Result of the last curve flight, shown on the start screen. */
    private var roundResult = ""
    private var jumpMag = Float.NaN
    private val gravity = FloatArray(3)
    private var hasGravity = false
    private var airborneSince = 0L
    private var lastFlightNanos = 0L
    private var inFlight = false
    // Turn jumps (squat game)
    private var lastGyroNanos = 0L
    private var yawSmoothed = 0f
    private var turnAngle = 0f
    private var turnPeak = 0f
    // Pull-ups in the pocket
    private var pocketArmed = true
    private var stillSince = 0L
    private val repTimes = ArrayDeque<Long>()
    // Push-ups: proximity (face near the screen); photos there and in the curve flight
    private var proximityNear = false
    private var photos: TrainingPhotos? = null
    private var sessionStamp = ""

    // Setup views
    private lateinit var setupRoot: View
    private lateinit var creditLabel: TextView
    private lateinit var startButton: LinearLayout
    private lateinit var startIcon: ImageView
    private lateinit var startLabel: TextView
    private lateinit var resultText: TextView
    private lateinit var pieceSpinner: Spinner
    private var pieceKeys: List<String> = emptyList()
    private lateinit var loggingSpinner: Spinner
    private lateinit var photosSpinner: Spinner
    private lateinit var photosRow: View
    private lateinit var armsSpinner: Spinner
    private lateinit var armsRow: View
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
    private lateinit var rhCalibrateButton: Button

    private val timerTick = object : Runnable {
        override fun run() {
            if (!active) return
            val elapsed = (SystemClock.elapsedRealtime() - startedAt) / 1000
            val clock = String.format(Locale.US, "%02d:%02d", elapsed / 60, elapsed % 60)
            timerText.text = if (exercise == Exercise.KLIMMZUEGE && !pocketArmed) {
                clock + "  " + getString(R.string.pocket_wait)
            } else clock
            handler.removeCallbacks(this)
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
        // Pull-ups go on with the screen off (phone in the pocket), kept alive by
        // TrainingService; everything else pauses.
        if (active && exercise == Exercise.KLIMMZUEGE) return
        sensorManager.unregisterListener(this)
        music.pause()
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        TrainingService.stop(this)
        screenOffInPocket(false)
        photos?.close()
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

        resultText = TextView(this).apply {
            setTextColor(Ui.TEXT)
            textSize = 15f
            gravity = Gravity.CENTER
            setPadding(0, dp(12), 0, 0)
        }
        column.addView(resultText)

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
            renderExercise()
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

        // Photos: off / every 10th / share… / delete… (push-ups and curve flight only).
        photosSpinner = Spinner(this)
        photosRow = labeledRow(getString(R.string.photos_label), photosSpinner)
        column.addView(photosRow)

        // Stretched arms by camera: off / on (curve flight only).
        armsSpinner = Spinner(this)
        armsRow = labeledRow(getString(R.string.arms_label), armsSpinner)
        column.addView(armsRow)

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

    private fun hasCamera() = packageManager.hasSystemFeature(PackageManager.FEATURE_CAMERA_FRONT)

    private fun cameraAllowed() =
        checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED

    /** Push-ups and the back-extension game each have their own photo switch. */
    private val photosKey: String
        get() = if (exercise == Exercise.RUECKENHEBER) KEY_PHOTOS_FLY else KEY_PHOTOS

    private val photosOn: Boolean
        get() = prefs.getBoolean(photosKey, false) && hasCamera()

    private fun renderPhotos() {
        photosRow.visibility =
            if (exercise == Exercise.LIEGESTUETZE || holdMode) View.VISIBLE else View.GONE
        val files = TrainingPhotos.files(this).size
        val entries = listOf(
            getString(R.string.photos_off),
            getString(if (exercise == Exercise.RUECKENHEBER) R.string.photos_on_fly else R.string.photos_on),
            getString(R.string.photos_share_entry, files), getString(R.string.photos_delete_entry)
        )
        val current = if (photosOn) 1 else 0
        photosSpinner.onItemSelectedListener = null
        photosSpinner.adapter =
            ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, entries)
        photosSpinner.setSelection(current, false)
        photosSpinner.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(p: AdapterView<*>?, v: View?, pos: Int, id: Long) {
                when (pos) {
                    0 -> if (photosOn) setPhotos(false)
                    1 -> if (!photosOn) {
                        if (!hasCamera()) {
                            photosSpinner.setSelection(0, false)
                            Toast.makeText(this@TrainingActivity, R.string.photos_denied, Toast.LENGTH_LONG).show()
                        } else if (cameraAllowed()) {
                            setPhotos(true)
                        } else {
                            requestPermissions(arrayOf(Manifest.permission.CAMERA), REQUEST_CAMERA)
                        }
                    }
                    2 -> {
                        photosSpinner.setSelection(current, false)
                        val shared = try {
                            TrainingPhotos.share(this@TrainingActivity)
                        } catch (_: Exception) {
                            false
                        }
                        if (!shared) {
                            Toast.makeText(this@TrainingActivity, R.string.photos_none, Toast.LENGTH_SHORT).show()
                        }
                    }
                    3 -> {
                        photosSpinner.setSelection(current, false)
                        androidx.appcompat.app.AlertDialog.Builder(this@TrainingActivity)
                            .setMessage(R.string.photos_delete_confirm)
                            .setPositiveButton(R.string.delete) { _, _ ->
                                TrainingPhotos.deleteAll(this@TrainingActivity)
                                renderPhotos()
                            }
                            .setNegativeButton(R.string.cancel, null)
                            .show()
                    }
                }
            }

            override fun onNothingSelected(p: AdapterView<*>?) {}
        }
    }

    private fun setPhotos(on: Boolean) {
        prefs.edit().putBoolean(photosKey, on).apply()
        renderPhotos()
    }

    /** On from the start for whoever has allowed the camera already. */
    private val armsOn: Boolean
        get() = hasCamera() && cameraAllowed() && prefs.getBoolean(KEY_ARMS, true)

    private fun renderArms() {
        armsRow.visibility = if (holdMode && hasCamera()) View.VISIBLE else View.GONE
        armsSpinner.onItemSelectedListener = null
        armsSpinner.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item,
            listOf(getString(R.string.arms_off), getString(R.string.arms_on)))
        armsSpinner.setSelection(if (armsOn) 1 else 0, false)
        armsSpinner.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(p: AdapterView<*>?, v: View?, pos: Int, id: Long) {
                if ((pos == 1) == armsOn) return
                if (pos == 1 && !cameraAllowed()) {
                    requestPermissions(arrayOf(Manifest.permission.CAMERA), REQUEST_CAMERA_ARMS)
                } else setArms(pos == 1)
            }

            override fun onNothingSelected(p: AdapterView<*>?) {}
        }
    }

    private fun setArms(on: Boolean) {
        prefs.edit().putBoolean(KEY_ARMS, on).apply()
        renderArms()
    }

    override fun onRequestPermissionsResult(
        requestCode: Int, permissions: Array<out String>, grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode != REQUEST_CAMERA && requestCode != REQUEST_CAMERA_ARMS) return
        val granted = grantResults.isNotEmpty() && grantResults[0] == PackageManager.PERMISSION_GRANTED
        if (requestCode == REQUEST_CAMERA_ARMS) {
            if (!granted) Toast.makeText(this, R.string.arms_denied, Toast.LENGTH_LONG).show()
            setArms(granted)
            return
        }
        if (!granted) Toast.makeText(this, R.string.photos_denied, Toast.LENGTH_LONG).show()
        setPhotos(granted)
    }

    private fun renderExercise() {
        renderPhotos()
        renderArms()
        resultText.text = roundResult
        resultText.visibility =
            if (exercise == Exercise.RUECKENHEBER && roundResult.isNotEmpty()) View.VISIBLE else View.GONE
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
            // spot of the tap catches the firefly.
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

        // Back extensions: sensitivity and number/curve view; in the game: posture.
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
        rhCalibrateButton = smallButton {
            fly.recalibrate()
            arms.reset()
        }
        rhCalibrateButton.text = getString(R.string.rh_calibrate)
        rhControls.addView(rhSmallButton)
        rhControls.addView(rhCurveButton)
        rhControls.addView(rhCalibrateButton)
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
        counter = RepCounter(squatStyle = exercise == Exercise.KNIEBEUGEN) {
            // Pull-ups: only while the phone lies still in the pocket (see pocketGate).
            if (pocketArmed) countRep()
        }.apply {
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
        fly = FlyControl()
        flyCalibrated = false
        tremor = Tremor()
        arms.reset()
        jumpMag = Float.NaN
        airborneSince = 0L
        lastFlightNanos = 0L
        inFlight = false
        lastGyroNanos = 0L
        yawSmoothed = 0f
        turnAngle = 0f
        turnPeak = 0f
        stillSince = 0L
        repTimes.clear()
        proximityNear = false
        pocketArmed = exercise != Exercise.KLIMMZUEGE ||
            sensorManager.getDefaultSensor(Sensor.TYPE_GYROSCOPE) == null
        sessionStamp = java.text.SimpleDateFormat("yyyy-MM-dd_HH-mm-ss", Locale.US).format(java.util.Date())
        graph.clear()
        game = null
        gameHolder.removeAllViews()
        if (viewMode == VIEW_GAME) {
            // Each exercise has its own game.
            val g = when (exercise) {
                Exercise.RUECKENHEBER -> FlyGame(this)
                Exercise.LIEGESTUETZE -> GlowGame(this)
                Exercise.KLIMMZUEGE -> ClimbGame(this)
                else -> JumpGame(this)
            }
            gameHolder.removeAllViews()
            gameHolder.addView(g, matchParent())
            game = g
            if (g is FlyGame) {
                g.bestAngle = prefs.getFloat(KEY_BEST_ANGLE, 0f)
                g.aiming = sensorManager.getDefaultSensor(Sensor.TYPE_GAME_ROTATION_VECTOR) != null
            }
            g.start(prefs.getInt(recordKey(), 0))
        }
        if (logging) logger.start(exercise, sensorManager)
        if (exercise == Exercise.KLIMMZUEGE) {
            TrainingService.start(this, notificationText())
            screenOffInPocket(true)
        }
        if (exercise == Exercise.LIEGESTUETZE && photosOn && cameraAllowed()) {
            photos = TrainingPhotos(this).also { it.open() }
        }
        val flight = game as? FlyGame
        if (flight != null) openFlightCamera(flight, photosOn && cameraAllowed(), armsOn)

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
        // Keep the screen on while training, like nur10's wake lock – except for
        // pull-ups: the phone is in the pocket and may switch its screen off.
        if (exercise != Exercise.KLIMMZUEGE) {
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
        registerSensor()
        handler.post(timerTick)
    }

    private fun recordKey() =
        if (exercise == Exercise.RUECKENHEBER) KEY_RECORD_FLY else KEY_RECORD + exercise.key

    /** Back extensions in the game: the held seconds count instead of reps. */
    private val holdMode: Boolean
        get() = exercise == Exercise.RUECKENHEBER && viewMode == VIEW_GAME

    private var pocketLock: PowerManager.WakeLock? = null

    /**
     * Pull-ups: like in a phone call, the screen goes dark while something is
     * right in front of it, so the trouser pocket cannot press any button; taken
     * out, it is back at once.
     */
    private fun screenOffInPocket(on: Boolean) {
        if (!on) {
            pocketLock?.let { if (it.isHeld) it.release() }
            pocketLock = null
            return
        }
        val type = PowerManager.PROXIMITY_SCREEN_OFF_WAKE_LOCK
        val power = getSystemService(PowerManager::class.java) ?: return
        if (pocketLock != null || !power.isWakeLockLevelSupported(type)) return
        pocketLock = power.newWakeLock(type, "webseitenblockierer:tasche").apply {
            acquire(60 * 60 * 1000L)
        }
    }

    private fun stopSession() {
        active = false
        (game as? FlyGame)?.let { finishFlight(it) }
        counter = null
        sensorManager.unregisterListener(this)
        logger.stop()
        TrainingService.stop(this)
        screenOffInPocket(false)
        photos?.close()
        photos = null
        if (viewMode == VIEW_GAME) {
            game?.let { g ->
                g.stop()
                val key = recordKey()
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

    /** Curve flight: keep the best angle and sum up the round for the start screen. */
    private fun finishFlight(flight: FlyGame) {
        val lines = mutableListOf(getString(R.string.round_held, count / 60, count % 60))
        val edit = prefs.edit()
        if (flight.roundAngle > 0f) {
            lines += getString(R.string.round_angle, flight.roundAngle.roundToInt())
            edit.putFloat(KEY_BEST_ANGLE, flight.bestAngle)
        }
        val now = tremor.degrees()
        if (!now.isNaN()) {
            val before = prefs.getFloat(KEY_TREMOR, Float.NaN)
            lines += if (before.isNaN()) getString(R.string.round_calm, now)
            else getString(R.string.round_calm_before, now, before)
            edit.putFloat(KEY_TREMOR, now)
            logger.event("zittern", now)
        }
        edit.apply()
        roundResult = lines.joinToString("\n")
    }

    /** Back-extension switches are only shown for that exercise. */
    private fun renderRhControls() {
        val rh = exercise == Exercise.RUECKENHEBER
        rhControls.visibility = if (rh) View.VISIBLE else View.GONE
        rhSmallButton.text = getString(
            if (rhSmall) R.string.rh_sensitivity_small else R.string.rh_sensitivity_normal
        )
        rhCurveButton.text = getString(if (rhCurve) R.string.rh_view_curve else R.string.rh_view_number)
        // In the game holding counts, not reps: the counting switches are hidden.
        rhCalibrateButton.visibility = if (viewMode == VIEW_GAME) View.VISIBLE else View.GONE
        rhSmallButton.visibility = if (viewMode == VIEW_GAME) View.GONE else View.VISIBLE
        rhCurveButton.visibility = if (viewMode == VIEW_GAME) View.GONE else View.VISIBLE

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
        // Gyroscope: pocket detection (pull-ups), turn jumps (squat game) and
        // trembling (curve flight).
        val needsGyro = exercise == Exercise.KLIMMZUEGE || holdMode ||
            (exercise == Exercise.KNIEBEUGEN && viewMode == VIEW_GAME)
        if (needsGyro && !logging) {
            sensorManager.getDefaultSensor(Sensor.TYPE_GYROSCOPE)?.let {
                sensorManager.registerListener(this, it, SensorManager.SENSOR_DELAY_GAME)
            }
        }
        // Curve flight: turning the phone sideways aims at the balloons.
        if (holdMode && !logging) {
            sensorManager.getDefaultSensor(Sensor.TYPE_GAME_ROTATION_VECTOR)?.let {
                sensorManager.registerListener(this, it, SensorManager.SENSOR_DELAY_GAME)
            }
        }
        // Proximity: push-up photos are taken in the top position (face far).
        if (exercise == Exercise.LIEGESTUETZE && !logging) {
            sensorManager.getDefaultSensor(Sensor.TYPE_PROXIMITY)?.let {
                sensorManager.registerListener(this, it, SensorManager.SENSOR_DELAY_NORMAL)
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
                if (exercise == Exercise.RUECKENHEBER) steerFlight(event)
                if (exercise == Exercise.KNIEBEUGEN) steerSideways()
            }
            return
        }
        if (event.sensor.type == Sensor.TYPE_GYROSCOPE) {
            onGyro(event)
            return
        }
        if (event.sensor.type == Sensor.TYPE_GAME_ROTATION_VECTOR) {
            val v = event.values
            if (holdMode && v.size >= 4) {
                val flight = game as? FlyGame
                fly.aiming = flight?.balloonShown == true
                fly.onRotation(v[0], v[1], v[2], v[3], event.timestamp)
                flight?.setAim(fly.aim)
            }
            return
        }
        if (event.sensor.type == Sensor.TYPE_PROXIMITY) {
            proximityNear = event.values[0] < event.sensor.maximumRange
            return
        }
        if (event.sensor.type != Sensor.TYPE_ACCELEROMETER) return
        if (holdMode) return
        val axis = exercise.axis ?: return
        val counter = counter ?: return
        val value = if (exercise != Exercise.RUECKENHEBER && hasGravity) {
            verticalAcceleration(event.values)
        } else {
            event.values[axis]
        }
        // The time of the measurement, not of its arrival: with the screen off the
        // phone may deliver several at once, which would look like one instant.
        val now = event.timestamp / 1_000_000L

        val dt = if (lastSampleNanos == 0L) 0.02f
        else ((event.timestamp - lastSampleNanos) / 1e9f).coerceIn(0.001f, 0.2f)
        lastSampleNanos = event.timestamp
        if (smoothed.isNaN()) {
            smoothed = value
            baseline = value
        }

        if (exercise == Exercise.KNIEBEUGEN && viewMode == VIEW_GAME) detectJump(event.timestamp, value, dt)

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
     * Squat game: tilting sideways, right = turbo, left = brake. In portrait with
     * the phone flat, sideways is −x of the gravity. Positive = right side lower.
     */
    private fun steerSideways() {
        val raw = -gravity[0]
        val size = kotlin.math.abs(raw)
        val steer = if (size <= STEER_DEAD_SQUAT) 0f
        else kotlin.math.sign(raw) *
            ((size - STEER_DEAD_SQUAT) / (STEER_FULL_SQUAT - STEER_DEAD_SQUAT)).coerceAtMost(1f)
        game?.setSteer(steer)
    }

    /**
     * Back-extension game: the phone is the steering wheel, leaning it a little
     * changes the speed, and every full second held counts (see [FlyControl]).
     */
    private fun steerFlight(event: SensorEvent) {
        fly.onGravity(gravity[0], gravity[1], gravity[2], event.timestamp)
        game?.setWheel(fly.wheel)
        game?.setSteer(fly.speed)
        game?.setReady(fly.holding)
        (game as? FlyGame)?.setPosture(fly.lean, fly.edgeFront, fly.edgeBack, fly.angle)
        val calibrated = !fly.neutral.isNaN()
        if (calibrated && !flyCalibrated) logger.event("haltung", fly.neutral)
        flyCalibrated = calibrated
        if (fly.heldSeconds.toInt() > count) countHeldSecond()
    }

    private fun onGyro(event: SensorEvent) {
        val v = event.values
        val dt = if (lastGyroNanos == 0L) 0.01f
        else ((event.timestamp - lastGyroNanos) / 1e9f).coerceIn(0.001f, 0.2f)
        lastGyroNanos = event.timestamp
        if (exercise == Exercise.KLIMMZUEGE) pocketGate(event)
        if (holdMode) tremor.onGyro(v[0], v[1], v[2], dt, fly.holding)
        if (exercise == Exercise.KNIEBEUGEN && viewMode == VIEW_GAME && hasGravity) detectTurn(v, dt)
    }

    /**
     * Pull-ups with the phone in the pocket: putting it in and taking it out
     * shook the counter (recordings 25.12.: 32 counted, 10–11 done). Counting
     * starts once the phone has been still for 1.5 s (a soft "ready" sound) and
     * pauses at the first strong jolt; the reps of the last 1.5 s before it are
     * taken back. Simulated on the recordings: 32 → 12, 13 → 5, 13 → 5.
     */
    private fun pocketGate(event: SensorEvent) {
        val v = event.values
        val norm = kotlin.math.sqrt(v[0] * v[0] + v[1] * v[1] + v[2] * v[2])
        if (pocketArmed) {
            if (norm > POCKET_HANDLING) {
                pocketArmed = false
                stillSince = 0L
                val taken = retractRecentReps()
                logger.event("handling", taken.toFloat())
                updateStatus()
            }
            return
        }
        if (norm < POCKET_STILL) {
            if (stillSince == 0L) stillSince = event.timestamp
            else if (event.timestamp - stillSince > POCKET_STILL_NANOS) {
                pocketArmed = true
                logger.event("bereit")
                synth.playMidi(67, 0.3f, 0.6f)
                synth.playMidi(72, 0.5f, 0.6f, delaySeconds = 0.15f)
                updateStatus()
            }
        } else {
            stillSince = 0L
        }
    }

    /** Take back the reps of the last [POCKET_RETRACT_MS]; returns how many. */
    private fun retractRecentReps(): Int {
        val now = SystemClock.elapsedRealtime()
        var n = 0
        while (repTimes.isNotEmpty() && now - repTimes.last() <= POCKET_RETRACT_MS) {
            repTimes.removeLast()
            n++
        }
        if (n == 0) return 0
        count = maxOf(0, count - n)
        stats.decrement(exercise, n)
        credit.spend(minOf(n, credit.balance()))
        renderCount()
        refreshCredit()
        return n
    }

    /**
     * Squat game: a turn jump is a fast rotation about the vertical (gyroscope
     * projected on the gravity direction). The angle is integrated from the start
     * to the end of the rotation; + = counter-clockwise.
     */
    private fun detectTurn(v: FloatArray, dt: Float) {
        val gx = gravity[0]
        val gy = gravity[1]
        val gz = gravity[2]
        val norm = kotlin.math.sqrt(gx * gx + gy * gy + gz * gz)
        if (norm < 1f) return
        val yaw = (v[0] * gx + v[1] * gy + v[2] * gz) / norm
        yawSmoothed += (yaw - yawSmoothed) * (dt / (TURN_TAU + dt))
        val a = kotlin.math.abs(yawSmoothed)
        if (a > TURN_END) {
            turnAngle += yaw * dt
            turnPeak = maxOf(turnPeak, a)
        } else if (turnAngle != 0f) {
            val degrees = Math.toDegrees(turnAngle.toDouble()).toFloat()
            if (turnPeak > TURN_START && kotlin.math.abs(degrees) > TURN_MIN_DEG) {
                game?.onTurn(degrees)
                logger.event("drehung", degrees)
            }
            turnAngle = 0f
            turnPeak = 0f
        }
    }

    /**
     * Push-up photo: about halfway to the next push-up (top position), and only
     * once the proximity sensor reports the face as far.
     */
    private fun schedulePhoto(number: Int, intervalMs: Long) {
        val delay = (intervalMs / 2).coerceIn(300L, 900L)
        handler.postDelayed({ tryPhoto(number, 0) }, delay)
    }

    private fun tryPhoto(number: Int, attempt: Int) {
        val p = photos ?: return
        if (!active) return
        if (proximityNear && attempt < 4) {
            handler.postDelayed({ tryPhoto(number, attempt + 1) }, 150L)
            return
        }
        p.take("${sessionStamp}_liegestuetz_$number")
        logger.event("foto", number.toFloat())
    }

    /**
     * Curve flight: once the camera is ready, the photo rings appear on the course
     * ([withPhotos]) and the face is measured to show the arms ([withArms]).
     */
    private fun openFlightCamera(flight: FlyGame, withPhotos: Boolean, withArms: Boolean) {
        if (!withPhotos && !withArms) return
        val meter = if (withArms) FaceMeter { onFace(flight, it) } else null
        val p = TrainingPhotos(this, widest = true, photos = withPhotos, meter = meter)
        photos = p
        p.open {
            if (withArms) flight.setArms(arms.state, arms.distance)
            if (withPhotos) flight.enablePhotos { ring ->
                p.take("${sessionStamp}_rueckenheber_$ring") { flight.onPhotoSaved() }
                logger.event("foto", ring.toFloat())
            }
        }
    }

    private fun onFace(flight: FlyGame, face: FaceMeter.Reading) {
        if (!active) return
        arms.onPicture(face.eyes, face.yaw, fly.holding, face.nanos)
        flight.setArms(arms.state, arms.distance)
        logger.event("arme", face.eyes, face.yaw, face.roll, face.brightness,
            if (arms.distance.isNaN()) 0f else arms.distance * 100f)
    }

    private fun notificationText() = getString(R.string.training_notification_text, count)

    /** Pocket state and notification for pull-ups. */
    private fun updateStatus() {
        if (exercise != Exercise.KLIMMZUEGE || !active) return
        TrainingService.update(this, notificationText())
        timerTick.run()
    }

    /**
     * Squats: a real jump shows as free fall — in the air the acceleration along
     * the vertical is almost nothing or even negative. Recorded jumps, with and
     * without a turn, stay below 1 m/s² for 0.2–0.6 s. While in the air the
     * game gets the flight time so far, so it reacts at take-off; the whole
     * flight follows at the landing. Only that one is steady enough to compare
     * jumps: when the free fall ends in the air varies a lot with the arms.
     */
    private fun detectJump(nanos: Long, vertical: Float, dt: Float) {
        jumpMag = if (jumpMag.isNaN()) vertical
        else jumpMag + (vertical - jumpMag) * (dt / (JUMP_SMOOTH_TAU + dt))
        if (jumpMag < JUMP_FREE_FALL) {
            if (airborneSince == 0L) airborneSince = nanos
            val flight = (nanos - airborneSince) / 1e9f
            if (flight < JUMP_MIN_FLIGHT) return
            if (!inFlight && lastFlightNanos != 0L && nanos - lastFlightNanos < JUMP_PAUSE * 1e9f) return
            inFlight = true
            lastFlightNanos = nanos
            game?.onJump(flight)
        } else if (jumpMag >= JUMP_LANDED) {
            if (inFlight) game?.onLanded((nanos - airborneSince) / 1e9f)
            airborneSince = 0L
            inFlight = false
        }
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
        val intervalMs = if (lastRepAt != 0L) nowMs - lastRepAt else 1200L
        if (lastRepAt != 0L) game?.onRepInterval((nowMs - lastRepAt) / 1000f)
        lastRepAt = nowMs
        repTimes.addLast(nowMs)
        while (repTimes.size > 10) repTimes.removeFirst()
        if (photos != null && count % 10 == 0) schedulePhoto(count, intervalMs)
        updateStatus()
        if (viewMode == VIEW_GAME) game?.onRep(jumpStrength())

        // The pull-up game plays its own scale instead of the rep sound.
        if (game?.ownsRepSound != true) playRepSound()
        if (viewMode == VIEW_PICTURES && count % 10 == 0) showRandomImage()

        renderCount()
        refreshCredit()
    }

    /** One second held in the back-extension game: worth as much as one rep. */
    private fun countHeldSecond() {
        count += 1
        stats.increment(exercise)
        credit.add(1)
        ReminderScheduler.cancelNotification(this)
        playRepSound()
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
        countText.text = if (holdMode) {
            getString(R.string.hold_time, count / 60, count % 60)
        } else count.toString()
    }

    private fun refreshCredit() {
        val text = getString(R.string.credit_balance, credit.balance())
        creditLabel.text = text
        activeCredit.text = text
    }
}
