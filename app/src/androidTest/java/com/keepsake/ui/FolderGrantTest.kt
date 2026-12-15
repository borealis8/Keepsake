package com.keepsake.ui

import android.content.Context
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.keepsake.data.FaceStore
import com.keepsake.ui.theme.KeepsakeTheme
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * What Settings says about the photo folder. Android can drop a persisted folder
 * grant, and the app then shows an empty folder with no reason; the screen has
 * to name the reason and offer the one action that fixes it.
 */
@RunWith(AndroidJUnit4::class)
class FolderGrantTest {

    @get:Rule
    val rule = createComposeRule()

    private lateinit var context: Context
    private lateinit var fileName: String
    private lateinit var store: FaceStore

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        fileName = "grant-${System.nanoTime()}.json"
        store = FaceStore(context, fileName)
    }

    @After
    fun tearDown() {
        File(context.filesDir, fileName).delete()
    }

    @Test
    fun aFolderWhoseGrantIsGoneIsReportedWithTheFix() {
        store.setFolder("content://com.keepsake.test/gone", "Holiday")

        rule.setContent {
            KeepsakeTheme { SettingsScreen(store = store, onPickFolder = {}) }
        }

        rule.onNodeWithText("Holiday").assertExists()
        rule.onNodeWithText("Android no longer grants access to this folder", substring = true)
            .assertExists()
        rule.onNodeWithText("Pick it again").assertExists()
    }

    @Test
    fun noFolderShowsTheInvitationNotAWarning() {
        rule.setContent {
            KeepsakeTheme { SettingsScreen(store = store, onPickFolder = {}) }
        }

        rule.onNodeWithText("No folder connected").assertExists()
        rule.onNodeWithText("Android no longer grants access to this folder", substring = true)
            .assertDoesNotExist()
        rule.onNodeWithText("Change folder").assertExists()
    }
}
