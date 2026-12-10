package de.flkaiser.cloudsplit

import android.app.Application
import de.flkaiser.cloudsplit.api.CospendApi
import de.flkaiser.cloudsplit.api.createCospendHttpClient
import de.flkaiser.cloudsplit.data.ProjectRepository
import de.flkaiser.cloudsplit.db.createAndroidDatabase
import de.flkaiser.cloudsplit.nextcloud.AvatarLoader
import de.flkaiser.cloudsplit.nextcloud.NextcloudAccounts
import de.flkaiser.cloudsplit.nextcloud.SsoAccountTransport
import de.flkaiser.cloudsplit.sync.BillNotifications
import de.flkaiser.cloudsplit.sync.SyncSettings
import io.ktor.client.engine.okhttp.OkHttp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

class CloudsplitApplication : Application() {
    val container by lazy { AppContainer(this) }

    override fun onCreate() {
        super.onCreate()
        BillNotifications.createChannel(this)
        container.syncSettings.applySchedule()
    }
}

/** Manual dependency wiring; small enough that a DI framework isn't worth it yet. */
class AppContainer(application: Application) {
    private val httpClient = createCospendHttpClient(OkHttp.create())
    private val accountTransport = SsoAccountTransport(application)

    val repository = ProjectRepository(
        db = createAndroidDatabase(application),
        api = CospendApi(httpClient, accountTransport),
        ioDispatcher = Dispatchers.IO,
        clock = System::currentTimeMillis,
    )

    /** Accounts of the Nextcloud Files app, used through single sign-on. */
    val nextcloudAccounts = NextcloudAccounts(application)

    val avatarLoader = AvatarLoader(application, httpClient, accountTransport)

    val syncSettings = SyncSettings(application)

    /** For work that must outlive a screen, like uploading a bill after its editor closed. */
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
}
