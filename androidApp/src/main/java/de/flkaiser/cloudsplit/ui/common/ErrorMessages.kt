package de.flkaiser.cloudsplit.ui.common

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import de.flkaiser.cloudsplit.R
import de.flkaiser.cloudsplit.api.CospendException

@Composable
fun errorMessage(error: Throwable): String {
    val text = stringResource(
        when ((error as? CospendException)?.kind) {
            CospendException.Kind.Unauthorized -> R.string.error_unauthorized
            CospendException.Kind.NotFound -> R.string.error_not_found
            CospendException.Kind.RateLimited -> R.string.error_rate_limited
            CospendException.Kind.Rejected -> R.string.error_rejected
            CospendException.Kind.Network -> R.string.error_network
            CospendException.Kind.InvalidResponse -> R.string.error_invalid_response
            CospendException.Kind.AccountUnavailable -> R.string.error_account_unavailable
            CospendException.Kind.Server, null -> R.string.error_server
        }
    )
    val details = error.message?.takeIf { it.isNotBlank() }
    return if (details != null) "$text\n($details)" else text
}
