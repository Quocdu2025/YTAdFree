package com.ytadfree.app

import android.net.Uri
import android.webkit.WebResourceResponse
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayInputStream

/** Chặn request quảng cáo / theo dõi quảng cáo ở tầng mạng. Danh sách lấy từ filters.json. */
object AdFilter {

    @Volatile private var blockedHosts: List<String> = emptyList()
    // Các đường dẫn quảng cáo nằm ngay trên domain youtube.com
    @Volatile private var blockedYoutubePaths: List<String> = emptyList()

    private val internalHosts = listOf(
        "youtube.com", "youtu.be", "google.com", "googlevideo.com",
        "ytimg.com", "gstatic.com", "ggpht.com",
    )

    /** Nạp danh sách từ JSON. Ném lỗi nếu JSON sai định dạng. */
    fun load(json: String) {
        val o = JSONObject(json)
        val hosts = o.getJSONArray("blockedHosts").toList()
        val paths = o.getJSONArray("blockedYoutubePaths").toList()
        blockedHosts = hosts
        blockedYoutubePaths = paths
    }

    private fun JSONArray.toList() = (0 until length()).map { getString(it) }.filter { it.isNotBlank() }

    private fun matches(host: String, domain: String) =
        host == domain || host.endsWith(".$domain")

    fun isAd(url: String): Boolean {
        val uri = Uri.parse(url)
        val host = uri.host ?: return false
        if (blockedHosts.any { matches(host, it) }) return true
        if (matches(host, "youtube.com")) {
            val path = uri.path ?: return false
            if (blockedYoutubePaths.any { path.startsWith(it) }) return true
        }
        return false
    }

    fun isInternalHost(host: String) = internalHosts.any { matches(host, it) }

    fun emptyResponse() =
        WebResourceResponse("text/plain", "utf-8", ByteArrayInputStream(ByteArray(0)))
}
