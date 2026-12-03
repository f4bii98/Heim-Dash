package de.heimdash.data

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.edit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/**
 * PIN als gesalzener Hash (PBKDF2 mit HMAC-SHA-256). Gespeichert wird nur `v1:<Runden>:<Salz>:<Hash>`, nie die PIN.
 * Ohne Android-Abhängigkeiten, damit es sich in Unit-Tests prüfen lässt.
 */
object PinHash {
    const val Length = 4
    const val Iterations = 120_000
    private const val SaltBytes = 16
    private const val HashBits = 256

    /** Genau vier Ziffern. */
    fun valid(pin: String) = pin.length == Length && pin.all { it in '0'..'9' }

    /** Neuer gespeicherter Wert mit frischem Salz. */
    fun create(pin: String, iterations: Int = Iterations, random: SecureRandom = SecureRandom()): String {
        require(valid(pin)) { "PIN muss aus $Length Ziffern bestehen" }
        val salt = ByteArray(SaltBytes).also(random::nextBytes)
        val enc = Base64.getEncoder()
        return "v1:$iterations:${enc.encodeToString(salt)}:${enc.encodeToString(derive(pin, salt, iterations))}"
    }

    /** Passt [pin] zum gespeicherten Wert? Vergleich in konstanter Zeit; ein kaputter Wert passt nie. */
    fun verify(pin: String, stored: String): Boolean {
        if (!valid(pin)) return false
        val parts = stored.split(':')
        if (parts.size != 4 || parts[0] != "v1") return false
        val iterations = parts[1].toIntOrNull()?.takeIf { it in 1..10_000_000 } ?: return false
        val dec = Base64.getDecoder()
        val salt = runCatching { dec.decode(parts[2]) }.getOrNull() ?: return false
        val expected = runCatching { dec.decode(parts[3]) }.getOrNull() ?: return false
        if (salt.isEmpty() || expected.size != HashBits / 8) return false
        return MessageDigest.isEqual(derive(pin, salt, iterations), expected)
    }

    private fun derive(pin: String, salt: ByteArray, iterations: Int): ByteArray {
        val spec = PBEKeySpec(pin.toCharArray(), salt, iterations, HashBits)
        try {
            return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
        }
    }
}

/**
 * Schutz gegen Durchprobieren: Nach [maxFailures] falschen Eingaben in Folge ist die Eingabe [lockoutMs] gesperrt.
 * Danach gibt es wieder [maxFailures] Versuche. Zeiten in Millisekunden einer Uhr nach Wahl (Wanduhr beim Speichern).
 */
class PinAttempts(
    val maxFailures: Int = 5,
    val lockoutMs: Long = 60_000L,
    failures: Int = 0,
    lockedUntil: Long = 0L,
) {
    var failures = failures
        private set
    var lockedUntil = lockedUntil
        private set

    /** Verbleibende Sperre in ms; 0, wenn eingegeben werden darf. */
    fun lockedFor(now: Long): Long = (lockedUntil - now).coerceAtLeast(0L)

    /** Fehlversuch zählen; true, wenn die Eingabe damit gesperrt ist. */
    fun fail(now: Long): Boolean {
        if (lockedFor(now) > 0) return true
        failures++
        if (failures >= maxFailures) {
            failures = 0
            lockedUntil = now + lockoutMs
            return true
        }
        return false
    }

    /** Richtige PIN: Zähler zurück. */
    fun succeed() {
        failures = 0
        lockedUntil = 0L
    }

    /** Übrige Versuche bis zur Sperre. */
    val remaining get() = maxFailures - failures
}

/** Ergebnis einer PIN-Prüfung. */
sealed interface PinCheck {
    data object Ok : PinCheck
    /** Falsch; [remaining] Versuche bis zur Sperre. */
    data class Wrong(val remaining: Int) : PinCheck
    /** Gesperrt für [seconds] Sekunden (auch direkt nach dem fünften Fehlversuch). */
    data class Locked(val seconds: Int) : PinCheck
}

/**
 * PIN zum Aufschließen von Schlössern und Öffnen von Toren. Der Hash liegt verschlüsselt im [SecretStore]
 * (Schlüssel im Android Keystore), die Fehlversuche in normalen Einstellungen, damit ein Neustart die Sperre nicht aufhebt.
 */
object LockPin {
    private const val Prefs = "lock_pin_state"
    private const val Entry = "pin"

    /** Ob eine PIN festgelegt ist. */
    var isSet by mutableStateOf(false)
        private set

    private var store: SecretStore? = null
    private var context: Context? = null
    private var attempts = PinAttempts()
    private val clock: () -> Long = System::currentTimeMillis

    fun load(context: Context) {
        if (this.context != null) return
        val app = context.applicationContext
        this.context = app
        store = SecretStore(app, "lock_pin", "heimdash_lock_pin")
        isSet = store?.load(Entry) != null
        val p = app.getSharedPreferences(Prefs, Context.MODE_PRIVATE)
        attempts = PinAttempts(failures = p.getInt("failures", 0), lockedUntil = p.getLong("locked_until", 0L))
    }

    /** Verbleibende Sperre in Sekunden (aufgerundet); 0, wenn eingegeben werden darf. */
    fun lockedSeconds(): Int = ((attempts.lockedFor(clock()) + 999) / 1000).toInt()

    /** Neue PIN festlegen oder die alte ersetzen. */
    suspend fun set(pin: String) {
        val value = withContext(Dispatchers.Default) { PinHash.create(pin) }
        checkNotNull(store) { "LockPin nicht geladen" }.save(value, Entry)
        attempts.succeed()
        saveAttempts()
        isSet = true
    }

    /** PIN entfernen; danach fragt HeimDash nur noch per Dialog nach. */
    fun remove() {
        store?.remove(Entry)
        attempts.succeed()
        saveAttempts()
        isSet = false
    }

    /** Prüft [pin] und zählt Fehlversuche. Ohne gespeicherte PIN gilt jede Eingabe als falsch. */
    suspend fun check(pin: String): PinCheck {
        lockedSeconds().takeIf { it > 0 }?.let { return PinCheck.Locked(it) }
        val stored = store?.load(Entry)
        val ok = stored != null && withContext(Dispatchers.Default) { PinHash.verify(pin, stored) }
        val result = if (ok) {
            attempts.succeed()
            PinCheck.Ok
        } else if (attempts.fail(clock())) {
            PinCheck.Locked(lockedSeconds())
        } else {
            PinCheck.Wrong(attempts.remaining)
        }
        saveAttempts()
        return result
    }

    private fun saveAttempts() {
        context?.getSharedPreferences(Prefs, Context.MODE_PRIVATE)?.edit {
            putInt("failures", attempts.failures)
            putLong("locked_until", attempts.lockedUntil)
        }
    }
}
