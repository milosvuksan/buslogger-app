package com.losmi.findmybus.cloud

import android.content.Context
import app.cash.sqldelight.driver.android.AndroidSqliteDriver
import com.losmi.findmybus.db.FindMyBusDatabase

class AndroidDatabaseFactory(private val context: Context) {
    fun create(): FindMyBusDatabase = FindMyBusDatabase(
        AndroidSqliteDriver(FindMyBusDatabase.Schema, context, "findmybus.db")
    )
}
