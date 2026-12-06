package org.matrix.vector.manager.data

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.util.Base64
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.matrix.vector.manager.data.model.ModuleDetectionCache
import org.matrix.vector.manager.data.repository.BackupRepository
import org.matrix.vector.manager.data.repository.FrameworkInstaller
import org.matrix.vector.ui.module.ModuleManifest

class Slice2DataTest {

    @Test
    fun sanitizeArchiveFileName_stripsTraversalAndPaths() {
        assertEquals("vector.zip", FrameworkInstaller.sanitizeArchiveFileName("../../etc/vector.zip"))
        assertEquals("release.zip", FrameworkInstaller.sanitizeArchiveFileName("/tmp/foo/release.zip"))
        assertEquals(
            FrameworkInstaller.FALLBACK_ARCHIVE_NAME,
            FrameworkInstaller.sanitizeArchiveFileName("   "),
        )
        assertEquals(
            FrameworkInstaller.FALLBACK_ARCHIVE_NAME,
            FrameworkInstaller.sanitizeArchiveFileName(".."),
        )
        assertEquals(
            FrameworkInstaller.FALLBACK_ARCHIVE_NAME,
            FrameworkInstaller.sanitizeArchiveFileName("."),
        )
    }

    @Test
    fun readBoundedUtf8_readsWithinLimitAndRejectsOverflow() {
        val payload = "{\"version\":1,\"modules\":[]}"
        val gzipped =
            ByteArrayOutputStream().apply {
                GZIPOutputStream(this).use { it.write(payload.toByteArray(Charsets.UTF_8)) }
            }
        val decoded =
            GZIPInputStream(ByteArrayInputStream(gzipped.toByteArray())).use {
                BackupRepository.readBoundedUtf8(it, maxBytes = payload.toByteArray().size)
            }
        assertEquals(payload, decoded)

        var threw = false
        try {
            GZIPInputStream(ByteArrayInputStream(gzipped.toByteArray())).use {
                BackupRepository.readBoundedUtf8(it, maxBytes = 8)
            }
        } catch (_: IOException) {
            threw = true
        }
        assertTrue("Expected IOException when decompressed payload exceeds limit", threw)
    }

    @Test
    fun moduleDetectionCache_survivesCorruptLineAndFlushesAtomically() {
        val dir = Files.createTempDirectory("vector-cache-test").toFile()
        try {
            val file = File(dir, "module-detection.tsv")
            val encScope = Base64.getEncoder().encodeToString("com.a\u0000com.b".toByteArray())
            val encDesc = Base64.getEncoder().encodeToString("Test\tdesc\nline".toByteArray())
            file.writeText(
                listOf(
                        "com.good.one\t10\t1000\t1\t0\t101\t102\t0\t$encScope\t$encDesc",
                        "com.corrupt.line\tnot_a_long\t1000\t1\t0\t101\t102\t0\t\t",
                        "short\tline",
                        "com.good.two\t20\t2000\t0\t1\t93\t93\t1\t\t",
                    )
                    .joinToString("\n")
            )

            val cache = ModuleDetectionCache(file)
            val first = cache.getCachedForTest("com.good.one", 10L, 1000L)
            val second = cache.getCachedForTest("com.good.two", 20L, 2000L)
            assertNotNull(first)
            assertTrue(first!!.isModule)
            assertEquals(listOf("com.a", "com.b"), first.scope)
            assertEquals("Test\tdesc\nline", first.description)
            assertNotNull(second)
            assertFalse(second!!.isModule)
            assertTrue(second.staticScope)
            assertNull(cache.getCachedForTest("com.corrupt.line", 10L, 1000L))

            // Verify atomic flush leaves no .tmp file and persists cleanly
            cache.putForTest(
                "com.good.three",
                30L,
                3000L,
                ModuleManifest(
                    isModule = true,
                    isLegacy = false,
                    minApiVersion = 101,
                    targetApiVersion = 102,
                    staticScope = false,
                    scope = listOf("system"),
                    description = "Added",
                ),
            )
            cache.flush(setOf("com.good.three"))
            assertFalse(File(dir, "module-detection.tsv.tmp").exists())

            val reloaded = ModuleDetectionCache(file)
            val third = reloaded.getCachedForTest("com.good.three", 30L, 3000L)
            assertNotNull(third)
            assertEquals(listOf("system"), third!!.scope)
            assertEquals("Added", third.description)
            assertNull(reloaded.getCachedForTest("com.good.one", 10L, 1000L))
        } finally {
            dir.deleteRecursively()
        }
    }
}
