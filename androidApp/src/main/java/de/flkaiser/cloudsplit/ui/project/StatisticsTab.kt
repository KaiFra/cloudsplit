package de.flkaiser.cloudsplit.ui.project

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import de.flkaiser.cloudsplit.R
import de.flkaiser.cloudsplit.data.ProjectStatistics
import de.flkaiser.cloudsplit.ui.common.Avatar
import de.flkaiser.cloudsplit.ui.common.Format
import java.time.YearMonth
import java.time.format.DateTimeFormatter

@Composable
fun StatisticsTab(stats: ProjectStatistics?, currency: String) {
    if (stats == null) return
    if (stats.billCount == 0) {
        EmptyState(Icons.Outlined.BarChart, stringResource(R.string.stats_empty))
        return
    }
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(top = 8.dp, bottom = 24.dp),
    ) {
        Column(Modifier.fillMaxWidth().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(Format.cents(stats.totalCents, currency), style = MaterialTheme.typography.headlineMedium)
            Text(
                pluralStringResource(R.plurals.stats_total, stats.billCount, stats.billCount),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        SectionTitle(stringResource(R.string.stats_members))
        val maxSpent = stats.members.maxOf { it.spentCents }
        stats.members.forEach { member ->
            ListItem(
                leadingContent = { Avatar(member.name, member.color, userId = member.userId) },
                headlineContent = { Text(member.name) },
                supportingContent = {
                    Column {
                        Text(stringResource(R.string.stats_member_paid, Format.cents(member.paidCents, currency)))
                        ShareBar(fraction(member.spentCents, maxSpent))
                    }
                },
                trailingContent = { Amount(member.spentCents, currency) },
            )
        }

        SectionTitle(stringResource(R.string.stats_categories))
        val maxCategory = stats.categories.maxOf { it.totalCents }
        stats.categories.forEach { category ->
            val name = category.name ?: stringResource(R.string.bill_category_none)
            ListItem(
                leadingContent = { Avatar(name, category.color, emoji = category.icon?.takeIf { it.isNotBlank() }) },
                headlineContent = { Text(name) },
                supportingContent = { ShareBar(fraction(category.totalCents, maxCategory)) },
                trailingContent = { Amount(category.totalCents, currency, "${percent(category.totalCents, stats.totalCents)} %") },
            )
        }

        SectionTitle(stringResource(R.string.stats_months))
        val maxMonth = stats.months.maxOf { it.totalCents }
        val monthFormat = DateTimeFormatter.ofPattern("LLLL yyyy")
        stats.months.forEach { month ->
            ListItem(
                headlineContent = { Text(YearMonth.of(month.month / 100, month.month % 100).format(monthFormat)) },
                supportingContent = { ShareBar(fraction(month.totalCents, maxMonth)) },
                trailingContent = { Amount(month.totalCents, currency) },
            )
        }
    }
}

private fun fraction(value: Long, max: Long): Float = if (max <= 0) 0f else value.toFloat() / max

private fun percent(value: Long, total: Long): Long = if (total <= 0) 0 else Math.round(value * 100.0 / total)

/** Same minimum width in every row, so the bars line up. */
@Composable
private fun Amount(cents: Long, currency: String, detail: String? = null) {
    Column(Modifier.widthIn(min = 96.dp), horizontalAlignment = Alignment.End) {
        Text(Format.cents(cents, currency), style = MaterialTheme.typography.titleSmall)
        if (detail != null) {
            Text(detail, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun ShareBar(fraction: Float) {
    Box(
        Modifier
            .padding(top = 6.dp)
            .fillMaxWidth()
            .height(6.dp)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.surfaceContainerHighest),
    ) {
        Box(
            Modifier
                .fillMaxHeight()
                .fillMaxWidth(fraction.coerceIn(0f, 1f))
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primary),
        )
    }
}
