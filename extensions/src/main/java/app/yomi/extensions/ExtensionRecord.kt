package app.yomi.extensions

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

/**
 * What Yomi remembers about one installed extension APK.
 *
 * This is deliberately plain data: no class loader, no extension object and no
 * source instance. The record is written to disk, survives process death and is
 * the only thing the UI reads. A source appears in the app only after the APK
 * behind the record loads successfully.
 */
data class ExtensionRecord(
    val packageName: String,
    val name: String,
    val versionName: String,
    val versionCode: Long,
    val sha256: String,
    val certificateSha256: String,
    val entryClass: String,
    val enabled: Boolean,
    val installedAt: Long,
    val sourceNames: List<String> = emptyList(),
    val sourceIds: List<String> = emptyList(),
    val error: String? = null,
) {
    val sourceCount: Int get() = sourceIds.size

    /** True only for the certificate the pinned samples were signed with. */
    val trusted: Boolean get() = certificateSha256.equals(ExtensionTrust.KEIYOUSHI, ignoreCase = true)
}

object ExtensionTrust {
    /** Keiyoushi's public extension signing certificate (SHA-256 of the DER). */
    const val KEIYOUSHI = "9add655a78e96c4ec7a53ef89dccb557cb5d767489fac5e785d671a5a75d4da2"
}

/**
 * Hand-written JSON so the module does not need the serialization compiler
 * plugin for a file with twelve flat fields. Unknown or corrupt files decode to
 * an empty list: losing the catalogue is better than crashing the app on launch.
 */
object ExtensionRecords {
    private val json = Json { ignoreUnknownKeys = true }

    fun encode(records: List<ExtensionRecord>): String = buildJsonObject {
        put("schema", 1)
        put(
            "extensions",
            buildJsonArray {
                records.forEach { record ->
                    add(
                        buildJsonObject {
                            put("packageName", record.packageName)
                            put("name", record.name)
                            put("versionName", record.versionName)
                            put("versionCode", record.versionCode)
                            put("sha256", record.sha256)
                            put("certificateSha256", record.certificateSha256)
                            put("entryClass", record.entryClass)
                            put("enabled", record.enabled)
                            put("installedAt", record.installedAt)
                            put("sourceNames", buildJsonArray { record.sourceNames.forEach { add(it) } })
                            put("sourceIds", buildJsonArray { record.sourceIds.forEach { add(it) } })
                            if (record.error != null) put("error", record.error)
                        },
                    )
                }
            },
        )
    }.toString()

    fun decode(text: String?): List<ExtensionRecord> {
        if (text.isNullOrBlank()) return emptyList()
        return runCatching {
            json.parseToJsonElement(text).jsonObject.getValue("extensions").jsonArray.map { element ->
                val obj = element.jsonObject
                ExtensionRecord(
                    packageName = obj.getValue("packageName").jsonPrimitive.content,
                    name = obj.getValue("name").jsonPrimitive.content,
                    versionName = obj.getValue("versionName").jsonPrimitive.content,
                    versionCode = obj.getValue("versionCode").jsonPrimitive.content.toLong(),
                    sha256 = obj.getValue("sha256").jsonPrimitive.content,
                    certificateSha256 = obj.getValue("certificateSha256").jsonPrimitive.content,
                    entryClass = obj.getValue("entryClass").jsonPrimitive.content,
                    enabled = obj.getValue("enabled").jsonPrimitive.content.toBoolean(),
                    installedAt = obj.getValue("installedAt").jsonPrimitive.content.toLong(),
                    sourceNames = obj["sourceNames"]?.jsonArray?.map { it.jsonPrimitive.content }
                        .orEmpty(),
                    sourceIds = obj["sourceIds"]?.jsonArray?.map { it.jsonPrimitive.content }
                        .orEmpty(),
                    error = obj["error"]?.jsonPrimitive?.contentOrNull,
                )
            }
        }.getOrDefault(emptyList())
    }
}
