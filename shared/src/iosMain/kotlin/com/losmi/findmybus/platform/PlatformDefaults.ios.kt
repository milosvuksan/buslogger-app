package com.losmi.findmybus.platform

import platform.Foundation.NSDate
import platform.Foundation.NSDateFormatter
import platform.Foundation.NSUUID

actual fun generateRandomId(): String = NSUUID().UUIDString()

actual fun currentDateIsoString(): String {
    val formatter = NSDateFormatter().apply {
        dateFormat = "yyyy-MM-dd"
    }
    return formatter.stringFromDate(NSDate())
}
