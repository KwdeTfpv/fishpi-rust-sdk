package dev.fishpi.mobile.data.account

import android.content.ContentValues
import android.content.Context
import android.database.DatabaseErrorHandler
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteDatabaseCorruptException
import android.os.Build
import android.system.Os
import android.system.OsConstants
import dev.fishpi.mobile.data.FishPiUser
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.UUID

internal data class StoredAccount(
    val slotId: String,
    val userId: String,
    val userName: String,
    val displayName: String,
    val avatarUrl: String,
    val kind: CredentialKind,
)

internal class AccountVault(context: Context) {
    private val file = File(context.applicationContext.noBackupFilesDir, "fishpi-account-v1.db").absoluteFile

    private inline fun <T> access(block: (SQLiteDatabase) -> T): T = synchronized(monitor) {
        block(databases.getOrPut(file) { open(file) })
    }

    val deviceId: String get() = access { it.device() }

    fun fresh(kind: CredentialKind = CredentialKind.Website): CredentialSlot = access { db ->
        val id = UUID.randomUUID().toString()
        db.insertOrThrow("slots", null, ContentValues().apply {
            put("id", id)
            put("kind", kind.tag)
            put("record", VaultCipher.sealRecord(VaultCipher.open(db.device()), binding(id, kind), null))
            put("pending_process", process)
        })
        CredentialSlot(id, this)
    }

    fun slot(id: String): CredentialSlot = access { db ->
        check(db.hasSlot(id)) { "Unknown credential slot" }
        CredentialSlot(id, this)
    }

    fun accounts(): List<StoredAccount> = access { db ->
        db.rawQuery("""
            SELECT id, user_id, user_name, display_name, avatar_url, kind FROM slots
            WHERE pending_process IS NULL ORDER BY id=(SELECT active FROM vault WHERE singleton=1) DESC, rowid DESC
        """.trimIndent(), null).use { cursor ->
            buildList {
                while (cursor.moveToNext()) add(StoredAccount(
                    cursor.getString(0), cursor.getString(1), cursor.getString(2),
                    cursor.getString(3), cursor.getString(4), CredentialKind.fromTag(cursor.getString(5)),
                ))
            }
        }
    }

    fun active(): String? = access { db ->
        db.rawQuery("SELECT active FROM vault WHERE singleton=1", null).use {
            check(it.moveToFirst()) { "Account directory is missing" }
            it.getString(0)
        }
    }

    fun adopt(id: String, user: FishPiUser): StoredAccount = access { db ->
        require(user.userId.isNotBlank() && user.userName.isNotBlank()) { "Missing account identity" }
        db.atomic {
            val kind = rawQuery("SELECT kind, user_id FROM slots WHERE id=?", arrayOf(id)).use {
                check(it.moveToFirst()) { "Unknown credential slot" }
                check(it.isNull(1) || it.getString(1) == user.userId) { "Credential slot belongs to another account" }
                CredentialKind.fromTag(it.getString(0))
            }
            delete("slots", "user_id=? AND id<>?", arrayOf(user.userId, id))
            val updated = update("slots", ContentValues().apply {
                putNull("pending_process")
                put("user_id", user.userId)
                put("user_name", user.userName)
                put("display_name", user.displayName)
                put("avatar_url", user.userAvatarUrl)
            }, "id=?", arrayOf(id))
            check(updated == 1) { "Credential slot disappeared" }
            execSQL("UPDATE vault SET active=? WHERE singleton=1", arrayOf(id))
            StoredAccount(id, user.userId, user.userName, user.displayName, user.userAvatarUrl, kind)
        }
    }

    fun remove(id: String) = access { db ->
        db.delete("slots", "id=?", arrayOf(id))
        Unit
    }

    fun forgetActive(id: String) = access { db ->
        db.execSQL("UPDATE vault SET active=NULL WHERE singleton=1 AND active=?", arrayOf(id))
    }

    internal fun loadRecord(id: String): ByteArray? = access { db ->
        val slot = checkNotNull(db.readSlot(id)) { "Unknown credential slot" }
        VaultCipher.readRecord(VaultCipher.open(db.device()), slot.binding, slot.sealedRecord)
    }

    internal fun exchangeRecord(id: String, expected: ByteArray?, replacement: ByteArray?): Boolean = access { db ->
        db.atomic {
            val slot = readSlot(id) ?: return@atomic false
            val key = VaultCipher.open(device())
            val actual = VaultCipher.readRecord(key, slot.binding, slot.sealedRecord)
            val matches = try {
                if (actual == null || expected == null) actual == null && expected == null
                else MessageDigest.isEqual(actual, expected)
            } finally {
                actual?.fill(0)
            }
            if (!matches) return@atomic false
            val fields = ContentValues().apply {
                put("record", VaultCipher.sealRecord(key, slot.binding, replacement))
            }
            check(update("slots", fields, "id=?", arrayOf(id)) == 1) { "Credential slot disappeared" }
            true
        }
    }

    private class SealedSlot(val binding: String, val sealedRecord: ByteArray)

    private fun binding(id: String, kind: CredentialKind) = "fishpi.account.v1/slot/${kind.tag}/$id"

    private fun SQLiteDatabase.readSlot(id: String): SealedSlot? =
        rawQuery("SELECT kind, record FROM slots WHERE id=?", arrayOf(id)).use {
            if (it.moveToFirst()) SealedSlot(binding(id, CredentialKind.fromTag(it.getString(0))), it.getBlob(1)) else null
        }

    private fun SQLiteDatabase.hasSlot(id: String): Boolean =
        rawQuery("SELECT 1 FROM slots WHERE id=?", arrayOf(id)).use { it.moveToFirst() }

    private companion object {
        val monitor = Any()
        val process: String = UUID.randomUUID().toString()
        val databases = mutableMapOf<File, SQLiteDatabase>()

        private fun SQLiteDatabase.device(): String =
            rawQuery("SELECT device FROM vault WHERE singleton=1", null).use {
                check(it.moveToFirst()) { "Account directory is missing" }
                it.getString(0)
            }

        private fun open(file: File): SQLiteDatabase {
            val children = file.parentFile?.list() ?: throw IOException("Account directory is inaccessible")
            if (file.name !in children) {
                if (children.any { it.startsWith("${file.name}-") }) throw IOException("Account database is missing")
                val staging = File(file.parentFile, "${file.name}.creating")
                val db = connection(staging, create = true)
                try {
                    db.atomic {
                        if (version == 0) {
                            check(rawQuery("SELECT 1 FROM sqlite_master LIMIT 1", null).use { !it.moveToFirst() }) {
                                "Unrecognized account database"
                            }
                            initialize()
                        }
                        verifyKey()
                    }
                } finally {
                    db.close()
                }
                Os.rename(staging.path, file.path)
                val parent = Os.open("${file.parent!!}/", OsConstants.O_RDONLY, 0)
                try {
                    check(OsConstants.S_ISDIR(Os.fstat(parent).st_mode)) { "Account directory is inaccessible" }
                    Os.fsync(parent)
                } finally {
                    Os.close(parent)
                }
            }
            val db = connection(file, create = false)
            try {
                db.atomic {
                    verifyKey()
                    delete("slots", "pending_process IS NOT NULL AND pending_process<>?", arrayOf(process))
                }
                return db
            } catch (e: Throwable) {
                db.close()
                throw e
            }
        }

        private fun connection(file: File, create: Boolean): SQLiteDatabase {
            val flags = SQLiteDatabase.NO_LOCALIZED_COLLATORS or
                (if (create) SQLiteDatabase.CREATE_IF_NECESSARY else SQLiteDatabase.OPEN_READWRITE)
            val failOnCorruption = DatabaseErrorHandler { throw SQLiteDatabaseCorruptException("Corrupt account database") }
            val db = if (Build.VERSION.SDK_INT >= 28) {
                SQLiteDatabase.openDatabase(file, SQLiteDatabase.OpenParams.Builder()
                    .setOpenFlags(flags)
                    .setErrorHandler(failOnCorruption)
                    .setJournalMode("DELETE")
                    .setSynchronousMode("EXTRA")
                    .build())
            } else {
                SQLiteDatabase.openDatabase(file.path, null, flags, failOnCorruption)
            }
            try {
                db.setForeignKeyConstraintsEnabled(true)
                if (Build.VERSION.SDK_INT < 28) {
                    db.rawQuery("PRAGMA journal_mode=DELETE", null).use {
                        check(it.moveToFirst() && it.getString(0).equals("delete", ignoreCase = true)) { "Account journal unavailable" }
                    }
                    db.execSQL("PRAGMA synchronous=EXTRA")
                }
                check(db.rawQuery("PRAGMA journal_mode", null).use {
                    it.moveToFirst() && it.getString(0).equals("delete", ignoreCase = true)
                }) { "Account journal unavailable" }
                check(db.rawQuery("PRAGMA synchronous", null).use { it.moveToFirst() && it.getInt(0) == 3 }) {
                    "Account durability mode unavailable"
                }
                return db
            } catch (e: Throwable) {
                db.close()
                throw e
            }
        }

        private fun checkBinding(device: String) = "fishpi.account.v1/device/$device"

        private fun SQLiteDatabase.verifyKey() {
            check(version == 1) { "Unsupported account database version" }
            rawQuery("SELECT device, key_check FROM vault WHERE singleton=1", null).use {
                check(it.moveToFirst()) { "Account directory is missing" }
                val device = it.getString(0)
                val proof = VaultCipher.unseal(VaultCipher.open(device), checkBinding(device), it.getBlob(1))
                check(proof.isEmpty()) { "Invalid account key check" }
            }
        }

        private fun SQLiteDatabase.initialize() {
            execSQL("""
                CREATE TABLE slots(
                    id TEXT PRIMARY KEY NOT NULL,
                    kind TEXT NOT NULL CHECK(kind IN ('website','delegated')),
                    record BLOB NOT NULL,
                    pending_process TEXT,
                    user_id TEXT UNIQUE,
                    user_name TEXT,
                    display_name TEXT,
                    avatar_url TEXT,
                    CHECK((pending_process IS NOT NULL AND user_id IS NULL AND user_name IS NULL AND display_name IS NULL AND avatar_url IS NULL)
                       OR (pending_process IS NULL AND user_id IS NOT NULL AND user_name IS NOT NULL AND display_name IS NOT NULL AND avatar_url IS NOT NULL))
                )
            """.trimIndent())
            execSQL("""
                CREATE TABLE vault(
                    singleton INTEGER PRIMARY KEY CHECK(singleton=1),
                    device TEXT NOT NULL,
                    key_check BLOB NOT NULL,
                    active TEXT REFERENCES slots(id) ON DELETE SET NULL
                )
            """.trimIndent())
            val device = UUID.randomUUID().toString()
            val proof = VaultCipher.seal(VaultCipher.create(device), checkBinding(device), byteArrayOf())
            insertOrThrow("vault", null, ContentValues().apply {
                put("singleton", 1)
                put("device", device)
                put("key_check", proof)
            })
            version = 1
        }

        private inline fun <T> SQLiteDatabase.atomic(block: SQLiteDatabase.() -> T): T {
            beginTransaction()
            try {
                val value = block()
                setTransactionSuccessful()
                return value
            } finally {
                endTransaction()
            }
        }
    }
}
