package de.flkaiser.cloudsplit.link

/** How Cloudsplit reaches a Cospend project on the server. */
sealed interface ProjectAccess {
    /** Nextcloud base URL without trailing slash. */
    val serverUrl: String
}

/**
 * An account of the Nextcloud Files app on this device, used through Nextcloud's single sign-on.
 *
 * @param name the account's name in Android's account manager, e.g. `kai@cloud.example.com`.
 * @param serverUrl Nextcloud base URL of the account, normalized like [ProjectLink.serverUrl].
 */
data class NextcloudAccount(val name: String, val serverUrl: String)

/** A Cospend project the [account] can access, by its project ID. */
data class AccountProject(val account: NextcloudAccount, val projectId: String) : ProjectAccess {
    override val serverUrl: String get() = account.serverUrl
}
