package com.ytadfree.app

import android.content.Context
import android.os.Handler
import android.os.Looper
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/**
 * Bộ lọc quảng cáo (adblock.js + filters.json) tự cập nhật từ GitHub,
 * không cần cài lại app. Bản tải về được lưu lại để dùng khi không có mạng.
 */
object Rules {

    private const val JS = "adblock.js"
    private const val FILTERS = "filters.json"
    private const val REMOTE_DIR = "app/src/main/assets/"

    private fun cacheFile(ctx: Context, name: String) = File(File(ctx.filesDir, "rules"), name)

    /** Đọc bản đã tải về (nếu có và hợp lệ), nếu không thì bản đi kèm app. */
    fun read(ctx: Context, name: String): String {
        val f = cacheFile(ctx, name)
        if (f.exists()) {
            val text = f.readText()
            if (isValid(name, text)) return text
        }
        return ctx.assets.open(name).bufferedReader().use { it.readText() }
    }

    fun adblockJs(ctx: Context) = read(ctx, JS)

    /** Nạp danh sách chặn mạng vào AdFilter. */
    fun applyFilters(ctx: Context) {
        try {
            AdFilter.load(read(ctx, FILTERS))
        } catch (e: Exception) {
            AdFilter.load(ctx.assets.open(FILTERS).bufferedReader().use { it.readText() })
        }
    }

    private fun isValid(name: String, text: String): Boolean = when (name) {
        JS -> text.contains("__ytAdFree") && text.length > 200
        FILTERS -> try { org.json.JSONObject(text).getJSONArray("blockedHosts"); true }
                   catch (e: Exception) { false }
        else -> false
    }

    /**
     * Tải bộ lọc mới ở luồng nền. Gọi [onJsChanged] (trên luồng chính) nếu adblock.js thay đổi.
     */
    fun refresh(ctx: Context, onJsChanged: (String) -> Unit) {
        val app = ctx.applicationContext
        Thread {
            var jsChanged: String? = null
            for (name in listOf(FILTERS, JS)) {
                val text = Net.get(BuildConfig.UPDATE_BASE + REMOTE_DIR + name) ?: continue
                if (!isValid(name, text) || text == read(app, name)) continue
                val f = cacheFile(app, name)
                f.parentFile?.mkdirs()
                f.writeText(text)
                if (name == FILTERS) applyFilters(app) else jsChanged = text
            }
            jsChanged?.let { js -> Handler(Looper.getMainLooper()).post { onJsChanged(js) } }
        }.start()
    }
}

/** Tiện ích tải văn bản qua HTTPS. */
object Net {
    fun get(url: String, timeoutMs: Int = 10_000): String? = try {
        val c = URL("$url?t=${System.currentTimeMillis() / 60_000}").openConnection() as HttpURLConnection
        c.connectTimeout = timeoutMs
        c.readTimeout = timeoutMs
        c.setRequestProperty("Cache-Control", "no-cache")
        try {
            if (c.responseCode == 200) c.inputStream.bufferedReader().use { it.readText() } else null
        } finally {
            c.disconnect()
        }
    } catch (e: Exception) {
        null
    }
}
