package org.matrix.vector.manager.ui.screens.modules

import java.io.ByteArrayOutputStream
import java.io.InputStream
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull

/**
 * Normalizes a set of [ScopeTarget]s to the daemon's canonical spelling.
 *
 * `ModuleDatabase.setModuleScope` stores the system framework (`system`) under user 0 regardless of
 * which user's module asked for it. Normalizing here prevents a legacy backup or cross-user entry
 * naming `system` under a non-zero user from looking like an added + removed pair.
 */
internal fun normalizeScopeTargets(targets: Iterable<ScopeTarget>): Set<ScopeTarget> =
    targets.mapTo(mutableSetOf()) {
        if (it.packageName == ScopeViewModel.SYSTEM_FRAMEWORK_PACKAGE) it.copy(userId = 0) else it
    }

/**
 * Applies a module's recommended package list to the current user's visible/manageable apps while
 * preserving entries outside that set (other users' profiles, uninstalled targets, and any
 * implicit targets excluded from [manageableTargets]).
 */
internal fun applyRecommendedScope(
    currentDraft: Set<ScopeTarget>,
    manageableTargets: Collection<ScopeTarget>,
    recommendedPackages: Set<String>,
): Set<ScopeTarget> {
    if (recommendedPackages.isEmpty()) return currentDraft
    val normalizedDraft = normalizeScopeTargets(currentDraft)
    val manageableSet = normalizeScopeTargets(manageableTargets)
    val preserved = normalizedDraft - manageableSet
    val recommended =
        manageableSet.filterTo(mutableSetOf()) { it.packageName in recommendedPackages }
    return preserved + recommended
}

/**
 * Structured JSON encoder/decoder for a single module's scope backup.
 *
 * Replaces regex matching with strict schema validation so arbitrary key ordering works and
 * corrupt/unrelated files fail cleanly without wiping the user's draft scope.
 */
internal object ScopeBackupCodec {

    const val MAX_BACKUP_BYTES = 2 * 1024 * 1024

    @Serializable
    private data class ScopeBackupEntry(val packageName: String, val userId: Int)

    private val json = Json { prettyPrint = true }

    fun encode(targets: Set<ScopeTarget>): String {
        val entries =
            normalizeScopeTargets(targets)
                .sortedWith(compareBy<ScopeTarget> { it.userId }.thenBy { it.packageName })
                .map { ScopeBackupEntry(packageName = it.packageName, userId = it.userId) }
        return json.encodeToString(entries)
    }

    fun decode(text: String): Result<Set<ScopeTarget>> = runCatching {
        val root = json.parseToJsonElement(text)
        require(root is JsonArray) { "Scope backup root must be a JSON array" }
        val targets =
            root.mapTo(mutableSetOf()) { element ->
                require(element is JsonObject) { "Each scope entry must be a JSON object" }
                val pkgPrimitive = element["packageName"] as? JsonPrimitive
                require(pkgPrimitive != null && pkgPrimitive.isString) {
                    "Scope entry must contain a string packageName"
                }
                val packageName = pkgPrimitive.content
                require(packageName.isNotBlank() && packageName.none { it.isWhitespace() }) {
                    "Scope entry packageName must be a non-blank package identifier"
                }
                val userPrimitive = element["userId"] as? JsonPrimitive
                require(userPrimitive != null && !userPrimitive.isString) {
                    "Scope entry must contain an integer userId"
                }
                val userId = userPrimitive.intOrNull
                require(userId != null && userId >= 0) {
                    "Scope entry userId must be a non-negative integer"
                }
                ScopeTarget(packageName = packageName, userId = userId)
            }
        normalizeScopeTargets(targets)
    }

    fun readBoundedUtf8(input: InputStream, maxBytes: Int = MAX_BACKUP_BYTES): String {
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(8 * 1024)
        var total = 0
        while (true) {
            val read = input.read(buffer)
            if (read == -1) break
            total += read
            require(total <= maxBytes) { "Scope backup exceeds $maxBytes bytes" }
            out.write(buffer, 0, read)
        }
        return out.toByteArray().decodeToString(throwOnInvalidSequence = true)
    }
}
