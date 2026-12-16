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
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.concurrent.TimeUnit

/**
 * 시그널링 서버 연결 + 앱 전체 상태.
 * 사이트(server.js)와 같은 규칙: hello / request / accept / reject / offer / answer / ice / hangup
 */
object Hub {
    interface Listener {
        fun onStateChanged()
        fun onChat(text: String)
    }

    const val CH_REQUEST = "request"
    const val CH_SHARE = "share"
    private const val NOTI_REQUEST = 2

    private val main = Handler(Looper.getMainLooper())
    private val http = OkHttpClient.Builder().pingInterval(20, TimeUnit.SECONDS).build()
    private lateinit var app: Context
    private val prefs by lazy { app.getSharedPreferences("settings", Context.MODE_PRIVATE) }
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

    /** 무인 접속이 켜져 있는지 (화면 캡처를 계속 유지하고, 비밀번호가 맞으면 바로 연결) */
    var unattended = false; private set
    private var failCount = 0
    private var lockUntil = 0L

    /** 서버에 등록된 별명 (등록 안 됐으면 null) / 등록 실패 안내 */
    var aliasActive: String? = null; private set
    var aliasError: String? = null; private set
    /** 정해 둔 별명 (폰에 저장) */
    val alias: String? get() = prefs.getString("alias", null)
    const val MIN_PW = 8
    /** 비밀번호가 8자 이상으로 정해졌는지 (별명 접속은 누구나 별명을 추측할 수 있어서 긴 비밀번호가 필요) */
    val passwordStrong get() = hasPassword && prefs.getBoolean("pwStrong", false)

    /** 별명을 정하고 서버에 등록한다 */
    fun setAlias(name: String) {
        prefs.edit().putString("alias", name.trim()).apply()
        aliasActive = null; aliasError = null
        sendAlias()
        main.post { listener?.onStateChanged() }
    }
    private fun sendAlias() {
        val a = alias ?: return
        if (myId == null) return
        if (!passwordStrong) { aliasError = "별명으로 접속받으려면 비밀번호를 ${MIN_PW}자 이상으로 다시 정해 주세요."; return }
        send("alias") { put("name", a) }
    }

    /** 기기 키 (앱을 다시 켜도 같도록 폰에 저장. 별명과 기기 목록이 이 키로 이 폰을 알아본다) */
    private fun linkId(): Pair<String, String> {
        var id = prefs.getString("linkId", null)
        var key = prefs.getString("linkKey", null)
        if (id == null || key == null) {
            id = randomToken(12); key = randomToken(24)
            prefs.edit().putString("linkId", id).putString("linkKey", key).apply()
        }
        return id to key
    }
    private fun randomToken(bytes: Int): String {
        val b = ByteArray(bytes).also { SecureRandom().nextBytes(it) }
        return android.util.Base64.encodeToString(b, android.util.Base64.URL_SAFE or android.util.Base64.NO_PADDING or android.util.Base64.NO_WRAP)
    }

    // ---------- 무인 접속 비밀번호 (폰 안에만 저장, 해시로) ----------
    private fun hash(pw: String): String {
        val salt = prefs.getString("pwSalt", null) ?: randomToken(16).also { prefs.edit().putString("pwSalt", it).apply() }
        val d = MessageDigest.getInstance("SHA-256").digest((salt + pw).toByteArray(Charsets.UTF_8))
        return d.joinToString("") { "%02x".format(it) }
    }
    val hasPassword get() = prefs.getString("pwHash", null) != null
    fun setPassword(pw: String) {
        prefs.edit().remove("pwSalt").apply()
        prefs.edit().putString("pwHash", hash(pw)).putBoolean("pwStrong", pw.length >= MIN_PW).apply()
        failCount = 0; lockUntil = 0
        if (aliasActive == null) sendAlias()
    }
    private fun checkPassword(pw: String): Boolean {
        val saved = prefs.getString("pwHash", null) ?: return false
        return MessageDigest.isEqual(saved.toByteArray(), hash(pw).toByteArray())
    }

    fun setUnattended(on: Boolean) {
        if (unattended == on) return
        unattended = on
        setState(serverState)
    }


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
        val (id, key) = linkId()
        val wsUrl = url.replaceFirst("https://", "wss://").replaceFirst("http://", "ws://") + "/ws?id=$id&key=$key"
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
        aliasActive = null
    }

    private fun onClosed(msg: String) {
        ws = null
        myId = null
        aliasActive = null
        ShareService.instance?.endPeer(false)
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
            "hello" -> { myId = m.getString("id"); sendAlias(); setState("준비됨") }
            "alias" -> {
                if (m.optBoolean("ok")) { aliasActive = m.optString("name"); aliasError = null }
                else { aliasActive = null; aliasError = m.optString("text") }
                main.post { listener?.onStateChanged() }
            }
            "request" -> {
                val from = m.getString("from")
                if (peerId != null) { send("notice") { put("to", from); put("text", "지금 다른 사람이 연결 중이에요.") }; return }
                val pw = m.optString("pw")
                pendingName = m.optString("name")
                if (ShareService.instance == null) {
                    send("notice") { put("to", from); put("text", "상대 폰이 아직 준비되지 않았어요. 앱을 열어 달라고 하세요.") }
                    return
                }
                val now = System.currentTimeMillis()
                when {
                    now < lockUntil -> send("notice") { put("to", from); put("text", "비밀번호를 여러 번 틀려서 잠시 막혔어요. 잠시 뒤 다시 시도하세요.") }
                    pw.isEmpty() -> send("notice") { put("to", from); put("text", "비밀번호를 넣어 주세요.") }
                    checkPassword(pw) -> { failCount = 0; pendingFrom = from; autoAccept() }
                    else -> {
                        failCount++
                        if (failCount >= 5) { lockUntil = now + 10 * 60_000; failCount = 0 }
                        send("notice") { put("to", from); put("text", "비밀번호가 틀렸어요.") }
                        notify("비밀번호가 틀린 접속 시도", "${pendingName.ifEmpty { "누군가" }} 가 접속을 시도했어요")
                    }
                }
            }
            "cancel" -> if (pendingFrom == m.optString("from")) { clearRequest(); listener?.onStateChanged() }
            "answer", "ice" -> ShareService.instance?.onSignal(m)
            "hangup" -> ShareService.instance?.endPeer(false) ?: sessionEnded()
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

    /** 비밀번호가 맞음 → 수락 없이 바로 연결 */
    private fun autoAccept() {
        val name = pendingName
        accepted("")
        controlAllowed = ControlService.instance != null
        ShareService.instance?.startPeer()
        notify("무인 접속으로 연결됨", "${name.ifEmpty { "상대" }} 님이 비밀번호로 접속했어요")
        main.post { listener?.onStateChanged() }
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

    private fun notify(title: String, text: String) {
        val open = PendingIntent.getActivity(app, 1, Intent(app, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val n = android.app.Notification.Builder(app, CH_REQUEST)
            .setSmallIcon(android.R.drawable.ic_menu_view)
            .setContentTitle(title).setContentText(text)
            .setContentIntent(open).setAutoCancel(true).build()
        runCatching { app.getSystemService(NotificationManager::class.java).notify(3, n) }
    }

}
