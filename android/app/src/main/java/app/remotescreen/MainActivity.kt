package app.remotescreen

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Typeface
import android.media.projection.MediaProjectionConfig
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.text.InputType
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.WindowInsets
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast

class MainActivity : Activity(), Hub.Listener {
    companion object {
        private const val REQ_CAPTURE = 1
        /** 기본 서버 (Render에 배포한 원격 화면 공유 사이트) */
        const val DEFAULT_SITE = "https://remote-screen-xpwb.onrender.com"
    }

    private val prefs by lazy { getSharedPreferences("settings", MODE_PRIVATE) }
    private lateinit var siteInput: EditText
    private lateinit var nameInput: EditText
    private lateinit var status: TextView
    private lateinit var linkText: TextView
    private lateinit var linkButtons: LinearLayout
    private lateinit var a11yStatus: TextView
    private lateinit var a11yButton: Button
    private lateinit var controlSwitch: Switch
    private lateinit var sessionBox: LinearLayout
    private lateinit var sessionText: TextView
    private lateinit var chatLog: TextView
    private lateinit var chatInput: EditText
    private var requestDialog: AlertDialog? = null
    private var updatingSwitch = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Hub.init(this)
        setContentView(buildUi())
        siteInput.setText(prefs.getString("site", DEFAULT_SITE))
        nameInput.setText(prefs.getString("name", ""))
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED)
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 0)
        val site = prefs.getString("site", DEFAULT_SITE) ?: DEFAULT_SITE
        if (site.isNotEmpty() && Hub.siteUrl.isEmpty()) Hub.connect(site)
    }

    override fun onResume() {
        super.onResume()
        Hub.listener = this
        refresh()
        Hub.pendingFrom?.let { onRequest(it, Hub.pendingName) }
    }

    override fun onPause() {
        super.onPause()
        Hub.listener = null
        prefs.edit().putString("name", nameInput.text.toString().trim()).apply()
    }

    // ---------- 화면 구성 ----------
    private fun dp(v: Int) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), resources.displayMetrics).toInt()

    private fun title(text: String) = TextView(this).apply {
        this.text = text; textSize = 17f; setTypeface(typeface, Typeface.BOLD); setPadding(0, dp(20), 0, dp(6))
    }
    private fun hint(text: String) = TextView(this).apply { this.text = text; textSize = 13f; alpha = 0.75f; setPadding(0, dp(2), 0, dp(6)) }
    private fun button(text: String, onClick: () -> Unit) = Button(this).apply { this.text = text; isAllCaps = false; setOnClickListener { onClick() } }
    private fun row(vararg views: View) = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
        views.forEachIndexed { i, v -> addView(v, LinearLayout.LayoutParams(if (i == 0 && v is EditText) 0 else WRAP_CONTENT, WRAP_CONTENT, if (i == 0 && v is EditText) 1f else 0f)) }
    }

    private fun buildUi(): View {
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(18), dp(8), dp(18), dp(24)) }
        col.addView(TextView(this).apply { text = "원격 화면 공유"; textSize = 24f; setTypeface(typeface, Typeface.BOLD); setPadding(0, dp(12), 0, 0) })
        status = TextView(this).apply { textSize = 14f; setPadding(0, dp(4), 0, 0) }
        col.addView(status)

        col.addView(title("1. 서버"))
        col.addView(hint("기본 서버가 들어 있어요. 바꿀 필요 없어요. (처음 연결은 서버가 깨어나느라 1분쯤 걸릴 수 있어요)"))
        siteInput = EditText(this).apply { hint = "https://…"; inputType = InputType.TYPE_TEXT_VARIATION_URI; isSingleLine = true }
        col.addView(row(siteInput, button("연결") { connectSite() }))
        nameInput = EditText(this).apply { hint = "내 이름 (상대에게 보여요, 선택)"; isSingleLine = true }
        col.addView(nameInput)

        col.addView(title("2. 공유 링크 보내기"))
        col.addView(hint("이 링크를 상대에게 보내세요. 상대가 링크를 열고 연결을 누르면 수락할지 물어봐요."))
        linkText = TextView(this).apply { textSize = 13f; setTextIsSelectable(true); typeface = Typeface.MONOSPACE }
        col.addView(linkText)
        linkButtons = row(button("링크 복사") { copyLink() }, button("메신저로 보내기") { shareLink() })
        col.addView(linkButtons)

        col.addView(title("3. 원격 조작 (선택)"))
        col.addView(hint("상대가 이 폰을 터치·입력으로 조작하게 하려면 접근성 권한을 한 번 켜 주세요."))
        a11yStatus = TextView(this).apply { textSize = 14f }
        col.addView(a11yStatus)
        a11yButton = button("접근성 설정 열기") { openA11ySettings() }
        col.addView(a11yButton)
        col.addView(hint("설정 → 접근성 → 설치된 앱 → ‘원격 화면 공유 – 원격 조작’을 켜세요.\n" +
            "‘제한된 설정’이라고 나오면: 설정 → 애플리케이션 → 원격 화면 공유 → 오른쪽 위 ⋮ → ‘제한된 설정 허용’ 후 다시 켜세요."))
        controlSwitch = Switch(this).apply {
            text = "원격 조작 허용 (공유 중에 켜고 끌 수 있어요)"; textSize = 15f
            setOnCheckedChangeListener { _, on -> if (!updatingSwitch) setControl(on) }
        }
        col.addView(controlSwitch)

        sessionBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        sessionBox.addView(title("공유 중"))
        sessionText = TextView(this).apply { textSize = 14f }
        sessionBox.addView(sessionText)
        sessionBox.addView(button("공유 중지") { ShareService.stop(this, notifyPeer = true) })
        sessionBox.addView(title("채팅"))
        chatLog = TextView(this).apply { textSize = 14f; setTextIsSelectable(true) }
        sessionBox.addView(chatLog)
        chatInput = EditText(this).apply { hint = "메시지"; isSingleLine = true }
        sessionBox.addView(row(chatInput, button("전송") { sendChat() }))
        col.addView(sessionBox)

        col.addView(hint("\n※ 모르는 사람에게 링크를 보내거나 요청을 수락하지 마세요. 고객센터·은행·수사기관을 사칭한 원격 조작 사기에 주의하세요."))

        return ScrollView(this).apply {
            addView(col, MATCH_PARENT, WRAP_CONTENT)
            // 안드로이드 15: 화면 끝까지 그려지므로 상태바·내비게이션 바 만큼 띄운다
            setOnApplyWindowInsetsListener { v, insets ->
                if (Build.VERSION.SDK_INT >= 30) {
                    val b = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.ime())
                    v.setPadding(b.left, b.top, b.right, b.bottom)
                } else @Suppress("DEPRECATION") v.setPadding(insets.systemWindowInsetLeft, insets.systemWindowInsetTop, insets.systemWindowInsetRight, insets.systemWindowInsetBottom)
                insets
            }
        }
    }

    private fun refresh() {
        status.text = "상태: ${Hub.serverState}"
        val link = Hub.shareLink
        linkText.text = link ?: if (Hub.siteUrl.isEmpty()) "먼저 사이트 주소를 입력하고 연결을 누르세요" else "서버 연결을 기다리는 중…"
        linkButtons.visibility = if (link != null) View.VISIBLE else View.GONE

        val a11y = ControlService.isEnabled(this)
        a11yStatus.text = if (a11y) "✅ 접근성 권한 켜짐" else "⚠️ 접근성 권한 꺼짐 – 켜야 원격 조작이 돼요"
        a11yButton.visibility = if (a11y) View.GONE else View.VISIBLE
        controlSwitch.isEnabled = a11y
        updatingSwitch = true
        controlSwitch.isChecked = Hub.controlAllowed && a11y
        updatingSwitch = false

        val sharing = Hub.peerId != null
        sessionBox.visibility = if (sharing) View.VISIBLE else View.GONE
        val who = Hub.peerName.ifEmpty { "상대" }
        sessionText.text = if (Hub.controlAllowed && a11y) "$who 님이 이 폰 화면을 보고 조작할 수 있어요." else "$who 님이 이 폰 화면을 보고 있어요."
    }

    // ---------- 동작 ----------
    private fun connectSite() {
        val url = Hub.normalizeUrl(siteInput.text.toString())
        if (url == null) { Toast.makeText(this, "사이트 주소를 확인해 주세요", Toast.LENGTH_SHORT).show(); return }
        siteInput.setText(url)
        prefs.edit().putString("site", url).apply()
        Hub.connect(url)
    }

    private fun copyLink() {
        val link = Hub.shareLink ?: return
        getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("link", link))
        Toast.makeText(this, "링크를 복사했어요", Toast.LENGTH_SHORT).show()
    }

    private fun shareLink() {
        val link = Hub.shareLink ?: return
        startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain")
            .putExtra(Intent.EXTRA_TEXT, "내 폰 화면 보기: $link"), "공유 링크 보내기"))
    }

    private fun openA11ySettings() {
        Toast.makeText(this, "‘원격 화면 공유 – 원격 조작’을 찾아 켜 주세요", Toast.LENGTH_LONG).show()
        startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
    }

    private fun setControl(on: Boolean) {
        Hub.controlAllowed = on
        ShareService.instance?.sendControlState()
        refresh()
    }

    private fun sendChat() {
        val t = chatInput.text.toString().trim()
        if (t.isEmpty()) return
        ShareService.instance?.sendChat(t)
        chatInput.setText("")
    }

    // ---------- 접속 요청 ----------
    override fun onRequest(from: String, name: String) {
        if (requestDialog?.isShowing == true) return
        val who = if (name.isNotEmpty()) "“$name” 님이" else "이름 없는 사용자가"
        requestDialog = AlertDialog.Builder(this)
            .setTitle("접속 요청")
            .setMessage("$who 이 폰 화면을 보려고 해요.\n\n아는 사람이 아니라면 거절하세요.")
            .setCancelable(false)
            .setNegativeButton("거절") { _, _ -> Hub.reject() }
            .setPositiveButton("수락") { _, _ -> askCapture() }
            .show()
    }

    private fun askCapture() {
        val mpm = getSystemService(MediaProjectionManager::class.java)
        // 안드로이드 14+: '앱 하나만' 말고 전체 화면을 공유해야 조작 위치가 맞는다
        val intent = if (Build.VERSION.SDK_INT >= 34) mpm.createScreenCaptureIntent(MediaProjectionConfig.createConfigForDefaultDisplay())
        else mpm.createScreenCaptureIntent()
        @Suppress("DEPRECATION")
        startActivityForResult(intent, REQ_CAPTURE)
    }

    @Deprecated("Activity API")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        @Suppress("DEPRECATION") super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != REQ_CAPTURE) return
        if (resultCode != RESULT_OK || data == null || Hub.pendingFrom == null) { Hub.reject(); return }
        prefs.edit().putString("name", nameInput.text.toString().trim()).apply()
        Hub.accepted(nameInput.text.toString().trim())
        chatLog.text = ""
        ShareService.start(this, resultCode, data)
        refresh()
    }

    override fun onStateChanged() {
        if (Hub.pendingFrom == null) { requestDialog?.dismiss(); requestDialog = null }
        refresh()
    }

    override fun onChat(text: String) {
        chatLog.append(if (chatLog.text.isEmpty()) text else "\n$text")
    }
}
