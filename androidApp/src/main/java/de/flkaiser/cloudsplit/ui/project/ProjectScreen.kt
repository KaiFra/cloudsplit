package de.flkaiser.cloudsplit.ui.project

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.runtime.rememberCoroutineScope
import android.net.Uri
import androidx.compose.runtime.produceState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.Logout
import androidx.compose.material.icons.automirrored.outlined.ReceiptLong
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.Handshake
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Repeat
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.SearchOff
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.TaskAlt
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import de.flkaiser.cloudsplit.R
import de.flkaiser.cloudsplit.data.BillFilter
import de.flkaiser.cloudsplit.data.BillItem
import de.flkaiser.cloudsplit.data.DeletedBill
import de.flkaiser.cloudsplit.data.MemberBalance
import de.flkaiser.cloudsplit.data.ProjectBalances
import de.flkaiser.cloudsplit.data.ProjectDetails
import de.flkaiser.cloudsplit.data.ProjectStatistics
import de.flkaiser.cloudsplit.ui.common.Avatar
import de.flkaiser.cloudsplit.ui.common.LocalAvatarSource
import de.flkaiser.cloudsplit.nextcloud.AvatarSource
import de.flkaiser.cloudsplit.ui.common.Format
import de.flkaiser.cloudsplit.ui.common.appContainer
import de.flkaiser.cloudsplit.ui.common.errorMessage
import de.flkaiser.cloudsplit.ui.extras.Extra
import de.flkaiser.cloudsplit.ui.extras.ExtrasSheet
import de.flkaiser.cloudsplit.widget.AppShortcuts
import kotlinx.coroutines.flow.drop

@Composable
fun ProjectScreen(
    projectId: Long,
    onBack: () -> Unit,
    onAddBill: () -> Unit,
    onOpenBill: (billId: Long) -> Unit,
    onOpenTrash: () -> Unit,
    onOpenMembers: () -> Unit,
    /** A bill just deleted in the editor, to offer undoing it. */
    deletedBill: DeletedBill?,
    onDeletedBillShown: () -> Unit,
) {
    val container = appContainer()
    val viewModel = viewModel(key = "project-$projectId") { ProjectViewModel(projectId, container.repository) }
    val project by viewModel.project.collectAsStateWithLifecycle()
    val bills by viewModel.bills.collectAsStateWithLifecycle()
    val balances by viewModel.balances.collectAsStateWithLifecycle()
    val statistics by viewModel.statistics.collectAsStateWithLifecycle()
    val sync by viewModel.sync.collectAsStateWithLifecycle()
    val billFilter by viewModel.billFilter.collectAsStateWithLifecycle()
    val statsPeriod by viewModel.statsPeriod.collectAsStateWithLifecycle()
    val extras by container.extrasSettings.shown.collectAsStateWithLifecycle()
    // Without the period chips there'd be no way back to all bills.
    val periodShown = Extra.StatisticsCharts in extras
    LaunchedEffect(periodShown) { if (!periodShown) viewModel.setStatsPeriod(StatsPeriod.All) }

    val snackbarHostState = remember { SnackbarHostState() }
    var selectedTab by rememberSaveable { mutableIntStateOf(0) }
    var confirmLeave by remember { mutableStateOf(false) }
    var settling by rememberSaveable { mutableStateOf(false) }
    var sharing by rememberSaveable { mutableStateOf(false) }
    var managing by rememberSaveable { mutableStateOf(false) }
    var choosingOwn by rememberSaveable { mutableStateOf(false) }
    var choosingExtras by rememberSaveable { mutableStateOf(false) }
    val currency = project?.currencyName.orEmpty()

    val context = LocalContext.current
    LaunchedEffect(sync.left) {
        if (sync.left) {
            AppShortcuts.projectLeft(context, projectId)
            onBack()
        }
    }
    // Offers the project as a launcher shortcut; updated when its name or access changes.
    val shortcutName = project?.name
    val shortcutCanEdit = project?.canEdit == true
    LaunchedEffect(shortcutName, shortcutCanEdit) {
        if (shortcutName != null && !sync.left) AppShortcuts.projectOpened(context, projectId, shortcutName, shortcutCanEdit)
    }

    val error = sync.error
    val errorText = error?.let { errorMessage(it) }
    LaunchedEffect(error) {
        if (errorText != null) {
            snackbarHostState.showSnackbar(errorText, withDismissAction = true)
            viewModel.dismissError()
        }
    }

    val deletedText = stringResource(R.string.bill_deleted)
    val undoText = stringResource(R.string.action_undo)
    LaunchedEffect(deletedBill) {
        if (deletedBill == null) return@LaunchedEffect
        val result = snackbarHostState.showSnackbar(
            deletedText, actionLabel = undoText, withDismissAction = true, duration = SnackbarDuration.Long,
        )
        if (result == SnackbarResult.ActionPerformed) viewModel.undoDelete(deletedBill)
        // Cleared only now: clearing changes the key, which would cancel the snackbar.
        onDeletedBillShown()
    }

    val scope = rememberCoroutineScope()
    val exportFailedText = stringResource(R.string.export_failed)
    var exportedFile by remember { mutableStateOf<Uri?>(null) }
    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val ok = try {
                val csv = container.repository.exportCsv(projectId)
                withContext(Dispatchers.IO) {
                    // "wt" truncates when an existing file is overwritten.
                    context.contentResolver.openOutputStream(uri, "wt")?.use { it.write(csv.toByteArray(Charsets.UTF_8)) }
                        ?: throw java.io.IOException("Can't write $uri")
                }
                true
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                false
            }
            if (ok) exportedFile = uri else snackbarHostState.showSnackbar(exportFailedText)
        }
    }
    exportedFile?.let { uri ->
        ExportDoneDialog(
            onOpenFolder = { exportedFile = null; ExportedFile.openFolder(context, uri) },
            onShare = { exportedFile = null; ExportedFile.share(context, uri) },
            onDismiss = { exportedFile = null },
        )
    }

    CompositionLocalProvider(LocalAvatarSource provides project?.let { AvatarSource(it.serverUrl, it.accountName) }) {
        ProjectContent(
            project = project,
            bills = bills,
            balances = balances,
            statistics = statistics,
            refreshing = sync.refreshing,
            selectedTab = selectedTab,
            onSelectTab = { selectedTab = it },
            snackbarHostState = snackbarHostState,
            onBack = onBack,
            onRefresh = viewModel::refresh,
            onAddBill = onAddBill,
            onOpenBill = onOpenBill,
            onSettle = { settling = true },
            onShare = { sharing = true },
            onLeave = { confirmLeave = true },
            onOpenTrash = onOpenTrash,
            onOpenMembers = onOpenMembers,
            onExportCsv = { exportLauncher.launch(csvFileName(project?.name)) },
            billFilter = billFilter,
            onBillFilterChange = viewModel::setBillFilter,
            extras = extras,
            statsPeriod = statsPeriod,
            onStatsPeriodChange = viewModel::setStatsPeriod,
            onManage = { managing = true },
            onChooseOwn = { choosingOwn = true },
            onChooseExtras = { choosingExtras = true },
        )

        val currentProject = project
        if (managing && currentProject != null) {
            ManageProjectSheet(
                project = currentProject,
                onRename = viewModel::rename,
                onSetArchived = viewModel::setArchived,
                onDelete = viewModel::deleteForEveryone,
                onDismiss = { managing = false },
            )
        }
        if (choosingOwn) {
            OwnMemberDialog(
                members = balances?.members.orEmpty().filter { it.activated },
                ownMemberId = project?.ownMemberId,
                onChoose = { choosingOwn = false; viewModel.setOwnMember(it) },
                onDismiss = { choosingOwn = false },
            )
        }
        if (choosingExtras) {
            ExtrasSheet(
                title = R.string.extras_title,
                extras = Extra.PROJECT,
                shown = extras,
                onShownChange = container.extrasSettings::setShown,
                onDismiss = { choosingExtras = false },
            )
        }

        val currentBalances = balances
        if (settling && currentBalances != null) {
            val settlementWhat = stringResource(R.string.settle_bill_what)
            SettleSheet(
                projectName = project?.name.orEmpty(),
                balances = currentBalances,
                currency = currency,
                canRecord = project?.canEdit == true,
                onRecord = { viewModel.recordSettlement(it, settlementWhat) },
                onDismiss = { settling = false },
            )
        }

        val shareLink = project?.shareLink
        if (sharing && shareLink != null) {
            ShareProjectSheet(project?.name.orEmpty(), shareLink, onDismiss = { sharing = false })
        }

        if (confirmLeave) {
            AlertDialog(
                onDismissRequest = { confirmLeave = false },
                icon = { Icon(Icons.AutoMirrored.Outlined.Logout, contentDescription = null) },
                title = { Text(stringResource(R.string.leave_title)) },
                text = { Text(stringResource(R.string.leave_text)) },
                confirmButton = {
                    TextButton(onClick = { confirmLeave = false; viewModel.leave() }) {
                        Text(stringResource(R.string.action_leave))
                    }
                },
                dismissButton = {
                    TextButton(onClick = { confirmLeave = false }) { Text(stringResource(R.string.action_cancel)) }
                },
            )
        }
    }
}

/** e.g. "Ski trip 2027.csv"; characters that file systems refuse become "_". */
private fun csvFileName(projectName: String?): String =
    (projectName?.replace(Regex("[\\\\/:*?\"<>|]"), "_")?.trim()?.ifEmpty { null } ?: "cloudsplit") + ".csv"

/** The project screen without its view model, also used for the README screenshots. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ProjectContent(
    project: ProjectDetails?,
    bills: List<BillItem>?,
    balances: ProjectBalances?,
    statistics: ProjectStatistics?,
    refreshing: Boolean,
    selectedTab: Int,
    onSelectTab: (Int) -> Unit,
    snackbarHostState: SnackbarHostState,
    onBack: () -> Unit,
    onRefresh: () -> Unit,
    onAddBill: () -> Unit,
    onOpenBill: (billId: Long) -> Unit,
    onSettle: () -> Unit,
    onShare: () -> Unit,
    onLeave: () -> Unit,
    onOpenTrash: () -> Unit = {},
    onOpenMembers: () -> Unit = {},
    onExportCsv: () -> Unit = {},
    billFilter: BillFilter? = null,
    onBillFilterChange: (BillFilter?) -> Unit = {},
    extras: Set<Extra> = emptySet(),
    statsPeriod: StatsPeriod = StatsPeriod.All,
    onStatsPeriodChange: (StatsPeriod) -> Unit = {},
    onManage: () -> Unit = {},
    onChooseOwn: () -> Unit = {},
    onChooseExtras: () -> Unit = {},
) {
    var menuOpen by remember { mutableStateOf(false) }
    BackHandler(enabled = selectedTab == 0 && billFilter != null) { onBillFilterChange(null) }
    val currency = project?.currencyName.orEmpty()
    Scaffold(
        topBar = {
            Column {
                TopAppBar(
                    title = {
                        Column {
                            Text(project?.name.orEmpty(), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            project?.lastSyncedAt?.let {
                                // Ticks so "synced 5 minutes ago" stays true while the screen is open.
                                val now by produceState(System.currentTimeMillis()) {
                                    while (true) {
                                        delay(30_000)
                                        value = System.currentTimeMillis()
                                    }
                                }
                                val synced = if (now - it < 60_000) stringResource(R.string.project_synced_now)
                                else stringResource(R.string.project_synced, Format.relativeTime(it, now))
                                Text(
                                    if (project?.archived == true) stringResource(R.string.project_archived) + " · " + synced else synced,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    },
                    navigationIcon = {
                        IconButton(onClick = onBack) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.action_back))
                        }
                    },
                    actions = {
                        if (selectedTab == 0 && billFilter == null && !bills.isNullOrEmpty()) {
                            IconButton(onClick = { onBillFilterChange(BillFilter()) }) {
                                Icon(Icons.Outlined.Search, stringResource(R.string.action_search_bills))
                            }
                        }
                        IconButton(onClick = { menuOpen = true }) {
                            Icon(Icons.Filled.MoreVert, stringResource(R.string.action_more))
                        }
                        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.action_refresh)) },
                                leadingIcon = { Icon(Icons.Outlined.Refresh, contentDescription = null) },
                                onClick = { menuOpen = false; onRefresh() },
                            )
                            if (project?.shareLink != null) {
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.action_share_project)) },
                                    leadingIcon = { Icon(Icons.Outlined.Share, contentDescription = null) },
                                    onClick = { menuOpen = false; onShare() },
                                )
                            }
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.action_members)) },
                                leadingIcon = { Icon(Icons.Outlined.Groups, contentDescription = null) },
                                onClick = { menuOpen = false; onOpenMembers() },
                            )
                            if (Extra.OwnBalance in extras && balances?.members?.isNotEmpty() == true) {
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.action_own_member)) },
                                    leadingIcon = { Icon(Icons.Outlined.Person, contentDescription = null) },
                                    onClick = { menuOpen = false; onChooseOwn() },
                                )
                            }
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.action_export_csv)) },
                                leadingIcon = { Icon(Icons.Outlined.FileDownload, contentDescription = null) },
                                onClick = { menuOpen = false; onExportCsv() },
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.action_trash)) },
                                leadingIcon = { Icon(Icons.Outlined.Delete, contentDescription = null) },
                                onClick = { menuOpen = false; onOpenTrash() },
                            )
                            // An archived project can always be taken out of the archive again.
                            if (project != null && (Extra.ManageProjects in extras || project.archived)) {
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.action_manage_project)) },
                                    leadingIcon = { Icon(Icons.Outlined.Edit, contentDescription = null) },
                                    onClick = { menuOpen = false; onManage() },
                                )
                            }
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.action_choose_extras)) },
                                leadingIcon = { Icon(Icons.Outlined.Tune, contentDescription = null) },
                                onClick = { menuOpen = false; onChooseExtras() },
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.action_leave_project)) },
                                leadingIcon = { Icon(Icons.AutoMirrored.Outlined.Logout, contentDescription = null) },
                                onClick = { menuOpen = false; onLeave() },
                            )
                        }
                    },
                )
                PrimaryTabRow(selectedTabIndex = selectedTab) {
                    Tab(
                        selected = selectedTab == 0,
                        onClick = { onSelectTab(0) },
                        text = { Text(stringResource(R.string.tab_bills)) },
                    )
                    Tab(
                        selected = selectedTab == 1,
                        onClick = { onSelectTab(1) },
                        text = { Text(stringResource(R.string.tab_balances)) },
                    )
                    Tab(
                        selected = selectedTab == 2,
                        onClick = { onSelectTab(2) },
                        text = { Text(stringResource(R.string.tab_statistics)) },
                    )
                }
            }
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
        floatingActionButton = {
            if (selectedTab == 0 && project?.canEdit == true) {
                ExtendedFloatingActionButton(
                    onClick = onAddBill,
                    icon = { Icon(Icons.Filled.Add, contentDescription = null) },
                    text = { Text(stringResource(R.string.action_add_bill)) },
                )
            }
            if (selectedTab == 1 && balances?.members?.isNotEmpty() == true) {
                ExtendedFloatingActionButton(
                    onClick = onSettle,
                    icon = { Icon(Icons.Outlined.Handshake, contentDescription = null) },
                    text = { Text(stringResource(R.string.action_settle)) },
                )
            }
        },
    ) { padding ->
        PullToRefreshBox(
            isRefreshing = refreshing,
            onRefresh = onRefresh,
            modifier = Modifier.fillMaxSize().padding(padding),
        ) {
            when (selectedTab) {
                0 -> BillsTab(bills, billFilter, onBillFilterChange, currency, onOpenBill.takeIf { project?.canEdit == true })
                1 -> BalancesTab(balances, currency, Extra.OwnBalance in extras, project?.ownMemberId, onChooseOwn)
                else -> StatisticsTab(
                    statistics, currency, Extra.StatisticsCharts in extras, statsPeriod, onStatsPeriodChange,
                )
            }
        }
    }
}

@Composable
private fun BillsTab(
    bills: List<BillItem>?,
    filter: BillFilter?,
    onFilterChange: (BillFilter?) -> Unit,
    currency: String,
    onOpenBill: ((Long) -> Unit)?,
) {
    when {
        bills == null -> Unit
        bills.isEmpty() -> EmptyState(Icons.AutoMirrored.Outlined.ReceiptLong, stringResource(R.string.bills_empty))
        else -> Column(Modifier.fillMaxSize()) {
            val shown = remember(bills, filter) { filter?.apply(bills) ?: bills }
            if (filter != null) BillFilterBar(bills, shown, filter, currency, onFilterChange)
            Box(Modifier.weight(1f)) {
                if (shown.isEmpty()) {
                    EmptyState(Icons.Outlined.SearchOff, stringResource(R.string.bills_no_match))
                } else {
                    BillList(shown, filter, currency, onOpenBill)
                }
            }
        }
    }
}

@Composable
private fun BillList(bills: List<BillItem>, filter: BillFilter?, currency: String, onOpenBill: ((Long) -> Unit)?) {
    val listState = rememberLazyListState()
    // Keyed lists stay on the previous first item, which would hide a bill added at the top.
    val firstId = bills.first().id
    LaunchedEffect(firstId) {
        if (listState.firstVisibleItemIndex <= 1) listState.animateScrollToItem(0)
    }
    // A changed search starts at the top; drop(1) keeps the position when coming back from a bill.
    val currentFilter by rememberUpdatedState(filter)
    LaunchedEffect(listState) {
        snapshotFlow { currentFilter }.drop(1).collect { listState.scrollToItem(0) }
    }
    // Bottom padding keeps the last bill clear of the FAB.
    LazyColumn(Modifier.fillMaxSize(), listState, PaddingValues(top = 8.dp, bottom = 96.dp)) {
        items(bills, key = { it.id }) { bill -> BillRow(bill, currency, onOpenBill) }
    }
}

@Composable
private fun BillRow(bill: BillItem, currency: String, onOpen: ((Long) -> Unit)?) {
    ListItem(
        modifier = if (onOpen != null) Modifier.clickable { onOpen(bill.id) } else Modifier,
        leadingContent = { PayerAvatar(bill) },
        headlineContent = { Text(bill.what, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        supportingContent = {
            Text(
                stringResource(R.string.bill_paid_by, bill.payerName, Format.date(bill.timestamp)) + " · " +
                    pluralStringResource(R.plurals.bill_owers, bill.owerCount.toInt(), bill.owerCount),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
        trailingContent = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                if (bill.repeats) {
                    Icon(
                        Icons.Outlined.Repeat,
                        stringResource(R.string.bill_repeats),
                        Modifier.size(16.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (bill.pending) {
                    Icon(
                        Icons.Outlined.CloudOff,
                        stringResource(R.string.bill_not_synced),
                        Modifier.size(16.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Text(Format.money(bill.amount, currency), style = MaterialTheme.typography.titleSmall)
            }
        },
    )
}

/** Who paid, with the category as a small badge. */
@Composable
private fun PayerAvatar(bill: BillItem) {
    Box {
        Avatar(bill.payerName, bill.payerColor, userId = bill.payerUserId)
        val icon = bill.categoryIcon?.takeIf { it.isNotBlank() }
        if (icon != null) {
            Box(
                Modifier
                    .align(Alignment.BottomEnd)
                    .offset(x = 4.dp, y = 4.dp)
                    .size(22.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surface)
                    .padding(2.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.secondaryContainer),
                contentAlignment = Alignment.Center,
            ) {
                Text(icon, fontSize = 11.sp)
            }
        }
    }
}

@Composable
private fun BalancesTab(
    balances: ProjectBalances?,
    currency: String,
    showOwn: Boolean,
    ownMemberId: Long?,
    onChooseOwn: () -> Unit,
) {
    if (balances == null) return
    if (balances.members.isEmpty()) {
        EmptyState(Icons.Outlined.TaskAlt, stringResource(R.string.balances_no_members))
        return
    }
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            // Bottom padding keeps the last member clear of the FAB.
            .padding(top = 8.dp, bottom = 96.dp),
    ) {
        if (showOwn && balances.members.none { it.memberId == ownMemberId }) {
            ListItem(
                modifier = Modifier.clickable(onClick = onChooseOwn),
                leadingContent = { Icon(Icons.Outlined.Person, null, tint = MaterialTheme.colorScheme.primary) },
                headlineContent = { Text(stringResource(R.string.own_member_title)) },
                supportingContent = { Text(stringResource(R.string.own_member_text)) },
            )
        }
        SectionTitle(stringResource(R.string.balances_title))
        balances.members.forEach { BalanceRow(it, currency, isOwn = showOwn && it.memberId == ownMemberId) }
    }
}

@Composable
private fun BalanceRow(member: MemberBalance, currency: String, isOwn: Boolean) {
    val color = when {
        member.balanceCents > 0 -> MaterialTheme.colorScheme.primary
        member.balanceCents < 0 -> MaterialTheme.colorScheme.error
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    ListItem(
        leadingContent = { Avatar(member.name, member.color, userId = member.userId) },
        headlineContent = {
            Text(if (isOwn) stringResource(R.string.own_member_name, member.name) else member.name)
        },
        supportingContent = {
            Text(
                stringResource(
                    when {
                        member.balanceCents > 0 -> R.string.balance_gets_back
                        member.balanceCents < 0 -> R.string.balance_owes
                        else -> R.string.balance_even
                    }
                ) + if (!member.activated) " · " + stringResource(R.string.member_deactivated) else ""
            )
        },
        trailingContent = {
            Text(
                (if (member.balanceCents > 0) "+" else "") + Format.cents(member.balanceCents, currency),
                style = MaterialTheme.typography.titleSmall,
                color = color,
            )
        },
    )
}

@Composable
internal fun SectionTitle(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
    )
}

/** Scrollable so pull-to-refresh also works on empty screens. */
@Composable
internal fun EmptyState(icon: ImageVector, text: String) {
    Box(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        Column(
            Modifier.fillMaxWidth().padding(top = 96.dp, start = 32.dp, end = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Icon(icon, contentDescription = null, Modifier.size(56.dp), tint = MaterialTheme.colorScheme.primary)
            Text(text, textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
