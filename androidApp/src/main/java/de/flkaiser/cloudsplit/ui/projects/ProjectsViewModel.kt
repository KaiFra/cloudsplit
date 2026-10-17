package de.flkaiser.cloudsplit.ui.projects

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import de.flkaiser.cloudsplit.data.ProjectRepository
import de.flkaiser.cloudsplit.data.ProjectSummary
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn

class ProjectsViewModel(repository: ProjectRepository) : ViewModel() {
    /** Null while loading. */
    val projects: StateFlow<List<ProjectSummary>?> = repository.observeProjects()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
}
