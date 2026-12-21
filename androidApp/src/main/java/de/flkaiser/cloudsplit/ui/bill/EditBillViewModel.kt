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
import de.flkaiser.cloudsplit.domain.OwnAmounts
import de.flkaiser.cloudsplit.domain.evaluateAmount
import de.flkaiser.cloudsplit.domain.foreignAmountOf
import de.flkaiser.cloudsplit.domain.isAmountExpression
import de.flkaiser.cloudsplit.domain.roundToCents
import de.flkaiser.cloudsplit.domain.withForeignAmount
import de.flkaiser.cloudsplit.domain.withoutForeignAmounts
import de.flkaiser.cloudsplit.ui.extras.Extra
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
    /** Whether members can have their own amount, on top of their part of the shared rest. */
    val ownAmountsOn: Boolean = false,
    /** Own amounts by member, as typed. */
    val ownAmounts: Map<Long, String> = emptyMap(),
    val paymentModeId: Long? = null,
    val repeat: BillRepeat = BillRepeat.NONE,
) {
    /** Optional fields that have a value. */
    val usedFields: Set<Extra> = setOfNotNull(
        Extra.BillCategory.takeIf { categoryId != null },
        Extra.BillPaymentMode.takeIf { paymentModeId != null },
        Extra.BillRepeat.takeIf { repeat.repeats },
        Extra.BillComment.takeIf { comment.isNotBlank() },
    )
}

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
    /** Optional fields the bill had a value for when it was opened. */
    val loadedFields: Set<Extra> = emptySet(),
) {
    /**
     * Optional fields to show: the ones the user wants to see ([shownExtras]) plus those with a value,
     * so nothing gets saved that isn't visible. A field emptied while editing stays.
     */
    fun visibleFields(shownExtras: Set<Extra>): Set<Extra> = shownExtras + loadedFields + form.usedFields

    /** Foreign currencies the amount can be typed in; Cospend needs a main currency to convert to. */
    val currencies: List<Currency> = data?.currencies.orEmpty().takeIf { data?.currencyName?.isNotBlank() == true }.orEmpty()

    /** Null for the main currency. */
    val foreignCurrency: Currency? = form.currency?.let { name -> currencies.firstOrNull { it.name == name } }

    /** The currency the amount and own amounts are typed in. */
    val typedCurrencyName: String = foreignCurrency?.name ?: data?.currencyName.orEmpty()

    /**
     * Members to show: active ones plus deactivated ones the bill already involves,
     * so editing an old bill doesn't silently drop them.
     */
    val members: List<MemberOption> = data?.members.orEmpty()
        .filter { it.activated || it.id == form.payerId || it.id in form.owerIds }

    /** Own amounts that were typed, of members shown, in the typed currency; zero for unreadable ones. */
    val ownValues: Map<Long, Double> = if (!form.ownAmountsOn) emptyMap() else members
        .mapNotNull { member -> form.ownAmounts[member.id]?.takeIf(String::isNotBlank)?.let { member.id to (parseAmount(it) ?: 0.0) } }
        .toMap()

    /** Members whose own amount can't be read or is negative. */
    val ownInvalid: Set<Long> = if (!form.ownAmountsOn) emptySet() else members
        .filter { member -> form.ownAmounts[member.id]?.takeIf(String::isNotBlank)?.let { (parseAmount(it) ?: -1.0) < 0.0 } == true }
        .map { it.id }
        .toSet()

    /** With own amounts, an empty amount means their sum (everyone pays only their own). */
    val amountFromOwn: Boolean = form.ownAmountsOn && form.amount.isBlank()

    /** The amount in the currency it's typed in. */
    val typedAmount: Double? = if (amountFromOwn) {
        ownValues.values.sum()
    } else {
        evaluateAmount(form.amount)?.let { if (isAmountExpression(form.amount)) roundToCents(it) else it }
    }

    /** In the project's main currency, as it will be saved. */
    val amountValue: Double? = typedAmount?.let { toMainCurrency(it) }

    /** Shown below the amount field when it isn't simply what gets saved: a calculation or a foreign currency. */
    val amountResult: Double? = amountValue?.takeIf { foreignCurrency != null || (!amountFromOwn && isAmountExpression(form.amount)) }

    /** What the selected owers share, in the typed currency: everything, or what's left after the own amounts. */
    val rest: Double = typedAmount?.let { if (form.ownAmountsOn) OwnAmounts.rest(it, ownValues) else it } ?: 0.0

    val whatMissing: Boolean = form.what.isBlank()
    val amountInvalid: Boolean = typedAmount == null || typedAmount <= 0.0 || amountValue == null || amountValue <= 0.0
    val ownExceedTotal: Boolean = form.ownAmountsOn && rest < 0.0
    val owersMissing: Boolean = form.owerIds.isEmpty() && (!form.ownAmountsOn || rest > 0.0)
    val isValid: Boolean = !whatMissing && !amountInvalid && !owersMissing && form.payerId != null &&
        !ownExceedTotal && ownInvalid.isEmpty()

    /**
     * What each member pays in the main currency: their own amount plus their part of the rest,
     * split by weight like Cospend does.
     */
    val shares: Map<Long, Double> = run {
        val amount = typedAmount ?: return@run emptyMap()
        val owerIds = members.filter { it.id in form.owerIds }.map { it.id }.toSet()
        OwnAmounts.shares(amount, owerIds, ownValues, members.associate { it.id to it.weight })
            .mapValues { (_, share) -> foreignCurrency?.let { share * it.exchangeRate } ?: share }
    }

    /** Converts an amount in the typed currency to the main currency, rounded to cents if it was foreign. */
    fun toMainCurrency(typed: Double): Double = foreignCurrency?.let { ForeignAmount(typed, it).converted } ?: typed
}

class EditBillViewModel(
    private val projectId: Long,
    private val billId: Long?,
    private val repository: ProjectRepository,
    private val appScope: CoroutineScope,
    clock: () -> Long = System::currentTimeMillis,
    /** Whether the user pays new bills by default, if they chose their member. */
    private val preferOwnPayer: Boolean = false,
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
                    payerId = data.ownMemberId?.takeIf { preferOwnPayer } ?: data.defaultPayerId,
                    owerIds = data.members.filter { it.activated }.map { it.id }.toSet(),
                    timestamp = clock() / 1000,
                )
            }
            _state.update { it.copy(data = data, form = form, loadedFields = form.usedFields) }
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
        // Like Cospend's web UI, an amount in a foreign currency is noted in what and saved converted.
        fun whatFor(typed: Double) = if (foreign != null) {
            withForeignAmount(form.what.trim(), ForeignAmount(typed, foreign), state.currencies)
        } else {
            form.what.trim()
        }
        val typed = state.typedAmount!!
        val draft = BillDraft(
            what = whatFor(typed),
            amount = state.toMainCurrency(typed),
            payerId = form.payerId!!,
            owerIds = form.owerIds,
            timestamp = form.timestamp,
            categoryId = form.categoryId,
            comment = form.comment.trim(),
            paymentModeId = form.paymentModeId,
            repeat = form.repeat,
        )
        // Cospend bills can't hold own amounts, so those become one bill per member.
        val drafts = if (form.ownAmountsOn) {
            OwnAmounts.split(typed, form.owerIds, state.ownValues).map {
                draft.copy(what = whatFor(it.amount), amount = state.toMainCurrency(it.amount), owerIds = it.owerIds)
            }
        } else {
            listOf(draft)
        }
        _state.update { it.copy(done = true) }
        appScope.launch {
            repository.saveBills(projectId, billId, drafts)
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
