package app.remotescreen

import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.content.res.Configuration
import android.media.projection.MediaProjection
import android.os.Build
import android.os.Environment
import android.os.IBinder
import android.provider.MediaStore
import android.view.WindowManager
import org.json.JSONObject
import org.webrtc.DataChannel
import org.webrtc.DefaultVideoDecoderFactory
import org.webrtc.DefaultVideoEncoderFactory
import org.webrtc.EglBase
import org.webrtc.IceCandidate
import org.webrtc.MediaConstraints
import org.webrtc.MediaStream
import org.webrtc.PeerConnection
import org.webrtc.PeerConnectionFactory
import org.webrtc.RtpReceiver
import org.webrtc.ScreenCapturerAndroid
import org.webrtc.SdpObserver
import org.webrtc.SessionDescription
import org.webrtc.SurfaceTextureHelper
import org.webrtc.VideoSource
import org.webrtc.VideoTrack
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.charset.StandardCharsets

/**
 * 화면 공유 세션 (포그라운드 서비스).
 * 화면 캡처 → WebRTC 영상, 데이터 채널로 채팅·파일·조작 신호를 주고받는다.
 * 사이트의 브라우저 호스트(app.js)와 같은 순서: 호스트가 데이터 채널을 만들고 offer 를 보낸다.
 */
class ShareService : Service() {
    companion object {
        const val EXTRA_RESULT = "result"
        const val EXTRA_DATA = "data"
        private const val NOTI_ID = 1
        private const val ACTION_STOP = "stop"
        private const val MAX_SIDE = 1280

        @Volatile var instance: ShareService? = null; private set

        fun start(ctx: Context, resultCode: Int, data: Intent) {
            val i = Intent(ctx, ShareService::class.java).putExtra(EXTRA_RESULT, resultCode).putExtra(EXTRA_DATA, data)
            ctx.startForegroundService(i)
        }

        fun stop(ctx: Context, notifyPeer: Boolean) {
            val s = instance
            if (s != null) s.finish(notifyPeer) else Hub.sessionEnded()
        }
    }

    private var egl: EglBase? = null
    private var factory: PeerConnectionFactory? = null
    private var capturer: ScreenCapturerAndroid? = null
    private var textures: SurfaceTextureHelper? = null
    private var source: VideoSource? = null
    private var track: VideoTrack? = null
    private var pc: PeerConnection? = null
    private var dc: DataChannel? = null
    private var finished = false
    private var lastSize = Pair(0, 0)

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) { finish(true); return START_NOT_STICKY }
        val data: Intent? = if (Build.VERSION.SDK_INT >= 33) intent?.getParcelableExtra(EXTRA_DATA, Intent::class.java)
        else @Suppress("DEPRECATION") intent?.getParcelableExtra(EXTRA_DATA)
        if (data == null || instance != null) { stopSelf(); return START_NOT_STICKY }

        // 안드로이드 14+: 화면 캡처를 시작하기 전에 반드시 포그라운드로 올려야 한다
        if (Build.VERSION.SDK_INT >= 29) startForeground(NOTI_ID, notification(), ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)
        else startForeground(NOTI_ID, notification())
        instance = this
        try {
            startSession(data)
        } catch (e: Exception) {
            Hub.setState("화면 공유를 시작하지 못했어요: ${e.message}")
            finish(true)
        }
        return START_NOT_STICKY
    }

    private fun notification(): Notification {
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val stop = PendingIntent.getService(this, 1, Intent(this, ShareService::class.java).setAction(ACTION_STOP), PendingIntent.FLAG_IMMUTABLE)
        val who = Hub.peerName.ifEmpty { "상대" }
        return Notification.Builder(this, Hub.CH_SHARE)
            .setSmallIcon(android.R.drawable.ic_menu_view)
            .setContentTitle("화면 공유 중")
            .setContentText(if (Hub.controlAllowed) "$who 님이 보고 조작할 수 있어요" else "$who 님이 화면을 보고 있어요")
            .setContentIntent(open)
            .setOngoing(true)
            .addAction(Notification.Action.Builder(null, "공유 중지", stop).build())
            .build()
    }

    fun refreshNotification() {
        getSystemService(android.app.NotificationManager::class.java).notify(NOTI_ID, notification())
    }

    /** 현재 화면 크기를 긴 변 MAX_SIDE 이하로 줄인 캡처 크기 */
    private fun captureSize(): Pair<Int, Int> {
        val wm = getSystemService(WindowManager::class.java)
        val (w, h) = if (Build.VERSION.SDK_INT >= 30) wm.maximumWindowMetrics.bounds.let { it.width() to it.height() }
        else @Suppress("DEPRECATION") android.util.DisplayMetrics().also { wm.defaultDisplay.getRealMetrics(it) }.let { it.widthPixels to it.heightPixels }
        val k = minOf(1.0, MAX_SIDE.toDouble() / maxOf(w, h))
        return ((w * k).toInt() / 2 * 2) to ((h * k).toInt() / 2 * 2)
    }

    private fun startSession(projectionData: Intent) {
        PeerConnectionFactory.initialize(PeerConnectionFactory.InitializationOptions.builder(this).createInitializationOptions())
        val egl = EglBase.create().also { this.egl = it }
        val factory = PeerConnectionFactory.builder()
            .setVideoEncoderFactory(DefaultVideoEncoderFactory(egl.eglBaseContext, true, true))
            .setVideoDecoderFactory(DefaultVideoDecoderFactory(egl.eglBaseContext))
            .createPeerConnectionFactory().also { this.factory = it }

        val capturer = ScreenCapturerAndroid(projectionData, object : MediaProjection.Callback() {
            override fun onStop() { finish(true) } // 사용자가 시스템에서 공유를 멈춤
        }).also { this.capturer = it }
        textures = SurfaceTextureHelper.create("capture", egl.eglBaseContext)
        val source = factory.createVideoSource(true).also { this.source = it }
        capturer.initialize(textures, this, source.capturerObserver)
        lastSize = captureSize()
        capturer.startCapture(lastSize.first, lastSize.second, 30)
        val track = factory.createVideoTrack("screen", source).also { this.track = it }

        val ice = listOf(PeerConnection.IceServer.builder(listOf("stun:stun.l.google.com:19302", "stun:stun1.l.google.com:19302")).createIceServer())
        val pc = factory.createPeerConnection(PeerConnection.RTCConfiguration(ice), object : PeerConnection.Observer {
            override fun onIceCandidate(c: IceCandidate) {
                Hub.send("ice") { put("data", JSONObject().put("candidate", c.sdp).put("sdpMid", c.sdpMid).put("sdpMLineIndex", c.sdpMLineIndex)) }
            }
            override fun onConnectionChange(state: PeerConnection.PeerConnectionState) {
                if (state == PeerConnection.PeerConnectionState.FAILED) {
                    Hub.setState("연결에 실패했어요 (네트워크 환경 때문일 수 있어요)")
                    finish(true)
                }
            }
            override fun onSignalingChange(s: PeerConnection.SignalingState) {}
            override fun onIceConnectionChange(s: PeerConnection.IceConnectionState) {}
            override fun onIceConnectionReceivingChange(b: Boolean) {}
            override fun onIceGatheringChange(s: PeerConnection.IceGatheringState) {}
            override fun onIceCandidatesRemoved(c: Array<out IceCandidate>) {}
            override fun onAddStream(s: MediaStream) {}
            override fun onRemoveStream(s: MediaStream) {}
            override fun onDataChannel(d: DataChannel) {}
            override fun onRenegotiationNeeded() {}
            override fun onAddTrack(r: RtpReceiver, s: Array<out MediaStream>) {}
        }) ?: throw IllegalStateException("PeerConnection 생성 실패")
        this.pc = pc
        pc.addTrack(track, listOf("screen"))
        dc = pc.createDataChannel("data", DataChannel.Init()).also { it.registerObserver(channelObserver(it)) }

        pc.createOffer(object : SdpAdapter() {
            override fun onCreateSuccess(sdp: SessionDescription) {
                pc.setLocalDescription(object : SdpAdapter() {
                    override fun onSetSuccess() {
                        Hub.send("offer") { put("data", JSONObject().put("type", "offer").put("sdp", sdp.description)) }
                    }
                }, sdp)
            }
        }, MediaConstraints())
    }

    /** 시그널링 서버에서 온 answer / ice */
    fun onSignal(m: JSONObject) {
        val pc = pc ?: return
        val d = m.optJSONObject("data") ?: return
        when (m.optString("type")) {
            "answer" -> pc.setRemoteDescription(object : SdpAdapter() {
                override fun onSetSuccess() { main.post { remoteSet = true; pendingIce.forEach { pc.addIceCandidate(it) }; pendingIce.clear() } }
            }, SessionDescription(SessionDescription.Type.ANSWER, d.getString("sdp")))
            "ice" -> if (d.optString("candidate").isNotEmpty()) {
                val c = IceCandidate(d.optString("sdpMid"), d.optInt("sdpMLineIndex"), d.getString("candidate"))
                // answer 가 적용되기 전에 온 후보는 모아 뒀다가 넣는다
                if (remoteSet) pc.addIceCandidate(c) else pendingIce.add(c)
            }
        }
    }
    private var remoteSet = false
    private val pendingIce = mutableListOf<IceCandidate>()

    // ---------- 데이터 채널 ----------
    private fun channelObserver(ch: DataChannel) = object : DataChannel.Observer {
        override fun onBufferedAmountChange(amount: Long) {}
        override fun onStateChange() {
            if (ch.state() == DataChannel.State.OPEN) {
                Hub.chat("(채팅·파일 전송 준비 완료)")
                sendControlState()
            }
        }
        override fun onMessage(buf: DataChannel.Buffer) {
            val bytes = ByteArray(buf.data.remaining()).also { buf.data.get(it) }
            if (buf.binary) { onChunk(bytes); return }
            val m = runCatching { JSONObject(String(bytes, StandardCharsets.UTF_8)) }.getOrNull() ?: return
            when (m.optString("t")) {
                "chat" -> Hub.chat("상대: ${m.optString("text")}")
                "input" -> if (Hub.controlAllowed) m.optJSONObject("e")?.let { ControlService.instance?.handle(it) }
                "file-start" -> fileStart(m)
                "file-end" -> fileEnd()
            }
        }
    }

    private fun sendText(o: JSONObject) {
        val d = dc ?: return
        if (d.state() != DataChannel.State.OPEN) return
        d.send(DataChannel.Buffer(ByteBuffer.wrap(o.toString().toByteArray(StandardCharsets.UTF_8)), false))
    }

    fun sendChat(text: String) {
        sendText(JSONObject().put("t", "chat").put("text", text))
        Hub.chat("나: $text")
    }

    /** 조작 가능 여부를 보는 쪽에 알린다 (os=android 이면 뒤로/홈 버튼이 나온다) */
    fun sendControlState() {
        if (android.os.Looper.myLooper() != android.os.Looper.getMainLooper()) { main.post { sendControlState() }; return }
        val on = Hub.controlAllowed && ControlService.instance != null
        sendText(JSONObject().put("t", "control").put("on", on).put("os", "android"))
        refreshNotification()
    }

    // 받은 파일 → 다운로드 폴더
    private var rxName = ""
    private var rxMime = ""
    private var rxFile: File? = null
    private var rxOut: FileOutputStream? = null

    private fun fileStart(m: JSONObject) {
        rxOut?.close()
        rxName = m.optString("name").replace(Regex("[\\\\/:*?\"<>|]"), "_").ifEmpty { "file" }.take(100)
        rxMime = m.optString("mime").ifEmpty { "application/octet-stream" }
        rxFile = File.createTempFile("rx", null, cacheDir)
        rxOut = FileOutputStream(rxFile)
        Hub.chat("(파일 받는 중: $rxName)")
    }

    private fun onChunk(b: ByteArray) { rxOut?.write(b) }

    private fun fileEnd() {
        val tmp = rxFile ?: return
        rxOut?.close(); rxOut = null; rxFile = null
        try {
            if (Build.VERSION.SDK_INT >= 29) {
                val values = ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, rxName)
                    put(MediaStore.Downloads.MIME_TYPE, rxMime)
                    put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
                }
                val uri = contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: throw IllegalStateException()
                contentResolver.openOutputStream(uri)!!.use { out -> tmp.inputStream().use { it.copyTo(out) } }
            } else {
                @Suppress("DEPRECATION")
                val dir = getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)!!
                tmp.copyTo(File(dir, rxName), overwrite = true)
            }
            Hub.chat("(파일을 받았어요: 다운로드 폴더/$rxName)")
        } catch (e: Exception) {
            Hub.chat("(파일 저장 실패: $rxName)")
        } finally {
            tmp.delete()
        }
    }

    // 화면이 돌아가면 캡처 크기도 바꾼다
    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        val size = captureSize()
        if (size != lastSize) { lastSize = size; capturer?.changeCaptureFormat(size.first, size.second, 30) }
    }

    private val main = android.os.Handler(android.os.Looper.getMainLooper())

    /** 어느 스레드에서 불려도 메인 스레드에서 정리한다 (WebRTC 콜백 안에서 dispose 하면 멈춘다) */
    fun finish(notifyPeer: Boolean) {
        if (android.os.Looper.myLooper() != android.os.Looper.getMainLooper()) { main.post { finish(notifyPeer) }; return }
        if (finished) return
        finished = true
        if (notifyPeer) Hub.send("hangup")
        ControlService.instance?.cancelAll()
        runCatching { capturer?.stopCapture() }
        runCatching { dc?.unregisterObserver(); dc?.close() }
        runCatching { pc?.close() }
        runCatching { capturer?.dispose() }
        runCatching { track?.dispose(); source?.dispose() }
        runCatching { textures?.dispose() }
        runCatching { pc?.dispose() }
        runCatching { factory?.dispose() }
        runCatching { egl?.release() }
        rxOut?.close(); rxFile?.delete()
        instance = null
        Hub.sessionEnded()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        finish(true)
        super.onDestroy()
    }
}

open class SdpAdapter : SdpObserver {
    override fun onCreateSuccess(sdp: SessionDescription) {}
    override fun onSetSuccess() {}
    override fun onCreateFailure(error: String?) { Hub.setState("연결 오류: $error") }
    override fun onSetFailure(error: String?) { Hub.setState("연결 오류: $error") }
}
