package com.mremotedroid.app

import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import android.widget.Toast
import java.io.File
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.fragment.app.FragmentActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.mremotedroid.app.data.repo.ConnectionRepository
import com.mremotedroid.app.launch.ConnectionShortcuts
import com.mremotedroid.app.security.AppLock
import com.mremotedroid.app.data.settings.AppSettings
import com.mremotedroid.app.ui.about.AboutScreen
import com.mremotedroid.app.ui.add.AddScreen
import com.mremotedroid.app.ui.add.AddViewModel
import com.mremotedroid.app.ui.health.HealthScreen
import com.mremotedroid.app.ui.lock.LockScreen
import com.mremotedroid.app.ui.health.HealthViewModel
import com.mremotedroid.app.ui.credentials.CredentialsScreen
import com.mremotedroid.app.ui.credentials.CredentialsViewModel
import com.mremotedroid.app.ui.edit.EditConnectionScreen
import com.mremotedroid.app.ui.settings.SettingsScreen
import com.mremotedroid.app.ui.snippets.SnippetsScreen
import com.mremotedroid.app.ui.edit.EditViewModel
import com.mremotedroid.app.ui.theme.MRemoteTheme
import com.mremotedroid.app.ui.tree.ConnectionTreeScreen
import com.mremotedroid.app.ui.tree.TreeViewModel
import com.mremotedroid.app.update.AppUpdate
import kotlinx.coroutines.flow.MutableStateFlow

class MainActivity : FragmentActivity() {
    /** A shortcut or an opened file, waiting for the connection list to act on it. */
    private val incomingIntent = MutableStateFlow<Intent?>(null)

    private fun accept(intent: Intent?) {
        if (intent?.action == ConnectionShortcuts.ACTION_CONNECT || intent?.action == Intent.ACTION_VIEW) {
            incomingIntent.value = intent
        }
    }

    override fun onStart() {
        super.onStart()
        AppLock.onStarted(settings.appLock, SystemClock.elapsedRealtime())
    }

    override fun onStop() {
        AppLock.onStopped(SystemClock.elapsedRealtime())
        super.onStop()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        accept(intent)
    }

    private lateinit var settings: AppSettings

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val repo = (application as MRemoteApp).repository
        settings = AppSettings(this)
        AppLock.start(settings.appLock)
        setContent { MRemoteTheme { AppNav(repo, settings, incomingIntent) } }
        if (savedInstanceState == null) accept(intent)
        // Not gated on savedInstanceState: after a crash Android restores the task
        // with saved state. Each report file is deleted once offered, so no repeats.
        offerReport(
            MRemoteApp.CRASH_FILE,
            getString(R.string.crash_title),
            getString(R.string.crash_message),
            "Remotalis crash report"
        )
        // session logs are no longer collected; drop one left by an older version
        File(filesDir, "last_session_log.txt").delete()
        // a newer release is offered at most once a day, and only after a crash report
        if (savedInstanceState == null) AppUpdate.checkAtStart(this)
    }

    /** Offers to share a saved report file (then deletes it). Returns true if shown. */
    private fun offerReport(fileName: String, title: String, message: String, subject: String): Boolean {
        val file = File(filesDir, fileName)
        if (!file.exists()) return false
        val report = runCatching { file.readText() }.getOrNull()
        file.delete()
        if (report.isNullOrBlank()) return false

        AlertDialog.Builder(this)
            .setTitle(title)
            .setMessage(message)
            .setPositiveButton(R.string.crash_send) { _, _ ->
                val send = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_SUBJECT, subject)
                    putExtra(Intent.EXTRA_TEXT, report)
                }
                startActivity(Intent.createChooser(send, getString(R.string.crash_send)))
            }
            .setNeutralButton(R.string.crash_copy) { _, _ ->
                val cm = getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
                cm.setPrimaryClip(ClipData.newPlainText(subject, report))
                Toast.makeText(this, R.string.crash_copied, Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton(R.string.action_close, null)
            .show()
        return true
    }
}

@Composable
private fun AppNav(
    repo: ConnectionRepository,
    settings: AppSettings,
    incomingIntent: MutableStateFlow<Intent?>
) {
    val nav = rememberNavController()

    // while locked, the screens are not composed at all: no shortcut or file is acted on yet
    if (AppLock.locked) {
        LockScreen(onUnlocked = { AppLock.unlock(SystemClock.elapsedRealtime()) })
        return
    }

    NavHost(navController = nav, startDestination = "tree") {
        composable("tree") {
            val vm: TreeViewModel = viewModel(factory = TreeViewModel.Factory(repo, settings))
            ConnectionTreeScreen(
                vm = vm,
                onAdd = { nav.navigate("add") },
                onHealth = { token -> nav.navigate("health/$token") },
                onAddConnection = { parentId ->
                    nav.navigate("edit?parentId=${parentId ?: ""}")
                },
                onEditConnection = { nodeId ->
                    nav.navigate("edit?nodeId=$nodeId")
                },
                onCredentials = { nav.navigate("credentials") },
                onSnippets = { nav.navigate("snippets") },
                onSettings = { nav.navigate("settings") },
                onAbout = { nav.navigate("about") },
                incomingIntent = incomingIntent
            )
        }
        composable("add") { entry ->
            // the list's own view model, so that it reports what an import did
            val list = remember(entry) { nav.getBackStackEntry("tree") }
            val tree: TreeViewModel = viewModel(list, factory = TreeViewModel.Factory(repo, settings))
            val vm: AddViewModel = viewModel(factory = AddViewModel.Factory(repo))
            AddScreen(
                vm, tree,
                onManual = { nav.navigate("edit?parentId=") { popUpTo("tree") } },
                onBack = { nav.popBackStack("tree", inclusive = false) }
            )
        }
        composable("health/{token}") { entry ->
            val vm: HealthViewModel = viewModel(
                factory = HealthViewModel.Factory(LocalContext.current, entry.arguments?.getString("token"))
            )
            HealthScreen(vm, onBack = { nav.popBackStack("tree", inclusive = false) })
        }
        composable("credentials") {
            val vm: CredentialsViewModel = viewModel(factory = CredentialsViewModel.Factory(repo))
            CredentialsScreen(vm = vm, onBack = { nav.popBackStack() })
        }
        composable("snippets") {
            SnippetsScreen(onBack = { nav.popBackStack() })
        }
        composable("settings") {
            SettingsScreen(settings = settings, repo = repo, onBack = { nav.popBackStack() })
        }
        composable("about") {
            AboutScreen(onBack = { nav.popBackStack() })
        }
        composable(
            route = "edit?nodeId={nodeId}&parentId={parentId}",
            arguments = listOf(
                navArgument("nodeId") { type = NavType.StringType; nullable = true; defaultValue = null },
                navArgument("parentId") { type = NavType.StringType; nullable = true; defaultValue = null }
            )
        ) { entry ->
            val nodeId = entry.arguments?.getString("nodeId")?.ifBlank { null }
            val parentId = entry.arguments?.getString("parentId")?.ifBlank { null }
            val vm: EditViewModel = viewModel(
                factory = EditViewModel.Factory(repo, nodeId, parentId)
            )
            EditConnectionScreen(vm = vm, onBack = { nav.popBackStack() })
        }
    }
}
