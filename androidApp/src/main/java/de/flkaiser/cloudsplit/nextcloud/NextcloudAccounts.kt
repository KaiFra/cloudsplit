package de.flkaiser.cloudsplit.nextcloud

import android.content.Context
import com.nextcloud.android.sso.AccountImporter
import com.nextcloud.android.sso.model.SingleSignOnAccount
import de.flkaiser.cloudsplit.link.NextcloudAccount
import de.flkaiser.cloudsplit.link.ProjectLink

/**
 * An account Cloudsplit may use, with what the UI shows about it.
 *
 * @param loggedIn true for Cloudsplit's own login, which can be logged out of; false for an account
 *   of the Nextcloud app.
 */
data class AccountInfo(val account: NextcloudAccount, val userId: String, val loggedIn: Boolean = false) {
    /** e.g. `kai@cloud.example.com` */
    val displayName: String get() = account.name
}

/** Accounts Cloudsplit logged in to itself, and accounts of the Nextcloud app the user allowed it to use. */
class NextcloudAccounts(context: Context, private val logins: AppPasswordLogins) {
    private val context = context.applicationContext

    /** An account logged in or allowed earlier, or null if it is gone. Own logins come first. */
    fun get(name: String): AccountInfo? {
        logins.get(name)?.let { return AccountInfo(it.account, it.userId, loggedIn = true) }
        return runCatching { AccountImporter.getSingleSignOnAccount(context, name) }.getOrNull()?.toInfo()
    }

    private fun SingleSignOnAccount.toInfo(): AccountInfo? {
        val serverUrl = ProjectLink.normalizeServerUrl(url ?: return null) ?: return null
        return AccountInfo(NextcloudAccount(name, serverUrl), userId.orEmpty())
    }
}
