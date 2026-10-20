package de.flkaiser.cloudsplit.nextcloud

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContract
import com.nextcloud.android.sso.AccountImporter
import com.nextcloud.android.sso.exceptions.NextcloudFilesAppNotInstalledException
import de.flkaiser.cloudsplit.R

/** What the account chooser returned. */
sealed interface AccountPickResult {
    /** The user allowed Cloudsplit to use the account; it's stored for [NextcloudAccounts.get]. */
    data class Picked(val accountName: String) : AccountPickResult
    data object Cancelled : AccountPickResult
    data class Failed(val message: String) : AccountPickResult
}

/** Lets the user choose an account of the Nextcloud Files app and allow Cloudsplit to use it. */
class PickNextcloudAccount : ActivityResultContract<Unit, AccountPickResult>() {
    override fun createIntent(context: Context, input: Unit) = Intent(context, AccountPickerActivity::class.java)

    override fun parseResult(resultCode: Int, intent: Intent?): AccountPickResult {
        intent?.getStringExtra(AccountPickerActivity.EXTRA_ACCOUNT)?.let { return AccountPickResult.Picked(it) }
        intent?.getStringExtra(AccountPickerActivity.EXTRA_ERROR)?.let { return AccountPickResult.Failed(it) }
        return AccountPickResult.Cancelled
    }
}

/**
 * Invisible activity that runs the two steps of the single sign-on import: Android's account chooser
 * for the Files app's accounts, then the Files app asking whether Cloudsplit may use the account.
 * Both need `startActivityForResult`, which is why this isn't done in the Compose screen.
 *
 * Library 1.3.4 has no `ImportSsoAccount` contract yet, and its own error dialogs need a Material
 * Components theme, so errors are returned to the caller instead.
 */
class AccountPickerActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // After recreation the chooser is still open and reports back to onActivityResult.
        if (savedInstanceState != null) return
        try {
            // Below Android 8 this could ask for GET_ACCOUNTS first; Cloudsplit needs Android 8.
            @Suppress("DEPRECATION")
            AccountImporter.pickNewAccount(this)
        } catch (e: NextcloudFilesAppNotInstalledException) {
            fail(getString(R.string.error_nextcloud_app_missing))
        } catch (e: Exception) {
            fail(e.message ?: getString(R.string.error_account_unavailable))
        }
    }

    @Deprecated("startActivityForResult is what the single sign-on library uses")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        @Suppress("DEPRECATION")
        super.onActivityResult(requestCode, resultCode, data)
        when (requestCode) {
            AccountImporter.CHOOSE_ACCOUNT_SSO -> when {
                resultCode != Activity.RESULT_OK || data == null -> cancel()
                // Step 2: the Files app asks the user to allow access.
                else -> try {
                    @Suppress("DEPRECATION")
                    AccountImporter.requestAuthToken(this, data)
                } catch (e: Exception) {
                    fail(e.message ?: getString(R.string.error_account_unavailable))
                }
            }
            AccountImporter.REQUEST_AUTH_TOKEN_SSO -> when {
                resultCode == Activity.RESULT_OK && data != null -> try {
                    val account = AccountImporter.extractSingleSignOnAccountFromResponse(data, this)
                    setResult(Activity.RESULT_OK, Intent().putExtra(EXTRA_ACCOUNT, account.name))
                    finish()
                } catch (e: Exception) {
                    fail(e.message ?: getString(R.string.error_account_unavailable))
                }
                // Denied in the Files app, or it failed; the exception carries a readable reason.
                else -> try {
                    AccountImporter.handleFailedAuthRequest(this, data)
                    cancel()
                } catch (e: Exception) {
                    fail(e.message ?: getString(R.string.error_account_unavailable))
                }
            }
        }
    }

    private fun cancel() {
        setResult(Activity.RESULT_CANCELED)
        finish()
    }

    private fun fail(message: String) {
        setResult(Activity.RESULT_CANCELED, Intent().putExtra(EXTRA_ERROR, message))
        finish()
    }

    internal companion object {
        const val EXTRA_ACCOUNT = "account"
        const val EXTRA_ERROR = "error"
    }
}
