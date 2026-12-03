package dev.ehssan.havenothing

import android.content.Context
import java.security.MessageDigest

/**
 * All the local, on-device state this app needs: the password (stored only as a salted
 * hash, never in plain text), which packages are protected, and a short-lived "unlocked"
 * window so GuardService can let a single, just-authorized uninstall through without
 * re-prompting for it.
 */
object Guard {
    private const val PREFS = "guard_prefs"
    private const val KEY_HASH = "pw_hash"
    private const val KEY_SALT = "pw_salt"
    private const val KEY_PROTECTED = "protected_packages"
    private const val KEY_UNLOCKED_PKG = "unlocked_pkg"
    private const val KEY_UNLOCKED_AT = "unlocked_at"
    private const val UNLOCK_WINDOW_MS = 30_000L

    private fun prefs(ctx: Context) = ctx.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private fun hash(password: String, salt: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
        digest.update(salt.toByteArray(Charsets.UTF_8))
        val bytes = digest.digest(password.toByteArray(Charsets.UTF_8))
        return bytes.joinToString("") { "%02x".format(it) }
    }

    fun hasPassword(ctx: Context): Boolean = prefs(ctx).getString(KEY_HASH, null) != null

    fun setPassword(ctx: Context, password: String) {
        val salt = java.util.UUID.randomUUID().toString()
        prefs(ctx).edit()
            .putString(KEY_SALT, salt)
            .putString(KEY_HASH, hash(password, salt))
            .apply()
    }

    fun verifyPassword(ctx: Context, password: String): Boolean {
        val salt = prefs(ctx).getString(KEY_SALT, null) ?: return false
        val stored = prefs(ctx).getString(KEY_HASH, null) ?: return false
        return hash(password, salt) == stored
    }

    fun protectedPackages(ctx: Context): Set<String> =
        prefs(ctx).getStringSet(KEY_PROTECTED, emptySet())?.toSet() ?: emptySet()

    fun isProtected(ctx: Context, pkg: String): Boolean = pkg in protectedPackages(ctx)

    fun setProtected(ctx: Context, pkg: String, protected: Boolean) {
        val set = protectedPackages(ctx).toMutableSet()
        if (protected) set.add(pkg) else set.remove(pkg)
        prefs(ctx).edit().putStringSet(KEY_PROTECTED, set).apply()
    }

    /** Called once the right password has been entered for [pkg] — gives GuardService a
     *  short window in which it must not intercept that same package again, so the
     *  uninstall flow it re-launches can actually go through. */
    fun unlockOnce(ctx: Context, pkg: String) {
        prefs(ctx).edit()
            .putString(KEY_UNLOCKED_PKG, pkg)
            .putLong(KEY_UNLOCKED_AT, System.currentTimeMillis())
            .apply()
    }

    fun isRecentlyUnlocked(ctx: Context, pkg: String): Boolean {
        val p = prefs(ctx)
        if (p.getString(KEY_UNLOCKED_PKG, null) != pkg) return false
        val at = p.getLong(KEY_UNLOCKED_AT, 0L)
        return System.currentTimeMillis() - at < UNLOCK_WINDOW_MS
    }
}
