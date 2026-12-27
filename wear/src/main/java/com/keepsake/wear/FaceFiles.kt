package com.keepsake.wear

import java.io.File
import java.util.Properties

/**
 * What happened when the watch checked its face files for an unfinished write.
 */
enum class FaceRecovery {
    None,
    Restored,
}

/**
 * The watch's face files and the small journal that makes a write restart-safe.
 *
 * A save backs up the current config and photo, writes a journal, replaces the
 * photo, writes the config through a temporary file and only then deletes the
 * journal. If the watch loses power or the process dies before that last step,
 * the next start restores the backup, so the last usable face stays on the dial.
 * Pure file I/O so the sequence can be tested on the JVM without Android.
 */
class FaceFiles(private val dir: File) {
    val photo = File(dir, "face.png")
    val config = File(dir, "face.json")
    val previousPhoto = File(dir, "face-prev.png")
    val previousConfig = File(dir, "face-prev.json")
    val staging = File(dir, "face-staging.png")
    val journal = File(dir, "face-journal.properties")
    val configTemp = File(dir, "face.json.tmp")

    /**
     * Backs up the current usable files and records the intent to replace them.
     * The caller has already staged and validated any new photo.
     */
    @Synchronized
    fun begin(revision: Long, photoHash: String = ""): Boolean {
        if (journal.exists()) recover()
        dir.mkdirs()
        val hadPhoto = photo.exists() && photo.length() > 0L
        val hadConfig = config.exists() && config.length() > 0L
        if (hadPhoto && !atomicCopy(photo, previousPhoto)) return false
        if (hadConfig && !atomicCopy(config, previousConfig)) return false
        val intent = Properties().apply {
            setProperty("revision", revision.toString())
            setProperty("photoHash", photoHash)
            setProperty("hadPhoto", hadPhoto.toString())
            setProperty("hadConfig", hadConfig.toString())
        }
        return runCatching {
            val body = java.io.ByteArrayOutputStream().use { out ->
                intent.store(out, "Keepsake face write in progress")
                out.toByteArray()
            }
            atomicWrite(journal, body)
        }.getOrDefault(false)
    }

    /** Moves the validated staging photo over the current one. */
    @Synchronized
    fun commitPhoto(): Boolean = runCatching { moveReplacing(staging, photo) }.getOrDefault(false)

    /** Writes [json] through a temporary file, so a partial write never looks valid. */
    @Synchronized
    fun writeConfig(json: String): Boolean = runCatching {
        atomicWrite(config, json.toByteArray(Charsets.UTF_8), configTemp)
    }.getOrDefault(false)

    /** Marks the write complete. After this the new design is the one kept. */
    @Synchronized
    fun finish() {
        journal.delete()
        staging.delete()
        configTemp.delete()
        tempBeside(photo).delete()
        tempBeside(config).delete()
    }

    /** Removes the backup copies, for a confirmed watch-copy delete. */
    @Synchronized
    fun removePrevious() {
        previousPhoto.delete()
        previousConfig.delete()
    }

    /** Puts the previous copies back, for corruption with no journal left behind. */
    @Synchronized
    fun restorePrevious(): Boolean {
        val photoOk = previousPhoto.exists() && runCatching { atomicCopy(previousPhoto, photo) }.getOrDefault(false)
        val configOk = previousConfig.exists() && runCatching { atomicCopy(previousConfig, config) }.getOrDefault(false)
        return photoOk || configOk
    }

    /**
     * If a journal is present, the last save did not finish: put the backup back
     * and remove every partial file. Without a journal only stale staging and
     * temporary files are cleared.
     */
    @Synchronized
    fun recover(): FaceRecovery {
        val unfinished = journal.exists()
        if (unfinished) {
            val intent = runCatching {
                Properties().apply { journal.inputStream().use { load(it) } }
            }.getOrNull()
            val hadPhoto = intent?.getProperty("hadPhoto")?.toBoolean() == true
            val hadConfig = intent?.getProperty("hadConfig")?.toBoolean() == true
            if (hadPhoto && previousPhoto.exists()) {
                runCatching { atomicCopy(previousPhoto, photo) }
            } else if (!hadPhoto) {
                photo.delete()
            }
            if (hadConfig && previousConfig.exists()) {
                runCatching { atomicCopy(previousConfig, config) }
            } else if (!hadConfig) {
                config.delete()
            }
        }
        journal.delete()
        staging.delete()
        configTemp.delete()
        tempBeside(photo).delete()
        tempBeside(config).delete()
        return if (unfinished) FaceRecovery.Restored else FaceRecovery.None
    }

    private fun tempBeside(target: File): File = File(dir, target.name + ".new")

    private fun atomicCopy(source: File, target: File): Boolean {
        val temp = File(dir, target.name + ".copy")
        source.copyTo(temp, overwrite = true)
        return replace(temp, target)
    }

    private fun atomicWrite(target: File, bytes: ByteArray, temp: File = tempBeside(target)): Boolean {
        temp.writeBytes(bytes)
        return replace(temp, target)
    }

    private fun moveReplacing(source: File, target: File): Boolean {
        val temp = tempBeside(target)
        if (source.renameTo(temp)) {
            return replace(temp, target)
        }
        source.copyTo(temp, overwrite = true)
        val moved = replace(temp, target)
        if (moved) source.delete()
        return moved
    }

    private fun replace(temp: File, target: File): Boolean {
        if (temp.renameTo(target)) return true
        if (target.exists()) target.delete()
        if (temp.renameTo(target)) return true
        return runCatching {
            temp.copyTo(target, overwrite = true)
            temp.delete()
            target.exists()
        }.getOrDefault(false)
    }
}
