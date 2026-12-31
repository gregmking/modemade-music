package com.gregmking.modemade.music.library

import android.app.backup.BackupAgent
import android.app.backup.BackupDataInput
import android.app.backup.BackupDataOutput
import android.content.Context
import android.os.ParcelFileDescriptor
import android.util.AtomicFile
import android.util.Log
import com.gregmking.modemade.music.di.ApplicationScope
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FilterOutputStream
import java.io.OutputStream
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream
import javax.inject.Inject
import javax.inject.Singleton

/**
 * The library as Android's own backup keeps it (see data_extraction_rules.xml): likes, playlists,
 * listening history and folder switches, as in a backup file but compressed. Settings are left
 * out, since Android backs up their file itself. The database won't do: it holds this phone's
 * media ids, and its latest changes sit in a second file until SQLite folds them in.
 *
 * On a new phone Android puts the file back before Music can be opened, and [LibraryBackupAgent]
 * leaves a mark. The library is then read from the file once, before the first scan, which finds
 * the songs it names. Songs that aren't on the phone yet keep their places (see [Backup.restore]).
 */
@Singleton
class LibrarySnapshot @Inject constructor(
    @param:ApplicationContext private val context: Context,
    @param:ApplicationScope private val scope: CoroutineScope,
    private val backup: Backup,
) {
    private val lock = Mutex()
    private var tried = false

    /**
     * Puts the library back if Android has just restored it. If that fails it's tried again the
     * next time Music starts, a few times at most. What's already here is kept.
     */
    suspend fun restoreIfPending(): Unit = lock.withLock {
        withContext(Dispatchers.IO) {
            val mark = pendingMark(context)
            if (tried || !mark.exists()) return@withContext
            tried = true
            try {
                val tries = mark.readText().toIntOrNull() ?: 0
                // Counted before trying, so a file that crashes the app can't do it on every start.
                mark.writeText("${tries + 1}")
                if (tries < MAX_TRIES) {
                    val saved = GZIPInputStream(AtomicFile(snapshotFile(context)).openRead()).use(BackupFile::read)
                    // Done once the library is in, whatever comes after: a second time would bring back
                    // likes and playlists changed since.
                    backup.restore(if (tries == 0) saved else saved.withoutFoldersHere()) { mark.delete() }
                } else mark.delete()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Couldn't restore the library", e)
            }
        }
    }

    /** Brings the file up to date with the library. Leaves one that's still to be restored alone. */
    internal suspend fun save(): Unit = lock.withLock {
        withContext(Dispatchers.IO) {
            if (pendingMark(context).exists()) return@withContext
            write(backup.collect().copy(settings = emptyMap()), BackupFile::write)
        }
    }

    /** A history too long for a backup file mustn't keep likes and playlists out: the oldest listens go first. */
    internal fun write(library: BackupContents, write: (OutputStream, BackupContents) -> Unit) {
        var contents = library
        while (true) {
            try {
                return writeOnce(contents, write)
            } catch (e: BackupTooLargeException) {
                if (contents.plays.isEmpty()) throw e
                contents = contents.copy(plays = contents.plays.sortedByDescending { it.playedAt }.take(contents.plays.size / 2))
            }
        }
    }

    private fun writeOnce(contents: BackupContents, write: (OutputStream, BackupContents) -> Unit) {
        val file = snapshotFile(context)
        file.parentFile?.mkdirs()
        val target = AtomicFile(file)
        val out = target.startWrite()
        try {
            // Closing the compressor closes the file too, so it's finished by hand instead.
            val zip = GZIPOutputStream(out)
            write(object : FilterOutputStream(zip) {
                override fun write(b: ByteArray, off: Int, len: Int) = zip.write(b, off, len)
                override fun close() = zip.finish()
            }, contents)
            target.finishWrite(out)
        } catch (e: Throwable) {
            target.failWrite(out)
            throw e
        }
    }

    /** For a later try: folders may have been chosen here since the first one, and those choices stand. */
    private suspend fun BackupContents.withoutFoldersHere(): BackupContents {
        val here = backup.collect().folders.mapTo(HashSet()) { it.path }
        return copy(folders = folders.filter { it.path !in here })
    }

    /** [save] once [writing] is done, without waiting for it. Not managing to leaves the last copy in place. */
    fun saveSoon(writing: Job? = null) {
        scope.launch {
            try {
                writing?.join()
                save()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Couldn't save the library for Android's backup", e)
            }
        }
    }

    internal companion object {
        /** In the app's files; named in data_extraction_rules.xml. */
        const val PATH = "backup/library.json.gz"
        private const val MAX_TRIES = 3
        private const val TAG = "LibrarySnapshot"

        fun snapshotFile(context: Context) = File(context.filesDir, PATH)

        /** There while a restored library waits to be read, holding how often that was tried. Never backed up. */
        fun pendingMark(context: Context) = File(context.noBackupFilesDir, "library-restore")
    }
}

/**
 * Notes that Android has put the library's file back. The app can't tell by looking for the file
 * when it starts: from Android 16 on, it may be started for the restore itself, before the file is there.
 * Which files are backed up is left to data_extraction_rules.xml.
 */
class LibraryBackupAgent : BackupAgent() {
    override fun onRestoreFinished() {
        if (LibrarySnapshot.snapshotFile(this).exists()) LibrarySnapshot.pendingMark(this).writeText("0")
    }

    // Only for key-value backups, which Music doesn't use (fullBackupOnly).
    override fun onBackup(oldState: ParcelFileDescriptor?, data: BackupDataOutput?, newState: ParcelFileDescriptor?) = Unit
    override fun onRestore(data: BackupDataInput?, appVersionCode: Int, newState: ParcelFileDescriptor?) = Unit
}
