package org.matrix.vector.manager.ui.screens.modules

import android.content.pm.ApplicationInfo
import java.io.ByteArrayInputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.matrix.vector.manager.data.model.InstalledModule

class ScopeLogicTest {

    // --- applyRecommendedScope -------------------------------------------------------------------

    @Test
    fun `useRecommended preserves other users and uninstalled targets when editing owner`() {
        val currentDraft =
            setOf(
                ScopeTarget("com.owner.old", 0),
                ScopeTarget("com.owner.uninstalled", 0),
                ScopeTarget("com.work.kept", 10),
                ScopeTarget("system", 0),
            )
        val manageableOwnerApps =
            listOf(
                ScopeTarget("system", 0),
                ScopeTarget("com.owner.old", 0),
                ScopeTarget("com.owner.recommended", 0),
                ScopeTarget("com.owner.other", 0),
            )

        val result =
            applyRecommendedScope(
                currentDraft = currentDraft,
                manageableTargets = manageableOwnerApps,
                recommendedPackages = setOf("com.owner.recommended"),
            )

        assertEquals(
            setOf(
                ScopeTarget("com.owner.uninstalled", 0),
                ScopeTarget("com.work.kept", 10),
                ScopeTarget("com.owner.recommended", 0),
            ),
            result,
        )
    }

    @Test
    fun `useRecommended preserves owner entries and handles shared system when editing work profile`() {
        val currentDraft =
            setOf(
                ScopeTarget("com.owner.app", 0),
                ScopeTarget("com.work.old", 10),
                ScopeTarget("com.work.uninstalled", 10),
                // Legacy backup spelling of system under work profile userId
                ScopeTarget("system", 10),
            )
        val manageableWorkApps =
            listOf(
                ScopeTarget("system", 0),
                ScopeTarget("com.work.old", 10),
                ScopeTarget("com.work.recommended", 10),
            )

        val withSystem =
            applyRecommendedScope(
                currentDraft = currentDraft,
                manageableTargets = manageableWorkApps,
                recommendedPackages = setOf("system", "com.work.recommended"),
            )

        assertEquals(
            setOf(
                ScopeTarget("com.owner.app", 0),
                ScopeTarget("com.work.uninstalled", 10),
                ScopeTarget("system", 0),
                ScopeTarget("com.work.recommended", 10),
            ),
            withSystem,
        )

        val withoutSystem =
            applyRecommendedScope(
                currentDraft = currentDraft,
                manageableTargets = manageableWorkApps,
                recommendedPackages = setOf("com.work.recommended"),
            )

        assertEquals(
            setOf(
                ScopeTarget("com.owner.app", 0),
                ScopeTarget("com.work.uninstalled", 10),
                ScopeTarget("com.work.recommended", 10),
            ),
            withoutSystem,
        )
    }

    @Test
    fun `useRecommended leaves draft untouched when recommended set is empty`() {
        val currentDraft = setOf(ScopeTarget("com.example.a", 0), ScopeTarget("com.work.b", 10))
        val manageable = listOf(ScopeTarget("com.example.a", 0))

        val result =
            applyRecommendedScope(
                currentDraft = currentDraft,
                manageableTargets = manageable,
                recommendedPackages = emptySet(),
            )

        assertEquals(currentDraft, result)
    }

    @Test
    fun `useRecommended skips implicit target excluded from manageable list`() {
        val currentDraft = setOf(ScopeTarget("com.example.other", 0))
        val manageableExcludingSelf = listOf(ScopeTarget("com.example.other", 0), ScopeTarget("com.example.rec", 0))

        val result =
            applyRecommendedScope(
                currentDraft = currentDraft,
                manageableTargets = manageableExcludingSelf,
                recommendedPackages = setOf("com.example.self", "com.example.rec"),
            )

        assertEquals(setOf(ScopeTarget("com.example.rec", 0)), result)
    }

    // --- ScopeBackupCodec ------------------------------------------------------------------------

    @Test
    fun `scope backup round trips multi-user targets and normalizes system`() {
        val input =
            setOf(
                ScopeTarget("com.work.app", 10),
                ScopeTarget("com.owner.beta", 0),
                ScopeTarget("com.owner.alpha", 0),
                ScopeTarget("system", 10),
            )

        val encoded = ScopeBackupCodec.encode(input)
        val decoded = ScopeBackupCodec.decode(encoded).getOrThrow()

        assertEquals(
            setOf(
                ScopeTarget("com.owner.alpha", 0),
                ScopeTarget("com.owner.beta", 0),
                ScopeTarget("system", 0),
                ScopeTarget("com.work.app", 10),
            ),
            decoded,
        )
    }

    @Test
    fun `scope backup decode handles arbitrary key order and whitespace`() {
        val json =
            """
            [
              { "userId": 10, "packageName": "com.work.app" },
              { "packageName": "com.owner.app", "userId": 0 },
              { "userId": 10, "packageName": "system" }
            ]
            """
                .trimIndent()

        val decoded = ScopeBackupCodec.decode(json).getOrThrow()

        assertEquals(
            setOf(
                ScopeTarget("com.work.app", 10),
                ScopeTarget("com.owner.app", 0),
                ScopeTarget("system", 0),
            ),
            decoded,
        )
    }

    @Test
    fun `scope backup decode accepts valid empty array`() {
        assertEquals(emptySet<ScopeTarget>(), ScopeBackupCodec.decode("[]").getOrThrow())
        assertEquals(emptySet<ScopeTarget>(), ScopeBackupCodec.decode("  [  ]  ").getOrThrow())
    }

    @Test
    fun `scope backup decode rejects invalid or corrupt inputs`() {
        val invalidPayloads =
            listOf(
                "",
                "   ",
                "not json at all",
                "{}",
                """{"packageName":"com.a","userId":0}""",
                "[1, 2, 3]",
                "[{}]",
                """[{"packageName":"com.a"}]""",
                """[{"userId":0}]""",
                """[{"packageName":"","userId":0}]""",
                """[{"packageName":"   ","userId":0}]""",
                """[{"packageName":"com.a bad","userId":0}]""",
                """[{"packageName":"com.a","userId":"0"}]""",
                """[{"packageName":"com.a","userId":1.5}]""",
                """[{"packageName":"com.a","userId":-1}]""",
                """[{"packageName":null,"userId":0}]""",
                """[{"packageName":"com.a","userId":null}]""",
                """[{"packageName":"com.a","userId":0""",
            )

        invalidPayloads.forEach { payload ->
            val result = ScopeBackupCodec.decode(payload)
            assertTrue("Expected decode failure for payload: $payload", result.isFailure)
        }
    }

    @Test
    fun `readBoundedUtf8 rejects oversized stream and invalid utf8`() {
        val oversized = ByteArrayInputStream("1234567890".toByteArray(Charsets.UTF_8))
        assertTrue(runCatching { ScopeBackupCodec.readBoundedUtf8(oversized, maxBytes = 5) }.isFailure)

        val invalidUtf8 = ByteArrayInputStream(byteArrayOf(0xFF.toByte(), 0xFE.toByte()))
        assertTrue(runCatching { ScopeBackupCodec.readBoundedUtf8(invalidUtf8) }.isFailure)

        val valid = ByteArrayInputStream("[]".toByteArray(Charsets.UTF_8))
        assertEquals("[]", ScopeBackupCodec.readBoundedUtf8(valid, maxBytes = 10))
    }

    // --- ModulesViewModel WidestScope comparator -------------------------------------------------

    @Test
    fun `widest scope comparator sorts per user facts and reacts to updated facts`() {
        val alpha = fakeModule("com.mod.alpha", userId = 0, appName = "Alpha")
        val beta = fakeModule("com.mod.beta", userId = 0, appName = "Beta")
        val gammaWork = fakeModule("com.mod.alpha", userId = 10, appName = "Alpha")

        val initialFacts =
            mapOf(
                ModuleKey("com.mod.alpha", 0) to ModuleFacts(scopeCount = 2),
                ModuleKey("com.mod.beta", 0) to ModuleFacts(scopeCount = 5),
            )
        val initialOrder =
            listOf(alpha, beta, gammaWork)
                .sortedWith(moduleComparatorFor(ModuleSort.WidestScope, initialFacts))
        assertEquals(listOf(beta, alpha, gammaWork), initialOrder)

        val updatedFacts =
            mapOf(
                ModuleKey("com.mod.alpha", 0) to ModuleFacts(scopeCount = 2),
                ModuleKey("com.mod.beta", 0) to ModuleFacts(scopeCount = 5),
                ModuleKey("com.mod.alpha", 10) to ModuleFacts(scopeCount = 9),
            )
        val updatedOrder =
            listOf(alpha, beta, gammaWork)
                .sortedWith(moduleComparatorFor(ModuleSort.WidestScope, updatedFacts))
        assertEquals(listOf(gammaWork, beta, alpha), updatedOrder)
    }

    private fun fakeModule(packageName: String, userId: Int, appName: String): InstalledModule =
        InstalledModule(
            packageName = packageName,
            userId = userId,
            appName = appName,
            versionName = "1.0",
            versionCode = 1L,
            description = "",
            minVersion = 100,
            targetVersion = 101,
            isLegacy = false,
            declaresApiVersion = true,
            lastUpdateTime = 0L,
            isEnabled = true,
            applicationInfo = ApplicationInfo(),
        )
}
