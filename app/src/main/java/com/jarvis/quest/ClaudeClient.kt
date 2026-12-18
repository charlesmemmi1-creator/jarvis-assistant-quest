package com.jarvis.quest

import android.util.Log
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.net.UnknownHostException

/**
 * Client HTTP minimal pour l'API Messages d'Anthropic (appel direct, sans backend).
 * Toutes les méthodes sont bloquantes : à appeler hors du thread principal.
 */
class ClaudeClient(private val apiKeyProvider: () -> String) {

    sealed class Result {
        data class Success(val text: String) : Result()
        /** [spokenMessage] est prononcé tel quel ; [detail] sert au journal. */
        data class Failure(val spokenMessage: String, val detail: String) : Result()
    }

    /** Un échange précédent, pour que Jarvis comprenne les relances ("plus de détails"). */
    data class Turn(val question: String, val answer: String)

    fun ask(question: String, history: List<Turn>): Result {
        val apiKey = apiKeyProvider()
        if (apiKey.isBlank()) {
            return Result.Failure(
                "Aucune clé API n'est configurée. Ouvrez l'application Jarvis pour la saisir.",
                "missing api key"
            )
        }

        var useFallbacks = true
        var attempt = 0
        while (true) {
            attempt++
            val outcome = try {
                send(apiKey, buildBody(question, history, useFallbacks), useFallbacks)
            } catch (e: SocketTimeoutException) {
                HttpOutcome(-1, "", e)
            } catch (e: IOException) {
                HttpOutcome(-2, "", e)
            }

            // Si l'API refuse le paramètre de repli, on réessaie immédiatement sans lui.
            if (outcome.code == 400 && useFallbacks && outcome.body.contains("fallback", ignoreCase = true)) {
                Log.w(TAG, "Paramètre fallbacks refusé, nouvel essai sans : ${outcome.body.take(300)}")
                useFallbacks = false
                continue
            }

            val retryable = outcome.code in RETRYABLE_CODES || outcome.code == -2
            if (retryable && attempt < MAX_ATTEMPTS) {
                Thread.sleep(1_500L * attempt)
                continue
            }
            return interpret(outcome)
        }
    }

    private data class HttpOutcome(val code: Int, val body: String, val error: Exception? = null)

    private fun send(apiKey: String, body: String, withFallbackBeta: Boolean): HttpOutcome {
        val connection = (URL(Config.API_URL).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = Config.CONNECT_TIMEOUT_MS
            readTimeout = Config.READ_TIMEOUT_MS
            doOutput = true
            setRequestProperty("x-api-key", apiKey)
            setRequestProperty("anthropic-version", Config.API_VERSION)
            setRequestProperty("content-type", "application/json")
            if (withFallbackBeta) setRequestProperty("anthropic-beta", Config.FALLBACK_BETA)
        }
        try {
            connection.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val text = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            return HttpOutcome(code, text)
        } finally {
            connection.disconnect()
        }
    }

    private fun buildBody(question: String, history: List<Turn>, withFallbacks: Boolean): String {
        val messages = JSONArray()
        for (turn in history) {
            messages.put(JSONObject().put("role", "user").put("content", turn.question))
            messages.put(JSONObject().put("role", "assistant").put("content", turn.answer))
        }
        messages.put(JSONObject().put("role", "user").put("content", question))

        val body = JSONObject()
            .put("model", Config.MODEL)
            .put("max_tokens", Config.MAX_TOKENS)
            .put("system", Config.SYSTEM_PROMPT)
            .put("output_config", JSONObject().put("effort", Config.EFFORT))
            .put("messages", messages)
        if (withFallbacks) body.put("fallbacks", "default")
        return body.toString()
    }

    private fun interpret(outcome: HttpOutcome): Result {
        when (outcome.code) {
            -1 -> return Result.Failure(
                "Claude met trop de temps à répondre. Réessayez dans un instant.",
                "timeout: ${outcome.error}"
            )
            -2 -> {
                val offline = outcome.error is UnknownHostException
                return Result.Failure(
                    if (offline) "Je n'ai pas de connexion internet." else "Je n'arrive pas à joindre Claude.",
                    "network: ${outcome.error}"
                )
            }
            in 200..299 -> return parseSuccess(outcome.body)
            401 -> return Result.Failure("La clé API Claude est invalide.", errorDetail(outcome))
            403 -> return Result.Failure("La clé API n'a pas accès à ce modèle.", errorDetail(outcome))
            404 -> return Result.Failure("Le modèle Claude demandé est introuvable.", errorDetail(outcome))
            413 -> return Result.Failure("La question est trop longue.", errorDetail(outcome))
            429 -> return Result.Failure("Trop de demandes en peu de temps. Réessayez dans une minute.", errorDetail(outcome))
            529, 500, 502, 503, 504 -> return Result.Failure("Claude est surchargé pour le moment.", errorDetail(outcome))
            else -> {
                val credit = outcome.body.contains("credit", ignoreCase = true)
                return Result.Failure(
                    if (credit) "Le crédit de votre compte Anthropic est épuisé."
                    else "Claude a renvoyé une erreur ${outcome.code}.",
                    errorDetail(outcome)
                )
            }
        }
    }

    private fun parseSuccess(body: String): Result {
        return try {
            val json = JSONObject(body)
            val stopReason = json.optString("stop_reason")
            if (stopReason == "refusal") {
                return Result.Failure("Je ne peux pas répondre à cette question.", "refusal: ${json.opt("stop_details")}")
            }
            // La réponse contient des blocs "thinking" (réflexion) puis des blocs "text" :
            // on ne garde que le texte.
            val content = json.optJSONArray("content") ?: JSONArray()
            val text = buildString {
                for (i in 0 until content.length()) {
                    val block = content.optJSONObject(i) ?: continue
                    if (block.optString("type") == "text") {
                        if (isNotEmpty()) append(' ')
                        append(block.optString("text"))
                    }
                }
            }.trim()
            if (text.isEmpty()) {
                Result.Failure("Je n'ai pas obtenu de réponse.", "empty content, stop_reason=$stopReason")
            } else {
                Result.Success(text)
            }
        } catch (e: Exception) {
            Result.Failure("La réponse de Claude est illisible.", "parse error: $e")
        }
    }

    private fun errorDetail(outcome: HttpOutcome): String {
        val message = try {
            JSONObject(outcome.body).optJSONObject("error")?.optString("message")
        } catch (e: Exception) {
            null
        }
        return "HTTP ${outcome.code}: ${message ?: outcome.body.take(300)}"
    }

    companion object {
        private const val TAG = "JarvisClaude"
        private const val MAX_ATTEMPTS = 2
        private val RETRYABLE_CODES = setOf(429, 500, 502, 503, 504, 529)
    }
}
