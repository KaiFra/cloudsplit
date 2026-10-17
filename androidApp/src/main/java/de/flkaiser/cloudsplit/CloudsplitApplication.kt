package de.flkaiser.cloudsplit

import android.app.Application
import de.flkaiser.cloudsplit.api.CospendApi
import de.flkaiser.cloudsplit.api.createCospendHttpClient
import de.flkaiser.cloudsplit.data.ProjectRepository
import de.flkaiser.cloudsplit.db.createAndroidDatabase
import io.ktor.client.engine.okhttp.OkHttp
import kotlinx.coroutines.Dispatchers

class CloudsplitApplication : Application() {
    val container by lazy { AppContainer(this) }
}

/** Manual dependency wiring; small enough that a DI framework isn't worth it yet. */
class AppContainer(application: Application) {
    val repository = ProjectRepository(
        db = createAndroidDatabase(application),
        api = CospendApi(createCospendHttpClient(OkHttp.create())),
        ioDispatcher = Dispatchers.IO,
        clock = System::currentTimeMillis,
    )
}
