package com.keepsake.data

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * The store's own behaviour: what a delete keeps, what Undo puts back, what a
 * copy carries, and that the file survives a restart. Each test owns a file, so
 * one cannot see another's faces.
 */
@RunWith(AndroidJUnit4::class)
class FaceStoreTest {

    private lateinit var context: Context
    private lateinit var fileName: String
    private lateinit var store: FaceStore

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        fileName = "test-${System.nanoTime()}.json"
        store = FaceStore(context, fileName)
    }

    @After
    fun tearDown() {
        File(context.filesDir, fileName).delete()
    }

    private fun face(id: String, name: String) = Face(
        id = id,
        name = name,
        photoUri = "content://test/$id",
        createdAt = 1L,
    )

    @Test
    fun deleteThenUndoRestoresTheFaceInItsOldPlace() {
        store.upsert(face("a", "Harbour"))
        store.upsert(face("b", "Dunes"))
        store.upsert(face("c", "Rain"))

        store.delete("b")

        assertEquals(listOf("c", "a"), store.faces.map { it.id })
        store.undo()
        // A new face lands on top, so the list reads newest first: c, b, a. The
        // restored face has to sit back between them, not at either end.
        assertEquals(listOf("c", "b", "a"), store.faces.map { it.id })
        assertNull(store.lastRemoval)
    }

    @Test
    fun undoBringsBackTheFaceThatWasActive() {
        store.upsert(face("a", "Harbour"))
        store.upsert(face("b", "Dunes"))
        store.activate("b")

        store.delete("b")
        assertEquals("a", store.activeId)

        store.undo()
        assertEquals("b", store.activeId)
    }

    @Test
    fun clearFacesIsOneRemovalAndUndoRestoresAll() {
        store.upsert(face("a", "Harbour"))
        store.upsert(face("b", "Dunes"))

        store.clearFaces()

        assertTrue(store.faces.isEmpty())
        assertNull(store.activeId)
        assertEquals(2, store.lastRemoval?.faces?.size)

        store.undo()
        assertEquals(listOf("b", "a"), store.faces.map { it.id })
        assertEquals("a", store.activeId)
    }

    @Test
    fun duplicateKeepsEveryChoiceAndSitsNextToItsSource() {
        val source = Face(
            id = "a",
            name = "Harbour",
            photoUri = "content://test/a",
            treatment = Treatment.Mono,
            layout = FaceLayout.Window,
            oledBlacks = true,
            lanes = listOf(Complication.Steps, Complication.Gemini, null),
            pins = listOf(false, true, false),
            createdAt = 1L,
        )
        store.upsert(source)

        val copy = store.duplicate("a")!!

        assertNotEquals(source.id, copy.id)
        assertEquals(source.photoUri, copy.photoUri)
        assertEquals(Treatment.Mono, copy.treatment)
        assertEquals(FaceLayout.Window, copy.layout)
        assertTrue(copy.oledBlacks)
        assertEquals(source.lanes, copy.lanes)
        assertEquals(source.pins, copy.pins)
        assertEquals(listOf("a", copy.id), store.faces.map { it.id })
        // The original is untouched by the copy.
        assertEquals("Harbour", store.face("a")?.name)
    }

    @Test
    fun twoCopiesNeverShareAName() {
        store.upsert(face("a", "Harbour"))

        val first = store.duplicate("a")!!
        val second = store.duplicate("a")!!

        assertEquals("Harbour copy", first.name)
        assertEquals("Harbour copy 2", second.name)
    }

    @Test
    fun facesSurviveARestart() {
        store.upsert(face("a", "Harbour").copy(oledBlacks = true))
        store.activate("a")

        val reopened = FaceStore(context, fileName)

        assertEquals(1, reopened.faces.size)
        assertEquals("Harbour", reopened.faces.first().name)
        assertTrue(reopened.faces.first().oledBlacks)
        assertEquals("a", reopened.activeId)
    }

    @Test
    fun theUndoWindowClosesOnItsOwn() {
        // A fake clock, so the test does not wait eight seconds to see the end.
        var now = 1_000L
        val timedFile = "test-window-${System.nanoTime()}.json"
        val timed = FaceStore(context, timedFile, clock = { now }, undoWindowMs = 5_000L)
        try {
            timed.upsert(face("a", "Harbour"))
            timed.delete("a")

            now += 4_999
            timed.expireRemoval()
            assertEquals(1, timed.lastRemoval?.faces?.size)

            now += 1
            timed.expireRemoval()
            assertNull(timed.lastRemoval)

            // A closed window cannot be undone after the fact.
            timed.undo()
            assertTrue(timed.faces.isEmpty())
        } finally {
            File(context.filesDir, timedFile).delete()
        }
    }

    @Test
    fun aStoredFolderWithoutAGrantReadsAsLost() {
        assertEquals(FolderAccess.None, Photos.access(context, null))
        assertEquals(FolderAccess.Lost, Photos.access(context, "content://com.keepsake.test/gone"))
    }
}
