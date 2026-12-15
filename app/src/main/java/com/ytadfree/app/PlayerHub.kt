package com.ytadfree.app

import android.os.Handler
import android.os.Looper
import android.webkit.JavascriptInterface
import android.webkit.WebView
import java.lang.ref.WeakReference

/**
 * Cầu nối giữa trang YouTube (JS), MainActivity và PlaybackService.
 */
object PlayerHub {

    private val main = Handler(Looper.getMainLooper())
    private var webViewRef: WeakReference<WebView>? = null
    private var activityRef: WeakReference<MainActivity>? = null

    @Volatile var playing = false
        private set
    @Volatile var title = ""
        private set

    /** Gọi khi trạng thái phát thay đổi (play/pause/tiêu đề). */
    var onStateChanged: (() -> Unit)? = null
    /** Gọi khi video hiện tại phát hết. */
    var onVideoEnded: (() -> Unit)? = null

    fun attach(activity: MainActivity, webView: WebView) {
        activityRef = WeakReference(activity)
        webViewRef = WeakReference(webView)
    }

    fun detach(activity: MainActivity) {
        if (activityRef?.get() === activity) {
            activityRef = null
            webViewRef = null
            playing = false
        }
    }

    /** Gửi lệnh cho trình phát: play, pause, toggle, vol:0.5 */
    fun command(cmd: String) {
        main.post {
            webViewRef?.get()?.evaluateJavascript(
                "window.__ytafCmd && window.__ytafCmd('$cmd');", null
            )
        }
    }

    /** Đóng hẳn ứng dụng (dùng khi hết giờ hẹn). */
    fun exitApp() {
        main.post { activityRef?.get()?.exitApp() }
    }

    /** Đối tượng được đưa vào trang dưới tên `YTAF`. */
    object Js {
        @JavascriptInterface
        fun onState(isPlaying: Boolean, videoTitle: String?) {
            val t = videoTitle.orEmpty()
            if (isPlaying == playing && t == title) return
            playing = isPlaying
            title = t
            main.post {
                if (isPlaying) activityRef?.get()?.ensureService()
                onStateChanged?.invoke()
            }
        }

        @JavascriptInterface
        fun onEnded() {
            main.post { onVideoEnded?.invoke() }
        }

        /** Người dùng bấm nút micro trên trang YouTube. */
        @JavascriptInterface
        fun onVoice() {
            main.post { activityRef?.get()?.startVoice() }
        }
    }
}
