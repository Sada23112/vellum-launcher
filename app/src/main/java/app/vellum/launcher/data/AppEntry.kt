package app.vellum.launcher.data

import android.content.ComponentName

data class AppEntry(
    val label: String,
    val packageName: String,
    val componentName: ComponentName,
    val initial: Char,
    val searchKey: String,
    val initialsKey: String
)
