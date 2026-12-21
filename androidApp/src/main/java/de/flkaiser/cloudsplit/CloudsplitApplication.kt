package de.flkaiser.cloudsplit

import android.app.Application
import de.flkaiser.cloudsplit.api.AppPasswordTransport
import de.flkaiser.cloudsplit.api.CospendApi
import de.flkaiser.cloudsplit.api.NextcloudLogin
import de.flkaiser.cloudsplit.api.NextcloudTheming
import de.flkaiser.cloudsplit.api.createCospendHttpClient
import de.flkaiser.cloudsplit.data.ProjectRepository
import de.flkaiser.cloudsplit.db.createAndroidDatabase
import de.flkaiser.cloudsplit.nextcloud.AppPasswordLogins
import de.flkaiser.cloudsplit.nextcloud.AvatarLoader
import de.flkaiser.cloudsplit.nextcloud.NextcloudAccountTransport
import de.flkaiser.cloudsplit.nextcloud.NextcloudAccounts
import de.flkaiser.cloudsplit.nextcloud.SsoAccountTransport
import de.flkaiser.cloudsplit.sync.BillNotifications
import de.flkaiser.cloudsplit.sync.SyncSettings
import de.flkaiser.cloudsplit.ui.extras.Extra
import de.flkaiser.cloudsplit.ui.extras.ExtrasSettings
import de.flkaiser.cloudsplit.ui.theme.ThemeSettings
import de.flkaiser.cloudsplit.widget.BalanceWidget
import io.ktor.client.engine.okhttp.OkHttp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch

class CloudsplitApplication : Application() {
    val container by lazy { AppContainer(this) }

    @OptIn(FlowPreview::class)
    override fun onCreate() {
        super.onCreate()
        BillNotifications.createChannels(this)
        container.syncSettings.applySchedule()
        container.appScope.launch {
            // Any change to projects, bills or members, from a sync or on this device, redraws the widgets,
            // and so does switching between all payments and the own balance.
            combine(container.repository.observeProjects(), container.extrasSettings.shown) { projects, shown -> projects to shown }
                .drop(1).debounce(1_000).collect {
                BalanceWidget.refresh(this@CloudsplitApplication)
            }
        }
        container.appScope.launch {
            // In account projects the user's own member is often known already: the one linked with their user.
            combine(container.repository.observeProjects(), container.extrasSettings.shown) { projects, shown ->
                if (Extra.OwnBalance in shown) projects.filter { it.own == null }.map { it.id to it.memberCount } else emptyList()
            }.distinctUntilChanged().collect { missing ->
                if (missing.isNotEmpty()) {
                    container.repository.detectOwnMembers { container.nextcloudAccounts.get(it)?.userId }
                }
            }
        }
    }
}

/** Manual dependency wiring; small enough that a DI framework isn't worth it yet. */
class AppContainer(application: Application) {
    private val httpClient = createCospendHttpClient(OkHttp.create())

    /** Accounts Cloudsplit logged in to itself with Login Flow v2. */
    val appPasswordLogins = AppPasswordLogins(application)

    val nextcloudLogin = NextcloudLogin(httpClient)

    private val accountTransport = NextcloudAccountTransport(
        logins = appPasswordLogins,
        appPassword = AppPasswordTransport(httpClient, appPasswordLogins::get),
        sso = SsoAccountTransport(application),
    )

    val repository = ProjectRepository(
        db = createAndroidDatabase(application),
        api = CospendApi(httpClient, accountTransport),
        ioDispatcher = Dispatchers.IO,
        clock = System::currentTimeMillis,
    )

    /** Own logins and accounts of the Nextcloud Files app, used through single sign-on. */
    val nextcloudAccounts = NextcloudAccounts(application, appPasswordLogins)

    val avatarLoader = AvatarLoader(application, httpClient, accountTransport)

    val syncSettings = SyncSettings(application)

    /** Parts of the app the user chose to show. */
    val extrasSettings = ExtrasSettings(application)

    /** For work that must outlive a screen, like uploading a bill after its editor closed. */
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    /** App colors: system, a Nextcloud server's theming color, or the user's own. */
    val themeSettings = ThemeSettings(
        context = application,
        theming = NextcloudTheming(httpClient),
        knownServers = combine(repository.observeServerUrls(), appPasswordLogins.logins) { projects, logins ->
            projects + logins.map { it.serverUrl }
        },
        scope = appScope,
    )
}
