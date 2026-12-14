package app.remotescreen

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Context
import android.graphics.Path
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import org.json.JSONObject

/**
 * 원격 조작: 보는 쪽이 보낸 신호(사이트와 같은 형식)를 이 폰의 터치·입력으로 바꾼다.
 *   click → 탭 (n=2 더블탭, b=right → 길게 누르기)
 *   down/move/up → 그 경로로 스와이프·드래그
 *   scroll → 위아래 스와이프
 *   key → back/home/recents/notifications/enter/backspace
 *   text → 지금 입력 중인 칸에 글자 추가
 * 앱에서 "원격 조작 허용"을 켠 동안에만 ShareService 가 신호를 넘겨준다.
 */
class ControlService : AccessibilityService() {
    companion object {
        @Volatile var instance: ControlService? = null; private set

        fun isEnabled(ctx: Context): Boolean {
            val me = ComponentName(ctx, ControlService::class.java)
            val list = Settings.Secure.getString(ctx.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES) ?: return false
            return list.split(':').any { ComponentName.unflattenFromString(it) == me }
        }
    }

    private val main = Handler(Looper.getMainLooper())
    private var path: MutableList<Pair<Float, Float>>? = null
    private var downAt = 0L

    override fun onServiceConnected() {
        instance = this
        ShareService.instance?.sendControlState()
        Hub.setState(Hub.serverState)
    }

    override fun onUnbind(intent: android.content.Intent?): Boolean {
        instance = null
        ShareService.instance?.sendControlState()
        Hub.setState(Hub.serverState)
        return super.onUnbind(intent)
    }

    override fun onDestroy() { instance = null; super.onDestroy() }
    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}
    override fun onInterrupt() {}

    fun cancelAll() { main.post { path = null } }

    private fun screen(): Pair<Int, Int> {
        val wm = getSystemService(WindowManager::class.java)
        return if (Build.VERSION.SDK_INT >= 30) wm.maximumWindowMetrics.bounds.let { it.width() to it.height() }
        else @Suppress("DEPRECATION") android.util.DisplayMetrics().also { wm.defaultDisplay.getRealMetrics(it) }.let { it.widthPixels to it.heightPixels }
    }

    /** 0~1 비율 → 화면 픽셀 */
    private fun point(m: JSONObject): Pair<Float, Float>? {
        if (!m.has("x") || !m.has("y")) return null
        val (w, h) = screen()
        val x = m.optDouble("x").coerceIn(0.0, 1.0)
        val y = m.optDouble("y").coerceIn(0.0, 1.0)
        return (x * (w - 1)).toFloat() to (y * (h - 1)).toFloat()
    }

    fun handle(m: JSONObject) = main.post { runCatching { handleNow(m) } }

    private fun handleNow(m: JSONObject) {
        when (m.optString("t")) {
            "click" -> {
                val p = point(m) ?: return
                if (m.optString("b") == "right") stroke(listOf(p), 700)
                else if (m.optInt("n") == 2) doubleTap(p)
                else stroke(listOf(p), 50)
            }
            "down" -> { val p = point(m) ?: return; path = mutableListOf(p); downAt = SystemClock.uptimeMillis() }
            "move" -> { val p = point(m) ?: return; path?.let { if (it.last() != p) it.add(p) } }
            "up" -> {
                val pts = path ?: return
                path = null
                point(m)?.let { if (pts.last() != it) pts.add(it) }
                val held = (SystemClock.uptimeMillis() - downAt).coerceIn(50, 8000)
                // 거의 안 움직였으면 탭/길게 누르기, 움직였으면 그 경로로 스와이프
                stroke(if (moved(pts) < 12f) listOf(pts.first()) else pts, held)
            }
            "scroll" -> scroll(m)
            "key" -> key(m.optString("k"))
            "hotkey" -> hotkey(m.optJSONArray("keys")?.let { a -> List(a.length()) { a.optString(it) } } ?: emptyList())
            "text" -> typeText(m.optString("s"))
        }
    }

    private fun moved(pts: List<Pair<Float, Float>>): Float {
        val (x0, y0) = pts.first()
        return pts.maxOf { (x, y) -> kotlin.math.hypot(x - x0, y - y0) }
    }

    private fun stroke(pts: List<Pair<Float, Float>>, duration: Long) {
        val p = Path().apply {
            moveTo(pts[0].first, pts[0].second)
            for (i in 1 until pts.size) lineTo(pts[i].first, pts[i].second)
        }
        val g = GestureDescription.Builder().addStroke(GestureDescription.StrokeDescription(p, 0, duration)).build()
        dispatchGesture(g, null, null)
    }

    private fun doubleTap(pt: Pair<Float, Float>) {
        val p = Path().apply { moveTo(pt.first, pt.second) }
        val g = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(p, 0, 40))
            .addStroke(GestureDescription.StrokeDescription(p, 120, 40))
            .build()
        dispatchGesture(g, null, null)
    }

    /** 휠 한 칸 = 화면 높이의 12% 스와이프. dy > 0 이면 위로 스크롤(손가락은 아래로) */
    private fun scroll(m: JSONObject) {
        val (w, h) = screen()
        val dy = m.optInt("dy").coerceIn(-10, 10)
        if (dy == 0) return
        val start = point(m) ?: ((w / 2f) to (h / 2f))
        val dist = (h * 0.12f * dy).coerceIn(-h * 0.7f, h * 0.7f)
        val y0 = start.second.coerceIn(h * 0.15f, h * 0.85f)
        val y1 = (y0 + dist).coerceIn(1f, h - 2f)
        stroke(listOf(start.first to y0, start.first to y1), 250)
    }

    private fun key(k: String) {
        when (k) {
            "back", "esc" -> performGlobalAction(GLOBAL_ACTION_BACK)
            "home", "win" -> performGlobalAction(GLOBAL_ACTION_HOME)
            "recents" -> performGlobalAction(GLOBAL_ACTION_RECENTS)
            "notifications" -> performGlobalAction(GLOBAL_ACTION_NOTIFICATIONS)
            "quicksettings" -> performGlobalAction(GLOBAL_ACTION_QUICK_SETTINGS)
            "power" -> performGlobalAction(GLOBAL_ACTION_POWER_DIALOG)
            "enter" -> {
                val n = focused() ?: return
                if (Build.VERSION.SDK_INT >= 30 && n.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER.id)) return
                setText(n, currentText(n) + "\n")
            }
            "backspace" -> focused()?.let { n -> currentText(n).let { if (it.isNotEmpty()) setText(n, it.dropLast(1)) } }
            "delete" -> focused()?.let { n -> setText(n, "") }
        }
    }

    private fun hotkey(keys: List<String>) {
        val n = focused() ?: return
        val mod = keys.any { it == "mod" || it == "ctrl" || it == "command" }
        if (!mod) return
        when (keys.last()) {
            "c" -> n.performAction(AccessibilityNodeInfo.ACTION_COPY)
            "x" -> n.performAction(AccessibilityNodeInfo.ACTION_CUT)
            "v" -> n.performAction(AccessibilityNodeInfo.ACTION_PASTE)
            "a" -> n.performAction(AccessibilityNodeInfo.ACTION_SET_SELECTION, Bundle().apply {
                putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_START_INT, 0)
                putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_END_INT, currentText(n).length)
            })
        }
    }

    private fun focused(): AccessibilityNodeInfo? =
        rootInActiveWindow?.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)?.takeIf { it.isEditable }

    private fun currentText(n: AccessibilityNodeInfo): String =
        if (Build.VERSION.SDK_INT >= 26 && n.isShowingHintText) "" else n.text?.toString() ?: ""

    private fun setText(n: AccessibilityNodeInfo, s: String): Boolean =
        n.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, s)
        })

    /** 입력 중인 칸 끝에 글자를 붙인다. 안 되면 클립보드에 넣고 붙여넣기 */
    private fun typeText(s: String) {
        if (s.isEmpty()) return
        val text = s.take(2000)
        val n = focused() ?: return
        if (setText(n, currentText(n) + text)) {
            n.refresh()
            val len = currentText(n).length
            n.performAction(AccessibilityNodeInfo.ACTION_SET_SELECTION, Bundle().apply {
                putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_START_INT, len)
                putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_END_INT, len)
            })
            return
        }
        getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("text", text))
        n.performAction(AccessibilityNodeInfo.ACTION_PASTE)
    }
}
