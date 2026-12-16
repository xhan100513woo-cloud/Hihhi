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
import android.os.PowerManager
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
import android.widget.TextView
import android.widget.Toast

/**
 * 한 화면: 비밀번호 설정 · 별명 정하기 · 접근성 허용 · 접속 방법 보내기.
 * 앱을 열면 (비밀번호가 있으면) 화면 공유를 자동으로 켜서, 상대가 사이트에서 별명+비밀번호로 바로 연결·조작할 수 있다.
 */
class MainActivity : Activity(), Hub.Listener {
    companion object {
        private const val REQ_STANDBY = 1
        const val DEFAULT_SITE = "https://remote-screen-xpwb.onrender.com"
    }

    private val prefs by lazy { getSharedPreferences("settings", MODE_PRIVATE) }
    private lateinit var status: TextView
    private lateinit var pwInput: EditText
    private lateinit var pwStatus: TextView
    private lateinit var a11yButton: Button
    private lateinit var a11yStatus: TextView
    private lateinit var aliasInput: EditText
    private lateinit var aliasStatus: TextView
    private lateinit var sendButton: Button
    private var askedThisLaunch = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Hub.init(this)
        setContentView(buildUi())
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED)
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 0)
        Hub.connect(Hub.normalizeUrl(DEFAULT_SITE)!!)
    }

    override fun onResume() {
        super.onResume()
        Hub.listener = this
        refresh()
        maybeAutoStart()
    }

    override fun onPause() {
        super.onPause()
        Hub.listener = null
    }

    /** 비밀번호가 있고 아직 공유가 안 켜졌으면, 화면 녹화 허락을 한 번 물어 자동으로 켠다 */
    private fun maybeAutoStart() {
        if (askedThisLaunch || Hub.unattended || ShareService.instance != null) return
        if (!Hub.hasPassword) return
        askedThisLaunch = true
        startSharing()
    }

    // ---------- 화면 ----------
    private fun dp(v: Int) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), resources.displayMetrics).toInt()
    private fun title(t: String) = TextView(this).apply { text = t; textSize = 16f; setTypeface(typeface, Typeface.BOLD); setPadding(0, dp(22), 0, dp(6)) }
    private fun hint(t: String) = TextView(this).apply { text = t; textSize = 13f; alpha = 0.7f; setPadding(0, dp(2), 0, dp(4)) }
    private fun button(t: String, onClick: () -> Unit) = Button(this).apply { text = t; isAllCaps = false; setOnClickListener { onClick() } }
    private fun row(vararg views: View) = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
        views.forEachIndexed { i, v ->
            val grow = i == 0 && v is EditText
            addView(v, LinearLayout.LayoutParams(if (grow) 0 else WRAP_CONTENT, WRAP_CONTENT, if (grow) 1f else 0f))
        }
    }

    private fun buildUi(): View {
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(20), dp(10), dp(20), dp(28)) }

        col.addView(TextView(this).apply {
            text = getString(R.string.app_name); textSize = 26f; setTypeface(typeface, Typeface.BOLD); gravity = Gravity.CENTER; setPadding(0, dp(14), 0, dp(2))
        })
        status = TextView(this).apply { textSize = 14f; gravity = Gravity.CENTER; setPadding(0, 0, 0, dp(4)); setOnClickListener { startSharing() } }
        col.addView(status)

        col.addView(title("비밀번호"))
        col.addView(hint("이 비밀번호를 아는 사람만 이 폰에 연결할 수 있어요. 폰 안에만 저장돼요."))
        pwInput = EditText(this).apply {
            hint = "비밀번호 (${Hub.MIN_PW}자 이상)"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            isSingleLine = true
        }
        pwStatus = TextView(this).apply { textSize = 13f; alpha = 0.85f; setPadding(0, dp(4), 0, 0) }
        col.addView(row(pwInput, button("저장") { savePassword() }))
        col.addView(pwStatus)

        col.addView(title("별명"))
        col.addView(hint("상대는 사이트에서 이 별명과 비밀번호로 접속해요. 예: 엄마폰, 내폰 (2~20자)"))
        aliasInput = EditText(this).apply {
            hint = "별명"
            inputType = InputType.TYPE_CLASS_TEXT
            isSingleLine = true
            filters = arrayOf(android.text.InputFilter.LengthFilter(20))
            setText(Hub.alias ?: "")
        }
        aliasStatus = TextView(this).apply { textSize = 13f; alpha = 0.85f; setPadding(0, dp(4), 0, 0) }
        col.addView(row(aliasInput, button("저장") { saveAlias() }))
        col.addView(aliasStatus)

        col.addView(title("원격 조작 허용"))
        col.addView(hint("상대가 이 폰을 터치·입력으로 조작하게 하려면 접근성 권한을 켜 주세요. 화면만 보여 줄 거면 안 켜도 돼요."))
        a11yStatus = TextView(this).apply { textSize = 14f }
        col.addView(a11yStatus)
        a11yButton = button("접근성 설정 열기") { openA11y() }
        col.addView(a11yButton)

        col.addView(title("접속 방법 알려 주기"))
        col.addView(hint("사이트 주소와 별명을 메신저로 보내요. 비밀번호는 들어가지 않으니 따로 알려 주세요. 한 번 접속한 사람은 사이트의 '내 기기 목록'에서 바로 고를 수 있어요."))
        sendButton = button("접속 방법 보내기") { shareHowTo() }
        col.addView(sendButton)

        col.addView(hint("\n※ 믿을 수 있는 사람에게만 별명과 비밀번호를 알려 주세요. 고객센터·은행·수사기관을 사칭한 원격 조작 사기에 주의하세요.\n※ 저장된 기기 목록으로 접속하던 사람을 막고 싶으면 비밀번호를 바꾸세요."))

        return ScrollView(this).apply {
            addView(col, MATCH_PARENT, WRAP_CONTENT)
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
        val ready = ShareService.instance != null
        val connected = Hub.peerId != null && ShareService.instance?.hasPeer == true
        status.text = when {
            Hub.myId == null -> "서버에 연결 중…"
            !Hub.hasPassword -> "① 아래에서 비밀번호를 먼저 정하세요"
            Hub.alias == null -> "② 아래에서 별명을 정하세요"
            connected -> "🟢 연결됨 – 상대가 보고 있어요"
            ready && Hub.aliasActive != null -> "🟢 준비됨 – ‘${Hub.aliasActive}’ + 비밀번호로 바로 연결돼요"
            ready -> "🟡 공유는 켜졌지만 별명이 아직 등록 안 됐어요"
            else -> "탭해서 공유 시작하기"
        }
        pwStatus.text = when {
            !Hub.hasPassword -> "아직 비밀번호가 없어요"
            !Hub.passwordStrong -> "⚠️ 예전 짧은 비밀번호예요. ${Hub.MIN_PW}자 이상으로 다시 정해 주세요"
            else -> "🔒 비밀번호가 저장돼 있어요 (바꾸려면 새로 입력 후 저장)"
        }
        aliasStatus.text = when {
            Hub.alias == null -> "아직 별명이 없어요"
            Hub.aliasActive != null -> "✅ ‘${Hub.aliasActive}’(으)로 등록됐어요"
            Hub.aliasError != null -> "⚠️ ${Hub.aliasError}"
            Hub.myId == null -> "서버에 연결되면 등록돼요"
            else -> "등록 중…"
        }

        val a11y = ControlService.isEnabled(this)
        a11yStatus.text = if (a11y) "✅ 접근성 권한 켜짐 – 조작까지 돼요" else "⚠️ 꺼짐 – 켜면 조작도 할 수 있어요 (안 켜면 화면만 보여요)"
        a11yButton.visibility = if (a11y) View.GONE else View.VISIBLE

        sendButton.isEnabled = Hub.aliasActive != null
    }

    // ---------- 동작 ----------
    private fun savePassword() {
        val pw = pwInput.text.toString()
        if (pw.length < Hub.MIN_PW) { Toast.makeText(this, "비밀번호는 ${Hub.MIN_PW}자 이상으로 해 주세요", Toast.LENGTH_SHORT).show(); return }
        val first = !Hub.hasPassword
        Hub.setPassword(pw)
        pwInput.setText("")
        Toast.makeText(this, "비밀번호를 저장했어요", Toast.LENGTH_SHORT).show()
        refresh()
        if (first) startSharing()
    }

    /** 화면 녹화 허락을 받아 공유를 켠다 (한 번만) */
    private fun startSharing() {
        if (ShareService.instance != null) { Toast.makeText(this, "이미 켜져 있어요", Toast.LENGTH_SHORT).show(); return }
        if (!Hub.hasPassword) { Toast.makeText(this, "먼저 비밀번호를 정해 주세요", Toast.LENGTH_SHORT).show(); return }
        val mpm = getSystemService(MediaProjectionManager::class.java)
        val intent = if (Build.VERSION.SDK_INT >= 34) mpm.createScreenCaptureIntent(MediaProjectionConfig.createConfigForDefaultDisplay())
        else mpm.createScreenCaptureIntent()
        @Suppress("DEPRECATION") startActivityForResult(intent, REQ_STANDBY)
    }

    @Deprecated("Activity API")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        @Suppress("DEPRECATION") super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != REQ_STANDBY) return
        if (resultCode == RESULT_OK && data != null) {
            Hub.setUnattended(true)
            ShareService.start(this, data)
            askBatteryOnce()
        }
        refresh()
    }

    /** 처음 켤 때 한 번만 배터리 최적화 제외를 권한다 (안 그러면 폰이 앱을 멈춰 연결이 끊김) */
    private fun askBatteryOnce() {
        if (prefs.getBoolean("askedBattery", false)) return
        val pm = getSystemService(PowerManager::class.java)
        if (pm.isIgnoringBatteryOptimizations(packageName)) return
        prefs.edit().putBoolean("askedBattery", true).apply()
        AlertDialog.Builder(this)
            .setTitle("계속 연결되게 하기")
            .setMessage("폰이 배터리를 아끼려고 앱을 멈추면 연결이 끊길 수 있어요. 이 앱을 배터리 최적화에서 빼 두는 게 좋아요.")
            .setNegativeButton("나중에", null)
            .setPositiveButton("설정 열기") { _, _ ->
                runCatching { startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) }
                    .onFailure { startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName"))) }
            }
            .show()
    }

    private fun saveAlias() {
        val a = aliasInput.text.toString().trim().replace(Regex("\\s+"), " ")
        if (a.length < 2 || !Regex("^[\\p{L}\\p{N} _-]+$").matches(a)) {
            Toast.makeText(this, "별명은 2~20자의 한글·영문·숫자로 정해 주세요", Toast.LENGTH_SHORT).show(); return
        }
        aliasInput.setText(a)
        Hub.setAlias(a)
        refresh()
    }

    private fun shareHowTo() {
        val a = Hub.aliasActive ?: return
        val text = "원격 접속 방법\n1. ${Hub.siteUrl} 열기\n2. 기기 별명: $a\n3. 비밀번호는 따로 알려 줄게요"
        startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), "접속 방법 보내기"))
    }

    private fun openA11y() {
        Toast.makeText(this, "'${getString(R.string.app_name)}'을 찾아 켜 주세요", Toast.LENGTH_LONG).show()
        startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
    }

    // ---------- Hub.Listener ----------
    override fun onStateChanged() = refresh()
    override fun onChat(text: String) {}
}
