package de.flkaiser.cloudsplit.ui.bill

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import de.flkaiser.cloudsplit.data.BillDraft
import de.flkaiser.cloudsplit.data.BillEditorData
import de.flkaiser.cloudsplit.data.DeletedBill
import de.flkaiser.cloudsplit.data.MemberOption
import de.flkaiser.cloudsplit.data.ProjectRepository
import de.flkaiser.cloudsplit.domain.BillRepeat
import de.flkaiser.cloudsplit.domain.OwnAmounts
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
    /** As typed, with either decimal separator. */
    val amount: String = "",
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
    /**
     * Members to show: active ones plus deactivated ones the bill already involves,
     * so editing an old bill doesn't silently drop them.
     */
    val members: List<MemberOption> = data?.members.orEmpty()
        .filter { it.activated || it.id == form.payerId || it.id in form.owerIds }

    /** Own amounts that were typed, of members shown; zero for unreadable ones. */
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
    val amountValue: Double? = if (amountFromOwn) ownValues.values.sum() else parseAmount(form.amount)

    /** What the selected owers share: everything, or what's left after the own amounts. */
    val rest: Double = amountValue?.let { if (form.ownAmountsOn) OwnAmounts.rest(it, ownValues) else it } ?: 0.0

    val whatMissing: Boolean = form.what.isBlank()
    val amountInvalid: Boolean = amountValue == null || amountValue <= 0.0
    val ownExceedTotal: Boolean = form.ownAmountsOn && rest < 0.0
    val owersMissing: Boolean = form.owerIds.isEmpty() && (!form.ownAmountsOn || rest > 0.0)
    val isValid: Boolean = !whatMissing && !amountInvalid && !owersMissing && form.payerId != null &&
        !ownExceedTotal && ownInvalid.isEmpty()

    /** What each member pays: their own amount plus their part of the rest, split by weight like Cospend does. */
    val shares: Map<Long, Double> = run {
        val amount = amountValue ?: return@run emptyMap()
        val owerIds = members.filter { it.id in form.owerIds }.map { it.id }.toSet()
        OwnAmounts.shares(amount, owerIds, ownValues, members.associate { it.id to it.weight })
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
                BillForm(
                    what = bill.what,
                    amount = formatAmount(bill.amount),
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
        val draft = BillDraft(
            what = form.what.trim(),
            amount = state.amountValue!!,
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
            OwnAmounts.split(draft.amount, form.owerIds, state.ownValues)
                .map { draft.copy(amount = it.amount, owerIds = it.owerIds) }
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

/** Accepts "12,50", "12.50" and "1.234,50"; the last separator is the decimal one. */
fun parseAmount(text: String): Double? {
    val cleaned = text.trim().replace(" ", "").replace(" ", "")
    if (cleaned.isEmpty()) return null
    val decimalAt = maxOf(cleaned.lastIndexOf(','), cleaned.lastIndexOf('.'))
    val normalized = if (decimalAt < 0) {
        cleaned
    } else {
        cleaned.substring(0, decimalAt).replace(",", "").replace(".", "") + "." + cleaned.substring(decimalAt + 1)
    }
    return normalized.toDoubleOrNull()?.takeIf { it.isFinite() }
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
