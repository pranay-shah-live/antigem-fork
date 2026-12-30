package ai.antigem.data.agent.side

import ai.antigem.data.preferences.AuthPreferences
import ai.antigem.data.remote.AgyBridgeService
import ai.antigem.data.remote.BridgeInfo
import ai.antigem.data.remote.services.AgySideQuestion
import ai.antigem.domain.model.AgentKind
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.*
import okhttp3.Call
import okhttp3.Callback
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response

internal data class SideTarget(
    val agent: AgentKind,
    val chat: String,
    val workspace: String,
    val model: String,
    val bridge: String,
    val hub: String,
    val pc: String?,
    val process: String? = null,
    val providerGeneration: Long = 0
) {
    fun sameHost() = bridge == AuthPreferences.currentBridgeHttpUrl && hub == AuthPreferences.currentHubUrl &&
        pc == AuthPreferences.pcOverride?.pcId
}

internal data class SideAnswer(val text: String, val cleanupFailed: Boolean = false)
internal data class SideExchange(val question: String, val answer: SideAnswer)

internal fun sideVersion(version: String?, minimum: String): Boolean {
    val number = version?.trim()?.removePrefix("opencode ")?.removePrefix("v") ?: return false
    return number.matches(Regex("""\d+\.\d+\.\d+""")) && BridgeInfo.compareVersions(number, minimum) >= 0
}

internal class SideUnavailable : Exception()

/** Only native operations. There is intentionally no path to the main composer or agent queue. */
internal object SideQuestions {
    private val http by lazy {
        AgyBridgeService.instance.client.newBuilder().retryOnConnectionFailure(false)
            .followRedirects(false).readTimeout(125, TimeUnit.SECONDS).build()
    }

    suspend fun ask(
        target: SideTarget, question: String, history: List<SideExchange>, stillCurrent: () -> Boolean
    ): SideAnswer = withContext(Dispatchers.IO) {
        check(target.sameHost() && stillCurrent())
        if (target.agent == AgentKind.AGY) return@withContext AgySideQuestion.ask(target, question, stillCurrent)
        val request = request(target, question, history)
        val json = execute(request)
        val answer = when (target.agent) {
            AgentKind.CLAUDE -> json["answer"]
            AgentKind.OPENCODE -> json["data"]?.jsonObject?.get("text")
            else -> throw SideUnavailable()
        }?.jsonPrimitive?.contentOrNull
        SideAnswer(checkNotNull(answer?.trim()?.takeIf { it.isNotBlank() }))
    }

    internal fun request(target: SideTarget, question: String, history: List<SideExchange>): Request {
        require(question.isNotBlank() && target.chat.isNotBlank() && target.chat != "." && target.chat != "..")
        val url = target.bridge.toHttpUrl().newBuilder().addPathSegment("api")
        val payload = buildJsonObject {
            when (target.agent) {
                AgentKind.CLAUDE -> {
                    url.addPathSegments("claude/sessions").addPathSegment(target.chat).addPathSegment("side-question")
                    put("process_id", requireNotNull(target.process))
                    put("question", question)
                    // Only Claude's native protocol has a history field.
                    putJsonArray("history") {
                        var budget = 24_000
                        history.asReversed().takeWhile {
                            budget -= it.question.length + it.answer.text.length
                            budget >= 0
                        }.asReversed().forEach { exchange ->
                            addJsonObject {
                                put("question", exchange.question)
                                put("response", exchange.answer.text)
                            }
                        }
                    }
                }
                AgentKind.OPENCODE -> {
                    url.addPathSegments("opencode/x/session").addPathSegment(target.chat).addPathSegment("generate")
                    put("prompt", "Answer this side question directly from the current conversation without using tools or taking actions.\n\n$question")
                }
                else -> throw SideUnavailable()
            }
        }
        return Request.Builder().url(url.build()).post(payload.toString().toRequestBody("application/json".toMediaType())).build()
    }

    private suspend fun execute(request: Request): JsonObject = suspendCancellableCoroutine { continuation ->
        val call = http.newCall(request)
        continuation.invokeOnCancellation { call.cancel() }
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) = continuation.resumeWithException(e)
            override fun onResponse(call: Call, response: Response) {
                continuation.resumeWith(runCatching {
                    response.use {
                        if (it.code in listOf(404, 405, 409, 501)) throw SideUnavailable()
                        check(it.isSuccessful)
                        Json.parseToJsonElement(checkNotNull(it.body).string()).jsonObject
                    }
                })
            }
        })
    }
}
