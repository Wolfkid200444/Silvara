package io.github.silvara

/** The first unmet requirement determines the action to offer on the status screen. */
enum class Access(val label: String, val running: Boolean = false, val granted: Boolean = false) {
    Missing("Get Shizuku"),
    Stopped("Shizuku off"),
    Unavailable("Check Shizuku"),
    Permission("Allow Shizuku", running = true),
    Connecting("Checking…", running = true, granted = true),
    Failed("Check access", running = true, granted = true),
    Ready("Shizuku ready", running = true, granted = true);

    val serviceInfo get() = when (this) {
        Missing -> "Not installed"
        Stopped -> "Not running"
        Unavailable -> "Couldn’t reach Shizuku"
        else -> "Running"
    }

    val permissionInfo get() = when {
        granted -> "Granted"
        this == Permission -> "Approval needed"
        else -> "Waiting for Shizuku"
    }

    fun folderInfo(gameFound: Boolean) = when {
        !gameFound -> "Google Play edition not found"
        !granted -> "Not checked yet"
        this == Connecting -> "Checking access…"
        this == Ready -> "Read and write access"
        else -> "Access check failed"
    }
}
