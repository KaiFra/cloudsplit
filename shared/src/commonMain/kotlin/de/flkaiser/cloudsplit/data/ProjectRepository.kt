package de.flkaiser.cloudsplit.data

import app.cash.sqldelight.coroutines.asFlow
import app.cash.sqldelight.coroutines.mapToList
import app.cash.sqldelight.coroutines.mapToOneOrNull
import de.flkaiser.cloudsplit.api.BillDto
import de.flkaiser.cloudsplit.api.BillPayload
import de.flkaiser.cloudsplit.api.BillsDto
import de.flkaiser.cloudsplit.api.CospendApi
import de.flkaiser.cloudsplit.api.CospendException
import de.flkaiser.cloudsplit.api.MemberPayload
import de.flkaiser.cloudsplit.api.ProjectInfoDto
import de.flkaiser.cloudsplit.api.ShareDto
import de.flkaiser.cloudsplit.db.CloudsplitDatabase
import de.flkaiser.cloudsplit.domain.Balances
import de.flkaiser.cloudsplit.domain.CospendCsv
import de.flkaiser.cloudsplit.domain.BillRepeat
import de.flkaiser.cloudsplit.domain.BillShare
import de.flkaiser.cloudsplit.domain.CivilDate
import de.flkaiser.cloudsplit.domain.Currency
import de.flkaiser.cloudsplit.domain.DayStat
import de.flkaiser.cloudsplit.domain.MonthStat
import de.flkaiser.cloudsplit.domain.RepeatFrequency
import de.flkaiser.cloudsplit.domain.Settlement
import de.flkaiser.cloudsplit.domain.StatisticsCalculator
import de.flkaiser.cloudsplit.domain.StatsBill
import de.flkaiser.cloudsplit.domain.Transfer
import de.flkaiser.cloudsplit.link.AccountProject
import de.flkaiser.cloudsplit.link.NextcloudAccount
import de.flkaiser.cloudsplit.link.ProjectAccess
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
    /** On the server or just on this device. */
    val archived: Boolean = false,
    /** Null until the user chose which member they are. */
    val own: OwnBalance? = null,
)

/** Balance of the member the user is; positive is owed money. */
data class OwnBalance(val memberId: Long, val name: String, val balanceCents: Long)

data class NamedTransfer(val fromName: String, val toName: String, val amountCents: Long)

data class ProjectDetails(
    val id: Long,
    val name: String,
    val currencyName: String,
    val serverUrl: String,
    /** Nextcloud app account the project was joined with, null for share links. */
    val accountName: String?,
    val lastSyncedAt: Long?,
    /** Share links below participant level can only view. */
    val canEdit: Boolean,
    /** For sharing the project; null for projects joined with an account, which have no share token. */
    val shareLink: ProjectLink?,
    /** Maintainers and admins can add, change and remove members. */
    val canManageMembers: Boolean = false,
    /** Admins can rename, archive and delete the project for everyone. */
    val canAdminister: Boolean = false,
    /** Archived for everyone. */
    val archivedOnServer: Boolean = false,
    /** Archived on this device only. */
    val archivedHere: Boolean = false,
    /** Member the user said they are, null if not chosen. */
    val ownMemberId: Long? = null,
) {
    val archived: Boolean get() = archivedOnServer || archivedHere

    /** Only an admin can take a project out of the server's archive. */
    val canChangeArchived: Boolean get() = canAdminister || !archivedOnServer
}

data class MemberStatistics(
    val memberId: Long,
    val name: String,
    val color: String?,
    val userId: String?,
    val paidCents: Long,
    /** The member's share of the bills. */
    val spentCents: Long,
)

/** [name] null for bills without category. */
data class CategoryStatistics(val name: String?, val icon: String?, val color: String?, val totalCents: Long)

/** Spending of a project; reimbursements don't count. */
data class ProjectStatistics(
    val totalCents: Long,
    val billCount: Int,
    val members: List<MemberStatistics>,
    val categories: List<CategoryStatistics>,
    val months: List<MonthStat>,
    /** Oldest first; only filled when asked for. */
    val days: List<DayStat> = emptyList(),
)

/** A project found in a Nextcloud account. */
data class DiscoveredProject(
    /** Cospend project ID */
    val projectId: String,
    val name: String,
    val activeMemberCount: Int,
    val archived: Boolean,
    /** Local id if the project was already joined on this device. */
    val joinedProjectId: Long?,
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
    /** Nextcloud user of the payer, for the profile picture. */
    val payerUserId: String?,
    val owerCount: Long,
    /** Changed locally and not synced yet. */
    val pending: Boolean,
    val payerId: Long,
    /** Cospend category id, null for none; [REIMBURSEMENT_CATEGORY_ID] for reimbursements. */
    val categoryId: Long?,
    /** Null for none and for reimbursements, which aren't a project category. */
    val categoryName: String?,
    val comment: String,
    /** Cospend payment mode id, null for none. */
    val paymentModeId: Long? = null,
    val paymentModeName: String? = null,
    val paymentModeIcon: String? = null,
    /** The server creates copies of this bill. */
    val repeats: Boolean = false,
)

data class MemberBalance(
    val memberId: Long,
    val name: String,
    val color: String?,
    /** Nextcloud user of the member, for the profile picture. */
    val userId: String?,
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
    /** Cospend payment mode id, null for none. */
    val paymentModeId: Long? = null,
    val repeat: BillRepeat = BillRepeat.NONE,
)

/** A bill that was just deleted, to take the deletion back. */
data class DeletedBill(val projectId: Long, val billId: Long, val remoteId: Long?)

/**
 * A bill in the trash bin: on the server ([remoteId]), or deleted on this device and not uploaded
 * yet ([localId]).
 */
data class TrashedBill(
    val remoteId: Long?,
    val localId: Long?,
    val what: String,
    val amount: Double,
    /** Unix seconds */
    val timestamp: Long,
    val payerName: String,
    val payerColor: String?,
    val payerUserId: String?,
    val categoryIcon: String?,
) {
    val pending: Boolean get() = localId != null
}

/** A bill someone else added, changed or deleted on the server, found by a background sync. */
data class NewBill(val what: String, val amount: Double, val payerName: String)

/** What a sync found on the server. Changed bills show their new values, deleted ones their last. */
data class SyncResult(
    val projectName: String,
    val currencyName: String,
    val newBills: List<NewBill>,
    val changedBills: List<NewBill> = emptyList(),
    val deletedBills: List<NewBill> = emptyList(),
)

/** Bills that others added, changed or deleted, see [SyncResult]. */
private class BillChanges(
    val added: List<NewBill> = emptyList(),
    val changed: List<NewBill> = emptyList(),
    val deleted: List<NewBill> = emptyList(),
)

data class MemberOption(
    val id: Long,
    val name: String,
    val color: String?,
    val weight: Double,
    val activated: Boolean,
    /** Nextcloud user of the member, for the profile picture. */
    val userId: String? = null,
)

/** A category or payment mode to choose from. */
data class CategoryOption(val id: Long, val name: String, val icon: String?)

/** Everything the bill editor offers to choose from. */
data class BillEditorData(
    val currencyName: String,
    /** Where the project lives, to load profile pictures. */
    val serverUrl: String,
    val accountName: String?,
    val members: List<MemberOption>,
    val categories: List<CategoryOption>,
    val paymentModes: List<CategoryOption> = emptyList(),
    /** Payer for a new bill: whoever paid the latest one. */
    val defaultPayerId: Long?,
    /** Extra currencies a bill can be entered in, converted to [currencyName] on saving. */
    val currencies: List<Currency> = emptyList(),
    /** The member the user is, null if not chosen or deactivated. */
    val ownMemberId: Long? = null,
)

private object SyncState {
    const val SYNCED = 0L
    const val ADDED = 1L
    const val EDITED = 2L
    const val DELETED = 3L
}

private object AccessLevel {
    const val PARTICIPANT = 2L
    const val MAINTAINER = 3L
    const val ADMIN = 4L
}

/** A member as entered in the member editor. */
data class MemberDraft(
    val name: String,
    val weight: Double,
    val activated: Boolean = true,
    /** "#rrggbb", or null to keep the current one (or let Cospend pick one for a new member). */
    val color: String? = null,
    /**
     * Nextcloud user to link the member with, "" to unlink it, or null to keep the current link
     * (none for a new member).
     */
    val userId: String? = null,
)

/** A Nextcloud user that can be linked to a member. */
data class NextcloudUser(val id: String, val displayName: String)

private val TRANSLITERATIONS: Map<Char, String> = buildMap {
    put('ä', "ae"); put('ö', "oe"); put('ü', "ue"); put('ß', "ss"); put('æ', "ae"); put('ø', "o"); put('å', "a")
    "àáâãāăą".forEach { put(it, "a") }
    "çćč".forEach { put(it, "c") }
    "èéêëēėęě".forEach { put(it, "e") }
    "ìíîïī".forEach { put(it, "i") }
    "ñńň".forEach { put(it, "n") }
    "òóôõō".forEach { put(it, "o") }
    "ùúûū".forEach { put(it, "u") }
    "śšş".forEach { put(it, "s") }
    "źżž".forEach { put(it, "z") }
}

/** A project ID like Cospend's web interface makes them: the name in lowercase, with dashes. */
internal fun projectIdFor(name: String): String =
    name.trim().lowercase()
        .map { TRANSLITERATIONS[it] ?: it.toString() }.joinToString("")
        .replace(Regex("[^a-z0-9]+"), "-")
        .trim('-')
        .take(40)
        .ifEmpty { "project" }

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
                archived = project.archived || project.archived_here,
                own = projectMembers.firstOrNull { it.id == project.own_member_id }
                    ?.let { OwnBalance(it.id, it.name, balances[it.id] ?: 0L) },
            )
        }
    }

    fun observeProject(projectId: Long): Flow<ProjectDetails?> =
        db.projectQueries.selectById(projectId).asFlow().mapToOneOrNull(ioDispatcher).map { project ->
            project?.let {
                ProjectDetails(
                    it.id, it.name, it.currency_name, it.server_url, it.account_name, it.last_synced_at,
                    canEdit = it.access_level >= AccessLevel.PARTICIPANT,
                    shareLink = if (it.account_name == null) ProjectLink(it.server_url, it.token, it.password) else null,
                    canManageMembers = it.access_level >= AccessLevel.MAINTAINER,
                    canAdminister = it.access_level >= AccessLevel.ADMIN,
                    archivedOnServer = it.archived,
                    archivedHere = it.archived_here,
                    ownMemberId = it.own_member_id,
                )
            }
        }

    fun observeBills(projectId: Long): Flow<List<BillItem>> =
        db.billQueries.listForProject(projectId) { id, what, amount, timestamp, categoryId, syncState, payerName, payerColor, payerUserId, categoryIcon, owerCount, payerId, comment, categoryName,
                paymentModeId, paymentModeName, paymentModeIcon, repeat ->
            // Cospend's built-in reimbursement category isn't part of the project's categories.
            val reimbursement = categoryId == REIMBURSEMENT_CATEGORY_ID
            val icon = if (reimbursement) REIMBURSEMENT_ICON else categoryIcon
            BillItem(
                id, what, amount, timestamp, icon, payerName, payerColor, payerUserId, owerCount,
                pending = syncState != SyncState.SYNCED,
                payerId = payerId,
                // A category deleted on the server counts as none, like in the statistics.
                categoryId = categoryId?.takeIf { reimbursement || categoryName != null },
                categoryName = categoryName,
                comment = comment,
                // Like categories, a payment mode deleted on the server counts as none.
                paymentModeId = paymentModeId?.takeIf { paymentModeName != null },
                paymentModeName = paymentModeName,
                paymentModeIcon = paymentModeIcon,
                repeats = RepeatFrequency.fromCode(repeat) != RepeatFrequency.NEVER,
            )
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
            .map { MemberBalance(it.id, it.name, it.color, it.user_id, it.activated, balances[it.id] ?: 0L) }
            .sortedByDescending { it.balanceCents }
        ProjectBalances(memberBalances, Settlement.optimal(balances))
    }

    /**
     * [monthOf] maps a bill timestamp (Unix seconds) to `year * 100 + month` in the user's time zone.
     * With [period], only bills with a timestamp in it count. With [dateOf], which maps a timestamp
     * to its day, [ProjectStatistics.days] is filled too.
     */
    fun observeStatistics(
        projectId: Long,
        period: LongRange? = null,
        dateOf: ((Long) -> CivilDate)? = null,
        monthOf: (Long) -> Int,
    ): Flow<ProjectStatistics> = combine(
        db.memberQueries.selectByProject(projectId).asFlow().mapToList(ioDispatcher),
        db.categoryQueries.selectCategories(projectId).asFlow().mapToList(ioDispatcher),
        db.billQueries.statsForProject(projectId).asFlow().mapToList(ioDispatcher),
    ) { members, categories, rows ->
        val bills = rows.groupBy { it.id }.values
            .filter { it.first().category_id != REIMBURSEMENT_CATEGORY_ID }
            .filter { period == null || it.first().timestamp in period }
            .map { bill ->
                val first = bill.first()
                StatsBill(first.payer_id, first.amount, bill.map { it.member_id }, first.category_id, first.timestamp)
            }
        val weights = members.associate { it.id to it.weight }
        val stats = StatisticsCalculator.compute(weights, bills, monthOf)
        val membersById = members.associateBy { it.id }
        val categoriesById = categories.associateBy { it.remote_id }
        ProjectStatistics(
            totalCents = stats.totalCents,
            billCount = stats.billCount,
            members = stats.members
                // Deactivated members without bills would only add empty rows.
                .filter { membersById.getValue(it.memberId).activated || it.paidCents != 0L || it.spentCents != 0L }
                .map {
                    val member = membersById.getValue(it.memberId)
                    MemberStatistics(member.id, member.name, member.color, member.user_id, it.paidCents, it.spentCents)
                },
            // A category deleted on the server counts as none.
            categories = stats.categories.groupBy { stat -> stat.categoryId?.let { categoriesById[it] } }
                .map { (category, group) ->
                    CategoryStatistics(category?.name, category?.icon, category?.color, group.sumOf { it.totalCents })
                }
                .sortedByDescending { it.totalCents },
            months = stats.months,
            days = dateOf?.let { StatisticsCalculator.perDay(weights, bills, it) }.orEmpty(),
        )
    }

    /** Members of the project, deactivated ones included, sorted by name. */
    fun observeMembers(projectId: Long): Flow<List<MemberOption>> =
        db.memberQueries.selectByProject(projectId).asFlow().mapToList(ioDispatcher).map { members ->
            members.map { MemberOption(it.id, it.name, it.color, it.weight, it.activated, it.user_id) }
        }

    /** Adds a member on the server, then syncs. Needs a connection, unlike bills. */
    suspend fun addMember(projectId: Long, draft: MemberDraft) = changeMembers(projectId) { access ->
        // A new member has no link to remove.
        api.createMember(access, draft.copy(userId = draft.userId?.ifEmpty { null }).toPayload())
        shareWithUsers(access, listOfNotNull(draft.userId))
    }

    /** Changes a member (local id) on the server, then syncs. */
    suspend fun editMember(projectId: Long, memberId: Long, draft: MemberDraft) = changeMembers(projectId) { access ->
        api.editMember(access, remoteMemberId(memberId), draft.toPayload())
        shareWithUsers(access, listOfNotNull(draft.userId))
    }

    /**
     * Removes a member (local id) on the server, then syncs. Cospend only deactivates members that
     * still have bills.
     */
    suspend fun removeMember(projectId: Long, memberId: Long) = changeMembers(projectId) { access ->
        api.deleteMember(access, remoteMemberId(memberId))
        null
    }

    private fun MemberDraft.toPayload() =
        MemberPayload(name.trim(), weight, active = if (activated) 1 else 0, color = color, userId = userId)

    /**
     * Nextcloud users of the project's server matching [search], to link members with. Empty for
     * projects joined by share link, which can't look up users.
     */
    suspend fun searchUsers(projectId: Long, search: String): List<NextcloudUser> = withContext(ioDispatcher) {
        val project = db.projectQueries.selectById(projectId).executeAsOneOrNull() ?: return@withContext emptyList()
        val access = project.access() as? AccountProject ?: return@withContext emptyList()
        if (search.isBlank()) return@withContext emptyList()
        api.searchUsers(access.account, search.trim()).map { NextcloudUser(it.id, it.label.ifBlank { it.id }) }
    }

    /**
     * Shares an account project with the Nextcloud users of linked members, like Cospend's web
     * interface does after creating or editing such a member: the link alone doesn't make the project
     * show up for them. Skips users that already have access. Returns the first failure, or null if
     * every user has access now.
     */
    private suspend fun shareWithUsers(access: ProjectAccess, userIds: Collection<String>): CospendException? {
        if (access !is AccountProject) return null
        val wanted = userIds.filterTo(LinkedHashSet()) { it.isNotBlank() }
        if (wanted.isEmpty()) return null
        val project = api.getProject(access)
        if (project.myAccessLevel < CospendApi.ACCESS_PARTICIPANT) return null
        val shared = project.shares.filter { it.type == ShareDto.TYPE_USER }.mapNotNullTo(HashSet()) { it.userId }
        var failure: CospendException? = null
        for (userId in wanted) {
            if (userId == project.ownerId || userId in shared) continue
            try {
                api.createUserShare(access, userId)
            } catch (e: CospendException) {
                // Keep going with the others; the member is saved either way.
                failure = failure ?: CospendException(
                    e.kind, "Sharing the project with $userId failed" + (e.message?.let { ": $it" } ?: ""), e,
                )
            }
        }
        return failure
    }

    /** Remembers which member the user is, on this device. */
    suspend fun setOwnMember(projectId: Long, memberId: Long) = withContext(ioDispatcher) {
        db.projectQueries.setOwnMember(memberId, projectId)
    }

    /**
     * Fills in the user's member in account projects where they haven't chosen one, if a member is
     * linked with the account's Nextcloud user. [userIdOf] gives that user for an account name.
     */
    suspend fun detectOwnMembers(userIdOf: (accountName: String) -> String?) = withContext(ioDispatcher) {
        db.projectQueries.ownMemberCandidates().executeAsList().groupBy { it.account_name!! }.forEach { (account, candidates) ->
            val userId = userIdOf(account)?.takeIf { it.isNotEmpty() } ?: return@forEach
            candidates.filter { it.user_id == userId }.forEach { db.projectQueries.setOwnMember(it.member_id, it.project_id) }
        }
    }

    /** Renames the project on the server, for everyone. Needs admin access and a connection. */
    suspend fun renameProject(projectId: Long, name: String) = withContext(ioDispatcher) {
        syncMutex.withLock {
            val project = db.projectQueries.selectById(projectId).executeAsOneOrNull() ?: return@withLock
            api.renameProject(project.access(), name.trim())
            db.projectQueries.setName(name.trim(), projectId)
        }
    }

    /**
     * Archives the project or takes it out of the archive: for everyone on the server with admin
     * access (needs a connection), else on this device only.
     */
    suspend fun setArchived(projectId: Long, archived: Boolean) = withContext(ioDispatcher) {
        syncMutex.withLock {
            val project = db.projectQueries.selectById(projectId).executeAsOneOrNull() ?: return@withLock
            if (project.access_level >= AccessLevel.ADMIN) {
                api.archiveProject(project.access(), archived)
                db.projectQueries.setArchived(archived, false, projectId)
            } else {
                db.projectQueries.setArchived(project.archived, archived, projectId)
            }
        }
    }

    /** Deletes the project on the server, for everyone and for good, and then on this device. */
    suspend fun deleteProject(projectId: Long) = withContext(ioDispatcher) {
        syncMutex.withLock {
            val project = db.projectQueries.selectById(projectId).executeAsOneOrNull() ?: return@withLock
            api.deleteProject(project.access())
            db.projectQueries.delete(projectId)
        }
    }

    private fun remoteMemberId(memberId: Long): Long =
        db.memberQueries.selectById(memberId).executeAsOneOrNull()?.remote_id
            ?: throw CospendException(CospendException.Kind.NotFound, "Member not on the server")

    /**
     * Runs a member change on the server, then pulls the project so the change shows here. The
     * change returns a failure that comes after the member was saved (sharing the project), which is
     * thrown once the project is pulled.
     */
    private suspend fun changeMembers(projectId: Long, change: suspend (ProjectAccess) -> CospendException?) =
        withContext(ioDispatcher) {
            val failure = syncMutex.withLock {
                val project = db.projectQueries.selectById(projectId).executeAsOneOrNull() ?: return@withLock null
                val failure = change(project.access())
                pull(projectId, full = true)
                failure
            }
            if (failure != null) throw failure
        }

    /** Fetches the project from the server and stores it locally. Returns the local project id. */
    suspend fun join(access: ProjectAccess): Long = withContext(ioDispatcher) {
        val remote = access.remote()
        db.projectQueries.selectByRemote(access.serverUrl, remote.token).executeAsOneOrNull()?.let {
            throw AlreadyJoinedException(it.id)
        }
        val info = api.getProject(access)
        val bills = api.getBills(access)
        db.transactionWithResult {
            db.projectQueries.insert(
                access.serverUrl, remote.token, remote.password, info.name,
                info.currencyName.orEmpty(), info.myAccessLevel.toLong(), remote.accountName,
            )
            val projectId = db.projectQueries.lastInsertRowId().executeAsOne()
            applyProjectInfo(projectId, info)
            applyBills(projectId, bills)
            db.projectQueries.updateSynced(bills.timestamp, clock(), projectId)
            projectId
        }
    }

    suspend fun projectIds(): List<Long> = withContext(ioDispatcher) {
        db.projectQueries.selectIds().executeAsList()
    }

    /** Pulls changes from the server, then pushes local changes. */
    suspend fun refresh(projectId: Long) = withContext(ioDispatcher) {
        syncMutex.withLock {
            val (access, _) = pull(projectId, full = true) ?: return@withLock
            push(projectId, access)
            // Fetch the copies of repeating bills the server just created.
            if (repeatDue(access)) {
                try {
                    pull(projectId, full = false)
                } catch (e: CospendException) {
                    // The upload worked; the copies come with the next refresh.
                }
            }
        }
    }

    /**
     * Sync for the background worker: like [refresh], but the project info (members, categories) is
     * only fetched when bills changed, so a sync with nothing new costs one small request. Upload
     * errors are ignored, the bills stay pending until the next sync. Returns the bills that are new
     * on this device, or null if the project is gone.
     */
    suspend fun syncInBackground(projectId: Long): SyncResult? = withContext(ioDispatcher) {
        syncMutex.withLock {
            val (access, result) = pull(projectId, full = false) ?: return@withLock null
            try {
                push(projectId, access)
                // The copies come with the next sync.
                repeatDue(access)
            } catch (e: CospendException) {
                // The bills stay pending; a manual refresh shows the error.
            }
            result
        }
    }

    /** With [full] false, the project info is skipped when no bill changed on the server. */
    private suspend fun pull(projectId: Long, full: Boolean): Pair<ProjectAccess, SyncResult>? {
        val project = db.projectQueries.selectById(projectId).executeAsOneOrNull() ?: return null
        val access = project.access()
        val fullInfo = if (full) api.getProject(access) else null
        val bills = api.getBills(access, project.bills_last_changed)
        val info = fullInfo ?: if (billsChanged(projectId, bills)) api.getProject(access) else null
        val changes = db.transactionWithResult {
            info?.let { applyProjectInfo(projectId, it) }
            val changes = applyBills(projectId, bills)
            db.projectQueries.updateSynced(bills.timestamp, clock(), projectId)
            changes
        }
        val result = SyncResult(
            projectName = info?.name ?: project.name,
            currencyName = info?.currencyName ?: project.currency_name,
            newBills = changes.added,
            changedBills = changes.changed,
            deletedBills = changes.deleted,
        )
        return access to result
    }

    /** True if the server reports changed bills or a different set of bills than this device knows. */
    private fun billsChanged(projectId: Long, response: BillsDto): Boolean {
        if (response.bills.isNotEmpty()) return true
        val local = db.billQueries.selectRemote(projectId).executeAsList().mapTo(HashSet()) { it.remote_id!! }
        return response.allBillIds.toSet() != local
    }

    /** Cospend projects of the [account] on the server, with the ones already joined here marked. */
    suspend fun discoverProjects(account: NextcloudAccount): List<DiscoveredProject> = withContext(ioDispatcher) {
        api.listProjects(account).map { info ->
            DiscoveredProject(
                projectId = info.id,
                name = info.name,
                activeMemberCount = info.members.count { it.activated },
                archived = info.archivedTs != null,
                joinedProjectId = db.projectQueries.selectByRemote(account.serverUrl, info.id).executeAsOneOrNull()?.id,
            )
        }.sortedWith(compareBy({ it.archived }, { it.name.lowercase() }))
    }

    /**
     * Creates a project in the [account] and joins it. With [ownUserId], the account's Nextcloud user
     * is added as a member right away, named with its display name like in Cospend's web interface.
     * Returns the local project id.
     */
    suspend fun createProject(account: NextcloudAccount, name: String, ownUserId: String? = null): Long =
        withContext(ioDispatcher) {
            val info = api.createProject(account, projectIdFor(name), name.trim())
            val access = AccountProject(account, info.id)
            if (ownUserId != null) {
                val displayName = try {
                    api.currentUser(account).displayName
                } catch (e: CospendException) {
                    null
                }
                val memberName = displayName?.trim()?.takeIf { it.isNotEmpty() } ?: ownUserId
                api.createMember(access, MemberPayload(name = memberName, weight = 1.0, userId = ownUserId))
            }
            join(access)
        }

    /** Accounts that projects on this device were joined with, to offer them again. */
    fun observeAccounts(): Flow<List<NextcloudAccount>> =
        db.projectQueries.accounts { name, serverUrl -> NextcloudAccount(name!!, serverUrl) }
            .asFlow().mapToList(ioDispatcher)

    /** Nextcloud servers of the projects on this device. */
    fun observeServerUrls(): Flow<List<String>> =
        db.projectQueries.serverUrls().asFlow().mapToList(ioDispatcher)

    /** How a stored project is reached on the server. */
    private fun de.flkaiser.cloudsplit.db.Project.access(): ProjectAccess = when (val account = account_name) {
        null -> ProjectLink(server_url, token, password)
        else -> AccountProject(NextcloudAccount(account, server_url), token)
    }

    private class RemoteKey(val token: String, val password: String, val accountName: String?)

    private fun ProjectAccess.remote(): RemoteKey = when (this) {
        is ProjectLink -> RemoteKey(projectId, password, null)
        is AccountProject -> RemoteKey(projectId, "", account.name)
    }

    suspend fun editorData(projectId: Long): BillEditorData = withContext(ioDispatcher) {
        val project = db.projectQueries.selectById(projectId).executeAsOne()
        val members = db.memberQueries.selectByProject(projectId).executeAsList()
            .map { MemberOption(it.id, it.name, it.color, it.weight, it.activated, it.user_id) }
        val categories = db.categoryQueries.selectCategories(projectId).executeAsList()
            .map { CategoryOption(it.remote_id, it.name, it.icon) }
        val paymentModes = db.categoryQueries.selectPaymentModes(projectId).executeAsList()
            .map { CategoryOption(it.remote_id, it.name, it.icon) }
        BillEditorData(
            currencyName = project.currency_name,
            serverUrl = project.server_url,
            accountName = project.account_name,
            members = members,
            categories = categories,
            paymentModes = paymentModes,
            currencies = db.currencyQueries.selectByProject(projectId).executeAsList()
                .map { Currency(it.name, it.exchange_rate) },
            defaultPayerId = db.billQueries.lastPayer(projectId).executeAsOneOrNull()
                ?.takeIf { id -> members.any { it.id == id && it.activated } }
                ?: members.firstOrNull { it.activated }?.id,
            ownMemberId = project.own_member_id?.takeIf { id -> members.any { it.id == id && it.activated } },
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
            paymentModeId = bill.payment_mode_id?.takeIf { it != 0L },
            repeat = BillRepeat(
                frequency = RepeatFrequency.fromCode(bill.repeat),
                interval = bill.repeat_freq.toInt().coerceAtLeast(1),
                until = CivilDate.parse(bill.repeat_until),
                includeNewMembers = bill.repeat_all_active,
            ),
        )
    }

    /** Saves a new bill ([billId] null) or changes an existing one on this device; [refresh] uploads it. */
    suspend fun saveBill(projectId: Long, billId: Long?, draft: BillDraft): Long = withContext(ioDispatcher) {
        db.transactionWithResult { saveBillLocally(projectId, billId, draft) }
    }

    /**
     * Saves a bill that was split into several (own amounts per member): the first one replaces
     * [billId] if given, the others are new. All or nothing. Returns the ids in [drafts]' order.
     */
    suspend fun saveBills(projectId: Long, billId: Long?, drafts: List<BillDraft>): List<Long> = withContext(ioDispatcher) {
        db.transactionWithResult {
            drafts.mapIndexed { index, draft -> saveBillLocally(projectId, billId.takeIf { index == 0 }, draft) }
        }
    }

    private fun saveBillLocally(projectId: Long, billId: Long?, draft: BillDraft): Long {
        val id = if (billId == null) {
            db.billQueries.insertLocal(
                projectId, draft.payerId, draft.amount, draft.what, draft.comment, draft.timestamp, draft.categoryId,
                draft.paymentModeId, draft.repeat.frequency.code, draft.repeat.interval.toLong(),
                draft.repeat.until?.iso(), draft.repeat.includeNewMembers,
            )
            db.billQueries.lastInsertRowId().executeAsOne()
        } else {
            db.billQueries.updateLocal(
                draft.payerId, draft.amount, draft.what, draft.comment, draft.timestamp, draft.categoryId,
                draft.paymentModeId, draft.repeat.frequency.code, draft.repeat.interval.toLong(),
                draft.repeat.until?.iso(), draft.repeat.includeNewMembers, billId,
            )
            db.billQueries.deleteOwers(billId)
            billId
        }
        draft.owerIds.forEach { db.billQueries.insertOwer(id, it) }
        return id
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
                    REIMBURSEMENT_CATEGORY_ID, null, RepeatFrequency.NEVER.code, 1, null, false,
                )
                val billId = db.billQueries.lastInsertRowId().executeAsOne()
                db.billQueries.insertOwer(billId, transfer.toMemberId)
            }
        }
    }

    /**
     * Deletes a bill on this device; [refresh] moves it to the trash bin on the server. Returns
     * what [undoDelete] needs, or null if the bill doesn't exist.
     */
    suspend fun deleteBill(billId: Long): DeletedBill? = withContext(ioDispatcher) {
        db.transactionWithResult {
            val bill = db.billQueries.selectById(billId).executeAsOneOrNull() ?: return@transactionWithResult null
            // Bills that never reached the server are only marked too, so the deletion can be undone;
            // the next sync removes them.
            db.billQueries.markDeleted(billId)
            DeletedBill(bill.project_id, billId, bill.remote_id)
        }
    }

    /**
     * Takes a deletion back: on this device if it wasn't uploaded yet, otherwise by restoring the
     * bill from the trash bin on the server.
     */
    suspend fun undoDelete(deleted: DeletedBill) = withContext(ioDispatcher) {
        syncMutex.withLock {
            val restoredHere = db.transactionWithResult {
                val bill = db.billQueries.selectById(deleted.billId).executeAsOneOrNull()
                if (bill?.sync_state == SyncState.DELETED) {
                    db.billQueries.restoreLocal(deleted.billId)
                    true
                } else {
                    false
                }
            }
            val remoteId = deleted.remoteId
            if (!restoredHere && remoteId != null) restoreOnServer(deleted.projectId, remoteId)
        }
    }

    /**
     * Bills in the project's trash bin on the server, plus deletions not uploaded yet; newest first.
     * Payers the device doesn't know show with an empty name.
     */
    suspend fun trash(projectId: Long): List<TrashedBill> = withContext(ioDispatcher) {
        val project = db.projectQueries.selectById(projectId).executeAsOne()
        val remote = api.getTrashedBills(project.access())
        val members = db.memberQueries.selectByProject(projectId).executeAsList()
            .filter { it.remote_id != null }.associateBy { it.remote_id!! }
        val categories = db.categoryQueries.selectCategories(projectId).executeAsList().associateBy { it.remote_id }
        val local = db.billQueries.pendingDeletions(projectId).executeAsList().map {
            TrashedBill(
                remoteId = null, localId = it.id, what = it.what, amount = it.amount, timestamp = it.timestamp,
                payerName = it.payer_name, payerColor = it.payer_color, payerUserId = it.payer_user_id,
                categoryIcon = categoryIcon(it.category_id, it.category_icon),
            )
        }
        val server = remote.map { bill ->
            val payer = members[bill.payerId]
            TrashedBill(
                remoteId = bill.id, localId = null, what = bill.what, amount = bill.amount, timestamp = bill.timestamp,
                payerName = payer?.name.orEmpty(), payerColor = payer?.color, payerUserId = payer?.user_id,
                categoryIcon = categoryIcon(bill.categoryId, bill.categoryId?.let { categories[it]?.icon }),
            )
        }
        (local + server).sortedWith(compareByDescending<TrashedBill> { it.timestamp }.thenByDescending { it.remoteId })
    }

    private fun categoryIcon(categoryId: Long?, icon: String?): String? =
        if (categoryId == REIMBURSEMENT_CATEGORY_ID) REIMBURSEMENT_ICON else icon

    /** Takes a bill out of the trash bin, on the server or on this device. */
    suspend fun restoreFromTrash(projectId: Long, bill: TrashedBill) = withContext(ioDispatcher) {
        syncMutex.withLock {
            when {
                bill.localId != null -> db.billQueries.restoreLocal(bill.localId)
                bill.remoteId != null -> restoreOnServer(projectId, bill.remoteId)
                else -> Unit
            }
        }
    }

    /** Deletes a bill in the server's trash bin for good. */
    suspend fun deleteFromTrash(projectId: Long, remoteId: Long) = withContext(ioDispatcher) {
        val project = db.projectQueries.selectById(projectId).executeAsOne()
        // Cospend deletes a bill that already is in the trash bin for good.
        api.deleteBill(project.access(), remoteId)
    }

    /** Deletes every bill in the server's trash bin for good. */
    suspend fun emptyTrash(projectId: Long) = withContext(ioDispatcher) {
        val project = db.projectQueries.selectById(projectId).executeAsOne()
        api.emptyTrash(project.access())
    }

    /** Restores the bill on the server, then syncs so it shows here again. Call with [syncMutex] held. */
    private suspend fun restoreOnServer(projectId: Long, remoteId: Long) {
        val project = db.projectQueries.selectById(projectId).executeAsOneOrNull() ?: return
        api.restoreBill(project.access(), remoteId)
        val (access, _) = pull(projectId, full = false) ?: return
        try {
            push(projectId, access)
        } catch (e: CospendException) {
            // Other pending bills stay pending; the restore itself worked.
        }
    }

    /**
     * Uploads local changes. A bill the server rejects stays pending and the first error is thrown
     * after trying the rest; connection problems stop right away.
     */
    private suspend fun push(projectId: Long, access: ProjectAccess) {
        var firstError: CospendException? = null
        repeatingPushed.clear()
        for (bill in db.billQueries.selectPending(projectId).executeAsList()) {
            try {
                when (bill.sync_state) {
                    SyncState.DELETED -> {
                        bill.remote_id?.let { api.deleteBill(access, it) }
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
                            repeatFreq = bill.repeat_freq.toInt().coerceAtLeast(1),
                            repeatUntil = bill.repeat_until.orEmpty(),
                            repeatAllActive = if (bill.repeat_all_active) 1 else 0,
                        )
                        val remoteId = bill.remote_id
                        if (bill.sync_state == SyncState.EDITED && remoteId != null) {
                            api.editBill(access, remoteId, payload)
                            db.billQueries.markSynced(remoteId, bill.id)
                            if (bill.repeat != RepeatFrequency.NEVER.code) repeatingPushed += remoteId
                        } else {
                            val newId = api.createBill(access, payload)
                            db.billQueries.markSynced(newId, bill.id)
                            if (bill.repeat != RepeatFrequency.NEVER.code) repeatingPushed += newId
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


    /**
     * Asks the server to create the due copies of the repeating bills [push] just uploaded, so a
     * monthly bill entered with an old date catches up right away. Returns whether any copy was made.
     * Best effort: the server's daily job does the same.
     */
    private suspend fun repeatDue(access: ProjectAccess): Boolean {
        val billIds = repeatingPushed.toList()
        repeatingPushed.clear()
        var created = false
        for (billId in billIds) {
            try {
                if (api.repeatBill(access, billId) > 0) created = true
            } catch (e: CospendException) {
                // Older Cospend versions lack the endpoint.
            }
        }
        return created
    }

    /**
     * The project as CSV in Cospend's export format, from the data on this device (so changes not
     * uploaded yet are included, deleted bills are not).
     */
    suspend fun exportCsv(projectId: Long): String = withContext(ioDispatcher) {
        val currencyName = db.projectQueries.selectById(projectId).executeAsOneOrNull()?.currency_name.orEmpty()
        val members = db.memberQueries.selectByProject(projectId).executeAsList()
        val csvMembers = members.associate { it.id to CospendCsv.Member(it.name, it.weight, it.activated, it.color) }
        val owers = db.billQueries.sharesForProject(projectId).executeAsList()
            .groupBy({ it.id }, { it.member_id })
        val bills = db.billQueries.exportBills(projectId).executeAsList().mapNotNull { bill ->
            val payer = csvMembers[bill.payer_id] ?: return@mapNotNull null
            CospendCsv.Bill(
                what = bill.what,
                amount = bill.amount,
                timestamp = bill.timestamp,
                payer = payer,
                owerNames = owers[bill.id].orEmpty().mapNotNull { csvMembers[it]?.name }.sortedBy { it.lowercase() },
                repeat = bill.repeat,
                repeatFreq = bill.repeat_freq,
                repeatUntil = bill.repeat_until,
                repeatAllActive = bill.repeat_all_active,
                categoryId = bill.category_id ?: 0,
                paymentModeId = bill.payment_mode_id ?: 0,
                comment = bill.comment,
            )
        }
        CospendCsv.export(
            members = members.mapNotNull { csvMembers[it.id] },
            bills = bills,
            categories = db.categoryQueries.selectCategories(projectId).executeAsList()
                .map { CospendCsv.Category(it.remote_id, it.name, it.icon, it.color) },
            paymentModes = db.categoryQueries.selectPaymentModes(projectId).executeAsList()
                .map { CospendCsv.Category(it.remote_id, it.name, it.icon, it.color) },
            currencyName = currencyName,
            currencies = db.currencyQueries.selectByProject(projectId).executeAsList().map { it.name to it.exchange_rate },
        )
    }

    /** Removes the project from this device only. */
    suspend fun leave(projectId: Long) = withContext(ioDispatcher) {
        db.projectQueries.delete(projectId)
    }

    /** Server ids of repeating bills uploaded by the last [push], for [repeatDue]. Guarded by the sync mutex. */
    private val repeatingPushed = mutableListOf<Long>()

    private fun applyProjectInfo(projectId: Long, info: ProjectInfoDto) {
        db.projectQueries.updateInfo(
            info.name, info.currencyName.orEmpty(), info.myAccessLevel.toLong(), info.archivedTs != null, projectId,
        )

        val localMembers = db.memberQueries.selectRemoteIds(projectId).executeAsList()
            .associate { it.remote_id!! to it.id }
        for (member in info.members) {
            val color = member.color?.toHex()
            val localId = localMembers[member.id]
            if (localId == null) {
                db.memberQueries.insert(projectId, member.id, member.name, member.weight, member.activated, color, member.userId)
            } else {
                db.memberQueries.updateFromRemote(member.name, member.weight, member.activated, color, member.userId, localId)
            }
        }
        db.memberQueries.deleteMissing(projectId, info.members.map { it.id })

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
        db.currencyQueries.deleteByProject(projectId)
        for (currency in info.currencies) {
            // A rate of 0 or less would make every amount 0 or negative; Cospend's UI doesn't allow it either.
            if (currency.exchangeRate > 0.0 && currency.name.isNotBlank()) {
                db.currencyQueries.insert(projectId, currency.id, currency.name, currency.exchangeRate)
            }
        }
    }

    /**
     * Returns the bills that were added, changed or deleted on the server. Bills that look the same as
     * here, like the echo of an upload from this device, don't count as changed.
     */
    private fun applyBills(projectId: Long, response: BillsDto): BillChanges {
        val members = db.memberQueries.selectByProject(projectId).executeAsList()
        val memberIds = members.filter { it.remote_id != null }.associate { it.remote_id!! to it.id }
        val memberNames = members.associate { it.id to it.name }
        val added = mutableListOf<NewBill>()
        val changed = mutableListOf<NewBill>()
        val deleted = mutableListOf<NewBill>()
        val localBills = db.billQueries.selectRemote(projectId).executeAsList().associateBy { it.remote_id!! }

        fun notice(billId: Long): NewBill? = db.billQueries.selectById(billId).executeAsOneOrNull()?.let {
            NewBill(it.what, it.amount, memberNames[it.payer_id].orEmpty())
        }

        for (bill in response.bills) {
            val local = localBills[bill.id]
            // Local changes win until they are pushed.
            if (local != null && local.sync_state != SyncState.SYNCED) continue
            if (bill.deleted != 0) {
                local?.let {
                    notice(it.id)?.let(deleted::add)
                    db.billQueries.deleteById(it.id)
                }
                continue
            }
            val payerId = memberIds[bill.payerId] ?: continue
            val owerIds = bill.owerIds.mapNotNullTo(HashSet()) { memberIds[it] }
            val notice = NewBill(bill.what, bill.amount, memberNames[payerId].orEmpty())
            val billId = if (local == null) {
                db.billQueries.insert(
                    projectId, bill.id, payerId, bill.amount, bill.what, bill.comment.orEmpty(),
                    bill.timestamp, bill.categoryId, bill.paymentModeId, bill.repeat ?: "n",
                    bill.repeatFreq(), bill.repeatUntil(), bill.repeatAllActive == 1,
                )
                added += notice
                db.billQueries.lastInsertRowId().executeAsOne()
            } else {
                val before = db.billQueries.selectById(local.id).executeAsOne()
                val owersBefore = db.billQueries.owerIds(local.id).executeAsList().toSet()
                val same = before.payer_id == payerId && before.amount == bill.amount && before.what == bill.what &&
                    before.comment == bill.comment.orEmpty() && before.timestamp == bill.timestamp &&
                    before.category_id == bill.categoryId && owersBefore == owerIds
                if (!same) changed += notice
                db.billQueries.updateFromRemote(
                    payerId, bill.amount, bill.what, bill.comment.orEmpty(), bill.timestamp,
                    bill.categoryId, bill.paymentModeId, bill.repeat ?: "n",
                    bill.repeatFreq(), bill.repeatUntil(), bill.repeatAllActive == 1, local.id,
                )
                db.billQueries.deleteOwers(local.id)
                local.id
            }
            for (owerId in owerIds) db.billQueries.insertOwer(billId, owerId)
        }

        // Bills that no longer exist on the server were deleted there. If they were changed here
        // meanwhile, the change wins and the bill is created again.
        val existing = response.allBillIds.toSet()
        for ((remoteId, local) in localBills) {
            if (remoteId in existing) continue
            when (local.sync_state) {
                SyncState.EDITED -> db.billQueries.markAdded(local.id)
                // Deleted here too and not uploaded yet: nothing to tell.
                SyncState.DELETED -> db.billQueries.deleteById(local.id)
                else -> {
                    notice(local.id)?.let(deleted::add)
                    db.billQueries.deleteById(local.id)
                }
            }
        }
        return BillChanges(added, changed, deleted)
    }

    private fun BillDto.repeatFreq(): Long = (repeatFreq ?: 1).coerceAtLeast(1).toLong()

    private fun BillDto.repeatUntil(): String? = repeatUntil?.takeIf { it.isNotBlank() }
}
