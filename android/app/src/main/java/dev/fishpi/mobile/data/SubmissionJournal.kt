package dev.fishpi.mobile.data

import android.content.Context
import android.util.AtomicFile
import dev.fishpi.mobile.data.account.AccountFailure
import dev.fishpi.mobile.data.account.AccountRepository
import java.io.File
import java.io.FileNotFoundException
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

internal data class Submission(val body: String, val key: String = UUID.randomUUID().toString())

internal class SubmissionJournal(context: Context, private val handle: Long, private val account: String, slot: String) {
    private val accounts = AccountRepository.get(context).accounts
    private val file = AtomicFile(File(context.noBackupFilesDir, "submission-$account-$slot"))

    private fun current(): Submission? {
        val active = accounts.value.current
        if (account.isBlank() || active?.handle != handle || active.user.userId != account) throw AccountFailure("expired")
        val bytes = try { file.readFully() } catch (e: FileNotFoundException) {
            if (file.baseFile.exists()) throw e
            return null
        }
        val data = JSONObject(bytes.toString(Charsets.UTF_8))
        return Submission(data.getString("body"), data.getString("key"))
    }

    suspend fun pending() = withContext(Dispatchers.IO) { synchronized(lock) { current() } }

    suspend fun stopTracking(request: Submission) = clear(request, true)

    private suspend fun clear(request: Submission, manual: Boolean = false) = withContext(Dispatchers.IO) {
        synchronized(lock) {
            val stored = current()
            if (manual) check(request.key !in running && stored == request)
            if (stored == request) {
                file.delete()
                check(current() == null)
            }
        }
    }

    suspend fun <T> execute(request: Submission, replay: Boolean, send: suspend () -> T): T = withContext(Dispatchers.IO) {
        synchronized(lock) {
            val old = current()
            if (replay) check(old == request) else {
                check(old == null)
                val bytes = JSONObject().put("body", request.body).put("key", request.key).toString().toByteArray()
                val out = file.startWrite()
                try {
                    out.write(bytes)
                    file.finishWrite(out)
                } catch (e: Exception) {
                    file.failWrite(out)
                    throw e
                }
                check(current() == request)
            }
            check(running.add(request.key))
        }
        try {
            val result = send()
            clear(request)
            result
        } catch (e: CancellationException) {
            throw e
        } catch (e: AccountFailure) {
            if (!replay && (e.kind == "invalid" || (e.kind == "api" && (e.status ?: 0) in 400..499 && e.status != 408 && e.status != 409))) clear(request)
            throw e
        } finally {
            synchronized(lock) { running.remove(request.key) }
        }
    }

    companion object {
        private val lock = Any()
        private val running = mutableSetOf<String>()
        fun forget(context: Context, account: String) = synchronized(lock) {
            val prefix = "submission-$account-"
            context.noBackupFilesDir.listFiles()?.filter { it.name.startsWith(prefix) }?.forEach { check(it.delete() || !it.exists()) }
        }
    }
}
