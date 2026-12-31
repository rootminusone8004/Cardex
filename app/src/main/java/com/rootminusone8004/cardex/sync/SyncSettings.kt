package com.rootminusone8004.cardex.sync

import android.content.Context
import android.content.SharedPreferences
import android.util.Base64

/** Where and how cards are synced, and how the last sync went. */
class SyncSettings(context: Context) {

    val prefs: SharedPreferences = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private val secrets = SecretStore(context)

    val url: String get() = prefs.getString(KEY_URL, "").orEmpty()
    val branch: String get() = prefs.getString(KEY_BRANCH, DEFAULT_BRANCH).orEmpty().ifBlank { DEFAULT_BRANCH }
    val username: String get() = prefs.getString(KEY_USER, "").orEmpty()

    var autoSync: Boolean
        get() = prefs.getBoolean(KEY_AUTO, true)
        set(value) = prefs.edit().putBoolean(KEY_AUTO, value).apply()

    val token: String? get() = secrets.get(SECRET_TOKEN)?.let { String(it) }

    val key: SyncKey?
        get() {
            val key = secrets.get(SECRET_KEY) ?: return null
            val salt = prefs.getString(KEY_SALT, null)?.let { Base64.decode(it, Base64.NO_WRAP) } ?: return null
            return SyncKey(key, salt, prefs.getInt(KEY_ITERATIONS, SyncCrypto.DEFAULT_ITERATIONS))
        }

    /** The repository keeps cards encrypted (otherwise there is no key). */
    val encrypted: Boolean get() = !prefs.getBoolean(KEY_PLAIN, false)

    /** Connected: a repository is set up, with its key if it is encrypted. */
    val connected: Boolean get() = url.isNotBlank() && (prefs.contains(KEY_SALT) || !encrypted)

    val lastSyncAt: Long get() = prefs.getLong(KEY_LAST_SYNC, 0)
    val lastError: SyncException.Reason?
        get() = prefs.getString(KEY_LAST_ERROR, null)?.let { runCatching { SyncException.Reason.valueOf(it) }.getOrNull() }
    val lastErrorDetail: String? get() = prefs.getString(KEY_LAST_ERROR_DETAIL, null)

    /** Remembers the repository; [key] is null for one that keeps cards unencrypted. */
    fun connect(url: String, branch: String, username: String, token: String, key: SyncKey?) {
        secrets.put(SECRET_TOKEN, token.toByteArray())
        val edit = prefs.edit()
            .putString(KEY_URL, url)
            .putString(KEY_BRANCH, branch)
            .putString(KEY_USER, username)
        if (key != null) {
            secrets.put(SECRET_KEY, key.key)
            edit.putString(KEY_SALT, Base64.encodeToString(key.salt, Base64.NO_WRAP))
                .putInt(KEY_ITERATIONS, key.iterations)
                .remove(KEY_PLAIN)
        } else {
            edit.remove(KEY_SALT).remove(KEY_ITERATIONS).putBoolean(KEY_PLAIN, true)
        }
        edit.apply()
    }

    val lastReceived: Int get() = prefs.getInt(KEY_LAST_RECEIVED, 0)
    val lastSent: Int get() = prefs.getInt(KEY_LAST_SENT, 0)

    /** Cards deleted on this device whose deletion has not been pushed, as of the last sync. */
    val pendingDeletions: Int get() = prefs.getInt(KEY_PENDING, 0)

    fun recordSuccess(at: Long, outcome: SyncOutcome) {
        prefs.edit()
            .putLong(KEY_LAST_SYNC, at)
            .putInt(KEY_LAST_RECEIVED, outcome.received)
            .putInt(KEY_LAST_SENT, outcome.sent)
            .putInt(KEY_PENDING, outcome.pending)
            .remove(KEY_LAST_ERROR)
            .remove(KEY_LAST_ERROR_DETAIL)
            .apply()
    }

    fun recordFailure(e: SyncException) {
        prefs.edit().putString(KEY_LAST_ERROR, e.reason.name).putString(KEY_LAST_ERROR_DETAIL, e.message).apply()
    }

    fun clear() {
        secrets.clear()
        prefs.edit().clear().apply()
    }

    companion object {
        const val PREFS = "sync"
        const val DEFAULT_BRANCH = "main"
        const val KEY_URL = "url"
        const val KEY_BRANCH = "branch"
        const val KEY_USER = "username"
        const val KEY_AUTO = "auto"
        const val KEY_SALT = "salt"
        const val KEY_PLAIN = "plain"
        const val KEY_ITERATIONS = "iterations"
        const val KEY_LAST_SYNC = "last_sync"
        const val KEY_LAST_ERROR = "last_error"
        const val KEY_LAST_RECEIVED = "last_received"
        const val KEY_LAST_SENT = "last_sent"
        const val KEY_PENDING = "pending_deletions"
        const val KEY_LAST_ERROR_DETAIL = "last_error_detail"
        private const val SECRET_TOKEN = "token"
        private const val SECRET_KEY = "key"
    }
}
