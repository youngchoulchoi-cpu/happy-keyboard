package com.happy.keyboard

import android.content.Context
import android.os.Handler
import android.os.Looper
import com.google.common.util.concurrent.ListenableFuture
import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.genai.common.DownloadCallback
import com.google.mlkit.genai.common.FeatureStatus
import com.google.mlkit.genai.common.GenAiException
import com.google.mlkit.genai.proofreading.ProofreaderOptions
import com.google.mlkit.genai.proofreading.Proofreading
import com.google.mlkit.genai.proofreading.ProofreadingRequest
import com.google.mlkit.genai.rewriting.RewriterOptions
import com.google.mlkit.genai.rewriting.Rewriting
import com.google.mlkit.genai.rewriting.RewritingRequest
import com.google.mlkit.nl.translate.TranslateLanguage
import com.google.mlkit.nl.translate.Translation
import com.google.mlkit.nl.translate.TranslatorOptions
import java.util.concurrent.Executors

/**
 * 기기 내 AI: 갤럭시 등 Gemini Nano(AICore)를 지원하는 폰에서 인터넷 없이 동작.
 * 맞춤법 = ML Kit Proofreading, 문장 바꾸기 = ML Kit Rewriting, 번역 = ML Kit Translation
 */
class OnDeviceAi(private val ctx: Context) {

    class Unsupported(msg: String) : Exception(msg)

    private val exec = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())

    private fun hasHangul(s: String) = s.any { it in '가'..'힣' || it in 'ㄱ'..'ㆎ' }

    fun run(action: AiAction, text: String, progress: (String) -> Unit, cb: (Result<String>) -> Unit) {
        when (action) {
            AiAction.TO_EN -> translate(text, TranslateLanguage.KOREAN, TranslateLanguage.ENGLISH, progress, cb)
            AiAction.TO_KO -> translate(text, TranslateLanguage.ENGLISH, TranslateLanguage.KOREAN, progress, cb)
            AiAction.SPELL -> exec.execute { deliver(cb) { proofread(text, progress) } }
            else -> exec.execute { deliver(cb) { rewrite(action, text, progress) } }
        }
    }

    private fun deliver(cb: (Result<String>) -> Unit, work: () -> String) {
        val r = runCatching(work)
        main.post { cb(r) }
    }

    /** 모델 준비 (없으면 내려받기). 백그라운드 스레드에서 호출 */
    private fun ensureReady(
        status: ListenableFuture<Int>,
        download: (DownloadCallback) -> ListenableFuture<Void>,
        progress: (String) -> Unit
    ) {
        when (status.get()) {
            FeatureStatus.UNAVAILABLE -> throw Unsupported(
                "이 기기는 기기 내 AI(Gemini Nano)를 지원하지 않습니다.\n설정에서 AI 방식을 'API 키'로 바꿔 주세요."
            )
            FeatureStatus.DOWNLOADABLE, FeatureStatus.DOWNLOADING -> {
                main.post { progress("기기 AI 모델을 내려받는 중… (처음 한 번만)") }
                download(object : DownloadCallback {
                    override fun onDownloadStarted(bytesToDownload: Long) {}
                    override fun onDownloadProgress(totalBytesDownloaded: Long) {}
                    override fun onDownloadCompleted() {}
                    override fun onDownloadFailed(e: GenAiException) {}
                }).get()
            }
            else -> {}
        }
    }

    private fun proofread(text: String, progress: (String) -> Unit): String {
        val options = ProofreaderOptions.builder(ctx)
            .setInputType(ProofreaderOptions.InputType.KEYBOARD)
            .setLanguage(if (hasHangul(text)) ProofreaderOptions.Language.KOREAN else ProofreaderOptions.Language.ENGLISH)
            .build()
        val client = Proofreading.getClient(options)
        try {
            ensureReady(client.checkFeatureStatus(), { client.downloadFeature(it) }, progress)
            val result = client.runInference(ProofreadingRequest.builder(text).build()).get()
            return result.results.firstOrNull()?.text ?: text
        } finally {
            client.close()
        }
    }

    private fun rewrite(action: AiAction, text: String, progress: (String) -> Unit): String {
        val type = when (action) {
            AiAction.POLITE -> RewriterOptions.OutputType.PROFESSIONAL
            AiAction.CASUAL -> RewriterOptions.OutputType.FRIENDLY
            AiAction.SHORTEN -> RewriterOptions.OutputType.SHORTEN
            AiAction.EMOJIFY -> RewriterOptions.OutputType.EMOJIFY
            else -> RewriterOptions.OutputType.REPHRASE
        }
        val options = RewriterOptions.builder(ctx)
            .setOutputType(type)
            .setLanguage(if (hasHangul(text)) RewriterOptions.Language.KOREAN else RewriterOptions.Language.ENGLISH)
            .build()
        val client = Rewriting.getClient(options)
        try {
            ensureReady(client.checkFeatureStatus(), { client.downloadFeature(it) }, progress)
            val result = client.runInference(RewritingRequest.builder(text).build()).get()
            return result.results.firstOrNull()?.text ?: text
        } finally {
            client.close()
        }
    }

    private fun translate(text: String, from: String, to: String, progress: (String) -> Unit, cb: (Result<String>) -> Unit) {
        val translator = Translation.getClient(
            TranslatorOptions.Builder().setSourceLanguage(from).setTargetLanguage(to).build()
        )
        val fail = { e: Exception ->
            translator.close()
            cb(Result.failure(e))
        }
        progress("번역 모델 준비 중… (처음 한 번만 약 30MB를 내려받습니다)")
        translator.downloadModelIfNeeded(DownloadConditions.Builder().build())
            .addOnSuccessListener {
                translator.translate(text)
                    .addOnSuccessListener { out ->
                        translator.close()
                        cb(Result.success(out))
                    }
                    .addOnFailureListener { fail(it) }
            }
            .addOnFailureListener { fail(it) }
    }
}
