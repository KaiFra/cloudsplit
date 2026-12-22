package de.flkaiser.cloudsplit.ui.bill

import de.flkaiser.cloudsplit.ui.extras.Extra
import de.flkaiser.cloudsplit.testing.FakeNextcloud
import de.flkaiser.cloudsplit.testing.MainDispatcherRule
import de.flkaiser.cloudsplit.testing.ServerBill
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.util.Locale

class EditBillViewModelTest {

    @get:Rule
    val main = MainDispatcherRule()

    private val cloud = FakeNextcloud(main.dispatcher)
    private val pizza = ServerBill(
        10, "Pizza", 30.0, payer = 1, owers = listOf(1, 2), categoryId = 5, paymentModeId = 2, comment = "yum",
    )

    /** Opens the editor for a new bill, or for the one named [what]. */
    private suspend fun edit(projectId: Long, what: String? = null): EditBillViewModel {
        val billId = what?.let { cloud.repository.observeBills(projectId).first().single { bill -> bill.what == it }.id }
        return EditBillViewModel(projectId, billId, cloud.repository, appScope = main.appScope, clock = { FakeNextcloud.NOW_MILLIS })
    }

    private val EditBillViewModel.ui get() = state.value

    /** The bill on the server without its id. */
    private fun ServerBill.content() = copy(id = 0)

    @Test
    fun aNewBillStartsWithSensibleDefaults() = runTest {
        cloud.project.bills += ServerBill(10, "Hotel", 60.0, payer = 2, owers = listOf(1, 2))
        val id = cloud.joinByLink()
        val members = cloud.memberIds(id)

        val viewModel = edit(id)

        assertTrue(viewModel.ui.isNew)
        assertEquals("Whoever paid last", members["Bob"], viewModel.ui.form.payerId)
        assertEquals("Everyone active", setOf(members["Alice"], members["Bob"]), viewModel.ui.form.owerIds)
        assertEquals(FakeNextcloud.NOW_MILLIS / 1000, viewModel.ui.form.timestamp)
        assertEquals(listOf("Alice", "Bob"), viewModel.ui.members.map { it.name })
        assertFalse(viewModel.ui.isValid)
        assertFalse(viewModel.ui.showErrors)
    }

    @Test
    fun savesANewBillAndUploadsIt() = runTest {
        val id = cloud.joinByLink()
        val viewModel = edit(id)
        viewModel.update { it.copy(what = " Pizza ", amount = "12,50+8", categoryId = 5, paymentModeId = 2, comment = " yum ") }
        assertEquals(20.5, viewModel.ui.amountResult!!, 0.0)
        assertEquals(setOf(10.25), viewModel.ui.shares.values.toSet())

        viewModel.save()

        assertTrue(viewModel.ui.done)
        assertEquals(
            ServerBill(
                0, "Pizza", 20.5, payer = 1, owers = listOf(1, 2), timestamp = FakeNextcloud.NOW_MILLIS / 1000,
                categoryId = 5, paymentModeId = 2, comment = "yum",
            ),
            cloud.project.bills.single().content(),
        )
        assertFalse(cloud.repository.observeBills(id).first().single().pending)
    }

    @Test
    fun offlineTheBillStaysOnThisDevice() = runTest {
        val id = cloud.joinByLink()
        val viewModel = edit(id)
        viewModel.update { it.copy(what = "Pizza", amount = "30") }
        cloud.failWith = { FakeNextcloud.OFFLINE }

        viewModel.save()

        assertTrue(viewModel.ui.done)
        assertTrue(cloud.repository.observeBills(id).first().single().pending)
    }

    @Test
    fun showsErrorsInsteadOfSavingAnInvalidBill() = runTest {
        val id = cloud.joinByLink()
        val viewModel = edit(id)

        viewModel.save()

        assertTrue(viewModel.ui.showErrors)
        assertTrue(viewModel.ui.whatMissing)
        assertTrue(viewModel.ui.amountInvalid)
        assertFalse(viewModel.ui.done)
        assertTrue(cloud.repository.observeBills(id).first().isEmpty())
    }

    @Test
    fun aBillNeedsAPositiveAmountAndSomeoneToPayFor() = runTest {
        val viewModel = edit(cloud.joinByLink())
        viewModel.update { it.copy(what = "Pizza", amount = "30") }
        assertTrue(viewModel.ui.isValid)

        for (amount in listOf("", "0", "-5", "abc", "5-5")) {
            viewModel.update { it.copy(amount = amount) }
            assertTrue(amount, viewModel.ui.amountInvalid)
            assertFalse(amount, viewModel.ui.isValid)
        }
        viewModel.update { it.copy(amount = "30") }

        viewModel.toggleAllOwers()
        assertTrue(viewModel.ui.owersMissing)
        assertFalse(viewModel.ui.isValid)
    }

    @Test
    fun togglesWhoTheBillIsFor() = runTest {
        val id = cloud.joinByLink()
        val alice = cloud.memberIds(id).getValue("Alice")
        val viewModel = edit(id)
        val everyone = viewModel.ui.form.owerIds

        viewModel.toggleOwer(alice)
        assertEquals(everyone - alice, viewModel.ui.form.owerIds)
        viewModel.toggleAllOwers()
        assertEquals("Not everyone was selected", everyone, viewModel.ui.form.owerIds)
        viewModel.toggleAllOwers()
        assertEquals(emptySet<Long>(), viewModel.ui.form.owerIds)
        viewModel.toggleOwer(alice)
        assertEquals(setOf(alice), viewModel.ui.form.owerIds)
    }

    @Test
    fun changesABill() = runTest {
        cloud.project.bills += pizza
        val id = cloud.joinByLink()
        val viewModel = edit(id, "Pizza")
        assertFalse(viewModel.ui.isNew)
        assertEquals(formatAmount(30.0), viewModel.ui.form.amount)
        assertEquals("yum", viewModel.ui.form.comment)
        assertEquals(2L, viewModel.ui.form.paymentModeId)

        viewModel.update { it.copy(what = "Pasta", amount = "25") }
        viewModel.save()

        assertEquals(listOf(pizza.copy(what = "Pasta", amount = 25.0)), cloud.project.bills)
    }

    @Test
    fun keepsDeactivatedMembersOfAnOldBill() = runTest {
        cloud.project.bills += listOf(pizza, ServerBill(11, "Hotel", 60.0, payer = 1, owers = listOf(1, 3)))
        val id = cloud.joinByLink()

        assertEquals(listOf("Alice", "Bob"), edit(id, "Pizza").ui.members.map { it.name })

        val hotel = edit(id, "Hotel").ui
        assertEquals(listOf("Alice", "Bob", "Carol"), hotel.members.map { it.name })
        val members = cloud.memberIds(id)
        assertEquals("Carol has weight 2", 40.0, hotel.shares.getValue(members.getValue("Carol")), 0.001)
        assertEquals(20.0, hotel.shares.getValue(members.getValue("Alice")), 0.001)
    }

    @Test
    fun convertsForeignCurrencies() = runTest {
        val id = cloud.joinByLink()
        val viewModel = edit(id)
        assertEquals(listOf("USD"), viewModel.ui.currencies.map { it.name })
        viewModel.update { it.copy(what = "Dinner", amount = "42", currency = "USD") }
        assertEquals("USD", viewModel.ui.typedCurrencyName)
        assertEquals(38.64, viewModel.ui.amountResult!!, 0.0)

        viewModel.save()

        val saved = cloud.project.bills.single()
        assertEquals("Dinner (42.00 USD)" to 38.64, saved.what to saved.amount)

        val reopened = edit(id, "Dinner (42.00 USD)").ui.form
        assertEquals(Triple("Dinner", formatAmount(42.0), "USD"), Triple(reopened.what, reopened.amount, reopened.currency))
    }

    @Test
    fun opensAForeignBillInTheMainCurrencyIfTheRateChanged() = runTest {
        cloud.project.bills += pizza.copy(what = "Dinner (42.00 USD)", amount = 40.0)

        val form = edit(cloud.joinByLink(), "Dinner (42.00 USD)").ui.form

        assertEquals("Dinner (42.00 USD)", form.what)
        assertEquals(formatAmount(40.0), form.amount)
        assertNull(form.currency)
    }

    @Test
    fun ownAmountsBecomeBillsOfTheirOwn() = runTest {
        val id = cloud.joinByLink()
        val alice = cloud.memberIds(id).getValue("Alice")
        val viewModel = edit(id)
        viewModel.update { it.copy(what = "Restaurant", amount = "30", ownAmountsOn = true, ownAmounts = mapOf(alice to "10")) }
        assertEquals(20.0, viewModel.ui.rest, 0.0)
        assertEquals("Her own plus half of the rest", 20.0, viewModel.ui.shares.getValue(alice), 0.0)

        viewModel.save()

        assertEquals(
            listOf(20.0 to listOf(1L, 2L), 10.0 to listOf(1L)),
            cloud.project.bills.map { it.amount to it.owers },
        )
        assertEquals(setOf("Restaurant"), cloud.project.bills.map { it.what }.toSet())
    }

    @Test
    fun withoutAnAmountOwnAmountsAddUp() = runTest {
        val id = cloud.joinByLink()
        val members = cloud.memberIds(id)
        val viewModel = edit(id)
        viewModel.update {
            it.copy(
                what = "Restaurant", owerIds = emptySet(), ownAmountsOn = true,
                ownAmounts = mapOf(members.getValue("Alice") to "10", members.getValue("Bob") to "12,50"),
            )
        }

        assertTrue(viewModel.ui.amountFromOwn)
        assertEquals(22.5, viewModel.ui.typedAmount!!, 0.0)
        assertTrue("Nothing left to share, so nobody needs to be selected", viewModel.ui.isValid)
    }

    @Test
    fun rejectsOwnAmountsThatMakeNoSense() = runTest {
        val id = cloud.joinByLink()
        val alice = cloud.memberIds(id).getValue("Alice")
        val viewModel = edit(id)

        viewModel.update { it.copy(what = "Restaurant", amount = "30", ownAmountsOn = true, ownAmounts = mapOf(alice to "40")) }
        assertTrue(viewModel.ui.ownExceedTotal)
        assertFalse(viewModel.ui.isValid)

        for (amount in listOf("abc", "-1")) {
            viewModel.update { it.copy(ownAmounts = mapOf(alice to amount)) }
            assertEquals(amount, setOf(alice), viewModel.ui.ownInvalid)
            assertFalse(amount, viewModel.ui.isValid)
        }

        viewModel.update { it.copy(ownAmountsOn = false) }
        assertTrue("Ignored once switched off", viewModel.ui.isValid)
    }

    @Test
    fun deletesABillAndTellsHowToUndoIt() = runTest {
        cloud.project.bills += pizza
        val id = cloud.joinByLink()
        val viewModel = edit(id, "Pizza")

        viewModel.delete()

        assertTrue(viewModel.ui.done)
        assertEquals(pizza.id, viewModel.ui.deleted!!.remoteId)
        assertNotNull(cloud.project.trash.singleOrNull())
        assertTrue(cloud.repository.observeBills(id).first().isEmpty())
    }

    @Test
    fun aNewBillCannotBeDeleted() = runTest {
        val viewModel = edit(cloud.joinByLink())
        viewModel.delete()
        assertFalse(viewModel.ui.done)
    }

    @Test
    fun formatsAmountsForEditing() {
        assertEquals("12,50", formatAmount(12.5, Locale.GERMANY))
        assertEquals("12.50", formatAmount(12.5, Locale.US))
        assertEquals("Never rounds what is stored", "3,333", formatAmount(3.333, Locale.GERMANY))
    }

    @Test
    fun replacesACalculationWithItsResult() {
        assertEquals(formatAmount(20.5), calculatedAmount("12,50+8"))
        assertEquals("12,5", calculatedAmount("12,5"))
        assertEquals("12+", calculatedAmount("12+"))
    }

    @Test
    fun theUserPaysNewBillsIfTheyChoseTheirMember() = runTest {
        cloud.project.bills += pizza
        val id = cloud.joinByLink()
        val bob = cloud.memberIds(id).getValue("Bob")
        cloud.repository.setOwnMember(id, bob)

        fun open(prefer: Boolean) =
            EditBillViewModel(id, null, cloud.repository, appScope = main.appScope, preferOwnPayer = prefer)
        assertEquals(bob, open(prefer = true).ui.form.payerId)
        // With the extra hidden it's whoever paid last.
        assertEquals(cloud.memberIds(id)["Alice"], open(prefer = false).ui.form.payerId)
    }

    @Test
    fun hiddenFieldsShowWhenTheyHaveAValue() = runTest {
        cloud.project.bills += pizza
        val id = cloud.joinByLink()

        assertEquals(emptySet<Extra>(), edit(id).ui.visibleFields(emptySet()))
        assertEquals(setOf(Extra.BillRepeat), edit(id).ui.visibleFields(setOf(Extra.BillRepeat)))

        val viewModel = edit(id, "Pizza")
        val filled = setOf(Extra.BillCategory, Extra.BillPaymentMode, Extra.BillComment)
        assertEquals(filled, viewModel.ui.visibleFields(emptySet()))
        // Emptying a field doesn't make it vanish while editing.
        viewModel.update { it.copy(comment = "", categoryId = null) }
        assertEquals(filled, viewModel.ui.visibleFields(emptySet()))
    }
}
