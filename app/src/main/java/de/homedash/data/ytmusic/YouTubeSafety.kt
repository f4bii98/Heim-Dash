package de.homedash.data.ytmusic

import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.net.URI

object YouTubeSafety {
    private val loginHosts = setOf("accounts.google.com", "myaccount.google.com", "accounts.youtube.com", "consent.google.com", "consent.youtube.com", "music.youtube.com", "www.youtube.com", "policies.google.com", "support.google.com")
    fun allowedLoginUrl(value: String): Boolean = secureUri(value)?.host in loginHosts
    fun isMusicOrigin(value: String?): Boolean = value?.let(::secureUri)?.host == "music.youtube.com"
    fun isMediaUrl(value: String): Boolean = secureUri(value)?.host?.let { it == "googlevideo.com" || it.endsWith(".googlevideo.com") } == true
    private fun secureUri(value: String): URI? = runCatching { URI(value) }.getOrNull()?.takeIf {
        it.scheme == "https" && it.userInfo == null && it.port in listOf(-1, 443) && !it.host.isNullOrBlank()
    }
}

/** Works on Android 12 as well; InputStream.readNBytes requires API 33. */
fun InputStream.readBounded(limit: Int): ByteArray {
    val output = ByteArrayOutputStream()
    val buffer = ByteArray(8192)
    while (true) {
        val count = read(buffer)
        if (count < 0) break
        require(count <= limit - output.size()) { "Response exceeds size limit" }
        output.write(buffer, 0, count)
    }
    return output.toByteArray()
}
