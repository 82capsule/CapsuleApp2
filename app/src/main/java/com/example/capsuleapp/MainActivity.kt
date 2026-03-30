package com.example.capsuleapp

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.example.capsuleapp.model.Row15
import com.example.capsuleapp.pms.PmsRunnerScreen
import com.example.capsuleapp.pms.SearchFilters
import com.example.capsuleapp.service.ChatPollingService
import com.example.capsuleapp.ui.*
import com.example.capsuleapp.vm.ChatViewModel
import com.example.capsuleapp.vm.MainViewModel
import com.google.android.gms.auth.api.signin.GoogleSignIn
import com.google.android.gms.auth.api.signin.GoogleSignInOptions
import com.google.android.gms.common.api.Scope
import kotlinx.coroutines.delay

class MainActivity : ComponentActivity() {

    private val signInLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
            val task = GoogleSignIn.getSignedInAccountFromIntent(res.data)
            signedIn = runCatching { task.result; true }.getOrElse {
                Log.e("SignIn", "실패: ${it.message}")
                false
            }
        }

    private val requestPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { isGranted: Boolean ->
        if (isGranted) {
            startChatService()
        } else {
            Log.w("Perm", "알림 권한이 거부되었습니다.")
        }
    }

    private var signedIn by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        signedIn = GoogleSignIn.getLastSignedInAccount(this) != null

        setContent {
            MaterialTheme {
                val vm: MainViewModel = viewModel()
                val chatVm: ChatViewModel = viewModel()

                // 로그인 상태 체크 및 초기 서비스 시작
                LaunchedEffect(signedIn) {
                    vm.setSignedIn(signedIn)
                    if (signedIn) {
                        vm.load()
                        checkAndStartService()
                    }
                }

                val state by vm.ui.collectAsStateWithLifecycle()
                BlockingDialog(visible = state.blocking, text = state.blockingText)

                if (!state.signedIn) {
                    SignInScreen(onSignIn = ::startSignIn)
                } else {
                    val navController = rememberNavController()

                    // ✅ 알림 클릭(인텐트) 처리
                    LaunchedEffect(Unit) {
                        val route = intent.getStringExtra("route")
                        val roomName = intent.getStringExtra("roomName")
                        val rowIndex = intent.getIntExtra("rowIndex", -1)

                        if (route != null) {
                            delay(300)

                            if (route == "call_accept" && roomName != null && rowIndex != -1) {
                                chatVm.currentSheetName = roomName
                                chatVm.acceptCall(roomName, rowIndex)

                                navController.navigate("adminVoiceCall/${Uri.encode(roomName)}")
                            } else if (route == "chatList") {
                                navController.navigate("adminChatList")
                            }
                            intent.removeExtra("route")
                        }
                    }

                    NavHost(navController = navController, startDestination = "grid") {

                        composable("grid") {
                            RoomGridScreen(
                                rows = state.rows,
                                entries = state.entries,
                                selectedTab = state.selectedTab,
                                logs = state.logs,
                                onTabChange = vm::setTab,
                                onClearLogs = vm::clearLogs,
                                onLog = vm::appendLog,
                                onClick = { idx -> navController.navigate("detail/$idx") },
                                onOneClickRun = {
                                    val d = workDateStrKst()
                                    navController.navigate("oneclick/${encode(d)}")
                                },
                                onSearchRun = { f ->
                                    val q = buildList {
                                        f.checkInFrom?.takeIf { it.isNotBlank() }?.let { add("from=${encode(it)}") }
                                        f.checkInTo?.takeIf { it.isNotBlank() }?.let { add("to=${encode(it)}") }
                                        f.guestName?.takeIf { it.isNotBlank() }?.let { add("name=${encode(it)}") }
                                        f.bookingNo?.takeIf { it.isNotBlank() }?.let { add("book=${encode(it)}") }
                                        f.acctNo?.takeIf { it.isNotBlank() }?.let { add("acct=${encode(it)}") }
                                        if (f.excludeCheckedIn) add("exclude=1")
                                    }.joinToString("&")
                                    val route = if (q.isBlank()) "pmsSearch" else "pmsSearch?$q"
                                    navController.navigate(route)
                                },
                                onOpenWeeklyCalendar = { from, days ->
                                    val safeFrom = encode(from ?: "")
                                    navController.navigate("calendarWeek?from=$safeFrom&days=$days")
                                },
                                onSwitchToFront = {
                                    stopChatService()
                                    navController.navigate("front")
                                },
                                onOpenChatList = { navController.navigate("adminChatList") }
                            )
                        }

                        composable("front") {
                            FrontUiRoot(
                                onSwitchToAdmin = {
                                    checkAndStartService()
                                    navController.popBackStack()
                                }
                            )
                        }

                        composable("adminChatList") {
                            AdminChatListScreen(
                                viewModel = chatVm,
                                onOpenChat = { sheetName ->
                                    chatVm.startChat(sheetName, "", isAdmin = true)
                                    navController.navigate("adminChatRoom")
                                },
                                onJoinCall = { }
                            )
                        }

                        composable("adminChatRoom") {
                            ChatRoomScreen(
                                viewModel = chatVm,
                                isUser = false,
                                onClose = {
                                    chatVm.closeChat()
                                    navController.popBackStack()
                                }
                            )
                        }

                        // ✅ 여기 핵심 변경: 마이크 권한 체크 + Uri decode
                        composable(
                            route = "adminVoiceCall/{roomName}",
                            arguments = listOf(navArgument("roomName") { type = NavType.StringType })
                        ) { backStackEntry ->
                            val roomName = Uri.decode(backStackEntry.arguments?.getString("roomName") ?: "")
                            PermissionCheckScreen(
                                onGranted = {
                                    VoiceCallScreen(
                                        channelName = roomName,
                                        onEndCall = {
                                            chatVm.endCall()
                                            navController.popBackStack()
                                        }
                                    )
                                },
                                onDenied = { navController.popBackStack() }
                            )
                        }

                        composable(
                            route = "detail/{idx}",
                            arguments = listOf(navArgument("idx") { type = NavType.IntType })
                        ) { back ->
                            val idx = back.arguments?.getInt("idx") ?: 0
                            val row = state.rows.getOrNull(idx) ?: Row15()
                            RoomDetailScreen(
                                row = row,
                                usedRooms = state.usedRooms,
                                onChangeRoom = { newRoom ->
                                    vm.changeRoom(idx, newRoom)
                                    navController.navigate("pmsRoom/${row.B}/${encode(newRoom)}/${encode(row.G)}/${encode(row.I)}")
                                },
                                onChangeDates = { cin, cout ->
                                    vm.changeDates(idx, cin, cout)
                                    navController.navigate("pmsDates/${row.B}/${encode(cin)}/${encode(cout)}")
                                }
                            )
                        }

                        composable(
                            route = "pmsRoom/{racno}/{newRoom}/{cin}/{cout}",
                            arguments = listOf(
                                navArgument("racno") { type = NavType.StringType },
                                navArgument("newRoom") { type = NavType.StringType },
                                navArgument("cin") { type = NavType.StringType },
                                navArgument("cout") { type = NavType.StringType }
                            )
                        ) { back ->
                            PmsRunnerScreen(
                                mode = "room",
                                racno = back.arguments?.getString("racno") ?: "",
                                newRoom = decode(back.arguments?.getString("newRoom") ?: ""),
                                cin = decode(back.arguments?.getString("cin") ?: ""),
                                cout = decode(back.arguments?.getString("cout") ?: ""),
                                onLog = vm::appendLog,
                                onDone = { navController.popBackStack() }
                            )
                        }

                        composable(
                            route = "pmsDates/{racno}/{cin}/{cout}",
                            arguments = listOf(
                                navArgument("racno") { type = NavType.StringType },
                                navArgument("cin") { type = NavType.StringType },
                                navArgument("cout") { type = NavType.StringType }
                            )
                        ) { back ->
                            PmsRunnerScreen(
                                mode = "dates",
                                racno = back.arguments?.getString("racno") ?: "",
                                newRoom = null,
                                cin = decode(back.arguments?.getString("cin") ?: ""),
                                cout = decode(back.arguments?.getString("cout") ?: ""),
                                onLog = vm::appendLog,
                                onDone = { navController.popBackStack() }
                            )
                        }

                        composable(
                            route = "oneclick/{date}",
                            arguments = listOf(navArgument("date") { type = NavType.StringType })
                        ) { back ->
                            val date = decode(back.arguments?.getString("date") ?: "")
                            PmsRunnerScreen(
                                mode = "oneclick",
                                racno = "",
                                newRoom = null,
                                cin = date,
                                cout = date,
                                onLog = vm::appendLog,
                                onDone = { navController.popBackStack() }
                            )
                        }

                        composable(
                            route = "pmsSearch?from={from}&to={to}&name={name}&book={book}&acct={acct}&exclude={exclude}",
                            arguments = listOf(
                                navArgument("from") { type = NavType.StringType; nullable = true; defaultValue = null },
                                navArgument("to") { type = NavType.StringType; nullable = true; defaultValue = null },
                                navArgument("name") { type = NavType.StringType; nullable = true; defaultValue = null },
                                navArgument("book") { type = NavType.StringType; nullable = true; defaultValue = null },
                                navArgument("acct") { type = NavType.StringType; nullable = true; defaultValue = null },
                                navArgument("exclude") { type = NavType.StringType; nullable = true; defaultValue = "0" }
                            )
                        ) { back ->
                            val f = SearchFilters(
                                checkInFrom = back.arguments?.getString("from")?.let(::decode)?.ifBlank { null },
                                checkInTo = back.arguments?.getString("to")?.let(::decode)?.ifBlank { null },
                                guestName = back.arguments?.getString("name")?.let(::decode)?.ifBlank { null },
                                bookingNo = back.arguments?.getString("book")?.let(::decode)?.ifBlank { null },
                                acctNo = back.arguments?.getString("acct")?.let(::decode)?.ifBlank { null },
                                excludeCheckedIn = (back.arguments?.getString("exclude") == "1")
                            )
                            PmsRunnerScreen(
                                mode = "search",
                                racno = "",
                                newRoom = null,
                                cin = "",
                                cout = "",
                                onLog = vm::appendLog,
                                onDone = { navController.popBackStack() },
                                searchFilters = f
                            )
                        }

                        composable(
                            route = "calendarWeek?from={from}&days={days}",
                            arguments = listOf(
                                navArgument("from") {
                                    type = NavType.StringType
                                    nullable = true
                                    defaultValue = null
                                },
                                navArgument("days") {
                                    type = NavType.IntType
                                    defaultValue = 7
                                }
                            )
                        ) { back ->
                            val fromArg = back.arguments?.getString("from")?.let(::decode)?.ifBlank { null }
                            val daysArg = back.arguments?.getInt("days") ?: 7
                            WeeklyCalendarScreen(
                                from = fromArg,
                                days = daysArg,
                                onBack = { navController.popBackStack() }
                            )
                        }
                    }
                }
            }
        }
    }

    private fun checkAndStartService() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) {
                startChatService()
            } else {
                requestPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        } else {
            startChatService()
        }
    }

    private fun startChatService() {
        val intent = Intent(this@MainActivity, ChatPollingService::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            startForegroundService(intent)
        } else {
            startService(intent)
        }
    }

    private fun stopChatService() {
        val intent = Intent(this@MainActivity, ChatPollingService::class.java)
        stopService(intent)
    }

    private fun startSignIn() {
        val gso = GoogleSignInOptions.Builder(GoogleSignInOptions.DEFAULT_SIGN_IN)
            .requestEmail()
            .requestScopes(Scope("https://www.googleapis.com/auth/spreadsheets"))
            .build()
        val client = GoogleSignIn.getClient(this, gso)
        signInLauncher.launch(client.signInIntent)
    }
}

@Composable
private fun SignInScreen(onSignIn: () -> Unit) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Button(onClick = onSignIn) {
            Text("Google 계정으로 로그인 (Sheets 권한)")
        }
    }
}

private fun encode(s: String) = Uri.encode(s)
private fun decode(s: String) = Uri.decode(s)

private fun workDateStrKst(): String {
    val zone = java.time.ZoneId.of("Asia/Seoul")
    val now = java.time.ZonedDateTime.now(zone)
    val base = if (now.hour < 11) now.minusDays(1) else now
    val d = base.toLocalDate()
    return "%04d-%02d-%02d".format(d.year, d.monthValue, d.dayOfMonth)
}
