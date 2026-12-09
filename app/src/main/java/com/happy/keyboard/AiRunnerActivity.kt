package com.happy.keyboard

import android.app.Activity
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.WindowManager

/**
 * 기기 내 AI(AICore)는 '맨 앞에 있는 앱'만 쓸 수 있어서(오류 코드 30),
 * 키보드 대신 이 투명한 화면을 잠깐 띄워 AI를 실행하고 결과를 키보드로 돌려준다.
 */
class AiRunnerActivity : Activity() {

    companion object {
        var action: AiAction? = null
        var text: String? = null
        var progress: ((String) -> Unit)? = null
        var callback: ((Result<String>) -> Unit)? = null
    }

    private val handler = Handler(Looper.getMainLooper())
    private var done = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // 원래 앱의 입력칸이 포커스를 잃지 않도록 터치·포커스를 받지 않는 투명 창
        window.addFlags(
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
        )
        val a = action
        val t = text
        if (a == null || t == null) {
            finishQuietly()
            return
        }
        handler.postDelayed({ deliver(Result.failure(Exception("시간이 초과되었습니다"))) }, 90_000)
        OnDeviceAi(applicationContext).run(a, t, { msg -> progress?.invoke(msg) }) { r -> deliver(r) }
    }

    private fun deliver(r: Result<String>) {
        if (done) return
        done = true
        handler.removeCallbacksAndMessages(null)
        val cb = callback
        callback = null; progress = null; action = null; text = null
        cb?.invoke(r)
        finishQuietly()
    }

    private fun finishQuietly() {
        finish()
        @Suppress("DEPRECATION")
        overridePendingTransition(0, 0)
    }
}
