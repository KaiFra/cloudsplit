package de.flkaiser.cloudsplit.ui.projects

import de.flkaiser.cloudsplit.testing.FakeNextcloud
import de.flkaiser.cloudsplit.testing.MainDispatcherRule
import de.flkaiser.cloudsplit.testing.collected
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test

class ProjectsViewModelTest {

    @get:Rule
    val main = MainDispatcherRule()

    private val cloud = FakeNextcloud(main.dispatcher)

    @Test
    fun listsProjectsAsTheyAreJoinedAndLeft() = runTest {
        val viewModel = ProjectsViewModel(cloud.repository)
        assertNull("Loading until someone looks", viewModel.projects.value)
        collected(viewModel.projects)
        assertEquals(emptyList<Any>(), viewModel.projects.value)

        val id = cloud.joinByLink()
        val project = viewModel.projects.value!!.single()
        assertEquals("Trip", project.name)
        assertEquals("Carol is deactivated", 2L, project.memberCount)

        cloud.repository.leave(id)
        assertEquals(emptyList<Any>(), viewModel.projects.value)
    }
}
