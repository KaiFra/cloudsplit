package de.flkaiser.cloudsplit.db

import android.content.Context
import androidx.sqlite.db.SupportSQLiteDatabase
import app.cash.sqldelight.driver.android.AndroidSqliteDriver

fun createAndroidDatabase(context: Context): CloudsplitDatabase {
    val driver = AndroidSqliteDriver(
        schema = CloudsplitDatabase.Schema,
        context = context,
        name = "cloudsplit.db",
        callback = object : AndroidSqliteDriver.Callback(CloudsplitDatabase.Schema) {
            override fun onOpen(db: SupportSQLiteDatabase) {
                // Needed for ON DELETE CASCADE.
                db.setForeignKeyConstraintsEnabled(true)
            }
        },
    )
    return CloudsplitDatabase(driver)
}
