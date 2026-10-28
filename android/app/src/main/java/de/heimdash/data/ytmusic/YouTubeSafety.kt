package de.heimdash.data.ytmusic

import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.net.URI

object YouTubeSafety {
    // gds.google.com: Google's post-sign-in checks (e.g. confirm recovery info) before returning to the continue URL.
    private val loginHosts = setOf("accounts.google.com", "myaccount.google.com", "gds.google.com", "accounts.youtube.com", "consent.google.com", "consent.youtube.com", "music.youtube.com", "www.youtube.com", "policies.google.com", "support.google.com")
    // Google sets the sign-in cookie on the country domain too, e.g. accounts.google.de. List from https://www.google.com/supported_domains.
    private val countryLoginHosts = """
        ad ae com.af com.ag al am co.ao com.ar as at com.au az ba com.bd be bf bg com.bh bi bj com.bn com.bo com.br bs bt co.bw by com.bz ca cd cf cg ch ci
        co.ck cl cm cn com.co co.cr com.cu cv com.cy cz de dj dk dm com.do dz com.ec ee com.eg es com.et fi com.fj fm fr ga ge gg com.gh com.gi gl gm gr
        com.gt gy com.hk hn hr ht hu co.id ie co.il im co.in iq is it je com.jm jo co.jp co.ke com.kh ki kg co.kr com.kw kz la com.lb li lk co.ls lt lu lv
        com.ly co.ma md me mg mk ml com.mm mn com.mt mu mv mw com.mx com.my co.mz com.na com.ng com.ni ne nl no com.np nr nu co.nz com.om com.pa com.pe
        com.pg com.ph com.pk pl pn com.pr ps pt com.py com.qa ro ru rw com.sa com.sb sc se com.sg sh si sk com.sl sn so sm sr st com.sv td tg co.th com.tj
        tl tm tn to com.tr tt com.tw co.tz com.ua co.ug co.uk com.uy co.uz com.vc co.ve co.vi com.vn vu ws rs co.za co.zm co.zw cat
    """.split(Regex("\\s+")).filter { it.isNotEmpty() }.map { "accounts.google.$it" }.toSet()
    fun allowedLoginUrl(value: String): Boolean = secureUri(value)?.host?.let { it in loginHosts || it in countryLoginHosts } == true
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
