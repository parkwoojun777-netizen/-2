package app.seethrough.mobile.data

import app.seethrough.mobile.Fixtures
import app.seethrough.mobile.assertSameLayers
import app.seethrough.mobile.psd.PsdDocument
import app.seethrough.mobile.psd.PsdException
import app.seethrough.mobile.psd.PsdReader
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class WorkStoreTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val root by lazy { folder.newFolder("works") }
    private val store by lazy { WorkStore(root) }

    private fun file(name: String) = folder.newFile().apply { writeBytes(Fixtures.bytes(name)) }

    private suspend fun exported(work: Work) = ByteArrayOutputStream().also { store.exportPsd(work, it) }.toByteArray()

    private suspend fun visibleNames(work: Work) = store.load(work).layers.filter { it.visible }.map { it.name }

    @Test
    fun keepsAResultUntilItIsDeleted() = runBlocking {
        val work = store.add("소녀", file("pipeline.psd"), file("pipeline_depth.psd"))
        assertEquals(listOf(work), store.works.value)

        val afterRestart = WorkStore(root).apply { refresh() }
        assertEquals(listOf(work), afterRestart.works.value)
        assertEquals(4, work.layerCount)
        assertTrue(work.thumbnail.length() > 0)
        assertTrue(work.depthPsd.exists())

        store.delete(work)
        assertTrue(store.works.value.isEmpty())
        assertFalse(work.dir.exists())
    }

    @Test
    fun exportsAnUntouchedResultByteForByte() = runBlocking {
        val work = store.add("a", file("pipeline.psd"), null)
        assertArrayEquals(Fixtures.bytes("pipeline.psd"), exported(work))
    }

    @Test
    fun hiddenLayersAreRememberedAndExportedAsHidden() = runBlocking {
        val work = store.add("a", file("pipeline.psd"), null)
        store.setHidden(work, setOf(0, 2))
        assertEquals(listOf("face", "front hair"), visibleNames(work))

        val export = PsdReader.read(ByteBuffer.wrap(exported(work)))
        assertEquals(listOf(false, true, false, true), export.layers.map { it.visible })
        assertArrayEquals(Fixtures.psd("pipeline").layers[0].pixels, export.layers[0].pixels)

        store.setHidden(work, emptySet())
        assertEquals(4, visibleNames(work).size)
    }

    @Test
    fun undoGoesBackToExactlyWhatWasThere() = runBlocking {
        val work = store.add("a", file("pipeline.psd"), null)
        store.setHidden(work, setOf(1))
        val before = store.load(work)

        val edited = store.save(work, PsdDocument(64, 64, before.layers.drop(2)))
        assertEquals(2, edited.layerCount)
        assertEquals(listOf("handwear-r", "front hair"), visibleNames(edited))
        store.setHidden(edited, setOf(0))

        val restored = store.undo(edited)
        assertEquals(4, restored.layerCount)
        assertEquals(listOf(restored), store.works.value)
        assertSameLayers(before.layers, store.load(restored).layers)
    }

    @Test
    fun undoAfterAnEditWithNothingHiddenShowsEverything() = runBlocking {
        val work = store.add("a", file("pipeline.psd"), null)
        store.setHidden(work, setOf(3))
        val first = store.save(work, store.load(work)) // the hidden flag is now part of the PSD
        val second = store.save(first, Fixtures.psd("pipeline"))
        assertEquals(4, visibleNames(second).size)
        assertEquals(3, visibleNames(store.undo(second)).size)
    }

    @Test
    fun findsThePsdsInsideAZip() = runBlocking {
        val zip = folder.newFile()
        ZipOutputStream(zip.outputStream()).use {
            for ((name, source) in listOf(
                "out/readme.txt" to "pipeline.layers",
                "../../escape_depth.psd" to "pipeline_depth.psd",
                "out/picture.psd" to "pipeline.psd",
            )) {
                it.putNextEntry(ZipEntry(name))
                it.write(Fixtures.bytes(source))
                it.closeEntry()
            }
        }
        val work = store.import("a", zip)
        assertSameLayers(Fixtures.expected("pipeline"), store.load(work).layers)
        assertTrue(work.depthPsd.exists())
        assertEquals(listOf(root, zip).map(File::getName).toSet(), folder.root.list()!!.toSet())
    }

    @Test
    fun leavesNothingBehindWhenAFileIsNoPsd() {
        for (content in listOf("nonsense", "PK nonsense", "")) {
            val bad = folder.newFile().apply { writeText(content) }
            assertThrows(PsdException::class.java) { runBlocking { store.import("a", bad) } }
        }
        assertTrue(store.works.value.isEmpty())
        assertTrue(root.list()!!.isEmpty())
    }
}
