package de.flkaiser.cloudsplit.widget

import android.content.Context
import android.content.Intent
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.LocalContext
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.appWidgetBackground
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.lazy.LazyColumn
import androidx.glance.appwidget.lazy.items
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.updateAll
import androidx.glance.background
import androidx.glance.layout.Column
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import de.flkaiser.cloudsplit.CloudsplitApplication
import de.flkaiser.cloudsplit.MainActivity
import de.flkaiser.cloudsplit.R
import de.flkaiser.cloudsplit.data.ProjectSummary
import de.flkaiser.cloudsplit.ui.common.Format
import de.flkaiser.cloudsplit.ui.extras.Extra
import kotlinx.coroutines.flow.first

/**
 * Home screen widget with every project that isn't archived and who owes whom, or the user's own
 * balance if they show it; tapping a project opens it.
 */
class BalanceWidget : GlanceAppWidget() {

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val container = (context.applicationContext as CloudsplitApplication).container
        val projects = container.repository.observeProjects().first().filter { !it.archived }
        val showOwn = Extra.OwnBalance in container.extrasSettings.shown.value
        provideContent {
            GlanceTheme { Content(projects, showOwn) }
        }
    }

    @Composable
    private fun Content(projects: List<ProjectSummary>, showOwn: Boolean) {
        val context = LocalContext.current
        Column(
            modifier = GlanceModifier
                .fillMaxSize()
                .appWidgetBackground()
                .cornerRadius(16.dp)
                .background(GlanceTheme.colors.widgetBackground)
                .padding(12.dp),
        ) {
            Text(
                context.getString(R.string.widget_balance_title),
                style = TextStyle(fontWeight = FontWeight.Bold, fontSize = 16.sp, color = GlanceTheme.colors.primary),
                modifier = GlanceModifier.clickable(actionStartActivity(Intent(context, MainActivity::class.java))),
            )
            Spacer(GlanceModifier.height(8.dp))
            if (projects.isEmpty()) {
                Text(
                    context.getString(R.string.projects_empty_title),
                    style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant),
                )
            } else {
                LazyColumn {
                    items(projects, itemId = { it.id }) { project -> ProjectRow(project, showOwn) }
                }
            }
        }
    }

    @Composable
    private fun ProjectRow(project: ProjectSummary, showOwn: Boolean) {
        val context = LocalContext.current
        val open = Intent(context, MainActivity::class.java)
            .putExtra(MainActivity.EXTRA_PROJECT_ID, project.id)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        val own = project.own?.takeIf { showOwn }
        val lines = when {
            own != null -> listOf(
                when {
                    own.balanceCents > 0 ->
                        context.getString(R.string.own_get_back, Format.cents(own.balanceCents, project.currencyName))
                    own.balanceCents < 0 ->
                        context.getString(R.string.own_owe, Format.cents(-own.balanceCents, project.currencyName))
                    else -> context.getString(R.string.own_settled)
                },
            )
            project.settlement.isEmpty() -> listOf(context.getString(R.string.project_settled))
            else -> project.settlement.take(MAX_TRANSFERS).map {
                context.getString(R.string.project_owes, it.fromName, it.toName) + " · " +
                    Format.cents(it.amountCents, project.currencyName)
            } + listOfNotNull(
                (project.settlement.size - MAX_TRANSFERS).takeIf { it > 0 }
                    ?.let { context.getString(R.string.notification_more, it) },
            )
        }
        Column(
            modifier = GlanceModifier
                .fillMaxWidth()
                .padding(vertical = 6.dp)
                .clickable(actionStartActivity(open)),
        ) {
            Text(
                project.name,
                maxLines = 1,
                style = TextStyle(fontWeight = FontWeight.Medium, color = GlanceTheme.colors.onSurface),
            )
            lines.forEach {
                Text(it, maxLines = 1, style = TextStyle(fontSize = 13.sp, color = GlanceTheme.colors.onSurfaceVariant))
            }
        }
    }

    companion object {
        private const val MAX_TRANSFERS = 3

        /** Redraws all balance widgets, e.g. after a sync; does nothing if there are none. */
        suspend fun refresh(context: Context) {
            val manager = GlanceAppWidgetManager(context)
            if (manager.getGlanceIds(BalanceWidget::class.java).isEmpty()) return
            BalanceWidget().updateAll(context)
        }
    }
}

class BalanceWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = BalanceWidget()
}
