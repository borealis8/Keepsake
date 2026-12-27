package com.keepsake.wear

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/** Restart-safe staging, rollback and recovery for the watch's face files. */
class FaceFilesTest {

    @get:Rule
    val temp = TemporaryFolder()

    private fun files() = FaceFiles(temp.root)

    private fun seedFace(files: FaceFiles, revision: Long, photo: ByteArray, config: String) {
        files.photo.writeBytes(photo)
        files.config.writeText(config)
        files.previousPhoto.delete()
        files.previousConfig.delete()
        files.finish()
    }

    @Test
    fun crashAfterPhotoReplaceRestoresTheLastValidDesign() {
        val files = files()
        seedFace(files, 10, byteArrayOf(1, 1, 1), "{\"revision\":10}")
        files.staging.writeBytes(byteArrayOf(2, 2, 2))
        assertTrue(files.begin(11))
        assertTrue(files.commitPhoto())

        // Power loss here: the new photo replaced the old one, but the config is old.
        val result = files.recover()

        assertEquals(FaceRecovery.Restored, result)
        assertArrayEquals(byteArrayOf(1, 1, 1), files.photo.readBytes())
        assertEquals("{\"revision\":10}", files.config.readText())
        assertFalse(files.journal.exists())
        assertFalse(files.staging.exists())
    }

    @Test
    fun crashAfterConfigWriteStillRestoresTheLastUsableDesign() {
        val files = files()
        seedFace(files, 10, byteArrayOf(1, 1, 1), "{\"revision\":10}")
        files.staging.writeBytes(byteArrayOf(2, 2, 2))
        assertTrue(files.begin(11))
        assertTrue(files.commitPhoto())
        assertTrue(files.writeConfig("{\"revision\":11}"))

        // Power loss before the transaction was marked finished: roll back.
        assertEquals(FaceRecovery.Restored, files.recover())
        assertArrayEquals(byteArrayOf(1, 1, 1), files.photo.readBytes())
        assertEquals("{\"revision\":10}", files.config.readText())
    }

    @Test
    fun successfulFinishKeepsTheNewDesignAndPreviousCopy() {
        val files = files()
        seedFace(files, 10, byteArrayOf(1, 1, 1), "{\"revision\":10}")
        files.staging.writeBytes(byteArrayOf(2, 2, 2))
        assertTrue(files.begin(11))
        assertTrue(files.commitPhoto())
        assertTrue(files.writeConfig("{\"revision\":11}"))
        files.finish()

        assertEquals(FaceRecovery.None, files.recover())
        assertArrayEquals(byteArrayOf(2, 2, 2), files.photo.readBytes())
        assertEquals("{\"revision\":11}", files.config.readText())
        assertArrayEquals(byteArrayOf(1, 1, 1), files.previousPhoto.readBytes())
        assertEquals("{\"revision\":10}", files.previousConfig.readText())
    }

    @Test
    fun settingsOnlyCrashRestoresThePreviousConfig() {
        val files = files()
        seedFace(files, 10, byteArrayOf(1, 1, 1), "{\"revision\":10}")
        assertTrue(files.begin(11))
        assertTrue(files.writeConfig("{\"revision\":11}"))

        assertEquals(FaceRecovery.Restored, files.recover())
        assertArrayEquals(byteArrayOf(1, 1, 1), files.photo.readBytes())
        assertEquals("{\"revision\":10}", files.config.readText())
    }

    @Test
    fun crashedFreshInstallLeavesNoHalfFace() {
        val files = files()
        files.staging.writeBytes(byteArrayOf(2, 2, 2))
        assertTrue(files.begin(1))
        assertTrue(files.commitPhoto())
        assertTrue(files.writeConfig("{\"revision\":1}"))

        assertEquals(FaceRecovery.Restored, files.recover())
        assertFalse(files.photo.exists())
        assertFalse(files.config.exists())
    }

    @Test
    fun interruptedDeleteRestoresTheUsableFace() {
        val files = files()
        seedFace(files, 10, byteArrayOf(1, 1, 1), "{\"revision\":10}")
        assertTrue(files.begin(11))
        files.photo.delete()
        assertTrue(files.writeConfig("{\"revision\":11}"))

        assertEquals(FaceRecovery.Restored, files.recover())
        assertArrayEquals(byteArrayOf(1, 1, 1), files.photo.readBytes())
        assertEquals("{\"revision\":10}", files.config.readText())
    }

    @Test
    fun completedDeleteRemovesBothCopies() {
        val files = files()
        seedFace(files, 10, byteArrayOf(1, 1, 1), "{\"revision\":10}")
        assertTrue(files.begin(11))
        assertTrue(files.writeConfig("{\"revision\":11}"))
        files.removePrevious()
        files.photo.delete()
        files.finish()

        assertEquals(FaceRecovery.None, files.recover())
        assertFalse(files.photo.exists())
        assertFalse(files.previousPhoto.exists())
        assertFalse(files.previousConfig.exists())
    }
}
