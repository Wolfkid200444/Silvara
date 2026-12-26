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

enum class Access { Missing, Stopped, Permission, Connecting, Failed, Ready }
enum class Page { Library, Discover, Updates }

class Manager(private val app: Application) : AndroidViewModel(app) {
    private val prefs = app.getSharedPreferences("silvara", 0)
    private val library = Library(File(app.filesDir, "mods"))
    private val lock = Mutex()
    private var service: IPaks? = null
    private var binding = false
    private var searchTask: Job? = null
    private var detailTask: Job? = null
    private val args = Shizuku.UserServiceArgs(ComponentName(app, PakService::class.java))
        .daemon(false).processNameSuffix("paks").version(BuildConfig.VERSION_CODE)
    var access by mutableStateOf(Access.Connecting)
        private set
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
    var ashley by mutableStateOf<Mod?>(null)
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

    private val connection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName, binder: IBinder) {
            binding = false
            service = IPaks.Stub.asInterface(binder)
            refresh()
        }
        override fun onServiceDisconnected(name: ComponentName) {
            binding = false
            service = null
            access = Access.Failed
            accessError = "Connection lost. Check Shizuku and reconnect."
        }
    }
    private val received = Shizuku.OnBinderReceivedListener { refresh() }
    private val died = Shizuku.OnBinderDeadListener {
        binding = false
        service = null
        access = Access.Stopped
    }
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
            checkUpdates()
        }
        loadFeatured()
    }

    fun welcomeDone() {
        prefs.edit().putBoolean("welcome", true).apply()
        onboarding = false
    }

    private suspend fun <T> synchronizedIO(work: () -> T): T =
        lock.withLock { withContext(Dispatchers.IO) { work() } }

    private fun installed(pkg: String) = app.packageManager.getLaunchIntentForPackage(pkg) != null

    fun refresh() {
        gameFound = installed(GAME)
        accessError = ""
        try {
            access = when {
                !Shizuku.pingBinder() -> if (installed(SHIZUKU)) Access.Stopped else Access.Missing
                Shizuku.checkSelfPermission() != PackageManager.PERMISSION_GRANTED -> Access.Permission
                !gameFound -> Access.Failed
                service?.asBinder()?.pingBinder() != true -> {
                    if (!binding) {
                        binding = true
                        Shizuku.bindUserService(args, connection)
                        viewModelScope.launch {
                            delay(12000)
                            if (binding) {
                                binding = false
                                access = Access.Failed
                                accessError = "Shizuku did not respond. Restart it and try again."
                            }
                        }
                    }
                    Access.Connecting
                }
                else -> {
                    val active = requireNotNull(service)
                    viewModelScope.launch {
                        try {
                            val items = synchronizedIO {
                                active.probe().checked()
                                library.read(RemoteFiles(active))
                            }
                            if (active == service) {
                                mods = items
                                access = Access.Ready
                            }
                        } catch (e: Exception) {
                            access = Access.Failed
                            accessError = explain(e)
                        }
                    }
                    if (ready) Access.Ready else Access.Connecting
                }
            }
        } catch (e: Exception) {
            binding = false
            access = Access.Failed
            accessError = explain(e)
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
                    val pick = if (filter == CINDERELLA && ashley == null) async(Dispatchers.IO) {
                        runCatching { Network.profile(ASHLEY_ID).mod }.getOrNull()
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
                message = explain(e)
                refresh()
            } finally {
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
        selected = null
        work("Downloading ${profile.mod.title}") {
            val file = File.createTempFile("pak", ".part", app.filesDir)
            try {
                val name = withContext(Dispatchers.IO) { Network.fetchPak(download, app.cacheDir, file) }
                busy = "Verifying and installing"
                val remote = game()
                mods = synchronizedIO {
                    library.install(remote, profile, name, file)
                    library.read(remote)
                }
                updates = updates - profile.mod.id
                page = Page.Library
                message = "${profile.mod.title} · ${download.label} installed"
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
