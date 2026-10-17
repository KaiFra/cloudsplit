package de.flkaiser.cloudsplit.ui.projects

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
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
import de.flkaiser.cloudsplit.data.ProjectSummary
import de.flkaiser.cloudsplit.ui.common.Avatar
import de.flkaiser.cloudsplit.ui.common.Format
import de.flkaiser.cloudsplit.ui.common.appContainer
import de.flkaiser.cloudsplit.ui.theme.CloudsplitTheme

@Composable
fun ProjectsScreen(onJoinProject: () -> Unit, onOpenProject: (Long) -> Unit) {
    val container = appContainer()
    val viewModel = viewModel { ProjectsViewModel(container.repository) }
    val projects by viewModel.projects.collectAsStateWithLifecycle()
    ProjectsContent(projects, onJoinProject, onOpenProject)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ProjectsContent(
    projects: List<ProjectSummary>?,
    onJoinProject: () -> Unit,
    onOpenProject: (Long) -> Unit,
) {
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            LargeTopAppBar(
                title = { Text(stringResource(R.string.projects_title)) },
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
                items(projects, key = { it.id }) { project ->
                    ProjectCard(project, onClick = { onOpenProject(project.id) })
                }
            }
        }
    }
}

@Composable
private fun ProjectCard(project: ProjectSummary, onClick: () -> Unit) {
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
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        Format.money(project.totalSpent, project.currencyName),
                        style = MaterialTheme.typography.titleSmall,
                    )
                    Text(
                        stringResource(R.string.project_total_spent),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            },
        )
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
                ProjectSummary(1, "Holiday in Italy", "€", null, 4, 23, 1234.5),
                ProjectSummary(2, "Flat", "EUR", null, 3, 120, 5480.0),
            ),
            onJoinProject = {},
            onOpenProject = {},
        )
    }
}
