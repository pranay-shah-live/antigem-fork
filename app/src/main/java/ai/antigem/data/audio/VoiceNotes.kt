package ai.antigem.data.audio

import ai.antigem.i18n.L
import ai.antigem.MainActivity
import ai.antigem.R
import android.app.*
import android.content.Context
import android.content.Intent
import android.media.*
import android.os.*
import android.widget.Toast
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import java.io.File
import java.nio.ByteBuffer
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow

data class Recording(val owner: String, val file: File, val paused: Boolean = false,
    val seconds: Int = 0, val amplitude: Float = 0f, val finishing: Boolean = false)

object VoiceNotes {
    private const val NOTE_DIRECTORY = "Voice notes"
    val active = MutableStateFlow<Recording?>(null)
    val library = MutableStateFlow(false)
    val revision = MutableStateFlow(0)
    internal var service: VoiceNoteService? = null
    fun folder(context: Context) = File(context.filesDir, NOTE_DIRECTORY)
    fun start(context: Context, owner: String) {
        if (active.value != null) { library.value = true; return }
        val file = File(folder(context), "Voice-${System.currentTimeMillis()}.aac")
        val start = Recording(owner, file)
        if (!active.compareAndSet(null, start)) return
        try {
            AudioPlayback.command("pause")
            ContextCompat.startForegroundService(context, Intent(context, VoiceNoteService::class.java).setAction("start"))
        } catch (_: Exception) {
            active.compareAndSet(start, null)
            Toast.makeText(context, L.capture.micNeeded, Toast.LENGTH_LONG).show()
        }
    }
    fun toggle() { service?.toggle() }
    fun stop(discard: Boolean = false, done: ((File, Int) -> Unit)? = null) { service?.finishNote(discard, done) }

    // ADTS frames survive process loss. Remux complete frames without decoding or holding the recording in RAM.
    internal fun finalizeFile(input: File): File {
        val result = File(input.parentFile, input.nameWithoutExtension + ".m4a")
        val tmp = File(input.parentFile, input.nameWithoutExtension + ".tmp")
        val extractor = MediaExtractor()
        try {
            extractor.setDataSource(input.absolutePath)
            val format = extractor.getTrackFormat(0)
            extractor.selectTrack(0)
            val mux = MediaMuxer(tmp.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            try {
                val track = mux.addTrack(format)
                mux.start()
                val buffer = ByteBuffer.allocateDirect(65536)
                val info = MediaCodec.BufferInfo()
                while (true) {
                    buffer.clear()
                    val size = extractor.readSampleData(buffer, 0)
                    if (size <= 0) break
                    info.set(0, size, extractor.sampleTime, MediaCodec.BUFFER_FLAG_KEY_FRAME)
                    mux.writeSampleData(track, buffer, info)
                    if (!extractor.advance()) break
                }
                mux.stop()
            } finally { mux.release() }
            check(tmp.renameTo(result))
            input.delete()
            return result
        } finally { extractor.release(); tmp.delete() }
    }
}

@Suppress("DEPRECATION")
class VoiceNoteService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var recorder: MediaRecorder? = null
    private var sampling: Job? = null
    private var since = 0L
    private var elapsed = 0L
    private val notifications by lazy { getSystemService(NOTIFICATION_SERVICE) as NotificationManager }
    private val active get() = VoiceNotes.active

    override fun onBind(intent: Intent?) = null
    private fun notification(r: Recording): Notification {
        fun action(value: String) = PendingIntent.getService(this, 0, Intent(this, VoiceNoteService::class.java)
            .setData(android.net.Uri.fromParts("voice-note", r.file.name, null))
            .setAction(value).putExtra("id", r.file.name), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        return NotificationCompat.Builder(this, "voice-notes").setSmallIcon(R.drawable.ic_notif_jarvis)
            .setContentTitle(if (r.finishing) L.capture.saveNote else if (r.paused) L.capture.notePaused else L.capture.recording)
            .setContentIntent(PendingIntent.getActivity(this, 91, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE))
            .setOngoing(true).setOnlyAlertOnce(true).setUsesChronometer(!r.paused && !r.finishing)
            .setWhen(System.currentTimeMillis() - elapsed)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .addAction(android.R.drawable.ic_media_pause, if (r.paused) L.components.chatInputBar.resume else L.common.pause, action("toggle"))
            .addAction(android.R.drawable.ic_menu_save, L.common.save, action("save"))
            .addAction(android.R.drawable.ic_menu_delete, L.capture.discard, action("discard")).build()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val r = active.value
        if (r == null) { stopSelf(); return START_NOT_STICKY }
        if (intent?.action != "start") {
            if (intent?.getStringExtra("id") == r.file.name) when (intent?.action) {
                "toggle" -> toggle()
                "save" -> finishNote(false)
                "discard" -> finishNote(true)
            }
            return START_NOT_STICKY
        }
        if (recorder != null || r.finishing) return START_NOT_STICKY
        VoiceNotes.service = this
        try {
            if (Build.VERSION.SDK_INT >= 26) notifications.createNotificationChannel(
                NotificationChannel("voice-notes", L.capture.channelRecording, NotificationManager.IMPORTANCE_LOW))
            startForeground(4914, notification(r))
            r.file.parentFile!!.mkdirs()
            val m = if (Build.VERSION.SDK_INT >= 31) MediaRecorder(this) else MediaRecorder()
            recorder = m
            m.setAudioSource(MediaRecorder.AudioSource.MIC)
            m.setOutputFormat(MediaRecorder.OutputFormat.AAC_ADTS)
            m.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            m.setAudioEncodingBitRate(64000)
            m.setAudioSamplingRate(44100)
            m.setMaxFileSize(8L * 1024 * 1024)
            m.setOutputFile(r.file.path)
            m.setOnErrorListener { _, _, _ -> finishNote(false) }
            m.setOnInfoListener { _, what, _ -> if (what == MediaRecorder.MEDIA_RECORDER_INFO_MAX_FILESIZE_REACHED) finishNote(false) }
            m.prepare()
            m.start()
            since = SystemClock.elapsedRealtime()
            sampling = scope.launch {
                while (isActive) {
                    delay(if (active.value?.paused == true) 1000L else 125L)
                    val current = active.value ?: break
                    if (current.paused || current.finishing) continue
                    val ms = elapsed + SystemClock.elapsedRealtime() - since
                    active.value = current.copy(seconds = (ms / 1000).toInt(),
                        amplitude = (runCatching { m.maxAmplitude }.getOrDefault(0) / 22000f).coerceIn(.04f, 1f))
                }
            }
        } catch (_: Exception) {
            Toast.makeText(this, L.capture.micFailed, Toast.LENGTH_LONG).show()
            finishNote(true)
        }
        return START_NOT_STICKY
    }

    fun toggle() {
        val current = active.value?.takeUnless { it.finishing } ?: return
        val m = recorder ?: return
        try {
            if (current.paused) { m.resume(); since = SystemClock.elapsedRealtime() }
            else { m.pause(); elapsed += SystemClock.elapsedRealtime() - since }
            val updated = current.copy(paused = !current.paused)
            active.value = updated
            notifications.notify(4914, notification(updated))
        } catch (_: Exception) { finishNote(false) }
    }

    fun finishNote(discard: Boolean, done: ((File, Int) -> Unit)? = null) {
        val current = active.value?.takeUnless { it.finishing } ?: return
        val finalState = current.copy(finishing = true)
        active.value = finalState
        runCatching { notifications.notify(4914, notification(finalState)) }
        sampling?.cancel()
        val m = recorder
        recorder = null
        scope.launch {
            val saved = withContext(Dispatchers.IO + NonCancellable) {
                runCatching { m?.stop() }
                runCatching { m?.release() }
                val file = current.file
                if (discard || file.length() == 0L) { file.delete(); null }
                else runCatching { VoiceNotes.finalizeFile(file) }.getOrElse { file }
            }
            try {
                if (!discard) {
                    if (saved != null && done != null) done(saved, current.seconds)
                    else Toast.makeText(this@VoiceNoteService, if (saved == null) L.capture.noRecording else L.capture.savedRecording, Toast.LENGTH_SHORT).show()
                }
            } finally {
                VoiceNotes.revision.value++
                stopSelf()
            }
        }
    }

    override fun onDestroy() {
        scope.cancel()
        runCatching { recorder?.stop() }
        runCatching { recorder?.release() }
        VoiceNotes.service = null
        active.value = null
        super.onDestroy()
    }
}
