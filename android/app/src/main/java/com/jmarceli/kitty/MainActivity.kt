package com.jmarceli.kitty

import android.Manifest
import android.app.Application
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.auth.FirebaseAuth
import com.jmarceli.kitty.data.Bundles
import com.jmarceli.kitty.data.Repo
import com.jmarceli.kitty.data.Sub
import com.jmarceli.kitty.sync.Sync
import com.jmarceli.kitty.sync.Updates
import com.jmarceli.kitty.ui.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow

class KittyApp : Application() {
    override fun onCreate() {
        super.onCreate()
        if (FirebaseApp.getApps(this).isEmpty()) {
            FirebaseApp.initializeApp(this, FirebaseOptions.Builder()
                .setApiKey(BuildConfig.FB_API_KEY)
                .setApplicationId(BuildConfig.FB_APP_ID)
                .setProjectId(BuildConfig.FB_PROJECT_ID)
                .setGcmSenderId(BuildConfig.FB_SENDER_ID)
                .build())
        }
        Sync.setup(this)
    }
}

sealed interface Screen {
    data object Home : Screen
    data class Detail(val subId: String) : Screen
    data class Edit(val sub: Sub?) : Screen
    data class Join(val code: String?) : Screen
    data object Profile : Screen
}

class MainActivity : ComponentActivity() {
    /** Deep links and notification taps arrive here (also while the app is open). */
    private val incoming = MutableStateFlow<Screen?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handle(intent)
        setContent { KittyTheme { Surface(color = MaterialTheme.colorScheme.background) { Root(incoming) } } }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handle(intent)
    }

    private fun handle(i: Intent?) {
        i ?: return
        i.getStringExtra(Sync.EXTRA_SUB)?.let { incoming.value = Screen.Detail(it); return }
        val data: Uri = i.data ?: return
        // https://…/kitty/join?c=CODE  or  kitty://join/CODE
        val code = data.getQueryParameter("c") ?: data.lastPathSegment?.takeIf { data.scheme == "kitty" }
        if (code != null) incoming.value = Screen.Join(code)
    }
}

@Composable
private fun Root(incoming: MutableStateFlow<Screen?>) {
    val ctx = LocalContext.current
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val actions = remember { Actions(snackbar, scope) }
    var signedIn by remember { mutableStateOf(FirebaseAuth.getInstance().currentUser != null) }
    DisposableEffect(Unit) {
        val l = FirebaseAuth.AuthStateListener { signedIn = it.currentUser != null }
        FirebaseAuth.getInstance().addAuthStateListener(l)
        onDispose { FirebaseAuth.getInstance().removeAuthStateListener(l) }
    }
    val stack = remember { mutableStateListOf<Screen>(Screen.Home) }
    val pendingLink by incoming.collectAsState()
    LaunchedEffect(pendingLink, signedIn) {
        val s = pendingLink ?: return@LaunchedEffect
        if (!signedIn) return@LaunchedEffect
        if (stack.lastOrNull() != s) stack.add(s)
        incoming.value = null
    }

    var update by remember { mutableStateOf<Updates.Release?>(null) }
    LaunchedEffect(Unit) { update = Updates.latest()?.takeIf { Updates.isNewer(it.version) && it.apkUrl.isNotBlank() } }
    val openUpdate: (Updates.Release) -> Unit = { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(it.apkUrl))) }

    val notifPerm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    val lifecycle = LocalLifecycleOwner.current
    LaunchedEffect(signedIn) {
        if (!signedIn) return@LaunchedEffect
        if (Build.VERSION.SDK_INT >= 33) notifPerm.launch(Manifest.permission.POST_NOTIFICATIONS)
        // While the app is open, poll every minute so notifications for other subs arrive quickly.
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) { runCatching { Sync.run(ctx.applicationContext) }; delay(60_000) }
        }
    }

    CompositionLocalProvider(LocalActions provides actions) {
        Box(Modifier.fillMaxSize()) {
            if (!signedIn) AuthScreen(onSignedIn = { stack.clear(); stack.add(Screen.Home) })
            else {
                val bundles by remember(signedIn) { Bundles.all() }.collectAsState(initial = null)
                val pop: () -> Unit = { if (stack.size > 1) stack.removeAt(stack.lastIndex) }
                // Material shared-axis X: forward slides in from the right, back reverses it. Short and quiet.
                AnimatedContent(stack.last() to stack.size, transitionSpec = {
                    val dir = if (targetState.second >= initialState.second) 1 else -1
                    (slideInHorizontally(tween(350, easing = EmphasizedDecelerate)) { dir * it / 10 } + fadeIn(tween(200, 80))) togetherWith
                        (slideOutHorizontally(tween(250, easing = EmphasizedAccelerate)) { -dir * it / 10 } + fadeOut(tween(90)))
                }, contentKey = { it.first }, label = "nav") { (screen, _) ->
                    when (screen) {
                        Screen.Home -> HomeScreen(
                            bundles, update,
                            onOpen = { stack.add(Screen.Detail(it)) },
                            onNew = { stack.add(Screen.Edit(null)) },
                            onJoin = { stack.add(Screen.Join(null)) },
                            onProfile = { stack.add(Screen.Profile) },
                            onUpdate = openUpdate,
                        )
                        is Screen.Detail -> SubScreen(screen.subId, onBack = pop, onEdit = { stack.add(Screen.Edit(it)) })
                        is Screen.Edit -> EditSubScreen(screen.sub, onBack = pop, onSaved = { id ->
                            pop()
                            if (screen.sub == null) stack.add(Screen.Detail(id))
                        })
                        is Screen.Join -> JoinScreen(screen.code, onBack = pop, onDone = pop)
                        Screen.Profile -> ProfileScreen(onBack = pop, onSignOut = {
                            FirebaseAuth.getInstance().signOut(); stack.clear(); stack.add(Screen.Home)
                        }, update = update, onUpdate = openUpdate)
                    }
                }
            }
            SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(16.dp))
        }
    }
}
