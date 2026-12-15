package com.ytadfree.app

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts

/**
 * Nghe người dùng nói (tiếng Việt) rồi trả về chữ, nghe ngay trong app.
 * Mọi hàm gọi ở luồng giao diện.
 */
class VoiceSearch(private val act: ComponentActivity, private val send: (Event) -> Unit) {

    sealed class Event {
        object Start : Event()
        class Partial(val text: String) : Event()
        class Done(val text: String) : Event()
        class Error(val text: String) : Event()
    }

    private var rec: SpeechRecognizer? = null

    // Phải đăng ký trước khi Activity khởi động xong -> tạo VoiceSearch cùng lúc với Activity
    private val askMic = act.registerForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) listen()
        else error("Chưa được dùng micro. Bật trong Cài đặt máy › Ứng dụng › YT AdFree › Quyền")
    }

    fun start() {
        when {
            !SpeechRecognizer.isRecognitionAvailable(act) ->
                error("Máy chưa có nhận dạng giọng nói (cần cài app Google)")
            act.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED -> listen()
            else -> askMic.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    fun cancel() {
        rec?.destroy()
        rec = null
    }

    private fun error(text: String) = send(Event.Error(text))

    private fun listen() {
        cancel()
        val r = SpeechRecognizer.createSpeechRecognizer(act)
        rec = r
        r.setRecognitionListener(Listener(r))
        send(Event.Start)
        r.startListening(
            Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_WEB_SEARCH)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "vi-VN")
                .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
        )
    }

    private inner class Listener(private val me: SpeechRecognizer) : RecognitionListener {
        private var heard = ""

        private fun text(b: Bundle?) =
            b?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.trim().orEmpty()

        /** Kết thúc lượt nghe: có chữ thì tìm, không thì báo lỗi. */
        private fun finish(result: String, failText: String) {
            if (rec !== me) return
            cancel()
            if (result.isNotEmpty()) send(Event.Done(result)) else error(failText)
        }

        override fun onPartialResults(partial: Bundle?) {
            val t = text(partial)
            if (rec !== me || t.isEmpty()) return
            heard = t
            send(Event.Partial(t))
        }

        override fun onResults(results: Bundle?) = finish(text(results).ifEmpty { heard }, NOT_HEARD)

        override fun onError(code: Int) = when (code) {
            // Một số máy báo "không khớp" dù đã nghe được chữ -> dùng luôn chữ đó
            SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> finish(heard, NOT_HEARD)
            SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT,
            SpeechRecognizer.ERROR_SERVER -> finish("", "Cần có mạng để nghe giọng nói")
            SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS ->
                finish("", "App Google chưa được dùng micro. Hãy bật quyền micro cho app Google")
            else -> finish("", "Chưa nghe được, thử lại nhé (lỗi $code)")
        }

        override fun onRmsChanged(rmsdB: Float) {}
        override fun onReadyForSpeech(params: Bundle?) {}
        override fun onBeginningOfSpeech() {}
        override fun onBufferReceived(buffer: ByteArray?) {}
        override fun onEndOfSpeech() {}
        override fun onEvent(eventType: Int, params: Bundle?) {}
    }

    private companion object {
        const val NOT_HEARD = "Chưa nghe rõ, hãy nói lại"
    }
}
