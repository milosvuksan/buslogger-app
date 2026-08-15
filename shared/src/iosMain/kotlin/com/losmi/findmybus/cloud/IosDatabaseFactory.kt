package com.losmi.findmybus.cloud

import app.cash.sqldelight.driver.native.NativeSqliteDriver
import com.losmi.findmybus.db.FindMyBusDatabase

fun createIosDatabase(): FindMyBusDatabase = FindMyBusDatabase(
    NativeSqliteDriver(FindMyBusDatabase.Schema, "findmybus.db")
)
