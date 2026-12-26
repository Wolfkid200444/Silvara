package io.github.silvara

import android.app.Application
import android.content.ComponentName
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.IBinder
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import rikka.shizuku.Shizuku
import java.io.File
import java.io.IOException

enum class Page { Library, Discover, Updates }

class Manager(private val app: Application) : AndroidViewModel(app) {
    private val prefs = app.getSharedPreferences("silvara", 0)
    var options by mutableStateOf(AppOptions.read(prefs))
        private set

    fun configure(next: AppOptions) {
        next.save(prefs)
        options = next
    }

    private val library = Library(File(app.filesDir, "mods"))
    private val lock = Mutex()
    private var service: IPaks? = null
    private var binding = false
    private var bindTimeout: Job? = null
    private var checkId = 0L
    var checkedAt by mutableStateOf(0L)
        private set
    var probing by mutableStateOf(false)
        private set
    private var searchTask: Job? = null
    private var detailTask: Job? = null
    private val args = Shizuku.UserServiceArgs(ComponentName(app, PakService::class.java))
        .daemon(false).processNameSuffix("paks").version(BuildConfig.VERSION_CODE)
    var access by mutableStateOf(Access.Connecting)
        private set
    var gameRunning by mutableStateOf(false)
        private set
    var progress by mutableStateOf<Int?>(null)
        private set
    var problem by mutableStateOf<String?>(null)
    var gameFound by mutableStateOf(false)
        private set
    var accessError by mutableStateOf("")
    var onboarding by mutableStateOf(!prefs.getBoolean("welcome", false))
    var page by mutableStateOf(Page.Library)
    var message by mutableStateOf<String?>(null)
    var busy by mutableStateOf<String?>(null)
        private set
    var mods by mutableStateOf(emptyList<Installed>())
        private set
    var featured by mutableStateOf<Profile?>(null)
    var results by mutableStateOf<List<Mod>?>(null)
    var searchError by mutableStateOf("")
    var searching by mutableStateOf(false)
    var category by mutableStateOf(0)
    var ashley by mutableStateOf<Profile?>(null)
    var characters by mutableStateOf(emptyMap<Int, String>())
    var more by mutableStateOf(false)
    private var pageNumber = 1
    var query by mutableStateOf("")
    var selected by mutableStateOf<Mod?>(null)
    var detail by mutableStateOf<Profile?>(null)
    var detailError by mutableStateOf("")
    var updates by mutableStateOf(mapOf<Int, Profile>())
    var release by mutableStateOf<Release?>(null)
    var checking by mutableStateOf(false)
    var lastChecked by mutableStateOf(0L)
    var checkError by mutableStateOf("")
    var apk by mutableStateOf<File?>(null)
    val ready get() = access == Access.Ready
    val count get() = updates.size + if (release == null) 0 else 1

    private fun stopBinding() {
        bindTimeout?.cancel()
        binding = false
    }

    private fun disconnected() {
        stopBinding()
        service = null
        checkId++
        finishCheck(if (Shizuku.pingBinder()) Access.Unavailable else Access.Stopped)
    }

    private val connection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName, binder: IBinder) {
            stopBinding()
            service = IPaks.Stub.asInterface(binder)
            refresh()
        }
        override fun onServiceDisconnected(name: ComponentName) = disconnected()
    }
    private val received = Shizuku.OnBinderReceivedListener { refresh() }
    private val died = Shizuku.OnBinderDeadListener { disconnected() }
    private val permission = Shizuku.OnRequestPermissionResultListener { _, result ->
        if (result != PackageManager.PERMISSION_GRANTED) message = "Allow Silvara in Shizuku’s authorized apps."
        refresh()
    }

    init {
        Shizuku.addBinderReceivedListenerSticky(received)
        Shizuku.addBinderDeadListener(died)
        Shizuku.addRequestPermissionResultListener(permission)
        viewModelScope.launch {
            runCatching { synchronizedIO { library.read() } }
                .onSuccess { mods = it }.onFailure { message = explain(it) }
            if (options.autoCheck) checkUpdates()
        }
    }

    fun welcomeDone() {
        prefs.edit().putBoolean("welcome", true).apply()
        onboarding = false
    }

    private suspend fun <T> synchronizedIO(work: () -> T): T =
        lock.withLock { withContext(Dispatchers.IO) { work() } }

    private fun installed(pkg: String) = app.packageManager.getLaunchIntentForPackage(pkg) != null

    private fun finishCheck(result: Access, error: String = "") {
        access = result
        accessError = error
        checkedAt = System.currentTimeMillis()
        probing = false
    }

    fun refresh() = checkAccess(syncLibrary = true)

    // A manual check only probes the live service and directory. It never toggles a mod.
    fun checkNow() {
        if (!probing) checkAccess(syncLibrary = !ready)
    }

    private fun checkAccess(syncLibrary: Boolean) {
        val request = ++checkId
        probing = true
        gameFound = installed(GAME)
        accessError = ""
        var authorized = false
        try {
            if (!Shizuku.pingBinder()) {
                stopBinding()
                service = null
                return finishCheck(if (installed(SHIZUKU)) Access.Stopped else Access.Missing)
            }
            if (Shizuku.checkSelfPermission() != PackageManager.PERMISSION_GRANTED) {
                stopBinding()
                service = null
                return finishCheck(Access.Permission)
            }
            authorized = true
            if (!gameFound) return finishCheck(Access.Failed)
            val active = service
            if (active == null || !active.asBinder().pingBinder()) {
                access = Access.Connecting
                if (!binding) {
                    binding = true
                    bindTimeout = viewModelScope.launch {
                        delay(12000)
                        binding = false
                        finishCheck(Access.Failed, "The file service did not respond. Restart Shizuku and try again.")
                    }
                    Shizuku.bindUserService(args, connection)
                }
                return
            }
            if (!ready) access = Access.Connecting
            viewModelScope.launch {
                try {
                    val (running, items) = synchronizedIO {
                        active.probe().checked()
                        active.isRunning() to if (syncLibrary) library.read(RemoteFiles(active)) else null
                    }
                    if (request != checkId) return@launch
                    gameRunning = running
                    if (items != null) mods = items
                    finishCheck(Access.Ready)
                } catch (e: Exception) {
                    if (request == checkId) finishCheck(Access.Failed, explain(e))
                }
            }
        } catch (e: Exception) {
            stopBinding()
            finishCheck(if (authorized) Access.Failed else Access.Unavailable, explain(e))
        }
    }

    suspend fun pollGame() {
        val active = service ?: return
        if (!ready || probing || busy != null) return
        try {
            val running = withContext(Dispatchers.IO) { active.isRunning() }
            if (active == service && ready && busy == null) gameRunning = running
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (active == service) refresh()
        }
    }

    fun stopGame() {
        work("Stopping Silver Palace") {
            val active = service
            check(ready && active != null) { "Reconnect Shizuku first." }
            synchronizedIO { active.stopGame().checked() }
            gameRunning = false
            message = "Silver Palace stopped. You can now change mods."
            refresh()
        }
    }

    fun grant() {
        runCatching { Shizuku.requestPermission(1) }.onFailure { message = explain(it); refresh() }
    }

    fun loadFeatured() {
        viewModelScope.launch {
            runCatching { withContext(Dispatchers.IO) { Network.profile(MAP_ID) } }
                .onSuccess { featured = it }
        }
    }

    fun browse(id: Int) {
        category = id
        query = ""
        search()
    }

    fun search(append: Boolean = false) {
        searchTask?.cancel()
        val term = query.trim()
        if (term.isNotEmpty()) category = 0
        val filter = category
        val next = if (append) pageNumber + 1 else 1
        searchTask = viewModelScope.launch {
            searching = true
            searchError = ""
            if (!append) results = null
            more = false
            try {
                if (filter == 0) results = withContext(Dispatchers.IO) { Network.search(term) }
                else {
                    val categories = async(Dispatchers.IO) { Network.characters() }
                    val pick = if (filter == CINDERELLA && !append) async(Dispatchers.IO) {
                        runCatching { Network.profile(ASHLEY_ID) }.getOrNull()
                    } else null
                    val (items, remaining) = withContext(Dispatchers.IO) { Network.category(filter, next) }
                    characters = categories.await()
                    if (pick != null) ashley = pick.await()
                    results = (results.orEmpty() + items).distinctBy { it.id }
                    more = remaining
                    pageNumber = next
                }
            } catch (e: Exception) {
                ensureActive()
                searchError = explain(e)
            } finally {
                if (isActive) searching = false
            }
        }
    }

    fun open(mod: Mod) {
        detailTask?.cancel()
        selected = mod
        detailError = ""
        detail = null
        detailTask = viewModelScope.launch {
            try {
                detail = withContext(Dispatchers.IO) { Network.profile(mod.id) }
            } catch (e: Exception) {
                ensureActive()
                detailError = explain(e)
            }
        }
    }

    fun checkUpdates() {
        if (checking) return
        checking = true
        checkError = ""
        val items = mods
        viewModelScope.launch {
            val appCheck = async(Dispatchers.IO) { runCatching { Network.release() } }
            val checks = items.map { item ->
                async(Dispatchers.IO) { item to runCatching { Network.profile(item.mod.id) } }
            }
            val issues = mutableListOf<String>()
            appCheck.await().onSuccess { release = it }.onFailure { issues.add("GitHub") }
            val newer = mutableMapOf<Int, Profile>()
            for ((item, result) in checks.awaitAll()) {
                if (mods.none { it.file == item.file }) continue
                val profile = result.getOrNull()
                if (profile != null && item.mod.id == MAP_ID) featured = profile
                if (profile?.download == null) issues.add(item.mod.title)
                else if (profile.download.newerThan(item.file)) newer[item.mod.id] = profile
            }
            updates = newer
            if (issues.isNotEmpty()) checkError = "Couldn’t check ${issues.joinToString()}. Try again later."
            lastChecked = System.currentTimeMillis()
            checking = false
        }
    }

    private fun work(label: String, action: suspend () -> Unit) {
        if (busy != null) return
        viewModelScope.launch {
            busy = label
            try {
                action()
            } catch (e: Exception) {
                problem = explain(e)
                refresh()
            } finally {
                progress = null
                busy = null
            }
        }
    }

    private fun game(): GameFiles {
        check(ready && service != null) { "Connect Shizuku first." }
        return RemoteFiles(requireNotNull(service))
    }

    fun install(profile: Profile) {
        val download = profile.download ?: return
        val autoEnable = options.autoEnable && !gameRunning
        selected = null
        work("Downloading ${profile.mod.title}") {
            val file = File.createTempFile("pak", ".part", app.filesDir)
            try {
                val remote = game()
                if (mods.any { it.mod.id == profile.mod.id && it.enabled }) {
                    check(!withContext(Dispatchers.IO) { remote.isRunning() }) { CLOSE_GAME }
                }
                progress = 0
                val name = withContext(Dispatchers.IO) {
                    Network.fetchPak(download, app.cacheDir, file) { received ->
                        progress = (received * 100 / download.size).toInt()
                    }
                }
                progress = null
                busy = "Verifying and saving"
                mods = synchronizedIO {
                    library.install(remote, profile, name, file, autoEnable)
                    library.read(remote)
                }
                updates = updates - profile.mod.id
                page = Page.Library
                val saved = mods.first { it.mod.id == profile.mod.id }
                gameRunning = withContext(Dispatchers.IO) { remote.isRunning() }
                message = when {
                    saved.enabled -> "${profile.mod.title} · ${download.label} installed"
                    gameRunning -> "Saved to your library. Close Silver Palace, then enable the mod."
                    else -> "Saved to your library with the mod switched off."
                }
            } finally {
                file.removeParts()
            }
        }
    }

    fun change(item: Installed, remove: Boolean = false) {
        work(if (remove) "Removing mod" else "Changing loadout") {
            val remote = game()
            mods = synchronizedIO {
                library.change(remote, item, remove)
                library.read(remote)
            }
            if (remove) {
                updates = updates - item.mod.id
                message = "${item.mod.title} removed"
            }
        }
    }

    fun upgrade(update: Release) {
        work("Verifying Silvara ${update.version}") {
            apk = withContext(Dispatchers.IO) { Network.fetchApp(app, update) }
        }
    }

    override fun onCleared() {
        Shizuku.removeBinderReceivedListener(received)
        Shizuku.removeBinderDeadListener(died)
        Shizuku.removeRequestPermissionResultListener(permission)
        if (binding || service != null) runCatching { Shizuku.unbindUserService(args, connection, true) }
    }
}

private fun explain(e: Throwable) = when (e) {
    is java.net.UnknownHostException -> "Can’t reach the server. Check your connection."
    is java.net.SocketTimeoutException -> "The server took too long. Try again."
    is IOException -> e.message ?: "Couldn’t read the file. Try again."
    else -> e.message ?: "Connection interrupted. Check Shizuku and retry."
}
