package de.flkaiser.cloudsplit.ui.bill

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import de.flkaiser.cloudsplit.data.BillDraft
import de.flkaiser.cloudsplit.data.BillEditorData
import de.flkaiser.cloudsplit.data.DeletedBill
import de.flkaiser.cloudsplit.data.MemberOption
import de.flkaiser.cloudsplit.data.ProjectRepository
import de.flkaiser.cloudsplit.domain.BillRepeat
import de.flkaiser.cloudsplit.domain.Currency
import de.flkaiser.cloudsplit.domain.ForeignAmount
import de.flkaiser.cloudsplit.domain.evaluateAmount
import de.flkaiser.cloudsplit.domain.foreignAmountOf
import de.flkaiser.cloudsplit.domain.isAmountExpression
import de.flkaiser.cloudsplit.domain.roundToCents
import de.flkaiser.cloudsplit.domain.withForeignAmount
import de.flkaiser.cloudsplit.domain.withoutForeignAmounts
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.text.DecimalFormatSymbols
import java.util.Locale
import kotlin.math.abs
import kotlin.math.round

data class BillForm(
    val what: String = "",
    /** As typed, with either decimal separator and maybe some math ("12,50+8"). */
    val amount: String = "",
    /** Foreign currency [amount] is typed in, null for the project's main currency. */
    val currency: String? = null,
    val payerId: Long? = null,
    val owerIds: Set<Long> = emptySet(),
    /** Unix seconds */
    val timestamp: Long = 0,
    val categoryId: Long? = null,
    val comment: String = "",
    val paymentModeId: Long? = null,
    val repeat: BillRepeat = BillRepeat.NONE,
)

data class EditBillUiState(
    val isNew: Boolean,
    /** Null while loading. */
    val data: BillEditorData? = null,
    val form: BillForm = BillForm(),
    /** Validation errors only show after the first save attempt. */
    val showErrors: Boolean = false,
    /** Set once saved or deleted; the screen closes. */
    val done: Boolean = false,
    /** The bill if it was deleted, so the project screen can offer to undo it. */
    val deleted: DeletedBill? = null,
) {
    /** Foreign currencies the amount can be typed in; Cospend needs a main currency to convert to. */
    val currencies: List<Currency> = data?.currencies.orEmpty().takeIf { data?.currencyName?.isNotBlank() == true }.orEmpty()

    /** Null for the main currency. */
    val foreignCurrency: Currency? = form.currency?.let { name -> currencies.firstOrNull { it.name == name } }

    /** The amount field's value, in the currency it's typed in. */
    val typedAmount: Double? = evaluateAmount(form.amount)?.let { if (isAmountExpression(form.amount)) roundToCents(it) else it }

    /** In the project's main currency, as it will be saved. */
    val amountValue: Double? = typedAmount?.let { typed -> foreignCurrency?.let { ForeignAmount(typed, it).converted } ?: typed }

    /** Shown below the amount field when it isn't simply what gets saved: a calculation or a foreign currency. */
    val amountResult: Double? = amountValue?.takeIf { foreignCurrency != null || isAmountExpression(form.amount) }

    val whatMissing: Boolean = form.what.isBlank()
    val amountInvalid: Boolean = typedAmount == null || typedAmount <= 0.0 || amountValue == null || amountValue <= 0.0
    val owersMissing: Boolean = form.owerIds.isEmpty()
    val isValid: Boolean = !whatMissing && !amountInvalid && !owersMissing && form.payerId != null

    /**
     * Members to show: active ones plus deactivated ones the bill already involves,
     * so editing an old bill doesn't silently drop them.
     */
    val members: List<MemberOption> = data?.members.orEmpty()
        .filter { it.activated || it.id == form.payerId || it.id in form.owerIds }

    /** What each selected ower pays, split by weight like Cospend does. */
    val shares: Map<Long, Double> = run {
        val amount = amountValue ?: return@run emptyMap()
        val owers = members.filter { it.id in form.owerIds }
        val totalWeight = owers.sumOf { it.weight }
        if (totalWeight <= 0.0) emptyMap() else owers.associate { it.id to amount * it.weight / totalWeight }
    }
}

class EditBillViewModel(
    private val projectId: Long,
    private val billId: Long?,
    private val repository: ProjectRepository,
    private val appScope: CoroutineScope,
    clock: () -> Long = System::currentTimeMillis,
) : ViewModel() {

    private val _state = MutableStateFlow(EditBillUiState(isNew = billId == null))
    val state: StateFlow<EditBillUiState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            val data = repository.editorData(projectId)
            val bill = billId?.let { repository.loadBill(it) }
            val form = if (bill != null) {
                // Opens a bill entered in a foreign currency in that currency again, if the rate is still the same.
                val currencies = data.currencies.takeIf { data.currencyName.isNotBlank() }.orEmpty()
                val foreign = foreignAmountOf(bill.what, bill.amount, currencies)
                BillForm(
                    what = if (foreign != null) withoutForeignAmounts(bill.what, currencies) else bill.what,
                    amount = formatAmount(foreign?.amount ?: bill.amount),
                    currency = foreign?.currency?.name,
                    payerId = bill.payerId,
                    owerIds = bill.owerIds,
                    timestamp = bill.timestamp,
                    categoryId = bill.categoryId,
                    comment = bill.comment,
                    // One deleted on the server counts as none.
                    paymentModeId = bill.paymentModeId?.takeIf { id -> data.paymentModes.any { it.id == id } },
                    repeat = bill.repeat,
                )
            } else {
                BillForm(
                    payerId = data.defaultPayerId,
                    owerIds = data.members.filter { it.activated }.map { it.id }.toSet(),
                    timestamp = clock() / 1000,
                )
            }
            _state.update { it.copy(data = data, form = form) }
        }
    }

    fun update(change: (BillForm) -> BillForm) = _state.update { it.copy(form = change(it.form)) }

    fun toggleOwer(memberId: Long) = update {
        it.copy(owerIds = if (memberId in it.owerIds) it.owerIds - memberId else it.owerIds + memberId)
    }

    /** Selects everyone shown, or nobody if everyone already is. */
    fun toggleAllOwers() = _state.update { state ->
        val all = state.members.map { it.id }.toSet()
        state.copy(form = state.form.copy(owerIds = if (state.form.owerIds.containsAll(all)) emptySet() else all))
    }

    fun save() {
        val state = _state.value
        if (!state.isValid || state.done) {
            _state.update { it.copy(showErrors = true) }
            return
        }
        val form = state.form
        val foreign = state.foreignCurrency
        val draft = BillDraft(
            // Like Cospend's web UI, the amount in the foreign currency is noted in what.
            what = if (foreign != null) {
                withForeignAmount(form.what.trim(), ForeignAmount(state.typedAmount!!, foreign), state.currencies)
            } else {
                form.what.trim()
            },
            amount = state.amountValue!!,
            payerId = form.payerId!!,
            owerIds = form.owerIds,
            timestamp = form.timestamp,
            categoryId = form.categoryId,
            comment = form.comment.trim(),
            paymentModeId = form.paymentModeId,
            repeat = form.repeat,
        )
        _state.update { it.copy(done = true) }
        appScope.launch {
            repository.saveBill(projectId, billId, draft)
            syncQuietly()
        }
    }

    fun delete() {
        val id = billId ?: return
        if (_state.value.done) return
        // Runs in the app scope: the local deletion takes a moment and the screen closes when it's done.
        appScope.launch {
            val deleted = repository.deleteBill(id)
            _state.update { it.copy(done = true, deleted = deleted) }
            syncQuietly()
        }
    }

    /** Offline is fine: the bill stays marked as not synced and goes up with the next refresh. */
    private suspend fun syncQuietly() {
        runCatching { repository.refresh(projectId) }
    }
}

/** Accepts "12,50", "12.50", "1.234,50" and simple math like "12,50+8"; see [evaluateAmount]. */
fun parseAmount(text: String): Double? = evaluateAmount(text)

/** The result of a calculation like "12,50+8", like a calculator's "="; anything else stays as is. */
fun calculatedAmount(text: String): String {
    if (!isAmountExpression(text)) return text
    return evaluateAmount(text)?.let { formatAmount(roundToCents(it)) } ?: text
}

/** Two decimals in the user's locale, unless that would round the stored amount. */
fun formatAmount(amount: Double, locale: Locale = Locale.getDefault()): String {
    val separator = DecimalFormatSymbols.getInstance(locale).decimalSeparator
    val cents = round(amount * 100)
    return if (abs(cents / 100 - amount) < 1e-9) {
        String.format(Locale.ROOT, "%.2f", amount).replace('.', separator)
    } else {
        amount.toString().replace('.', separator)
    }
}
