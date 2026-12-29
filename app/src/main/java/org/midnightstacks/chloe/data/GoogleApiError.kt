package org.midnightstacks.chloe.data

import org.json.JSONObject
import java.net.HttpURLConnection

internal fun googleApiError(service: String, connection: HttpURLConnection): IllegalStateException {
    val code = connection.responseCode
    val body = runCatching { connection.errorStream?.bufferedReader()?.use { it.readText() }.orEmpty() }.getOrDefault("")
    val detail = runCatching { JSONObject(body).getJSONObject("error") }.getOrNull()
    val message = detail?.optString("message").orEmpty()
    val reason = detail?.optJSONArray("errors")?.optJSONObject(0)?.optString("reason").orEmpty()
    val hint = when {
        code == 403 && ("SERVICE_DISABLED" in body || reason in listOf("accessNotConfigured", "serviceDisabled")) ->
            "Enable the $service API in the Cloud project for this Android OAuth client, then retry."
        code == 403 && (reason == "insufficientPermissions" || "insufficient authentication scopes" in message.lowercase()) ->
            "Reconnect Google and grant the drive.file scope."
        code == 401 -> "Google authorization expired. Reconnect the account in Settings."
        code == 429 || code == 403 && reason in listOf("rateLimitExceeded", "userRateLimitExceeded") ->
            "Google's request limit was reached. Retry later."
        else -> message.take(240).ifBlank { reason.ifBlank { "Check the Google Cloud API and OAuth setup." } }
    }
    return IllegalStateException("$service request failed ($code): $hint")
}
