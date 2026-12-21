package de.flkaiser.cloudsplit.ui.project

import androidx.annotation.StringRes
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import de.flkaiser.cloudsplit.R
import de.flkaiser.cloudsplit.data.CategoryStatistics
import de.flkaiser.cloudsplit.domain.ChartBucket
import de.flkaiser.cloudsplit.domain.ChartUnit
import de.flkaiser.cloudsplit.domain.SpendingChart
import de.flkaiser.cloudsplit.ui.common.Format
import de.flkaiser.cloudsplit.ui.common.parseColor
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/** Which bills the statistics count: common periods and any range of days. */
@Composable
internal fun StatsPeriodChips(period: StatsPeriod, onChange: (StatsPeriod) -> Unit) {
    var picking by rememberSaveable { mutableStateOf(false) }
    val custom = period as? StatsPeriod.Custom
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        PeriodChip(StatsPeriod.All, R.string.period_all, period, onChange)
        // Second, so a chosen range is in view without scrolling.
        FilterChip(
            selected = custom != null,
            onClick = { picking = true },
            label = {
                // until is exclusive: a second before it is the last day.
                Text(
                    custom?.let { "${Format.date(it.from)} - ${Format.date(it.until - 1)}" }
                        ?: stringResource(R.string.period_custom),
                )
            },
            trailingIcon = { Icon(Icons.Filled.ArrowDropDown, null, Modifier.size(FilterChipDefaults.IconSize)) },
        )
        PeriodChip(StatsPeriod.ThisMonth, R.string.period_this_month, period, onChange)
        PeriodChip(StatsPeriod.LastMonth, R.string.period_last_month, period, onChange)
        PeriodChip(StatsPeriod.ThisYear, R.string.period_this_year, period, onChange)
    }
    if (picking) {
        DateRangeDialog(
            from = custom?.from,
            until = custom?.until,
            onSelect = { from, until ->
                picking = false
                onChange(if (from != null && until != null) StatsPeriod.Custom(from, until) else StatsPeriod.All)
            },
            onDismiss = { picking = false },
        )
    }
}

@Composable
private fun PeriodChip(option: StatsPeriod, @StringRes label: Int, selected: StatsPeriod, onChange: (StatsPeriod) -> Unit) {
    FilterChip(selected = option == selected, onClick = { onChange(option) }, label = { Text(stringResource(label)) })
}

/** Spending over time as columns; tapping one shows its amount, at first the highest is shown. */
@Composable
internal fun SpendingColumns(chart: SpendingChart, currency: String) {
    val highest = remember(chart) { chart.buckets.indices.maxBy { chart.buckets[it].totalCents } }
    var selected by remember(chart) { mutableStateOf(highest) }
    val max = chart.buckets[highest].totalCents.coerceAtLeast(1)
    val bar = MaterialTheme.colorScheme.primary
    val muted = MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
    val axis = MaterialTheme.colorScheme.outlineVariant
    val shown = chart.buckets[selected]
    val description = stringResource(
        R.string.stats_chart_description,
        bucketLabel(chart.buckets.first(), chart.unit),
        bucketLabel(chart.buckets.last(), chart.unit),
        bucketLabel(chart.buckets[highest], chart.unit),
        Format.cents(chart.buckets[highest].totalCents, currency),
    )

    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
        Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(Format.cents(shown.totalCents, currency), style = MaterialTheme.typography.titleMedium)
            Text(
                bucketLabel(shown, chart.unit),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Canvas(
            Modifier
                .fillMaxWidth()
                .padding(top = 12.dp)
                .height(140.dp)
                .semantics { contentDescription = description }
                .pointerInput(chart) {
                    detectTapGestures { offset ->
                        selected = (offset.x / size.width * chart.buckets.size).toInt().coerceIn(chart.buckets.indices)
                    }
                },
        ) {
            val slot = size.width / chart.buckets.size
            val width = (slot - 2.dp.toPx()).coerceIn(1f, 24.dp.toPx())
            val corner = CornerRadius(minOf(4.dp.toPx(), width / 2))
            val line = 1.dp.toPx()
            val plot = size.height - line
            chart.buckets.forEachIndexed { index, bucket ->
                if (bucket.totalCents <= 0) return@forEachIndexed
                val height = (plot * bucket.totalCents / max).coerceAtLeast(2.dp.toPx())
                val left = slot * index + (slot - width) / 2
                val column = Path().apply {
                    addRoundRect(
                        RoundRect(
                            left, plot - height, left + width, plot,
                            topLeftCornerRadius = corner, topRightCornerRadius = corner,
                        ),
                    )
                }
                drawPath(column, if (index == selected) bar else muted)
            }
            drawLine(axis, Offset(0f, size.height - line / 2), Offset(size.width, size.height - line / 2), line)
        }
        Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            // One label in the middle for a single column, else the ends.
            val labels = listOf(chart.buckets.first(), chart.buckets.last()).distinct()
            if (labels.size == 1) Box(Modifier)
            labels.forEach {
                Text(
                    bucketLabel(it, chart.unit),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (labels.size == 1) Box(Modifier)
        }
    }
}

private fun bucketLabel(bucket: ChartBucket, unit: ChartUnit): String {
    val start = LocalDate.of(bucket.start.year, bucket.start.month, bucket.start.day)
    return when (unit) {
        ChartUnit.DAY -> start.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM))
        ChartUnit.MONTH -> start.format(DateTimeFormatter.ofPattern("LLL yyyy"))
        ChartUnit.YEAR -> start.year.toString()
    }
}

/** Categories as a ring, in the order of the list below it, which is its legend. */
@Composable
internal fun CategoryDonut(categories: List<CategoryStatistics>) {
    val parts = categories.filter { it.totalCents > 0 }
    if (parts.size < 2) return
    val total = parts.sumOf { it.totalCents }.toFloat()
    val colors = parts.map { categoryColor(it) }
    val largest = parts.first()
    val name = largest.name ?: stringResource(R.string.bill_category_none)
    val share = "${Math.round(largest.totalCents * 100 / total)} %"
    Box(Modifier.fillMaxWidth().padding(vertical = 8.dp), contentAlignment = Alignment.Center) {
        Box(
            Modifier.size(160.dp).semantics(mergeDescendants = true) {},
            contentAlignment = Alignment.Center,
        ) {
            Canvas(Modifier.fillMaxSize()) {
                val stroke = 20.dp.toPx()
                val diameter = size.minDimension - stroke
                // 2 dp between the parts, as an angle.
                val gap = Math.toDegrees((2.dp.toPx() / (diameter / 2)).toDouble()).toFloat()
                var start = -90f
                parts.forEachIndexed { index, part ->
                    val sweep = part.totalCents / total * 360f
                    drawArc(
                        color = colors[index],
                        startAngle = start + gap / 2,
                        sweepAngle = (sweep - gap).coerceAtLeast(0.5f),
                        useCenter = false,
                        topLeft = Offset(stroke / 2, stroke / 2),
                        size = Size(diameter, diameter),
                        style = Stroke(stroke),
                    )
                    start += sweep
                }
            }
            Column(Modifier.padding(horizontal = 28.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(share, style = MaterialTheme.typography.titleLarge)
                Text(
                    name,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/** The category's color in Cospend, gray for bills without category. */
@Composable
internal fun categoryColor(category: CategoryStatistics): Color =
    parseColor(category.color) ?: MaterialTheme.colorScheme.outline
