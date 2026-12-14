package app.remotescreen

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/**
 * 시그널링 서버 연결 + 앱 전체 상태.
 * 사이트(server.js)와 같은 규칙: hello / request / accept / reject / offer / answer / ice / hangup
 */
object Hub {
    interface Listener {
        fun onStateChanged()
        fun onRequest(from: String, name: String)
        fun onChat(text: String)
    }

    const val CH_REQUEST = "request"
    const val CH_SHARE = "share"
    private const val NOTI_REQUEST = 2

    private val main = Handler(Looper.getMainLooper())
    private val http = OkHttpClient.Builder().pingInterval(20, TimeUnit.SECONDS).build()
    private lateinit var app: Context
    private var ws: WebSocket? = null
    private var reconnect: Runnable? = null

    var listener: Listener? = null
    var siteUrl = ""; private set
    var myId: String? = null; private set
    var serverState = "연결 안 됨"; private set
    var pendingFrom: String? = null; private set
    var pendingName = ""; private set
    var peerName = ""; private set
    /** 화면 공유 중인 상대 (없으면 null) */
    var peerId: String? = null; private set
    /** 사용자가 "원격 조작 허용"을 켰는지 */
    var controlAllowed = false

    val shareLink: String? get() = myId?.let { "$siteUrl/#$it" }

    fun init(ctx: Context) {
        if (::app.isInitialized) return
        app = ctx.applicationContext
        val nm = app.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CH_REQUEST, "접속 요청", NotificationManager.IMPORTANCE_HIGH))
        nm.createNotificationChannel(NotificationChannel(CH_SHARE, "화면 공유 중", NotificationManager.IMPORTANCE_LOW))
    }

    /** "example.com", "https://example.com/" → "https://example.com" */
    fun normalizeUrl(input: String): String? {
        var s = input.trim().trimEnd('/')
        if (s.isEmpty()) return null
        if (!s.startsWith("http://") && !s.startsWith("https://")) s = "https://$s"
        val u = android.net.Uri.parse(s)
        if (u.host.isNullOrEmpty()) return null
        return "${u.scheme}://${u.authority}"
    }

    fun connect(url: String) {
        siteUrl = url
        disconnect()
        setState("서버에 연결 중…")
        val wsUrl = url.replaceFirst("https://", "wss://").replaceFirst("http://", "ws://") + "/ws"
        ws = http.newWebSocket(Request.Builder().url(wsUrl).build(), object : WebSocketListener() {
            override fun onMessage(webSocket: WebSocket, text: String) {
                main.post { if (webSocket == ws) onSignal(JSONObject(text)) }
            }
            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                main.post { if (webSocket == ws) onClosed("서버에 연결할 수 없어요 (${t.message ?: "오류"})") }
            }
            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                main.post { if (webSocket == ws) onClosed("서버 연결이 끊어졌어요") }
            }
        })
    }

    fun disconnect() {
        reconnect?.let { main.removeCallbacks(it) }
        reconnect = null
        ws?.let { ws = null; it.close(1000, null) }
        myId = null
    }

    private fun onClosed(msg: String) {
        ws = null
        myId = null
        ShareService.stop(app, notifyPeer = false)
        setState("$msg – 다시 연결 중…")
        reconnect = Runnable { if (siteUrl.isNotEmpty()) connect(siteUrl) }.also { main.postDelayed(it, 3000) }
    }

    fun send(type: String, build: JSONObject.() -> Unit = {}) {
        val o = JSONObject().put("type", type)
        o.build()
        ws?.send(o.toString())
    }

    private fun onSignal(m: JSONObject) {
        when (m.optString("type")) {
            "hello" -> { myId = m.getString("id"); setState("준비됨") }
            "request" -> {
                val from = m.getString("from")
                if (peerId != null || pendingFrom != null) { send("reject") { put("to", from) }; return }
                pendingFrom = from
                pendingName = m.optString("name")
                showRequestNotification()
                listener?.onRequest(from, pendingName)
            }
            "cancel" -> if (pendingFrom == m.optString("from")) { clearRequest(); listener?.onStateChanged() }
            "answer", "ice" -> ShareService.instance?.onSignal(m)
            "hangup" -> ShareService.stop(app, notifyPeer = false)
            "error" -> setState("오류: ${m.optString("text")}")
        }
    }

    fun clearRequest() {
        pendingFrom = null
        app.getSystemService(NotificationManager::class.java).cancel(NOTI_REQUEST)
    }

    fun reject() {
        pendingFrom?.let { from -> send("reject") { put("to", from) } }
        clearRequest()
        listener?.onStateChanged()
    }

    /** 화면 녹화 허락을 받은 뒤 호출: 서버에 수락을 알리고 세션을 시작한 상태로 둔다 */
    fun accepted(myName: String): String? {
        val from = pendingFrom ?: return null
        peerId = from
        peerName = pendingName
        clearRequest()
        send("accept") { put("to", from); put("name", myName) }
        setState("공유 중")
        return from
    }

    fun sessionEnded() {
        peerId = null
        controlAllowed = false
        setState(if (myId != null) "준비됨" else serverState)
    }

    fun chat(text: String) = main.post { listener?.onChat(text) }

    fun setState(s: String) {
        serverState = s
        main.post { listener?.onStateChanged() }
    }

    private fun showRequestNotification() {
        val nm = app.getSystemService(NotificationManager::class.java)
        val open = PendingIntent.getActivity(
            app, 0, Intent(app, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val who = if (pendingName.isNotEmpty()) "“$pendingName” 님이" else "누군가"
        val n = android.app.Notification.Builder(app, CH_REQUEST)
            .setSmallIcon(android.R.drawable.ic_menu_view)
            .setContentTitle("접속 요청")
            .setContentText("$who 내 화면을 보려고 해요. 눌러서 수락/거절")
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        runCatching { nm.notify(NOTI_REQUEST, n) }
    }
}
