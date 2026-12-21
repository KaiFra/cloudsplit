package de.flkaiser.cloudsplit

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.test.junit4.createComposeRule
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.RobolectricDeviceQualifiers
import com.github.takahirom.roborazzi.captureScreenRoboImage
import de.flkaiser.cloudsplit.data.BillEditorData
import de.flkaiser.cloudsplit.data.BillItem
import de.flkaiser.cloudsplit.data.CategoryOption
import de.flkaiser.cloudsplit.data.CategoryStatistics
import de.flkaiser.cloudsplit.data.MemberBalance
import de.flkaiser.cloudsplit.data.MemberOption
import de.flkaiser.cloudsplit.data.MemberStatistics
import de.flkaiser.cloudsplit.data.NamedTransfer
import de.flkaiser.cloudsplit.data.ProjectBalances
import de.flkaiser.cloudsplit.data.ProjectDetails
import de.flkaiser.cloudsplit.data.ProjectStatistics
import de.flkaiser.cloudsplit.data.ProjectSummary
import de.flkaiser.cloudsplit.domain.Balances
import de.flkaiser.cloudsplit.domain.BillShare
import de.flkaiser.cloudsplit.domain.Settlement
import de.flkaiser.cloudsplit.domain.StatisticsCalculator
import de.flkaiser.cloudsplit.domain.StatsBill
import de.flkaiser.cloudsplit.link.ProjectLink
import de.flkaiser.cloudsplit.ui.bill.BillForm
import de.flkaiser.cloudsplit.ui.bill.EditBillContent
import de.flkaiser.cloudsplit.ui.bill.EditBillUiState
import de.flkaiser.cloudsplit.ui.project.ProjectContent
import de.flkaiser.cloudsplit.ui.project.SettleSheet
import de.flkaiser.cloudsplit.ui.project.ShareProjectSheet
import de.flkaiser.cloudsplit.ui.projects.ProjectsContent
import de.flkaiser.cloudsplit.ui.theme.CloudsplitTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.LocalDate
import java.time.ZoneOffset

/**
 * Renders the README and store screenshots from sample data. Run by the screenshots workflow:
 * `./gradlew :androidApp:testDebugUnitTest --tests '*ScreenshotTest*'`
 */
@OptIn(ExperimentalRoborazziApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = RobolectricDeviceQualifiers.Pixel7, application = Application::class)
class ScreenshotTest {

    @get:Rule
    val compose = createComposeRule()

    @Test
    fun projects() = capture("1_projects") { Projects() }

    @Test
    fun bills() = capture("2_bills") { Project(tab = 0) }

    @Test
    fun balances() = capture("3_balances") { Project(tab = 1) }

    @Test
    fun settleUp() = capture("4_settle_up") {
        Box {
            Project(tab = 1)
            SettleSheet(PROJECT.name, Sample.balances, CURRENCY, canRecord = true, onRecord = {}, onDismiss = {})
        }
    }

    @Test
    fun statistics() = capture("5_statistics") { Project(tab = 2) }

    @Test
    fun share() = capture("6_share") {
        Box {
            Project(tab = 0)
            ShareProjectSheet(PROJECT.name, PROJECT.shareLink!!, onDismiss = {})
        }
    }

    @Test
    fun editBill() = capture("7_edit_bill") {
        val fondue = Sample.bills.first { it.what == "Fondue dinner" }
        EditBillContent(
            state = EditBillUiState(
                isNew = false,
                data = BillEditorData(
                    currencyName = CURRENCY,
                    serverUrl = PROJECT.serverUrl,
                    accountName = null,
                    members = Sample.members.map { MemberOption(it.id, it.name, it.color, 1.0, true) },
                    categories = Sample.categories.map { CategoryOption(it.id, it.name, it.icon) },
                    paymentModes = listOf(CategoryOption(1, "Card", "💳"), CategoryOption(2, "Cash", "💵")),
                    defaultPayerId = 1,
                ),
                form = BillForm(
                    what = fondue.what,
                    amount = "189.50",
                    payerId = fondue.payerId,
                    owerIds = fondue.owerIds.toSet(),
                    timestamp = fondue.timestamp,
                    categoryId = fondue.categoryId,
                    comment = "Le Bistrot, with wine",
                    paymentModeId = 1,
                ),
            ),
            onClose = {},
            onDelete = {},
            onSave = {},
            onChange = {},
            onToggleOwer = {},
            onToggleAll = {},
        )
    }

    @Test
    fun billsDark() = capture("8_bills_dark", dark = true) { Project(tab = 0) }

    private fun capture(name: String, dark: Boolean = false, content: @Composable () -> Unit) {
        compose.setContent {
            CloudsplitTheme(darkTheme = dark, dynamicColor = false) {
                Surface { content() }
            }
        }
        compose.waitForIdle()
        captureScreenRoboImage("../fastlane/metadata/android/en-US/images/phoneScreenshots/$name.png")
    }

    @Composable
    private fun Projects() {
        ProjectsContent(
            projects = listOf(
                ProjectSummary(1, PROJECT.name, CURRENCY, PROJECT.lastSyncedAt, 4, Sample.bills.size.toLong(), Sample.namedSettlement),
                ProjectSummary(2, "Flat share", CURRENCY, PROJECT.lastSyncedAt, 3, 86, listOf(NamedTransfer("Tom", "Lisa", 2350))),
                ProjectSummary(3, "Birthday gift for Mia", CURRENCY, PROJECT.lastSyncedAt, 6, 4, emptyList()),
            ),
            onJoinProject = {},
            onOpenProject = {},
            onSettings = {},
            onAbout = {},
        )
    }

    @Composable
    private fun Project(tab: Int) {
        ProjectContent(
            project = PROJECT,
            bills = Sample.billItems,
            balances = Sample.balances,
            statistics = Sample.statistics,
            refreshing = false,
            selectedTab = tab,
            onSelectTab = {},
            snackbarHostState = remember { SnackbarHostState() },
            onBack = {},
            onRefresh = {},
            onAddBill = {},
            onOpenBill = {},
            onSettle = {},
            onShare = {},
            onLeave = {},
        )
    }

    private companion object {
        const val CURRENCY = "€"
        val PROJECT = ProjectDetails(
            id = 1,
            name = "Ski trip Chamonix",
            currencyName = CURRENCY,
            serverUrl = "https://cloud.example.com",
            accountName = null,
            lastSyncedAt = System.currentTimeMillis() - 5 * 60_000,
            canEdit = true,
            shareLink = ProjectLink("https://cloud.example.com", "skitrip2026", ""),
        )
    }
}

/** A ski trip of four friends, consistent across all screenshots. */
private object Sample {
    data class Member(val id: Long, val name: String, val color: String)
    data class Category(val id: Long, val name: String, val icon: String, val color: String)
    data class Bill(
        val id: Long,
        val what: String,
        val amount: Double,
        val payerId: Long,
        val owerIds: List<Long>,
        val categoryId: Long,
        val timestamp: Long,
    )

    val members = listOf(
        Member(1, "Anna", "#e8735a"),
        Member(2, "Ben", "#5b8def"),
        Member(3, "Clara", "#9c6ade"),
        Member(4, "David", "#3fa66b"),
    )
    private val everyone = members.map { it.id }

    val categories = listOf(
        Category(1, "Food", "🍕", "#f4b400"),
        Category(2, "Transport", "🚆", "#4285f4"),
        Category(3, "Accommodation", "🏠", "#db4437"),
        Category(4, "Activities", "⛷️", "#0f9d58"),
    )

    private fun day(year: Int, month: Int, day: Int): Long =
        LocalDate.of(year, month, day).atTime(12, 0).toEpochSecond(ZoneOffset.UTC)

    val bills = listOf(
        Bill(11, "Pizza", 72.00, 3, everyone, 1, day(2026, 2, 11)),
        Bill(10, "Groceries", 98.30, 2, everyone, 1, day(2026, 2, 10)),
        Bill(9, "Fuel", 78.90, 3, listOf(3, 4), 2, day(2026, 2, 10)),
        Bill(8, "Après-ski drinks", 64.20, 4, everyone, 1, day(2026, 2, 9)),
        Bill(7, "Ski rental", 324.00, 2, listOf(2, 3, 4), 4, day(2026, 2, 8)),
        Bill(6, "Fondue dinner", 189.50, 1, everyone, 1, day(2026, 2, 8)),
        Bill(5, "Groceries", 156.85, 4, everyone, 1, day(2026, 2, 7)),
        Bill(4, "Ski passes", 984.00, 3, everyone, 4, day(2026, 2, 7)),
        Bill(3, "Train tickets", 412.40, 2, everyone, 2, day(2026, 1, 18)),
        Bill(2, "Apartment", 980.00, 1, everyone, 3, day(2026, 1, 10)),
        Bill(1, "Apartment deposit", 300.00, 1, everyone, 3, day(2025, 12, 12)),
    )

    private val membersById = members.associateBy { it.id }
    private val categoriesById = categories.associateBy { it.id }
    private val weights = members.associate { it.id to 1.0 }

    val billItems = bills.map { bill ->
        val payer = membersById.getValue(bill.payerId)
        BillItem(
            id = bill.id,
            what = bill.what,
            amount = bill.amount,
            timestamp = bill.timestamp,
            categoryIcon = categoriesById.getValue(bill.categoryId).icon,
            payerName = payer.name,
            payerColor = payer.color,
            payerUserId = null,
            owerCount = bill.owerIds.size.toLong(),
            pending = false,
            payerId = payer.id,
            categoryId = bill.categoryId,
            categoryName = categoriesById.getValue(bill.categoryId).name,
            comment = "",
        )
    }

    private val balanceMap = Balances.compute(weights, bills.map { BillShare(it.payerId, it.amount, it.owerIds) })

    val balances = ProjectBalances(
        members = members
            .map { MemberBalance(it.id, it.name, it.color, null, true, balanceMap.getValue(it.id)) }
            .sortedByDescending { it.balanceCents },
        settlement = Settlement.optimal(balanceMap),
    )

    val namedSettlement = balances.settlement.map {
        NamedTransfer(membersById.getValue(it.fromMemberId).name, membersById.getValue(it.toMemberId).name, it.amountCents)
    }

    val statistics: ProjectStatistics = run {
        val stats = StatisticsCalculator.compute(
            weights,
            bills.map { StatsBill(it.payerId, it.amount, it.owerIds, it.categoryId, it.timestamp) },
        ) { seconds ->
            val date = java.time.Instant.ofEpochSecond(seconds).atZone(ZoneOffset.UTC)
            date.year * 100 + date.monthValue
        }
        ProjectStatistics(
            totalCents = stats.totalCents,
            billCount = stats.billCount,
            members = stats.members.map {
                val member = membersById.getValue(it.memberId)
                MemberStatistics(member.id, member.name, member.color, null, it.paidCents, it.spentCents)
            },
            categories = stats.categories.map {
                val category = categoriesById.getValue(it.categoryId!!)
                CategoryStatistics(category.name, category.icon, category.color, it.totalCents)
            },
            months = stats.months,
        )
    }
}
