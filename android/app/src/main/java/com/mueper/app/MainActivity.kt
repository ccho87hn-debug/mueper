package com.mueper.app

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage

private val Accent = Color(0xFFFA2D48)
private val Surface1 = Color(0xFF1C1C1E)
private val Surface2 = Color(0xFF2C2C2E)
private val Dim = Color(0xFF8E8E93)

class MainActivity : ComponentActivity() {
    private val vm: MainViewModel by viewModels()
    private var notifOk by mutableStateOf(true)

    private fun checkNotif() {
        notifOk = Build.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
    }

    override fun onResume() { super.onResume(); checkNotif() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(
                colorScheme = darkColorScheme(
                    primary = Accent, background = Color.Black, surface = Color.Black,
                    onBackground = Color.White, onSurface = Color.White,
                ),
            ) { App(vm, notifOk) }
        }
    }
}

@Composable
private fun App(vm: MainViewModel, notifOk: Boolean) {
    if (!vm.connected) ConnectScreen(vm) else MainApp(vm, notifOk)
}

// ---------- 서버 연결 ----------
@Composable
private fun ConnectScreen(vm: MainViewModel) {
    var url by remember { mutableStateOf("") }
    var token by remember { mutableStateOf("") }
    var scanning by remember { mutableStateOf(false) }
    val camPerm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) scanning = true
    }
    if (scanning) {
        QrScanScreen(
            onScanned = { u, t -> scanning = false; url = u; token = t; vm.connect(u, t) },
            onClose = { scanning = false },
        )
        return
    }
    val fieldColors = TextFieldDefaults.colors(
        focusedContainerColor = Surface2, unfocusedContainerColor = Surface2,
        focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent,
    )
    Column(
        Modifier.fillMaxSize().systemBarsPadding().imePadding().padding(24.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        Text("Mueper", fontSize = 34.sp, fontWeight = FontWeight.Bold)
        Text("내 서버에 연결하세요", color = Dim, modifier = Modifier.padding(top = 4.dp, bottom = 24.dp))
        TextField(
            url, { url = it }, label = { Text("서버 주소 (https://...ts.net)") },
            singleLine = true, shape = RoundedCornerShape(14.dp), colors = fieldColors,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Next),
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(12.dp))
        TextField(
            token, { token = it }, label = { Text("토큰") },
            singleLine = true, shape = RoundedCornerShape(14.dp), colors = fieldColors,
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { vm.connect(url, token) }),
            modifier = Modifier.fillMaxWidth(),
        )
        vm.connectError?.let { Text(it, color = Accent, modifier = Modifier.padding(top = 12.dp)) }
        Spacer(Modifier.height(20.dp))
        Button(
            onClick = { vm.connect(url, token) }, enabled = !vm.connecting,
            colors = ButtonDefaults.buttonColors(containerColor = Accent),
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
        ) {
            if (vm.connecting) CircularProgressIndicator(Modifier.size(20.dp), color = Color.White, strokeWidth = 2.dp)
            else Text("연결", fontSize = 17.sp)
        }
        OutlinedButton(
            onClick = { camPerm.launch(Manifest.permission.CAMERA) },
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(top = 8.dp),
        ) { Text("QR로 연결", color = Accent, fontSize = 17.sp) }
    }
}

@Composable
private fun MainApp(vm: MainViewModel, notifOk: Boolean) {
    val ctx = LocalContext.current
    if (vm.askBattery) AlertDialog(
        onDismissRequest = vm::dismissBatteryAsk,
        title = { Text("화면을 꺼도 계속 재생하려면") },
        text = { Text("폰의 배터리 절전이 앱을 멈출 수 있어요. 이 앱을 절전 제한에서 제외하면 재생이 끊기지 않아요.") },
        confirmButton = {
            TextButton({
                vm.dismissBatteryAsk()
                val req = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${ctx.packageName}"))
                runCatching { ctx.startActivity(req) }.onFailure {
                    runCatching { ctx.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) }
                }
            }) { Text("설정 열기", color = Accent) }
        },
        dismissButton = { TextButton(vm::dismissBatteryAsk) { Text("나중에") } },
    )
    var tab by remember { mutableIntStateOf(0) }

    val notif = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= 33) notif.launch(Manifest.permission.POST_NOTIFICATIONS)
    }

    Scaffold(
        containerColor = Color.Black,
        bottomBar = {
            Column {
                if (!notifOk && vm.nowTitle != null) {
                    Row(
                        Modifier.fillMaxWidth().background(Surface1).padding(start = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("알림을 허용해야 알림창·잠금화면 컨트롤이 보여요", Modifier.weight(1f), fontSize = 13.sp, color = Dim)
                        TextButton({
                            ctx.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                                .putExtra(Settings.EXTRA_APP_PACKAGE, ctx.packageName))
                        }, Modifier.heightIn(min = 48.dp)) { Text("설정", color = Accent) }
                    }
                }
                if (vm.nowTitle != null) MiniPlayer(vm)
                NavigationBar(containerColor = Surface1) {
                    val colors = NavigationBarItemDefaults.colors(
                        selectedIconColor = Accent, selectedTextColor = Accent,
                        unselectedIconColor = Dim, unselectedTextColor = Dim,
                        indicatorColor = Color.Transparent,
                    )
                    NavigationBarItem(tab == 0, { tab = 0 }, { Icon(Icons.Default.Search, null) },
                        label = { Text("검색") }, colors = colors)
                    NavigationBarItem(tab == 1, { tab = 1; vm.loadLibrary() }, { Icon(Icons.Default.LibraryMusic, null) },
                        label = { Text("내 노래") }, colors = colors)
                }
            }
        },
    ) { pad ->
        Box(Modifier.padding(pad).fillMaxSize()) {
            if (tab == 0) SearchScreen(vm) else LibraryScreen(vm)
        }
    }
}

@Composable
private fun LargeTitle(text: String) =
    Text(text, fontSize = 34.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 20.dp, top = 24.dp, bottom = 8.dp))

@Composable
private fun Message(text: String, color: Color = Dim) =
    Text(text, color = color, modifier = Modifier.padding(horizontal = 20.dp, vertical = 16.dp))

// ---------- 검색 ----------
@Composable
private fun SearchScreen(vm: MainViewModel) {
    var q by remember { mutableStateOf("") }
    Column(Modifier.fillMaxSize()) {
        LargeTitle("검색")
        TextField(
            value = q, onValueChange = { q = it },
            placeholder = { Text("곡 이름, 아티스트") },
            leadingIcon = { Icon(Icons.Default.Search, null, tint = Dim) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { vm.search(q) }),
            shape = RoundedCornerShape(14.dp),
            colors = TextFieldDefaults.colors(
                focusedContainerColor = Surface2, unfocusedContainerColor = Surface2,
                focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent,
            ),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).heightIn(min = 52.dp),
        )
        Spacer(Modifier.height(8.dp))
        when {
            vm.searching -> Box(Modifier.fillMaxWidth().padding(32.dp), Alignment.Center) { CircularProgressIndicator(color = Accent) }
            vm.searchError != null -> Message(vm.searchError!!, Accent)
            vm.results.isEmpty() -> Message("노래를 검색해서 서버에 저장하세요")
            else -> LazyColumn(Modifier.fillMaxSize()) {
                items(vm.results, key = { it.id }) { v -> VideoRow(v, vm) }
            }
        }
    }
}

private fun fmt(sec: Int?): String =
    if (sec == null) "" else "%d:%02d".format(sec / 60, sec % 60)

@Composable
private fun VideoRow(v: Video, vm: MainViewModel) {
    val job = vm.jobs[v.id]
    val saved = vm.library.any { it.id == v.id }
    val status = when {
        job?.status == "queued" -> "대기"
        job?.status == "downloading" -> "받는 중"
        job?.status == "error" -> "오류"
        job?.status == "done" || saved -> "완료"
        else -> null
    }
    val busy = status == "대기" || status == "받는 중"
    Row(
        Modifier.fillMaxWidth().heightIn(min = 72.dp)
            .clickable(enabled = !busy && status != "완료") { vm.download(v) }
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AsyncImage(
            v.thumbnail, null, contentScale = ContentScale.Crop,
            modifier = Modifier.size(width = 88.dp, height = 56.dp).clip(RoundedCornerShape(8.dp)).background(Surface2),
        )
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(v.title, maxLines = 2, overflow = TextOverflow.Ellipsis, fontSize = 16.sp)
            Text(listOf(v.channel, fmt(v.duration)).filter { it.isNotBlank() }.joinToString(" · "),
                color = Dim, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (status == "오류" && job?.error != null)
                Text(job.error, color = Accent, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        Spacer(Modifier.width(12.dp))
        Box(Modifier.widthIn(min = 64.dp), Alignment.CenterEnd) {
            when {
                busy -> Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(16.dp), color = Accent, strokeWidth = 2.dp)
                    Spacer(Modifier.width(6.dp)); Text(status!!, color = Dim, fontSize = 13.sp)
                }
                status == "완료" -> Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.CheckCircle, null, tint = Accent, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(4.dp)); Text("완료", color = Dim, fontSize = 13.sp)
                }
                else -> FilledTonalButton(
                    onClick = { vm.download(v) },
                    colors = ButtonDefaults.filledTonalButtonColors(containerColor = Surface2, contentColor = Accent),
                    modifier = Modifier.heightIn(min = 44.dp),
                ) { Text(if (status == "오류") "재시도" else "받기") }
            }
        }
    }
}

// ---------- 내 노래 ----------
@Composable
private fun LibraryScreen(vm: MainViewModel) {
    LaunchedEffect(Unit) { vm.loadLibrary() }
    var confirm by remember { mutableStateOf(false) }
    if (confirm) AlertDialog(
        onDismissRequest = { confirm = false },
        title = { Text("서버 변경") },
        text = { Text("저장된 연결 정보를 지우고 재생을 멈춰요. 다시 연결할 수 있어요.") },
        confirmButton = { TextButton({ confirm = false; vm.logout() }) { Text("변경", color = Accent) } },
        dismissButton = { TextButton({ confirm = false }) { Text("취소") } },
    )
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) { LargeTitle("내 노래") }
            TextButton({ confirm = true }, Modifier.padding(end = 8.dp).heightIn(min = 48.dp)) {
                Text("서버 변경", color = Dim)
            }
        }
        when {
            vm.libraryError != null && vm.library.isEmpty() -> Message(vm.libraryError!!, Accent)
            vm.library.isEmpty() -> Message(if (vm.libraryLoading) "불러오는 중…" else "저장된 노래가 없어요. 검색 탭에서 받아보세요")
            else -> LazyColumn(Modifier.fillMaxSize()) {
                itemsIndexed(vm.library, key = { _, s -> s.file }) { i, s ->
                    val current = vm.nowFile == s.file
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 64.dp).clickable { vm.play(i) }
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            Modifier.size(48.dp).clip(RoundedCornerShape(8.dp)).background(Surface2),
                            Alignment.Center,
                        ) {
                            Icon(if (current && vm.isPlaying) Icons.Default.GraphicEq else Icons.Default.MusicNote, null,
                                tint = if (current) Accent else Dim)
                        }
                        Spacer(Modifier.width(14.dp))
                        Text(s.title, maxLines = 2, overflow = TextOverflow.Ellipsis, fontSize = 17.sp,
                            color = if (current) Accent else Color.White)
                    }
                }
            }
        }
    }
}

// ---------- 재생 바 ----------
@Composable
private fun MiniPlayer(vm: MainViewModel) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp)
            .clip(RoundedCornerShape(14.dp)).background(Surface2)
            .padding(start = 16.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(vm.nowTitle.orEmpty(), Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 15.sp)
        IconButton(vm::previous, Modifier.size(48.dp)) { Icon(Icons.Default.SkipPrevious, "이전곡", modifier = Modifier.size(30.dp)) }
        IconButton(vm::togglePlay, Modifier.size(52.dp)) {
            Icon(if (vm.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                if (vm.isPlaying) "일시정지" else "재생", modifier = Modifier.size(36.dp))
        }
        IconButton(vm::next, Modifier.size(48.dp)) { Icon(Icons.Default.SkipNext, "다음곡", modifier = Modifier.size(30.dp)) }
    }
}
