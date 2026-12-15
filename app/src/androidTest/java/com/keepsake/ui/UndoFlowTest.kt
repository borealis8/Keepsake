package com.keepsake.ui

import android.content.Context
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.keepsake.data.Face
import com.keepsake.data.FaceStore
import com.keepsake.ui.theme.KeepsakeTheme
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * The undo bar as the wearer meets it: a face goes, the bar says which one, and
 * one tap brings it back. This is the flow the emulator has to pass before the
 * phone does.
 */
@RunWith(AndroidJUnit4::class)
class UndoFlowTest {

    @get:Rule
    val rule = createComposeRule()

    private lateinit var context: Context
    private lateinit var fileName: String
    private lateinit var store: FaceStore

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        fileName = "ui-${System.nanoTime()}.json"
        store = FaceStore(context, fileName)
    }

    @After
    fun tearDown() {
        File(context.filesDir, fileName).delete()
    }

    @Test
    fun deletingAFaceOffersUndoAndRestoresIt() {
        store.upsert(Face(id = "a", name = "Harbour", photoUri = "content://test/a", createdAt = 1L))

        rule.setContent {
            KeepsakeTheme {
                FacesScreen(store = store, onNewFace = {}, onOpenFace = {})
            }
        }
        rule.onNodeWithText("Active: Harbour").assertExists()

        rule.runOnIdle { store.delete("a") }

        rule.onNodeWithText("“Harbour” deleted").assertExists()
        rule.onNodeWithText("Undo").performClick()

        rule.onNodeWithText("Active: Harbour").assertExists()
        assertTrue(store.faces.any { it.id == "a" })
    }

    @Test
    fun theBarClearsItselfWhenTheWindowEnds() {
        val quickFile = "ui-quick-${System.nanoTime()}.json"
        val quick = FaceStore(context, quickFile, undoWindowMs = 300L)
        quick.upsert(Face(id = "a", name = "Harbour", photoUri = "content://test/a", createdAt = 1L))

        rule.setContent {
            KeepsakeTheme {
                FacesScreen(store = quick, onNewFace = {}, onOpenFace = {})
            }
        }
        rule.runOnIdle { quick.delete("a") }
        rule.onNodeWithText("Undo").assertExists()

        rule.waitUntil(timeoutMillis = 5_000) { quick.lastRemoval == null }

        rule.onAllNodesWithText("Undo").assertCountEquals(0)
        assertTrue(quick.faces.isEmpty())
        File(context.filesDir, quickFile).delete()
    }

    @Test
    fun dismissingTheBarLeavesTheFaceDeleted() {
        store.upsert(Face(id = "a", name = "Harbour", photoUri = "content://test/a", createdAt = 1L))

        rule.setContent {
            KeepsakeTheme {
                FacesScreen(store = store, onNewFace = {}, onOpenFace = {})
            }
        }
        rule.runOnIdle { store.delete("a") }
        rule.onNodeWithText("Dismiss").performClick()

        rule.onAllNodesWithText("Undo").assertCountEquals(0)
        assertTrue(store.faces.isEmpty())
    }
}
