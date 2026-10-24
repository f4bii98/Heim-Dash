// SPDX-License-Identifier: GPL-3.0-only
// Adapted from Metrolist 6d08504262de76a4ba841dc24489a754e2f48e4f. See THIRD_PARTY_NOTICES.md.
package de.homedash.data.ytmusic.potoken

class PoTokenException(message: String) : Exception(message)

// to be thrown if the WebView provided by the system is broken
class BadWebViewException(message: String) : Exception(message)

fun buildExceptionForJsError(error: String): Exception {
    return if (error.contains("SyntaxError"))
        BadWebViewException(error)
    else
        PoTokenException(error)
}
