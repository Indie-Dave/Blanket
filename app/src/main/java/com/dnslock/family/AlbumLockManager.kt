package com.dnslock.family

import android.content.Context
import org.json.JSONObject
import java.security.MessageDigest
import java.security.SecureRandom

/**
 * Password-protected Gallery albums (meant for albums inside Samsung Secure Folder).
 *
 * Each album has its own password, stored as a salted SHA-256 hash. An album
 * unlocked with its password stays open until the screen turns off or the user
 * leaves the Gallery app; that state is kept in memory only.
 */
object AlbumLockManager {

    private const val PREFS_NAME = "album_locks"
    private const val KEY_ALBUMS = "albums"
    private const val FIELD_NAME = "name"
    private const val FIELD_SALT = "salt"
    private const val FIELD_HASH = "hash"

    private const val MAX_FAILED_ATTEMPTS = 5
    private const val LOCKOUT_MS = 30_000L

    /** Samsung Gallery is the gallery inside Secure Folder; Google Photos is covered too. */
    private val galleryPackages = setOf(
        "com.sec.android.gallery3d",
        "com.google.android.apps.photos"
    )

    private val unlockedAlbums = mutableSetOf<String>()
    private val failedAttempts = mutableMapOf<String, Int>()
    private val lockedOutUntil = mutableMapOf<String, Long>()

    fun isGalleryPackage(pkg: String): Boolean =
        pkg in galleryPackages || pkg.contains("gallery", ignoreCase = true)

    fun hasLockedAlbums(context: Context): Boolean = readAlbums(context).length() > 0

    /** Display names of all locked albums, sorted. */
    fun getLockedAlbums(context: Context): List<String> {
        val albums = readAlbums(context)
        val names = ArrayList<String>(albums.length())
        albums.keys().forEach { key ->
            albums.optJSONObject(key)?.optString(FIELD_NAME)?.takeIf { it.isNotEmpty() }?.let(names::add)
        }
        return names.sortedBy { it.lowercase() }
    }

    fun isLocked(context: Context, albumName: String): Boolean =
        readAlbums(context).has(normalize(albumName))

    /** Returns the stored display name if [text] is the name of a locked album. */
    fun findLockedAlbum(context: Context, text: String?): String? {
        val key = normalize(text ?: return null)
        if (key.isEmpty()) return null
        return readAlbums(context).optJSONObject(key)?.optString(FIELD_NAME)
    }

    fun normalizeInput(input: String): String? =
        input.trim().replace(Regex("\\s+"), " ").takeIf { it.isNotEmpty() }

    /** Locks [albumName] with [password], or replaces its password. */
    fun setAlbumPassword(context: Context, albumName: String, password: String): Boolean {
        val name = normalizeInput(albumName) ?: return false
        if (!PasswordManager.isValidPassword(password)) return false

        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }.toHex()
        val entry = JSONObject()
            .put(FIELD_NAME, name)
            .put(FIELD_SALT, salt)
            .put(FIELD_HASH, hash(salt, password))

        val albums = readAlbums(context)
        albums.put(normalize(name), entry)
        writeAlbums(context, albums)
        lock(name)
        return true
    }

    fun removeAlbum(context: Context, albumName: String) {
        val albums = readAlbums(context)
        val key = normalize(albumName)
        albums.remove(key)
        writeAlbums(context, albums)
        unlockedAlbums.remove(key)
        failedAttempts.remove(key)
        lockedOutUntil.remove(key)
    }

    fun verifyAlbumPassword(context: Context, albumName: String, password: String): Boolean {
        val entry = readAlbums(context).optJSONObject(normalize(albumName)) ?: return false
        val salt = entry.optString(FIELD_SALT)
        val stored = entry.optString(FIELD_HASH)
        if (salt.isEmpty() || stored.isEmpty()) return false
        return MessageDigest.isEqual(
            stored.toByteArray(Charsets.UTF_8),
            hash(salt, password).toByteArray(Charsets.UTF_8)
        )
    }

    /**
     * Checks [password] for the overlay unlock and tracks failed attempts.
     * After [MAX_FAILED_ATTEMPTS] wrong tries the album is locked out for [LOCKOUT_MS].
     */
    fun tryUnlock(context: Context, albumName: String, password: String): UnlockResult {
        val key = normalize(albumName)
        if (lockoutRemainingMs(albumName) > 0L) return UnlockResult.LOCKED_OUT

        if (verifyAlbumPassword(context, albumName, password)) {
            failedAttempts.remove(key)
            lockedOutUntil.remove(key)
            unlockedAlbums.add(key)
            return UnlockResult.UNLOCKED
        }

        val failures = (failedAttempts[key] ?: 0) + 1
        if (failures >= MAX_FAILED_ATTEMPTS) {
            failedAttempts.remove(key)
            lockedOutUntil[key] = System.currentTimeMillis() + LOCKOUT_MS
            return UnlockResult.LOCKED_OUT
        }
        failedAttempts[key] = failures
        return UnlockResult.WRONG_PASSWORD
    }

    fun lockoutRemainingMs(albumName: String): Long {
        val until = lockedOutUntil[normalize(albumName)] ?: return 0L
        return (until - System.currentTimeMillis()).coerceAtLeast(0L)
    }

    fun isUnlocked(albumName: String): Boolean = normalize(albumName) in unlockedAlbums

    fun lock(albumName: String) {
        unlockedAlbums.remove(normalize(albumName))
    }

    /** Re-locks every album, e.g. on screen off or when the Gallery is left. */
    fun lockAll() {
        unlockedAlbums.clear()
    }

    enum class UnlockResult { UNLOCKED, WRONG_PASSWORD, LOCKED_OUT }

    private fun normalize(text: String): String =
        text.trim().replace(Regex("\\s+"), " ").lowercase()

    private fun readAlbums(context: Context): JSONObject {
        val raw = prefs(context).getString(KEY_ALBUMS, null) ?: return JSONObject()
        return try {
            JSONObject(raw)
        } catch (_: Exception) {
            JSONObject()
        }
    }

    private fun writeAlbums(context: Context, albums: JSONObject) {
        prefs(context).edit().putString(KEY_ALBUMS, albums.toString()).apply()
    }

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private fun hash(salt: String, password: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
        digest.update(salt.toByteArray(Charsets.UTF_8))
        return digest.digest(password.toByteArray(Charsets.UTF_8)).toHex()
    }

    private fun ByteArray.toHex(): String = joinToString("") { "%02x".format(it) }
}
