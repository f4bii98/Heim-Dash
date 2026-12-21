package de.heimdash.ui.components

import de.heimdash.tr
import de.heimdash.R
import de.heimdash.data.HaHttpException
import de.heimdash.data.spotify.SpotifyException
import io.ktor.client.plugins.ResponseException
import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.concurrent.TimeoutException
import kotlinx.coroutines.TimeoutCancellationException

/**
 * Macht aus einer Exception einen kurzen deutschen Satz für die Oberfläche. Durchsucht auch die Ursachenkette.
 * Zeitüberschreitung, fehlende Verbindung und abgelaufene Anmeldung (HTTP 401/403) bekommen feste Texte, alles
 * andere [fallback] (z. B. „Rezepte konnten nicht geladen werden“). Rohe, meist englische Meldungen erscheinen nie.
 */
fun userMessage(e: Throwable?, fallback: String): String {
    var current = e
    var depth = 0
    while (current != null && depth < 8) {
        when {
            current is SocketTimeoutException || current is TimeoutException || current is TimeoutCancellationException ||
                current.javaClass.simpleName.contains("Timeout") -> return Timeout
            current is UnknownHostException || current is ConnectException || current is NoRouteToHostException -> return Offline
            httpStatus(current) in AuthCodes -> return AuthExpired
        }
        current = current.cause?.takeIf { it !== current }
        depth++
    }
    return fallback
}

private val Timeout get() = tr(R.string.msg_timeout)
private val Offline get() = tr(R.string.msg_offline)
private val AuthExpired get() = tr(R.string.msg_auth_expired)
private val AuthCodes = setOf(401, 403)
private val HttpPattern = Regex("""\bHTTP\s*(\d{3})\b""")

private fun httpStatus(e: Throwable): Int? = when (e) {
    is HaHttpException -> e.code
    is SpotifyException -> e.status
    is ResponseException -> e.response.status.value
    else -> e.message?.let { HttpPattern.find(it)?.groupValues?.get(1)?.toIntOrNull() }
}
