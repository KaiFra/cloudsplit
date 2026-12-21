package de.flkaiser.cloudsplit.ui.projects

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.TaskAlt
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import de.flkaiser.cloudsplit.R
import de.flkaiser.cloudsplit.data.NamedTransfer
import de.flkaiser.cloudsplit.data.ProjectSummary
import de.flkaiser.cloudsplit.ui.common.Avatar
import de.flkaiser.cloudsplit.ui.common.Format
import de.flkaiser.cloudsplit.ui.common.appContainer
import de.flkaiser.cloudsplit.ui.extras.Extra
import de.flkaiser.cloudsplit.ui.theme.CloudsplitTheme
import kotlin.math.abs

@Composable
fun ProjectsScreen(
    onJoinProject: () -> Unit,
    onOpenProject: (Long) -> Unit,
    onSettings: () -> Unit,
    onAbout: () -> Unit,
) {
    val container = appContainer()
    val viewModel = viewModel { ProjectsViewModel(container.repository) }
    val projects by viewModel.projects.collectAsStateWithLifecycle()
    val extras by container.extrasSettings.shown.collectAsStateWithLifecycle()
    ProjectsContent(
        projects, onJoinProject, onOpenProject, onSettings, onAbout, showOwnBalance = Extra.OwnBalance in extras,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ProjectsContent(
    projects: List<ProjectSummary>?,
    onJoinProject: () -> Unit,
    onOpenProject: (Long) -> Unit,
    onSettings: () -> Unit,
    onAbout: () -> Unit,
    /** The user's own balance instead of all payments, in projects where they chose their member. */
    showOwnBalance: Boolean = false,
) {
    var archiveOpen by rememberSaveable { mutableStateOf(false) }
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            LargeTopAppBar(
                title = { Text(stringResource(R.string.projects_title)) },
                actions = {
                    IconButton(onClick = onSettings) {
                        Icon(Icons.Outlined.Settings, stringResource(R.string.action_settings))
                    }
                    IconButton(onClick = onAbout) {
                        Icon(Icons.Outlined.Info, stringResource(R.string.action_about))
                    }
                },
                scrollBehavior = scrollBehavior,
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = onJoinProject,
                icon = { Icon(Icons.Filled.Add, contentDescription = null) },
                text = { Text(stringResource(R.string.action_join_project)) },
            )
        },
    ) { padding ->
        when {
            projects == null -> Unit
            projects.isEmpty() -> EmptyProjects(Modifier.padding(padding))
            else -> LazyColumn(
                contentPadding = PaddingValues(
                    start = 16.dp, end = 16.dp,
                    top = padding.calculateTopPadding() + 8.dp,
                    // Keep the last card clear of the FAB.
                    bottom = padding.calculateBottomPadding() + 96.dp,
                ),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                val (archived, active) = projects.partition { it.archived }
                items(active, key = { it.id }) { project ->
                    ProjectCard(project, showOwnBalance, onClick = { onOpenProject(project.id) })
                }
                if (archived.isNotEmpty()) {
                    item(key = "archive") { ArchiveHeader(archived.size, archiveOpen) { archiveOpen = !archiveOpen } }
                    if (archiveOpen) {
                        items(archived, key = { it.id }) { project ->
                            ProjectCard(project, showOwnBalance, onClick = { onOpenProject(project.id) })
                        }
                    }
                }
            }
        }
    }
}

/** Opens and closes the list of archived projects. */
@Composable
private fun ArchiveHeader(count: Int, open: Boolean, onToggle: () -> Unit) {
    TextButton(onClick = onToggle) {
        Icon(Icons.Outlined.Inventory2, contentDescription = null, Modifier.size(18.dp))
        Text(stringResource(R.string.projects_archived, count), Modifier.padding(horizontal = 8.dp))
        Icon(
            if (open) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
            stringResource(if (open) R.string.action_collapse else R.string.action_expand),
            Modifier.size(18.dp),
        )
    }
}

@Composable
private fun ProjectCard(project: ProjectSummary, showOwnBalance: Boolean, onClick: () -> Unit) {
    ElevatedCard(onClick = onClick, modifier = Modifier.fillMaxWidth()) {
        ListItem(
            colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
            leadingContent = { Avatar(project.name, colorHex = null) },
            headlineContent = { Text(project.name, style = MaterialTheme.typography.titleMedium) },
            supportingContent = {
                Text(
                    pluralStringResource(R.plurals.project_members, project.memberCount.toInt(), project.memberCount) +
                        " · " +
                        pluralStringResource(R.plurals.project_bills, project.billCount.toInt(), project.billCount)
                )
            },
            trailingContent = {
                val own = project.own?.takeIf { showOwnBalance }
                if (own != null) OwnBalanceSummary(own.balanceCents, project.currencyName) else BalanceSummary(project)
            },
        )
    }
}

/** What the user gets back or owes. */
@Composable
private fun OwnBalanceSummary(cents: Long, currency: String) {
    Column(horizontalAlignment = Alignment.End) {
        if (cents != 0L) {
            Text(
                Format.cents(abs(cents), currency),
                style = MaterialTheme.typography.titleSmall,
                color = if (cents > 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
            )
        }
        Text(
            stringResource(
                when {
                    cents > 0 -> R.string.own_get_back_label
                    cents < 0 -> R.string.own_owe_label
                    else -> R.string.own_settled
                },
            ),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** Who owes whom at a glance: the payment itself if one settles the project, else how many. */
@Composable
private fun BalanceSummary(project: ProjectSummary) {
    val settlement = project.settlement
    val label = MaterialTheme.typography.labelSmall
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Column(horizontalAlignment = Alignment.End) {
        when (settlement.size) {
            0 -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Icon(Icons.Outlined.TaskAlt, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.primary)
                Text(stringResource(R.string.project_settled), style = label, color = muted)
            }
            1 -> {
                val transfer = settlement.single()
                Text(Format.cents(transfer.amountCents, project.currencyName), style = MaterialTheme.typography.titleSmall)
                Text(stringResource(R.string.project_owes, transfer.fromName, transfer.toName), style = label, color = muted)
            }
            else -> Text(
                pluralStringResource(R.plurals.project_open_payments, settlement.size, settlement.size),
                style = label,
                color = muted,
            )
        }
    }
}

@Composable
private fun EmptyProjects(modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(
            Icons.Outlined.Groups,
            contentDescription = null,
            modifier = Modifier.size(72.dp),
            tint = MaterialTheme.colorScheme.primary,
        )
        Text(stringResource(R.string.projects_empty_title), style = MaterialTheme.typography.headlineSmall)
        Text(
            stringResource(R.string.projects_empty_text),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

@Preview
@Composable
private fun ProjectsPreview() {
    CloudsplitTheme(dynamicColor = false) {
        ProjectsContent(
            projects = listOf(
                ProjectSummary(1, "Holiday in Italy", "€", null, 4, 23, listOf(NamedTransfer("Anna", "Ben", 4210))),
                ProjectSummary(2, "Flat", "EUR", null, 3, 120, emptyList()),
            ),
            onJoinProject = {},
            onOpenProject = {},
            onSettings = {},
            onAbout = {},
        )
    }
}
