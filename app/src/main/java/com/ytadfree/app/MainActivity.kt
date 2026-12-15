package com.ytadfree.app

import android.Manifest
import android.annotation.SuppressLint
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings
import android.text.InputType
import android.util.AttributeSet
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.webkit.CookieManager
import android.webkit.WebSettings
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.webkit.WebSettingsCompat
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature

/** WebView luôn coi như đang hiển thị để YouTube không tự dừng khi tắt màn hình. */
class BgWebView @JvmOverloads constructor(ctx: Context, attrs: AttributeSet? = null) :
    WebView(ctx, attrs) {
    // Khi tắt màn hình Android báo GONE -> luôn báo VISIBLE để Chromium không dừng video
    override fun onWindowVisibilityChanged(visibility: Int) {
        super.onWindowVisibilityChanged(View.VISIBLE)
    }
}

class MainActivity : ComponentActivity() {

    private lateinit var root: FrameLayout
    private lateinit var webView: WebView
    private lateinit var timerButton: TextView
    private lateinit var voiceButton: TextView
    private val voice = VoiceSearch(this, ::onVoice)
    private var voiceDialog: AlertDialog? = null
    private var resumeAfterVoice = false
    private lateinit var pageScript: String
    private var docStartScriptSupported = false
    private var scriptHandler: androidx.webkit.ScriptHandler? = null
    private lateinit var bridgeScript: String

    private var customView: View? = null
    private var customViewCallback: WebChromeClient.CustomViewCallback? = null

    private val ui = Handler(Looper.getMainLooper())
    private val updateTimerButton = object : Runnable {
        override fun run() {
            val text = PlaybackService.timerText()
            timerButton.text = if (text == null) "⏱" else "⏱ " + text.removePrefix("Tắt sau ")
                .replace("Tắt khi hết video", "hết video")
            ui.postDelayed(this, 1000)
        }
    }

    @SuppressLint("SetJavaScriptEnabled", "JavascriptInterface")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Bộ lọc quảng cáo: dùng bản mới nhất đã tải từ GitHub (nếu có), không cần cài lại app
        Rules.applyFilters(this)
        bridgeScript = assets.open("bridge.js").bufferedReader().use { it.readText() }
        pageScript = Rules.adblockJs(this) + "\n" + bridgeScript

        root = FrameLayout(this).apply { setBackgroundColor(Color.BLACK) }
        webView = BgWebView(this)
        root.addView(webView, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        timerButton = makeTimerButton()
        root.addView(timerButton, FrameLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply {
            gravity = Gravity.END or Gravity.BOTTOM
            rightMargin = dp(12)
            bottomMargin = dp(72)
        })
        voiceButton = pillButton("🎤", "Tìm bằng giọng nói") { startVoice() }
        root.addView(voiceButton, FrameLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply {
            gravity = Gravity.END or Gravity.BOTTOM
            rightMargin = dp(12)
            bottomMargin = dp(120)
        })
        setContentView(root)

        // Android 15 bắt buộc vẽ tràn màn hình -> chừa chỗ cho thanh trạng thái (giờ, pin)
        // và thanh điều hướng. Khi xem toàn màn hình các thanh bị ẩn nên khoảng chừa = 0.
        ViewCompat.setOnApplyWindowInsetsListener(root) { v, insets ->
            val bars = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
            )
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            WindowInsetsCompat.CONSUMED
        }
        // Nền đen -> biểu tượng trên thanh trạng thái màu trắng
        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = false
            isAppearanceLightNavigationBars = false
        }

        webView.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            mediaPlaybackRequiresUserGesture = false
            loadWithOverviewMode = true
            useWideViewPort = true
            setSupportZoom(false)
        }
        CookieManager.getInstance().setAcceptCookie(true)
        CookieManager.getInstance().setAcceptThirdPartyCookies(webView, true)

        // Google chặn đăng nhập trong WebView: bỏ dấu hiệu "; wv" và "Version/x.x"
        // để trình duyệt trông giống Chrome bình thường.
        webView.settings.userAgentString = WebSettings.getDefaultUserAgent(this)
            .replace("; wv)", ")")
            .replace(Regex("Version/[0-9.]+ "), "")
        // Không gửi header X-Requested-With (tên app) cho bất kỳ trang nào
        if (WebViewFeature.isFeatureSupported(WebViewFeature.REQUESTED_WITH_HEADER_ALLOW_LIST)) {
            WebSettingsCompat.setRequestedWithHeaderOriginAllowList(webView.settings, emptySet())
        }

        // Không để Android hạ ưu tiên trình duyệt khi app chạy nền
        if (Build.VERSION.SDK_INT >= 26) {
            webView.setRendererPriorityPolicy(WebView.RENDERER_PRIORITY_IMPORTANT, false)
        }

        webView.addJavascriptInterface(PlayerHub.Js, "YTAF")
        PlayerHub.attach(this, webView)

        // Chạy script chặn quảng cáo TRƯỚC mọi script của trang (cách hiệu quả nhất)
        if (WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
            installPageScript()
            docStartScriptSupported = true
        }

        // Tải bộ lọc mới ở nền; có thay đổi thì áp dụng từ trang tiếp theo
        Rules.refresh(this) { js ->
            pageScript = js + "\n" + bridgeScript
            if (docStartScriptSupported) installPageScript()
        }
        // Kiểm tra bản app mới (tối đa 6 giờ một lần)
        Updater.autoCheck(this)

        webView.webViewClient = object : WebViewClient() {
            override fun shouldInterceptRequest(
                view: WebView, request: WebResourceRequest
            ): WebResourceResponse? {
                return if (AdFilter.isAd(request.url.toString())) AdFilter.emptyResponse() else null
            }

            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                val host = request.url.host ?: return false
                if (AdFilter.isInternalHost(host)) return false
                // Link ra ngoài YouTube -> mở bằng trình duyệt
                return try {
                    startActivity(Intent(Intent.ACTION_VIEW, request.url)); true
                } catch (e: Exception) {
                    false
                }
            }

            override fun onPageStarted(view: WebView, url: String?, favicon: Bitmap?) {
                if (!docStartScriptSupported && isYoutube(url)) view.evaluateJavascript(pageScript, null)
            }

            override fun onPageFinished(view: WebView, url: String?) {
                // Lưu cookie đăng nhập xuống bộ nhớ ngay
                CookieManager.getInstance().flush()
                if (!docStartScriptSupported && isYoutube(url)) view.evaluateJavascript(pageScript, null)
            }
        }

        webView.webChromeClient = object : WebChromeClient() {
            override fun onShowCustomView(view: View, callback: CustomViewCallback) {
                if (customView != null) {
                    callback.onCustomViewHidden(); return
                }
                customView = view
                customViewCallback = callback
                root.addView(view, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
                webView.visibility = View.GONE
                timerButton.visibility = View.GONE
                voiceButton.visibility = View.GONE
                setFullscreenUi(true)
                requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            }

            override fun onHideCustomView() = exitFullscreen()
        }

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                when {
                    customView != null -> exitFullscreen()
                    webView.canGoBack() -> webView.goBack()
                    // Về màn hình chính nhưng vẫn phát tiếp (giống YouTube Premium)
                    else -> moveTaskToBack(true)
                }
            }
        })

        askNotificationPermission()

        if (savedInstanceState != null) {
            webView.restoreState(savedInstanceState)
        } else {
            webView.loadUrl(urlFromIntent(intent) ?: HOME)
        }
    }

    override fun onResume() {
        super.onResume()
        ui.post(updateTimerButton)
    }

    override fun onPause() {
        ui.removeCallbacks(updateTimerButton)
        super.onPause()
    }

    override fun onStart() {
        super.onStart()
        webView.evaluateJavascript("window.__ytafBg = false;", null)
    }

    override fun onStop() {
        super.onStop()
        voiceDialog?.cancel() // rời app giữa lúc đang nghe: tắt micro
        // Báo cho trang biết app đang chạy nền: nếu video bị dừng ngoài ý muốn thì phát lại
        webView.evaluateJavascript("window.__ytafBg = true;", null)
        webView.resumeTimers()
        CookieManager.getInstance().flush()
        if (PlayerHub.playing) ensureService()
    }

    private fun installPageScript() {
        scriptHandler?.remove()
        scriptHandler = WebViewCompat.addDocumentStartJavaScript(
            webView, pageScript, setOf("https://*.youtube.com", "https://youtube.com")
        )
    }

    /** Bật dịch vụ nền (gọi khi bắt đầu phát video). */
    fun ensureService() = PlaybackService.start(this)

    /** Thoát hẳn app: dừng nhạc, dừng dịch vụ, đóng cửa sổ. */
    fun exitApp() {
        PlaybackService.cancelTimer()
        PlaybackService.stop(this)
        webView.evaluateJavascript("window.__ytafCmd && window.__ytafCmd('pause');", null)
        finishAndRemoveTask()
    }

    // ---------------- Hẹn giờ tắt ----------------

    private fun makeTimerButton() = pillButton("⏱", "Hẹn giờ tắt") { showTimerDialog() }

    private fun pillButton(label: String, description: String, onTap: () -> Unit) = TextView(this).apply {
        text = label
        setTextColor(Color.WHITE)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
        setPadding(dp(14), dp(8), dp(14), dp(8))
        background = GradientDrawable().apply {
            cornerRadius = dp(20).toFloat()
            setColor(0xCC212121.toInt())
            setStroke(dp(1), 0x55FFFFFF)
        }
        elevation = dp(4).toFloat()
        contentDescription = description
        setOnClickListener { onTap() }
    }

    // ---------------- Tìm bằng giọng nói ----------------

    fun startVoice() {
        if (voiceDialog == null) voice.start()
    }

    private fun onVoice(e: VoiceSearch.Event) {
        when (e) {
            VoiceSearch.Event.Start -> {
                // Tạm dừng video để micro không nghe nhầm tiếng của nó
                resumeAfterVoice = PlayerHub.playing
                if (resumeAfterVoice) PlayerHub.command("pause")
                voiceDialog = AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
                    .setTitle("🎤 Đang nghe…")
                    .setMessage("Nói tên video cần tìm")
                    .setNegativeButton("Huỷ") { d, _ -> d.cancel() }
                    .setOnCancelListener { voice.cancel(); endVoice(resume = true) }
                    .show()
            }
            is VoiceSearch.Event.Partial -> voiceDialog?.setMessage(e.text)
            is VoiceSearch.Event.Done -> {
                endVoice(resume = false)
                webView.loadUrl(
                    Uri.parse(HOME + "results").buildUpon()
                        .appendQueryParameter("search_query", e.text).build().toString()
                )
            }
            is VoiceSearch.Event.Error -> {
                endVoice(resume = true)
                Toast.makeText(this, e.text, Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun endVoice(resume: Boolean) {
        voiceDialog?.dismiss()
        voiceDialog = null
        if (resume && resumeAfterVoice) PlayerHub.command("play")
        resumeAfterVoice = false
    }

    private fun showTimerDialog() {
        val presets = listOf(15, 30, 45, 60, 90, 120)
        val labels = mutableListOf<String>()
        val actions = mutableListOf<() -> Unit>()

        if (PlaybackService.hasTimer()) {
            labels += "✖ Huỷ hẹn giờ (${PlaybackService.timerText()})"
            actions += {
                PlaybackService.cancelTimer()
                toast("Đã huỷ hẹn giờ")
            }
        }
        for (m in presets) {
            labels += if (m < 60) "$m phút" else if (m % 60 == 0) "${m / 60} giờ" else "${m / 60} giờ ${m % 60} phút"
            actions += { setTimer(m) }
        }
        labels += "Khi hết video đang phát"
        actions += {
            PlaybackService.setStopAtVideoEnd(this)
            toast("Sẽ tắt khi video này kết thúc")
        }
        labels += "Tuỳ chỉnh số phút…"
        actions += { askCustomMinutes() }
        labels += "🔄 Kiểm tra cập nhật (bản ${BuildConfig.VERSION_NAME})"
        actions += { Updater.check(this, manual = true) }
        labels += "Thoát app ngay"
        actions += { exitApp() }
        if (!ignoringBatteryOptimizations()) {
            labels += "⚡ Cho phép chạy nền ổn định (tắt tối ưu pin)"
            actions += { requestIgnoreBatteryOptimizations() }
        }

        AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
            .setTitle("Hẹn giờ tắt app & cài đặt")
            .setItems(labels.toTypedArray()) { _, which -> actions[which]() }
            .setNegativeButton("Đóng", null)
            .show()
    }

    private fun askCustomMinutes() {
        val input = EditText(this).apply {
            inputType = InputType.TYPE_CLASS_NUMBER
            hint = "Số phút (1–720)"
            setPadding(dp(20), dp(16), dp(20), dp(16))
        }
        AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
            .setTitle("Tắt sau bao nhiêu phút?")
            .setView(input)
            .setPositiveButton("Đặt") { _, _ ->
                val m = input.text.toString().toIntOrNull()
                if (m == null || m !in 1..720) toast("Nhập từ 1 đến 720 phút")
                else setTimer(m)
            }
            .setNegativeButton("Huỷ", null)
            .show()
    }

    private fun setTimer(minutes: Int) {
        PlaybackService.setTimer(this, minutes)
        toast("App sẽ tự tắt sau $minutes phút")
        ui.removeCallbacks(updateTimerButton)
        ui.post(updateTimerButton)
    }

    private fun ignoringBatteryOptimizations(): Boolean {
        if (Build.VERSION.SDK_INT < 23) return true
        val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
        return pm.isIgnoringBatteryOptimizations(packageName)
    }

    @SuppressLint("BatteryLife")
    private fun requestIgnoreBatteryOptimizations() {
        try {
            startActivity(
                Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS)
                    .setData(Uri.parse("package:$packageName"))
            )
        } catch (e: Exception) {
            try {
                startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
            } catch (_: Exception) {}
        }
    }

    private fun askNotificationPermission() {
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
        }
    }

    // ---------------- Khác ----------------

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        urlFromIntent(intent)?.let { webView.loadUrl(it) }
    }

    private fun urlFromIntent(intent: Intent?): String? {
        if (intent == null) return null
        return when (intent.action) {
            Intent.ACTION_VIEW -> intent.dataString
            Intent.ACTION_SEND -> intent.getStringExtra(Intent.EXTRA_TEXT)
                ?.let { Regex("https?://\\S+").find(it)?.value }
            else -> null
        }
    }

    private fun exitFullscreen() {
        val view = customView ?: return
        root.removeView(view)
        customView = null
        webView.visibility = View.VISIBLE
        timerButton.visibility = View.VISIBLE
        voiceButton.visibility = View.VISIBLE
        customViewCallback?.onCustomViewHidden()
        customViewCallback = null
        setFullscreenUi(false)
        requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
    }

    private fun setFullscreenUi(fullscreen: Boolean) {
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        if (fullscreen) {
            controller.systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controller.hide(WindowInsetsCompat.Type.systemBars())
        } else {
            controller.show(WindowInsetsCompat.Type.systemBars())
        }
    }

    /** Chỉ chạy script chặn quảng cáo trên YouTube, không đụng vào trang đăng nhập Google. */
    private fun isYoutube(url: String?): Boolean {
        val host = url?.let { Uri.parse(it).host } ?: return false
        return host == "youtube.com" || host.endsWith(".youtube.com")
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun toast(msg: String) = Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        webView.saveState(outState)
    }

    // Không gọi webView.onPause() để âm thanh tiếp tục khi tắt màn hình
    override fun onDestroy() {
        voice.cancel()
        voiceDialog?.dismiss()
        ui.removeCallbacksAndMessages(null)
        PlayerHub.detach(this)
        if (isFinishing) PlaybackService.stop(this)
        webView.destroy()
        super.onDestroy()
    }

    companion object {
        private const val HOME = "https://m.youtube.com/"
    }
}
