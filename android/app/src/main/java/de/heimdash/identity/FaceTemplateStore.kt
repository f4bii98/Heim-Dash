package de.heimdash.identity

import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Base64

/** Ein verschlüsselt abgelegter Text; auf dem Gerät `SecretStore`, im Test ein Feld. */
interface SealedStorage {
    fun load(): String?
    fun save(plain: String)
    fun clear()
}

/**
 * Gesichtsvorlagen aller Profile, verschlüsselt in einem Eintrag. Gespeichert werden nur gemittelte Merkmalsvektoren,
 * nie Bilder. Jede Vorlage gilt nur für [modelVersion]: Passt die gespeicherte Version nicht, werden die alten Vektoren
 * verworfen und [outdated] gesetzt, damit neu eingelernt wird, statt alte und neue Vektoren zu mischen.
 */
class FaceTemplateStore(private val storage: SealedStorage, val modelVersion: String) {
    /** Es gab Vorlagen, aber für ein anderes Modell; neu einlernen. */
    var outdated = false
        private set

    var templates: Map<String, FaceTemplate> = load()
        private set

    /** Ersetzt die Vorlage des Profils durch den Mittelwert von [samples]. */
    fun put(profileId: String, samples: List<FloatArray>) {
        templates = templates + (profileId to FaceTemplate(profileId, FaceVectors.mean(samples), samples.size))
        persist()
    }

    fun remove(profileId: String) {
        // Vorlagen eines alten Modells sind ohnehin unbrauchbar: beim Löschen ganz verwerfen, damit nichts von der Person bleibt.
        if (outdated && templates.isEmpty()) storage.clear()
        if (profileId !in templates) return
        templates = templates - profileId
        persist()
    }

    private fun persist() {
        if (templates.isEmpty()) storage.clear() else storage.save(FaceTemplateCodec.encode(modelVersion, templates.values))
        outdated = false
    }

    private fun load(): Map<String, FaceTemplate> {
        val text = storage.load() ?: return emptyMap()
        val decoded = FaceTemplateCodec.decode(text, modelVersion)
        if (decoded == null) {
            outdated = true
            return emptyMap()
        }
        return decoded.associateBy { it.profileId }
    }
}

/**
 * Textformat: Kopfzeile mit Formatversion und Modell, danach je Profil `id<TAB>Aufnahmen<TAB>Base64(float32 LE)`.
 * Unabhängig von Android, damit es im Unit-Test läuft.
 */
object FaceTemplateCodec {
    private const val Magic = "heimdash-faces"
    private const val Format = 1

    fun encode(modelVersion: String, templates: Collection<FaceTemplate>): String = buildString {
        append(Magic).append('\t').append(Format).append('\t').append(modelVersion)
        for (t in templates) {
            require('\t' !in t.profileId && '\n' !in t.profileId)
            val bytes = ByteBuffer.allocate(t.vector.size * 4).order(ByteOrder.LITTLE_ENDIAN)
            t.vector.forEach(bytes::putFloat)
            append('\n').append(t.profileId).append('\t').append(t.samples).append('\t')
            append(Base64.getEncoder().encodeToString(bytes.array()))
        }
    }

    /** Profile mit Vorlage, unabhängig vom Modell; für die Übernahme alter Profile. */
    fun profileIds(text: String): Set<String> =
        if (!text.startsWith(Magic)) emptySet()
        else text.split('\n').drop(1).mapNotNull { line -> line.substringBefore('\t').takeIf { it.isNotEmpty() && '\t' in line } }.toSet()

    /** `null`, wenn der Text von einem anderen Modell oder Format stammt oder beschädigt ist. */
    fun decode(text: String, modelVersion: String): List<FaceTemplate>? = runCatching {
        val lines = text.split('\n')
        val head = lines.first().split('\t')
        if (head.size != 3 || head[0] != Magic || head[1] != Format.toString() || head[2] != modelVersion) return null
        lines.drop(1).filter { it.isNotEmpty() }.map { line ->
            val (id, samples, data) = line.split('\t')
            val bytes = ByteBuffer.wrap(Base64.getDecoder().decode(data)).order(ByteOrder.LITTLE_ENDIAN)
            require(bytes.remaining() % 4 == 0 && bytes.remaining() > 0)
            FaceTemplate(id, FloatArray(bytes.remaining() / 4) { bytes.getFloat() }, samples.toInt())
        }
    }.getOrNull()
}
