package com.webseitenblockierer.app

import android.content.Context
import android.content.Intent
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorManager
import android.os.Build
import android.os.SystemClock
import androidx.core.content.FileProvider
import java.io.BufferedWriter
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * "Bewegungen aufzeichnen": writes the raw sensor data of a training session to
 * a CSV file, so the rep counting and the game control can be tuned on real
 * movements. One file per session; all files can be shared as one ZIP.
 *
 * Line format: `t_ms,typ,werte…` — see the header written by [start].
 */
class MotionLogger(private val context: Context) {

    companion object {
        /** Logged sensors and their short name in the file. */
        val SENSORS = listOf(
            Sensor.TYPE_ACCELEROMETER to "acc",
            Sensor.TYPE_LINEAR_ACCELERATION to "lin",
            Sensor.TYPE_GRAVITY to "grav",
            Sensor.TYPE_GYROSCOPE to "gyro",
            Sensor.TYPE_ROTATION_VECTOR to "rot",
            Sensor.TYPE_GAME_ROTATION_VECTOR to "grot",
            Sensor.TYPE_PROXIMITY to "prox"
        )
        private val NAMES = SENSORS.toMap()

        private const val DIR = "bewegungen"
        private const val EXPORT_DIR = "export"

        fun dir(context: Context) = File(context.filesDir, DIR)

        fun files(context: Context): List<File> =
            dir(context).listFiles { f -> f.name.endsWith(".csv") }?.sortedBy { it.name }
                ?: emptyList()

        fun totalBytes(context: Context): Long = files(context).sumOf { it.length() }

        fun deleteAll(context: Context) {
            files(context).forEach { it.delete() }
        }

        /** Pack all recordings into one ZIP and open the share menu. False if there are none. */
        fun share(context: Context): Boolean {
            val files = files(context)
            if (files.isEmpty()) return false
            val exportDir = File(context.cacheDir, EXPORT_DIR).apply { mkdirs() }
            val zip = File(exportDir, "bewegungen.zip")
            ZipOutputStream(zip.outputStream().buffered()).use { out ->
                for (file in files) {
                    out.putNextEntry(ZipEntry(file.name))
                    file.inputStream().use { it.copyTo(out) }
                    out.closeEntry()
                }
            }
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", zip)
            val send = Intent(Intent.ACTION_SEND).apply {
                type = "application/zip"
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_SUBJECT, "Bewegungsaufzeichnungen")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(Intent.createChooser(send, null))
            return true
        }
    }

    private var writer: BufferedWriter? = null
    private var t0 = 0L
    private var lastEventNanos = 0L
    private val rotation = FloatArray(9)
    private val orientation = FloatArray(3)
    private val line = StringBuilder(96)

    val isActive: Boolean get() = writer != null

    fun start(exercise: Exercise, sensorManager: SensorManager) {
        stop()
        val dir = dir(context).apply { mkdirs() }
        val now = Date()
        val stamp = SimpleDateFormat("yyyy-MM-dd_HH-mm-ss", Locale.US).format(now)
        val file = File(dir, "${stamp}_${exercise.name.lowercase(Locale.ROOT)}.csv")
        val w = try {
            file.bufferedWriter()
        } catch (_: Exception) {
            return
        }
        t0 = SystemClock.elapsedRealtimeNanos()
        lastEventNanos = 0L
        w.write("# Webseitenblockierer – Bewegungsaufzeichnung\n")
        w.write("# uebung=${exercise.label}\n")
        w.write("# start=${SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(now)}\n")
        w.write("# geraet=${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE}\n")
        w.write("# zaehlachse=${exercise.axis?.let { "xyz"[it] } ?: "keine (Antippen)"}\n")
        for ((type, name) in SENSORS) {
            val s = sensorManager.getDefaultSensor(type)
            if (s == null) {
                w.write("# sensor $name: fehlt\n")
            } else {
                w.write("# sensor $name: ${s.name} (${s.vendor}), max=${s.maximumRange}, aufloesung=${s.resolution}\n")
            }
        }
        w.write("# spalten: t_ms,typ,werte\n")
        w.write("#  acc/lin/grav: x,y,z in m/s²   gyro: x,y,z in rad/s\n")
        w.write("#  rot/grot: Rotationsvektor x,y,z,w   ori: Azimut,Neigung vorn/hinten,Neigung seitlich in Grad (aus rot)\n")
        w.write("#  prox: Annaeherung in cm (meist nur 0 = nah oder max = fern)\n")
        w.write("#  rep: gezaehlte Wiederholung (Nummer)   rh: geglaettet,ruhelage,schwelle_unten,schwelle_oben\n")
        w.write("#  bereit: Klimmzug-Zaehlung aktiv (Handy ruhig)   handling: Handy bewegt, Zaehlung pausiert, zurueckgenommene Wdh.\n")
        w.write("#  drehung: Drehung um die Senkrechte in Grad (+ = gegen den Uhrzeigersinn)   foto: Foto (Nummer der Liegestuetze bzw. des Tors)\n")
        w.write("#  haltung: Rueckenheber-Spiel, gemessene Ausgangshaltung in Grad (0 = aufrecht, + = nach vorn gekippt)\n")
        w.write("#  zittern: Rueckenheber-Spiel, Zittern der ganzen Runde in Grad (am Ende)\n")
        w.write("#  arme: Rueckenheber-Spiel, Gesicht in der Frontkamera: Augenabstand in Bildpunkten (0 = kein Gesicht),Kopf seitlich gedreht und geneigt in Grad,Bildhelligkeit 0-255,angezeigter Abstand in % vom Start (0 = noch keiner)\n")
        writer = w
    }

    fun sensor(event: SensorEvent) {
        val w = writer ?: return
        val name = NAMES[event.sensor.type] ?: return
        lastEventNanos = event.timestamp
        val t = (event.timestamp - t0) / 1_000_000
        val v = event.values
        val n = when (name) {
            "rot", "grot" -> minOf(v.size, 4)
            "prox" -> 1
            else -> minOf(v.size, 3)
        }
        write(w, t, name, v, n)

        if (name == "rot") {
            SensorManager.getRotationMatrixFromVector(rotation, v)
            SensorManager.getOrientation(rotation, orientation)
            for (i in 0..2) orientation[i] = Math.toDegrees(orientation[i].toDouble()).toFloat()
            write(w, t, "ori", orientation, 3)
        }
    }

    /** A derived value or event, e.g. a counted rep. */
    fun event(name: String, vararg values: Float) {
        val w = writer ?: return
        val nanos = if (lastEventNanos != 0L) lastEventNanos else SystemClock.elapsedRealtimeNanos()
        write(w, (nanos - t0) / 1_000_000, name, values, values.size)
    }

    private fun write(w: BufferedWriter, t: Long, name: String, v: FloatArray, n: Int) {
        line.setLength(0)
        line.append(t).append(',').append(name)
        for (i in 0 until n) line.append(',').append(v[i])
        line.append('\n')
        try {
            w.write(line.toString())
        } catch (_: Exception) {
        }
    }

    fun stop() {
        try {
            writer?.close()
        } catch (_: Exception) {
        }
        writer = null
    }
}
