package com.losmi.findmybus.platform

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

actual fun generateRandomId(): String = UUID.randomUUID().toString()

actual fun currentDateIsoString(): String =
    SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).format(Date())
