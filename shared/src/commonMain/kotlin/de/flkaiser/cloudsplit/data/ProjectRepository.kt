package de.flkaiser.cloudsplit.data

import app.cash.sqldelight.coroutines.asFlow
import app.cash.sqldelight.coroutines.mapToList
import app.cash.sqldelight.coroutines.mapToOneOrNull
import de.flkaiser.cloudsplit.api.BillsDto
import de.flkaiser.cloudsplit.api.CospendApi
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
import kotlinx.coroutines.withContext

class AlreadyJoinedException(val projectId: Long) : Exception("Project already joined")

data class ProjectSummary(
    val id: Long,
    val name: String,
    val currencyName: String,
    val lastSyncedAt: Long?,
    val memberCount: Long,
    val billCount: Long,
    val totalSpent: Double,
)

data class ProjectDetails(
    val id: Long,
    val name: String,
    val currencyName: String,
    val serverUrl: String,
    val lastSyncedAt: Long?,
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

private object SyncState {
    const val SYNCED = 0L
}

class ProjectRepository(
    private val db: CloudsplitDatabase,
    private val api: CospendApi,
    private val ioDispatcher: CoroutineDispatcher,
    private val clock: () -> Long,
) {

    fun observeProjects(): Flow<List<ProjectSummary>> =
        db.projectQueries.summaries { id, name, currencyName, lastSyncedAt, memberCount, billCount, totalSpent ->
            ProjectSummary(id, name, currencyName, lastSyncedAt, memberCount, billCount, totalSpent)
        }.asFlow().mapToList(ioDispatcher)

    fun observeProject(projectId: Long): Flow<ProjectDetails?> =
        db.projectQueries.selectById(projectId).asFlow().mapToOneOrNull(ioDispatcher).map { project ->
            project?.let { ProjectDetails(it.id, it.name, it.currency_name, it.server_url, it.last_synced_at) }
        }

    fun observeBills(projectId: Long): Flow<List<BillItem>> =
        db.billQueries.listForProject(projectId) { id, what, amount, timestamp, _, syncState, payerName, payerColor, categoryIcon, owerCount ->
            BillItem(id, what, amount, timestamp, categoryIcon, payerName, payerColor, owerCount, syncState != SyncState.SYNCED)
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

    /** Pulls changes from the server. */
    suspend fun refresh(projectId: Long) = withContext(ioDispatcher) {
        val project = db.projectQueries.selectById(projectId).executeAsOneOrNull() ?: return@withContext
        val link = ProjectLink(project.server_url, project.token, project.password)
        val info = api.getProject(link)
        val bills = api.getBills(link, project.bills_last_changed)
        db.transaction {
            applyProjectInfo(projectId, info)
            applyBills(projectId, bills)
            db.projectQueries.updateSynced(bills.timestamp, clock(), projectId)
        }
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
            // Local changes win until they are pushed (pushing comes with offline editing).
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

        // Bills that no longer exist on the server were deleted there.
        val existing = response.allBillIds.toSet()
        for ((remoteId, local) in localBills) {
            if (remoteId !in existing && local.sync_state == SyncState.SYNCED) {
                db.billQueries.deleteById(local.id)
            }
        }
    }
}
