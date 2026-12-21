package de.flkaiser.cloudsplit.ui.extras

import android.content.Context
import androidx.annotation.StringRes
import androidx.core.content.edit
import de.flkaiser.cloudsplit.R
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/** Parts of the app that are hidden until the user shows them, to keep it simple. [key] is stored, so keep it. */
enum class Extra(val key: String, @param:StringRes val title: Int, @param:StringRes val text: Int) {
    OwnBalance("own_balance", R.string.extra_own_balance, R.string.extra_own_balance_text),
    ManageProjects("manage_projects", R.string.extra_manage_projects, R.string.extra_manage_projects_text),
    StatisticsCharts("statistics_charts", R.string.extra_statistics, R.string.extra_statistics_text),
    BillCategory("bill_category", R.string.bill_category_label, R.string.extra_bill_category_text),
    BillPaymentMode("bill_payment_mode", R.string.bill_payment_mode_label, R.string.extra_bill_payment_mode_text),
    BillRepeat("bill_repeat", R.string.bill_repeat_label, R.string.extra_bill_repeat_text),
    BillComment("bill_comment", R.string.extra_bill_comment, R.string.extra_bill_comment_text),
    ;

    companion object {
        /** Fields of the bill editor. */
        val BILL_FIELDS = listOf(BillCategory, BillPaymentMode, BillRepeat, BillComment)

        /** Everything about projects as a whole. */
        val PROJECT = listOf(OwnBalance, ManageProjects, StatisticsCharts)
    }
}

/** Which [Extra]s the user shows. None at first; the choice is kept. */
class ExtrasSettings(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("settings", Context.MODE_PRIVATE)

    private val _shown = MutableStateFlow(Extra.entries.filter { prefs.getBoolean(prefKey(it), false) }.toSet())
    val shown: StateFlow<Set<Extra>> = _shown.asStateFlow()

    fun setShown(extra: Extra, shown: Boolean) {
        prefs.edit { putBoolean(prefKey(extra), shown) }
        _shown.update { if (shown) it + extra else it - extra }
    }

    private fun prefKey(extra: Extra) = "extra_${extra.key}"
}
