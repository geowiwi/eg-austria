package com.energiegemeinschaft.viewer.ui

import android.content.Context
import android.content.Intent
import android.content.pm.verify.domain.DomainVerificationManager
import android.content.pm.verify.domain.DomainVerificationUserState
import android.net.Uri
import android.os.Build
import android.provider.Settings

/**
 * Whether tapping the portal's login link in a mail opens this app.
 *
 * The app cannot be verified for portal.eg-austria.at (that needs a file on their server), so on
 * Android 12+ the user has to allow it once under "Open by default". Older versions show a chooser.
 */
object LinkHandling {
    const val HOST = "portal.eg-austria.at"

    fun canConfigure(): Boolean = Build.VERSION.SDK_INT >= 31

    fun opensInApp(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < 31) return true
        val dvm = context.getSystemService(DomainVerificationManager::class.java) ?: return false
        val state = runCatching { dvm.getDomainVerificationUserState(context.packageName) }.getOrNull() ?: return false
        if (!state.isLinkHandlingAllowed) return false
        return when (state.hostToStateMap[HOST]) {
            DomainVerificationUserState.DOMAIN_STATE_SELECTED, DomainVerificationUserState.DOMAIN_STATE_VERIFIED -> true
            else -> false
        }
    }

    fun openSettings(context: Context) {
        if (Build.VERSION.SDK_INT < 31) return
        val intent = Intent(Settings.ACTION_APP_OPEN_BY_DEFAULT_SETTINGS, Uri.parse("package:${context.packageName}"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(intent) }
    }
}
