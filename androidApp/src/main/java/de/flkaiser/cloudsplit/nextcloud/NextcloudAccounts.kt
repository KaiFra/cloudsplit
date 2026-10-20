package de.flkaiser.cloudsplit.nextcloud

import android.content.Context
import com.nextcloud.android.sso.AccountImporter
import com.nextcloud.android.sso.model.SingleSignOnAccount
import de.flkaiser.cloudsplit.link.NextcloudAccount
import de.flkaiser.cloudsplit.link.ProjectLink

/** A Files app account Cloudsplit may use, with what the UI shows about it. */
data class AccountInfo(val account: NextcloudAccount, val userId: String) {
    /** e.g. `kai@cloud.example.com` */
    val displayName: String get() = account.name
}

/** Accounts of the Nextcloud Files app that the user allowed Cloudsplit to use. */
class NextcloudAccounts(context: Context) {
    private val context = context.applicationContext

    /** The account the user just picked in the Files app's account chooser. */
    fun fromImport(ssoAccount: SingleSignOnAccount): AccountInfo? = ssoAccount.toInfo()

    /** An account allowed earlier, or null if the Files app or the account is gone. */
    fun get(name: String): AccountInfo? =
        runCatching { AccountImporter.getSingleSignOnAccount(context, name) }.getOrNull()?.toInfo()

    private fun SingleSignOnAccount.toInfo(): AccountInfo? {
        val serverUrl = ProjectLink.normalizeServerUrl(url ?: return null) ?: return null
        return AccountInfo(NextcloudAccount(name, serverUrl), userId.orEmpty())
    }
}
