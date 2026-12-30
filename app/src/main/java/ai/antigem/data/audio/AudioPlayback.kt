package ai.antigem.data.audio

import ai.antigem.MainActivity
import ai.antigem.R
import ai.antigem.data.preferences.AuthPreferences
import ai.antigem.domain.model.ChatAttachment
import android.app.*
import android.content.*
import android.media.*
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.net.Uri
import android.os.*
import android.util.Base64
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import java.io.File
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.flow.MutableStateFlow
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

data class NowPlaying(
    val id: String, val name: String, val uri: Uri? = null, val position: Int = 0,
    val duration: Int = 0, val playing: Boolean = false, val speed: Float = 1f,
    val loading: Boolean = true
)

/** Only a single source can be pending. Never parcel audio or credentials into intents. */
object AudioPlayback {
    internal val pending = AtomicReference<ChatAttachment?>()
    val state = MutableStateFlow<NowPlaying?>(null)
    internal var service: AudioService? = null

    fun open(context: Context, uri: Uri, name: String) =
        play(context, ChatAttachment(name = name, path = "", localUri = uri.toString(), isAudio = true))

    fun play(context: Context, attachment: ChatAttachment) {
        pending.set(attachment)
        try {
            ContextCompat.startForegroundService(context, Intent(context, AudioService::class.java).setAction("open"))
        } catch (_: Exception) {
            pending.compareAndSet(attachment, null)
            android.widget.Toast.makeText(context, "Cannot start playback", android.widget.Toast.LENGTH_SHORT).show()
        }
    }
    fun command(action: String, value: Int = 0) = service?.command(action, value)
}

@Suppress("DEPRECATION")
class AudioService : Service() {
    private val state get() = AudioPlayback.state
    private lateinit var thread: HandlerThread
    private lateinit var worker: Handler
    private lateinit var session: MediaSession
    private val audio by lazy { getSystemService(AUDIO_SERVICE) as AudioManager }
    private val notifications by lazy { getSystemService(NOTIFICATION_SERVICE) as NotificationManager }
    private var player: MediaPlayer? = null
    private var scratch: File? = null
    private var focus = false
    @Volatile private var closed = false
    private val focusListener = AudioManager.OnAudioFocusChangeListener { if (it < 0) command("pause") }
    private val unplugged = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) { command("pause") }
    }

    override fun onBind(intent: Intent?) = null

    override fun onCreate() {
        super.onCreate()
        thread = HandlerThread("voice-playback").apply { start() }
        worker = Handler(thread.looper)
        AudioPlayback.service = this
        if (Build.VERSION.SDK_INT >= 26) notifications.createNotificationChannel(
            NotificationChannel("audio-player", "Audio playback", NotificationManager.IMPORTANCE_LOW))
        ContextCompat.registerReceiver(this, unplugged, IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY), ContextCompat.RECEIVER_NOT_EXPORTED)
        session = MediaSession(this, "AntiGem audio").apply {
            setCallback(object : MediaSession.Callback() {
                override fun onPlay() { command("play") }
                override fun onPause() { command("pause") }
                override fun onStop() { command("close") }
                override fun onSeekTo(pos: Long) { command("seek", pos.toInt()) }
            })
            isActive = true
        }
    }

    private fun notification(s: NowPlaying): Notification {
        fun button(action: String) = PendingIntent.getService(this, 0, Intent(this, AudioService::class.java).setAction(action),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        return NotificationCompat.Builder(this, "audio-player")
            .setSmallIcon(R.drawable.ic_notif_jarvis).setContentTitle(s.name)
            .setContentText(if (s.loading) "Loading audio…" else if (s.playing) "Playing · ${s.speed}×" else "Paused")
            .setContentIntent(PendingIntent.getActivity(this, 90, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE))
            .setOnlyAlertOnce(true).setOngoing(true).setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .addAction(android.R.drawable.ic_media_rew, "−10 s", button("back"))
            .addAction(if (s.playing) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play,
                if (s.playing) "Pause" else "Play", button("toggle"))
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Close", button("close")).build()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == "open") {
            val source = AudioPlayback.pending.getAndSet(null)
            val initial = NowPlaying(source?.id.orEmpty(), source?.name ?: "Audio")
            try { startForeground(4913, notification(initial)) }
            catch (_: Exception) { stopSelf(); return START_NOT_STICKY }
            if (source != null) worker.post { if (!closed) open(source, initial) }
        } else if (state.value == null) stopSelf()
        else command(intent?.action.orEmpty())
        return START_NOT_STICKY
    }

    private fun open(source: ChatAttachment, initial: NowPlaying) {
        release()
        val mp = MediaPlayer()
        player = mp
        state.value = initial
        try {
            mp.setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
            val local = source.localUri?.let(Uri::parse)
            val data = source.base64
            val path = source.path
            val uri = when {
                local?.scheme == "content" -> local
                local?.scheme == "file" && File(local.path.orEmpty()).isFile -> local
                path.isNotBlank() && File(path).isFile -> Uri.fromFile(File(path))
                !data.isNullOrBlank() -> {
                    require(data.length <= 32 * 1024 * 1024)
                    val folder = File(cacheDir, "audio-preview").apply { mkdirs() }
                    folder.listFiles()?.filter { it.lastModified() < System.currentTimeMillis() - 86400000 }?.forEach { it.delete() }
                    val ext = source.name.substringAfterLast('.', "").takeIf { it.matches(Regex("[A-Za-z0-9]{2,5}")) } ?: "m4a"
                    val f = File.createTempFile("playing-", ".$ext", folder)
                    scratch = f
                    f.outputStream().use { out ->
                        var i = 0
                        val block = StringBuilder(32768)
                        while (i < data.length) {
                            val ch = data[i++]
                            if (!ch.isWhitespace()) block.append(ch)
                            if (block.length == 32768 || i == data.length) {
                                out.write(Base64.decode(block.toString(), Base64.DEFAULT))
                                block.clear()
                            }
                        }
                    }
                    Uri.fromFile(f)
                }
                else -> null
            }
            if (uri != null) {
                mp.setDataSource(this, uri)
                val shareUri = if (uri.scheme == "file") runCatching {
                    androidx.core.content.FileProvider.getUriForFile(this, "$packageName.fileprovider", File(uri.path!!))
                }.getOrNull() else uri
                state.value = initial.copy(uri = shareUri)
            } else {
                val base = AuthPreferences.currentBridgeHttpUrl.trimEnd('/')
                val url = source.url?.takeIf { it.toHttpUrlOrNull() != null }?.let { AuthPreferences.rebaseBridgeUrl(it) }
                    ?: path.takeIf { it.toHttpUrlOrNull() != null }
                    ?: "$base/api/file/read?path=" + java.net.URLEncoder.encode(path, "UTF-8")
                val u = checkNotNull(url.toHttpUrlOrNull())
                val b = base.toHttpUrlOrNull()
                if (b != null && b.host == u.host && b.port == u.port && b.scheme == u.scheme) {
                    mp.setDataSource(this, Uri.parse(url), buildMap {
                        put(AuthPreferences.currentFramedHeader, "true")
                        put("android-allow-cross-domain-redirect", "0")
                        AuthPreferences.edgeHeader()?.let { (name, value) -> put(name, value) }
                    })
                } else mp.setDataSource(url)
            }
            mp.setOnErrorListener { p, _, _ -> if (player === p) fail(); true }
            mp.setOnPreparedListener { p ->
                if (player === p && !closed) {
                    state.value = state.value?.copy(duration = p.duration.coerceAtLeast(0), loading = false)
                    command("play")
                }
            }
            mp.setOnCompletionListener { p ->
                if (player === p) { p.seekTo(0); command("pause") }
            }
            mp.prepareAsync()
            worker.postDelayed(timeout, 30000)
        } catch (_: Exception) { fail() }
    }

    private val timeout = Runnable { if (state.value?.loading == true) fail() }
    private val idle = Runnable { if (state.value?.playing == false) stopSelf() }
    private val tick = object : Runnable {
        override fun run() {
            val mp = player ?: return
            if (closed) return
            runCatching { state.value = state.value?.copy(position = mp.currentPosition.coerceAtLeast(0)) }
            if (state.value?.playing == true) worker.postDelayed(this, 500)
        }
    }

    fun command(action: String, value: Int = 0) {
        worker.post {
            if (closed) return@post
            if (action == "close") { stopSelf(); return@post }
            val s = state.value ?: return@post
            val mp = player ?: return@post
            if (s.loading) return@post
            try {
                var next = s
                when (action) {
                    "toggle", "play", "pause" -> {
                        val play = if (action == "toggle") !s.playing else action == "play"
                        if (play && !focus) focus = audio.requestAudioFocus(focusListener, AudioManager.STREAM_MUSIC,
                            AudioManager.AUDIOFOCUS_GAIN) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
                        if (play && focus) mp.start() else {
                            if (mp.isPlaying) mp.pause()
                            abandon()
                        }
                        next = s.copy(playing = play && focus, position = mp.currentPosition)
                    }
                    "seek", "back", "forward" -> {
                        val target = when (action) { "back" -> s.position - 10000; "forward" -> s.position + 10000; else -> value }
                        next = s.copy(position = target.coerceIn(0, s.duration))
                        mp.seekTo(next.position)
                    }
                    "speed" -> {
                        val speed = if (s.speed >= 2f) 1f else s.speed + .25f
                        if (!s.playing) return@post
                        mp.playbackParams = mp.playbackParams.setSpeed(speed)
                        next = s.copy(speed = speed)
                    }
                }
                if (closed) return@post
                state.value = next
                worker.removeCallbacks(tick)
                worker.removeCallbacks(idle)
                if (next.playing) worker.postDelayed(tick, 500) else worker.postDelayed(idle, 300000)
                session.setMetadata(MediaMetadata.Builder().putString(MediaMetadata.METADATA_KEY_TITLE, next.name)
                    .putLong(MediaMetadata.METADATA_KEY_DURATION, next.duration.toLong()).build())
                session.setPlaybackState(PlaybackState.Builder().setActions(PlaybackState.ACTION_PLAY or PlaybackState.ACTION_PAUSE or
                    PlaybackState.ACTION_SEEK_TO or PlaybackState.ACTION_STOP)
                    .setState(if (next.playing) PlaybackState.STATE_PLAYING else PlaybackState.STATE_PAUSED,
                        next.position.toLong(), next.speed).build())
                notifications.notify(4913, notification(next))
            } catch (_: Exception) { fail() }
        }
    }

    private fun abandon() {
        if (focus) audio.abandonAudioFocus(focusListener)
        focus = false
    }
    private fun release() {
        worker.removeCallbacks(tick)
        worker.removeCallbacks(idle)
        worker.removeCallbacks(timeout)
        player?.release()
        player = null
        abandon()
        // A pending share or the external player may still hold the content URI.
        scratch = null
    }
    private fun fail() {
        release()
        Handler(Looper.getMainLooper()).post {
            if (!closed) {
                android.widget.Toast.makeText(this, "Audio unavailable. Try opening externally.", android.widget.Toast.LENGTH_LONG).show()
                stopSelf()
            }
        }
    }
    override fun onDestroy() {
        closed = true
        AudioPlayback.service = null
        state.value = null
        unregisterReceiver(unplugged)
        worker.post { release(); session.release(); thread.quitSafely() }
        super.onDestroy()
    }
}
