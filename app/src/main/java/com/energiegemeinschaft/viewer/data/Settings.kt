package com.energiegemeinschaft.viewer.data

import android.content.Context
import android.content.SharedPreferences
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * App settings. The API token is encrypted with an AES-GCM key that lives in the
 * Android Keystore and never leaves it; everything else is plain preferences.
 */
class Settings(context: Context) {
    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences("settings", Context.MODE_PRIVATE)

    var token: String?
        get() = prefs.getString(KEY_TOKEN, null)?.let { runCatching { decrypt(it) }.getOrNull() }
        set(value) = prefs.edit().apply {
            if (value == null) remove(KEY_TOKEN) else putString(KEY_TOKEN, encrypt(value))
        }.apply()

    var selection: Selection?
        get() {
            val member = prefs.getString(KEY_MEMBER, null) ?: return null
            val ec = prefs.getString(KEY_EC, null).toIds()
            val mp = prefs.getString(KEY_MP, null).toIds()
            if (ec.isEmpty() || mp.isEmpty()) return null
            return Selection(member, ec, mp)
        }
        set(value) = prefs.edit().apply {
            if (value == null) {
                remove(KEY_MEMBER); remove(KEY_EC); remove(KEY_MP)
            } else {
                putString(KEY_MEMBER, value.memberId)
                putString(KEY_EC, value.communityIds.joinToString(","))
                putString(KEY_MP, value.meteringPointIds.joinToString(","))
            }
        }.apply()

    var memberLabel: String?
        get() = prefs.getString(KEY_MEMBER_LABEL, null)
        set(value) = prefs.edit().putString(KEY_MEMBER_LABEL, value).apply()

    /** Supplier energy price in cent/kWh, for the savings estimate. */
    var supplierCt: Double?
        get() = prefs.getString(KEY_SUPPLIER_CT, null)?.toDoubleOrNull()
        set(value) = prefs.edit().putString(KEY_SUPPLIER_CT, value?.toString()).apply()

    /** Feed-in tariff in cent/kWh, for the savings estimate. */
    var feedInCt: Double?
        get() = prefs.getString(KEY_FEED_IN_CT, null)?.toDoubleOrNull()
        set(value) = prefs.edit().putString(KEY_FEED_IN_CT, value?.toString()).apply()

    /** Location for sunrise/sunset in the night analysis. */
    var region: Region
        get() = prefs.getString(KEY_REGION, null)?.let { n -> Region.entries.firstOrNull { it.name == n } } ?: Region.CENTRE
        set(value) = prefs.edit().putString(KEY_REGION, value.name).apply()

    var notifications: Boolean
        get() = prefs.getBoolean(KEY_NOTIFY, false)
        set(value) = prefs.edit().putBoolean(KEY_NOTIFY, value).apply()

    /** Key of the newest transaction already seen, so only new ones are announced. */
    var lastTransactionKey: String?
        get() = prefs.getString(KEY_LAST_TX, null)
        set(value) = prefs.edit().putString(KEY_LAST_TX, value).apply()

    /** Last data day for which a "no data" notice was already shown. */
    var gapNotifiedFor: String?
        get() = prefs.getString(KEY_GAP_NOTIFIED, null)
        set(value) = prefs.edit().putString(KEY_GAP_NOTIFIED, value).apply()

    /** Check GitHub for new versions of the app. */
    var updateCheck: Boolean
        get() = prefs.getBoolean(KEY_UPDATE_CHECK, true)
        set(value) = prefs.edit().putBoolean(KEY_UPDATE_CHECK, value).apply()

    var lastUpdateCheck: Long
        get() = prefs.getLong(KEY_UPDATE_LAST, 0)
        set(value) = prefs.edit().putLong(KEY_UPDATE_LAST, value).apply()

    /** Newest release seen (JSON), so the hint shows without network. */
    var latestRelease: String?
        get() = prefs.getString(KEY_UPDATE_RELEASE, null)
        set(value) = prefs.edit().putString(KEY_UPDATE_RELEASE, value).apply()

    /** Version the user dismissed with "Später", and the one already announced by notification. */
    var updateDismissed: String?
        get() = prefs.getString(KEY_UPDATE_DISMISSED, null)
        set(value) = prefs.edit().putString(KEY_UPDATE_DISMISSED, value).apply()

    var updateNotified: String?
        get() = prefs.getString(KEY_UPDATE_NOTIFIED, null)
        set(value) = prefs.edit().putString(KEY_UPDATE_NOTIFIED, value).apply()

    /** Removes the login; prices and notification choice stay. */
    fun clear() {
        val keep = listOf(KEY_SUPPLIER_CT, KEY_FEED_IN_CT, KEY_NOTIFY, KEY_REGION, KEY_UPDATE_CHECK, KEY_UPDATE_LAST,
            KEY_UPDATE_RELEASE, KEY_UPDATE_DISMISSED, KEY_UPDATE_NOTIFIED)
        prefs.edit().apply { prefs.all.keys.filter { it !in keep }.forEach(::remove) }.apply()
    }

    private fun String?.toIds(): List<Int> =
        this?.split(',')?.mapNotNull { it.trim().toIntOrNull() }.orEmpty()

    private fun key(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getEntry(KEY_ALIAS, null) as? KeyStore.SecretKeyEntry)?.let { return it.secretKey }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").run {
            init(
                KeyGenParameterSpec.Builder(KEY_ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .build(),
            )
            generateKey()
        }
    }

    private fun encrypt(plain: String): String {
        val cipher = Cipher.getInstance(TRANSFORMATION).apply { init(Cipher.ENCRYPT_MODE, key()) }
        val out = cipher.iv + cipher.doFinal(plain.toByteArray())
        return Base64.encodeToString(out, Base64.NO_WRAP)
    }

    private fun decrypt(stored: String): String {
        val data = Base64.decode(stored, Base64.NO_WRAP)
        val cipher = Cipher.getInstance(TRANSFORMATION).apply {
            init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, data, 0, 12))
        }
        return String(cipher.doFinal(data, 12, data.size - 12))
    }

    private companion object {
        const val KEY_ALIAS = "portal_token_key"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val KEY_TOKEN = "token"
        const val KEY_MEMBER = "member"
        const val KEY_MEMBER_LABEL = "member_label"
        const val KEY_EC = "community_ids"
        const val KEY_MP = "mp_ids"
        const val KEY_SUPPLIER_CT = "supplier_ct"
        const val KEY_FEED_IN_CT = "feed_in_ct"
        const val KEY_NOTIFY = "notifications"
        const val KEY_REGION = "region"
        const val KEY_LAST_TX = "last_tx"
        const val KEY_GAP_NOTIFIED = "gap_notified"
        const val KEY_UPDATE_CHECK = "update_check"
        const val KEY_UPDATE_LAST = "update_last"
        const val KEY_UPDATE_RELEASE = "update_release"
        const val KEY_UPDATE_DISMISSED = "update_dismissed"
        const val KEY_UPDATE_NOTIFIED = "update_notified"
    }
}
