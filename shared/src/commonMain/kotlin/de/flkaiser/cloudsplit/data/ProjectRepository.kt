package de.flkaiser.cloudsplit.data

import app.cash.sqldelight.coroutines.asFlow
import app.cash.sqldelight.coroutines.mapToList
import app.cash.sqldelight.coroutines.mapToOneOrNull
import de.flkaiser.cloudsplit.api.BillPayload
import de.flkaiser.cloudsplit.api.BillsDto
import de.flkaiser.cloudsplit.api.CospendApi
import de.flkaiser.cloudsplit.api.CospendException
import de.flkaiser.cloudsplit.api.ProjectInfoDto
import de.flkaiser.cloudsplit.db.CloudsplitDatabase
import de.flkaiser.cloudsplit.domain.Balances
import de.flkaiser.cloudsplit.domain.BillShare
import de.flkaiser.cloudsplit.domain.Settlement
import de.flkaiser.cloudsplit.domain.Transfer
import de.flkaiser.cloudsplit.link.ProjectLink
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

class AlreadyJoinedException(val projectId: Long) : Exception("Project already joined")

data class ProjectSummary(
    val id: Long,
    val name: String,
    val currencyName: String,
    val lastSyncedAt: Long?,
    val memberCount: Long,
    val billCount: Long,
    /** Payments that settle the project; empty when everyone is even. */
    val settlement: List<NamedTransfer>,
)

data class NamedTransfer(val fromName: String, val toName: String, val amountCents: Long)

data class ProjectDetails(
    val id: Long,
    val name: String,
    val currencyName: String,
    val serverUrl: String,
    val lastSyncedAt: Long?,
    /** Share links below participant level can only view. */
    val canEdit: Boolean,
)

data class BillItem(
    val id: Long,
    val what: String,
    val amount: Double,
    /** Unix seconds */
    val timestamp: Long,
    val categoryIcon: String?,
    val payerName: String,
    val payerColor: String?,
    val owerCount: Long,
    /** Changed locally and not synced yet. */
    val pending: Boolean,
)

data class MemberBalance(
    val memberId: Long,
    val name: String,
    val color: String?,
    val activated: Boolean,
    val balanceCents: Long,
)

data class ProjectBalances(val members: List<MemberBalance>, val settlement: List<Transfer>)

/** A bill as entered in the editor. Member ids are local. */
data class BillDraft(
    val what: String,
    val amount: Double,
    val payerId: Long,
    val owerIds: Set<Long>,
    /** Unix seconds */
    val timestamp: Long,
    /** Cospend category id, null for none. */
    val categoryId: Long?,
    val comment: String,
)

data class MemberOption(val id: Long, val name: String, val color: String?, val weight: Double, val activated: Boolean)

data class CategoryOption(val id: Long, val name: String, val icon: String?)

/** Everything the bill editor offers to choose from. */
data class BillEditorData(
    val currencyName: String,
    val members: List<MemberOption>,
    val categories: List<CategoryOption>,
    /** Payer for a new bill: whoever paid the latest one. */
    val defaultPayerId: Long?,
)

private object SyncState {
    const val SYNCED = 0L
    const val ADDED = 1L
    const val EDITED = 2L
    const val DELETED = 3L
}

private object AccessLevel {
    const val PARTICIPANT = 2L
}

/** Cospend's built-in category for paying debts back; it doesn't count as spending. */
const val REIMBURSEMENT_CATEGORY_ID = -11L
const val REIMBURSEMENT_ICON = "💰"

class ProjectRepository(
    private val db: CloudsplitDatabase,
    private val api: CospendApi,
    private val ioDispatcher: CoroutineDispatcher,
    private val clock: () -> Long,
) {

    /** Serializes syncs so a background push and a manual refresh don't send the same bill twice. */
    private val syncMutex = Mutex()

    fun observeProjects(): Flow<List<ProjectSummary>> = combine(
        db.projectQueries.summaries().asFlow().mapToList(ioDispatcher),
        db.memberQueries.selectAll().asFlow().mapToList(ioDispatcher),
        db.billQueries.sharesForAllProjects().asFlow().mapToList(ioDispatcher),
    ) { projects, members, shares ->
        val membersByProject = members.groupBy { it.project_id }
        val sharesByProject = shares.groupBy { it.project_id }
        projects.map { project ->
            val projectMembers = membersByProject[project.id].orEmpty()
            val names = projectMembers.associate { it.id to it.name }
            val bills = sharesByProject[project.id].orEmpty().groupBy { it.id }.values.map { rows ->
                BillShare(rows.first().payer_id, rows.first().amount, rows.map { it.member_id })
            }
            val balances = Balances.compute(projectMembers.associate { it.id to it.weight }, bills)
            ProjectSummary(
                project.id, project.name, project.currency_name, project.last_synced_at,
                project.member_count, project.bill_count,
                Settlement.optimal(balances).map {
                    NamedTransfer(names[it.fromMemberId].orEmpty(), names[it.toMemberId].orEmpty(), it.amountCents)
                },
            )
        }
    }

    fun observeProject(projectId: Long): Flow<ProjectDetails?> =
        db.projectQueries.selectById(projectId).asFlow().mapToOneOrNull(ioDispatcher).map { project ->
            project?.let {
                ProjectDetails(
                    it.id, it.name, it.currency_name, it.server_url, it.last_synced_at,
                    canEdit = it.access_level >= AccessLevel.PARTICIPANT,
                )
            }
        }

    fun observeBills(projectId: Long): Flow<List<BillItem>> =
        db.billQueries.listForProject(projectId) { id, what, amount, timestamp, categoryId, syncState, payerName, payerColor, categoryIcon, owerCount ->
            // Cospend's built-in reimbursement category isn't part of the project's categories.
            val icon = if (categoryId == REIMBURSEMENT_CATEGORY_ID) REIMBURSEMENT_ICON else categoryIcon
            BillItem(id, what, amount, timestamp, icon, payerName, payerColor, owerCount, syncState != SyncState.SYNCED)
        }.asFlow().mapToList(ioDispatcher)

    fun observeBalances(projectId: Long): Flow<ProjectBalances> = combine(
        db.memberQueries.selectByProject(projectId).asFlow().mapToList(ioDispatcher),
        db.billQueries.sharesForProject(projectId).asFlow().mapToList(ioDispatcher),
    ) { members, shares ->
        val bills = shares.groupBy { it.id }.values.map { rows ->
            BillShare(rows.first().payer_id, rows.first().amount, rows.map { it.member_id })
        }
        val balances = Balances.compute(members.associate { it.id to it.weight }, bills)
        val memberBalances = members
            // Deactivated members only matter while they still owe or are owed money.
            .filter { it.activated || balances[it.id] != 0L }
            .map { MemberBalance(it.id, it.name, it.color, it.activated, balances[it.id] ?: 0L) }
            .sortedByDescending { it.balanceCents }
        ProjectBalances(memberBalances, Settlement.optimal(balances))
    }

    /** Fetches the project from the server and stores it locally. Returns the local project id. */
    suspend fun join(link: ProjectLink): Long = withContext(ioDispatcher) {
        db.projectQueries.selectByRemote(link.serverUrl, link.projectId).executeAsOneOrNull()?.let {
            throw AlreadyJoinedException(it.id)
        }
        val info = api.getProject(link)
        val bills = api.getBills(link)
        db.transactionWithResult {
            db.projectQueries.insert(
                link.serverUrl, link.projectId, link.password, info.name,
                info.currencyName.orEmpty(), info.myAccessLevel.toLong(),
            )
            val projectId = db.projectQueries.lastInsertRowId().executeAsOne()
            applyProjectInfo(projectId, info)
            applyBills(projectId, bills)
            db.projectQueries.updateSynced(bills.timestamp, clock(), projectId)
            projectId
        }
    }

    /** Pulls changes from the server, then pushes local changes. */
    suspend fun refresh(projectId: Long) = withContext(ioDispatcher) {
        syncMutex.withLock {
            val project = db.projectQueries.selectById(projectId).executeAsOneOrNull() ?: return@withLock
            val link = ProjectLink(project.server_url, project.token, project.password)
            val info = api.getProject(link)
            val bills = api.getBills(link, project.bills_last_changed)
            db.transaction {
                applyProjectInfo(projectId, info)
                applyBills(projectId, bills)
                db.projectQueries.updateSynced(bills.timestamp, clock(), projectId)
            }
            push(projectId, link)
        }
    }

    suspend fun editorData(projectId: Long): BillEditorData = withContext(ioDispatcher) {
        val project = db.projectQueries.selectById(projectId).executeAsOne()
        val members = db.memberQueries.selectByProject(projectId).executeAsList()
            .map { MemberOption(it.id, it.name, it.color, it.weight, it.activated) }
        val categories = db.categoryQueries.selectCategories(projectId).executeAsList()
            .map { CategoryOption(it.remote_id, it.name, it.icon) }
        BillEditorData(
            currencyName = project.currency_name,
            members = members,
            categories = categories,
            defaultPayerId = db.billQueries.lastPayer(projectId).executeAsOneOrNull()
                ?.takeIf { id -> members.any { it.id == id && it.activated } }
                ?: members.firstOrNull { it.activated }?.id,
        )
    }

    suspend fun loadBill(billId: Long): BillDraft? = withContext(ioDispatcher) {
        val bill = db.billQueries.selectById(billId).executeAsOneOrNull() ?: return@withContext null
        BillDraft(
            what = bill.what,
            amount = bill.amount,
            payerId = bill.payer_id,
            owerIds = db.billQueries.owerIds(billId).executeAsList().toSet(),
            timestamp = bill.timestamp,
            categoryId = bill.category_id?.takeIf { it != 0L },
            comment = bill.comment,
        )
    }

    /** Saves a new bill ([billId] null) or changes an existing one on this device; [refresh] uploads it. */
    suspend fun saveBill(projectId: Long, billId: Long?, draft: BillDraft): Long = withContext(ioDispatcher) {
        db.transactionWithResult {
            val id = if (billId == null) {
                db.billQueries.insertLocal(
                    projectId, draft.payerId, draft.amount, draft.what, draft.comment, draft.timestamp, draft.categoryId,
                )
                db.billQueries.lastInsertRowId().executeAsOne()
            } else {
                db.billQueries.updateLocal(
                    draft.payerId, draft.amount, draft.what, draft.comment, draft.timestamp, draft.categoryId, billId,
                )
                db.billQueries.deleteOwers(billId)
                billId
            }
            draft.owerIds.forEach { db.billQueries.insertOwer(id, it) }
            id
        }
    }

    /**
     * Records settlement payments as reimbursement bills (the debtor pays for the creditor), so the
     * balances even out. Saved on this device; [refresh] uploads them.
     */
    suspend fun recordSettlement(projectId: Long, transfers: List<Transfer>, what: String) = withContext(ioDispatcher) {
        val timestamp = clock() / 1000
        db.transaction {
            for (transfer in transfers) {
                db.billQueries.insertLocal(
                    projectId, transfer.fromMemberId, transfer.amountCents / 100.0, what, "", timestamp,
                    REIMBURSEMENT_CATEGORY_ID,
                )
                val billId = db.billQueries.lastInsertRowId().executeAsOne()
                db.billQueries.insertOwer(billId, transfer.toMemberId)
            }
        }
    }

    /** Deletes a bill on this device; [refresh] deletes it on the server. */
    suspend fun deleteBill(billId: Long) = withContext(ioDispatcher) {
        db.transaction {
            val bill = db.billQueries.selectById(billId).executeAsOneOrNull() ?: return@transaction
            if (bill.remote_id == null) {
                db.billQueries.deleteById(billId)
            } else {
                db.billQueries.markDeleted(billId)
            }
        }
    }

    /**
     * Uploads local changes. A bill the server rejects stays pending and the first error is thrown
     * after trying the rest; connection problems stop right away.
     */
    private suspend fun push(projectId: Long, link: ProjectLink) {
        var firstError: CospendException? = null
        for (bill in db.billQueries.selectPending(projectId).executeAsList()) {
            try {
                when (bill.sync_state) {
                    SyncState.DELETED -> {
                        bill.remote_id?.let { api.deleteBill(link, it) }
                        db.billQueries.deleteById(bill.id)
                    }
                    SyncState.ADDED, SyncState.EDITED -> {
                        val payerRemoteId = bill.payer_remote_id ?: continue
                        val payload = BillPayload(
                            what = bill.what,
                            amount = bill.amount,
                            payer = payerRemoteId,
                            payedFor = db.billQueries.owerRemoteIds(bill.id).executeAsList()
                                .mapNotNull { it }.joinToString(","),
                            timestamp = bill.timestamp,
                            categoryId = bill.category_id ?: 0,
                            paymentModeId = bill.payment_mode_id ?: 0,
                            comment = bill.comment,
                            repeat = bill.repeat,
                        )
                        val remoteId = bill.remote_id
                        if (bill.sync_state == SyncState.EDITED && remoteId != null) {
                            api.editBill(link, remoteId, payload)
                            db.billQueries.markSynced(remoteId, bill.id)
                        } else {
                            db.billQueries.markSynced(api.createBill(link, payload), bill.id)
                        }
                    }
                }
            } catch (e: CospendException) {
                if (e.kind != CospendException.Kind.Rejected) throw e
                if (firstError == null) firstError = e
            }
        }
        firstError?.let { throw it }
    }


    /** Removes the project from this device only. */
    suspend fun leave(projectId: Long) = withContext(ioDispatcher) {
        db.projectQueries.delete(projectId)
    }

    private fun applyProjectInfo(projectId: Long, info: ProjectInfoDto) {
        db.projectQueries.updateInfo(info.name, info.currencyName.orEmpty(), info.myAccessLevel.toLong(), projectId)

        val localMembers = db.memberQueries.selectRemoteIds(projectId).executeAsList()
            .associate { it.remote_id!! to it.id }
        for (member in info.members) {
            val color = member.color?.toHex()
            val localId = localMembers[member.id]
            if (localId == null) {
                db.memberQueries.insert(projectId, member.id, member.name, member.weight, member.activated, color)
            } else {
                db.memberQueries.updateFromRemote(member.name, member.weight, member.activated, color, localId)
            }
        }

        db.categoryQueries.deleteCategories(projectId)
        for (category in info.categories.values) {
            db.categoryQueries.insertCategory(
                projectId, category.id, category.name.orEmpty(), category.icon, category.color, category.order.toLong(),
            )
        }
        db.categoryQueries.deletePaymentModes(projectId)
        for (mode in info.paymentmodes.values) {
            db.categoryQueries.insertPaymentMode(
                projectId, mode.id, mode.name.orEmpty(), mode.icon, mode.color, mode.order.toLong(),
            )
        }
    }

    private fun applyBills(projectId: Long, response: BillsDto) {
        val memberIds = db.memberQueries.selectRemoteIds(projectId).executeAsList()
            .associate { it.remote_id!! to it.id }
        val localBills = db.billQueries.selectRemote(projectId).executeAsList().associateBy { it.remote_id!! }

        for (bill in response.bills) {
            val local = localBills[bill.id]
            // Local changes win until they are pushed.
            if (local != null && local.sync_state != SyncState.SYNCED) continue
            if (bill.deleted != 0) {
                local?.let { db.billQueries.deleteById(it.id) }
                continue
            }
            val payerId = memberIds[bill.payerId] ?: continue
            val billId = if (local == null) {
                db.billQueries.insert(
                    projectId, bill.id, payerId, bill.amount, bill.what, bill.comment.orEmpty(),
                    bill.timestamp, bill.categoryId, bill.paymentModeId, bill.repeat ?: "n",
                )
                db.billQueries.lastInsertRowId().executeAsOne()
            } else {
                db.billQueries.updateFromRemote(
                    payerId, bill.amount, bill.what, bill.comment.orEmpty(), bill.timestamp,
                    bill.categoryId, bill.paymentModeId, bill.repeat ?: "n", local.id,
                )
                db.billQueries.deleteOwers(local.id)
                local.id
            }
            for (owerRemoteId in bill.owerIds) {
                memberIds[owerRemoteId]?.let { db.billQueries.insertOwer(billId, it) }
            }
        }

        // Bills that no longer exist on the server were deleted there. If they were changed here
        // meanwhile, the change wins and the bill is created again.
        val existing = response.allBillIds.toSet()
        for ((remoteId, local) in localBills) {
            if (remoteId in existing) continue
            when (local.sync_state) {
                SyncState.EDITED -> db.billQueries.markAdded(local.id)
                else -> db.billQueries.deleteById(local.id)
            }
        }
    }
}
