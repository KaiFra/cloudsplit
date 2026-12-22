package de.flkaiser.cloudsplit.ui.extras

import android.app.Application
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class ExtrasSettingsTest {

    /** New settings read what earlier ones stored, like after an app restart. */
    private fun settings() = ExtrasSettings(RuntimeEnvironment.getApplication())

    @Test
    fun extrasAreHiddenUntilShownAndStayAsChosen() {
        assertEquals(emptySet<Extra>(), settings().shown.value)

        settings().run {
            setShown(Extra.OwnBalance, true)
            setShown(Extra.BillComment, true)
            assertEquals(setOf(Extra.OwnBalance, Extra.BillComment), shown.value)
        }
        settings().setShown(Extra.OwnBalance, false)

        assertEquals(setOf(Extra.BillComment), settings().shown.value)
    }
}
