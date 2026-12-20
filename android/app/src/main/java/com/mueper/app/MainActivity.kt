package com.mueper.app

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import coil.compose.AsyncImage

// 팔레트: 진한 회색 바탕 + 베이지 포인트
private val Bg = Color(0xFF121212)
private val Surface1 = Color(0xFF1B1B1B)      // 하단 바
private val Surface2 = Color(0xFF2A2A2A)      // 입력창, 칩, 대화상자
private val Line = Color(0xFF2E2E2E)
private val Beige = Color(0xFFD9C6A5)
private val OnBeige = Color(0xFF2B251D)
private val TextMain = Color(0xFFF1EDE6)
private val Dim = Color(0xFF9B9B9B)
private val ErrorC = Color(0xFFE07A5F)

private val ArtSong = Brush.linearGradient(listOf(Color(0xFF2E2E2E), Color(0xFF4A4640)))
private val ArtList = Brush.linearGradient(listOf(Color(0xFF4B4236), Color(0xFFA48F72)))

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
                    primary = Beige, onPrimary = OnBeige, secondary = Beige,
                    background = Bg, surface = Bg, surfaceVariant = Surface2,
                    onBackground = TextMain, onSurface = TextMain, onSurfaceVariant = Dim,
                ),
            ) { App(vm, notifOk) }
        }
    }
}

@Composable
private fun App(vm: MainViewModel, notifOk: Boolean) {
    if (!vm.connected) ConnectScreen(vm) else MainApp(vm, notifOk)
}

// ---------- 공통 ----------
@Composable
private fun fieldColors() = TextFieldDefaults.colors(
    focusedContainerColor = Surface2, unfocusedContainerColor = Surface2,
    focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent,
    cursorColor = Beige,
)

@Composable
private fun Header(title: String, trailing: @Composable RowScope.() -> Unit = {}) {
    Row(
        Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 16.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, Modifier.weight(1f), fontSize = 28.sp, fontWeight = FontWeight.Bold)
        trailing()
    }
}

@Composable
private fun Message(text: String, color: Color = Dim) =
    Text(text, color = color, fontSize = 15.sp, modifier = Modifier.padding(horizontal = 20.dp, vertical = 20.dp))

@Composable
private fun Art(size: Dp, brush: Brush, icon: ImageVector, tint: Color = Color(0xFFCFC3AE)) {
    Box(Modifier.size(size).clip(RoundedCornerShape(8.dp)).background(brush), Alignment.Center) {
        Icon(icon, null, tint = tint, modifier = Modifier.size(size * 0.42f))
    }
}

@Composable
private fun AppDialog(
    title: String, onDismiss: () -> Unit, confirm: (@Composable () -> Unit)?,
    dismissLabel: String = "취소", body: @Composable () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss, containerColor = Surface2, titleContentColor = TextMain, textContentColor = TextMain,
        title = { Text(title, fontWeight = FontWeight.Bold) },
        text = body,
        confirmButton = { confirm?.invoke() },
        dismissButton = { TextButton(onDismiss) { Text(dismissLabel, color = Dim) } },
    )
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
    Column(
        Modifier.fillMaxSize().background(Bg).systemBarsPadding().imePadding().padding(24.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        Text("Mueper", fontSize = 34.sp, fontWeight = FontWeight.Bold)
        Text("내 서버에 연결하세요", color = Dim, modifier = Modifier.padding(top = 4.dp, bottom = 28.dp))
        TextField(
            url, { url = it }, label = { Text("서버 주소 (https://...ts.net)") },
            singleLine = true, shape = RoundedCornerShape(14.dp), colors = fieldColors(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Next),
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(12.dp))
        TextField(
            token, { token = it }, label = { Text("토큰") },
            singleLine = true, shape = RoundedCornerShape(14.dp), colors = fieldColors(),
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { vm.connect(url, token) }),
            modifier = Modifier.fillMaxWidth(),
        )
        vm.connectError?.let { Text(it, color = ErrorC, modifier = Modifier.padding(top = 12.dp)) }
        Spacer(Modifier.height(24.dp))
        Button(
            onClick = { vm.connect(url, token) }, enabled = !vm.connecting,
            colors = ButtonDefaults.buttonColors(containerColor = Beige, contentColor = OnBeige),
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth().heightIn(min = 54.dp),
        ) {
            if (vm.connecting) CircularProgressIndicator(Modifier.size(20.dp), color = OnBeige, strokeWidth = 2.dp)
            else Text("연결", fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
        }
        OutlinedButton(
            onClick = { camPerm.launch(Manifest.permission.CAMERA) },
            shape = RoundedCornerShape(14.dp), border = BorderStroke(1.dp, Beige),
            modifier = Modifier.fillMaxWidth().heightIn(min = 54.dp).padding(top = 10.dp),
        ) { Text("QR로 연결", color = Beige, fontSize = 17.sp) }
    }
}

// ---------- 메인 ----------
@Composable
private fun MainApp(vm: MainViewModel, notifOk: Boolean) {
    val ctx = LocalContext.current
    LaunchedEffect(vm.notice) { vm.notice?.let { Toast.makeText(ctx, it, Toast.LENGTH_SHORT).show(); vm.clearNotice() } }
    if (vm.askBattery) AppDialog(
        "화면을 꺼도 계속 재생하려면", vm::dismissBatteryAsk,
        confirm = {
            TextButton({
                vm.dismissBatteryAsk()
                val req = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${ctx.packageName}"))
                runCatching { ctx.startActivity(req) }.onFailure {
                    runCatching { ctx.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) }
                }
            }) { Text("설정 열기", color = Beige) }
        },
        dismissLabel = "나중에",
    ) { Text("폰의 배터리 절전이 앱을 멈출 수 있어요. 이 앱을 절전 제한에서 제외하면 재생이 끊기지 않아요.") }

    var tab by remember { mutableIntStateOf(0) }
    val notif = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= 33) notif.launch(Manifest.permission.POST_NOTIFICATIONS)
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        bottomBar = {
            Column(Modifier.background(Surface1)) {
                if (!notifOk && vm.nowTitle != null) {
                    Row(Modifier.fillMaxWidth().padding(start = 20.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("알림을 허용해야 알림창·잠금화면 컨트롤이 보여요", Modifier.weight(1f), fontSize = 12.sp, color = Dim)
                        TextButton({
                            ctx.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                                .putExtra(Settings.EXTRA_APP_PACKAGE, ctx.packageName))
                        }, Modifier.heightIn(min = 48.dp)) { Text("설정", color = Beige) }
                    }
                }
                if (vm.nowTitle != null) MiniPlayer(vm)
                NavigationBar(containerColor = Surface1, tonalElevation = 0.dp) {
                    val colors = NavigationBarItemDefaults.colors(
                        selectedIconColor = Beige, selectedTextColor = Beige,
                        unselectedIconColor = Dim, unselectedTextColor = Dim,
                        indicatorColor = Color.Transparent,
                    )
                    NavigationBarItem(tab == 0, { tab = 0 }, { Icon(Icons.Default.Search, null) },
                        label = { Text("검색", fontSize = 11.sp) }, colors = colors)
                    NavigationBarItem(tab == 1, { tab = 1; vm.loadLibrary() }, { Icon(Icons.Default.LibraryMusic, null) },
                        label = { Text("내 노래", fontSize = 11.sp) }, colors = colors)
                }
            }
        },
    ) { pad ->
        Box(Modifier.padding(pad).fillMaxSize()) {
            if (tab == 0) SearchScreen(vm) else LibraryScreen(vm)
        }
    }
}

// ---------- 검색 ----------
@Composable
private fun SearchScreen(vm: MainViewModel) {
    var q by remember { mutableStateOf("") }
    Column(Modifier.fillMaxSize()) {
        TextField(
            value = q, onValueChange = { q = it },
            placeholder = { Text("곡 이름, 아티스트 검색", color = Dim) },
            leadingIcon = { Icon(Icons.Default.Search, null, tint = Dim) },
            trailingIcon = {
                if (q.isNotEmpty()) IconButton({ q = "" }) { Icon(Icons.Default.Close, "지우기", tint = Dim) }
            },
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { vm.search(q) }),
            shape = RoundedCornerShape(14.dp), colors = fieldColors(),
            modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 12.dp).heightIn(min = 54.dp),
        )
        Spacer(Modifier.height(8.dp))
        when {
            vm.searching -> Box(Modifier.fillMaxWidth().padding(40.dp), Alignment.Center) { CircularProgressIndicator(color = Beige) }
            vm.searchError != null -> Message(vm.searchError!!, ErrorC)
            vm.results.isEmpty() -> Column(
                Modifier.fillMaxWidth().padding(top = 80.dp), horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Icon(Icons.Default.Search, null, tint = Surface2, modifier = Modifier.size(64.dp))
                Spacer(Modifier.height(12.dp))
                Text("노래를 검색해서 서버에 저장하세요", color = Dim, fontSize = 15.sp)
            }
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
        Modifier.fillMaxWidth().heightIn(min = 76.dp)
            .clickable(enabled = !busy && status != "완료") { vm.download(v) }
            .padding(horizontal = 20.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AsyncImage(
            v.thumbnail, null, contentScale = ContentScale.Crop,
            modifier = Modifier.size(60.dp).clip(RoundedCornerShape(8.dp)).background(Surface2),
        )
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(v.title, maxLines = 2, overflow = TextOverflow.Ellipsis, fontSize = 16.sp, fontWeight = FontWeight.Medium)
            Text(listOf(v.channel, fmt(v.duration)).filter { it.isNotBlank() }.joinToString(" · "),
                color = Dim, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 2.dp))
            if (status == "오류" && job?.error != null)
                Text(job.error, color = ErrorC, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.widthIn(min = 52.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            when {
                busy -> {
                    Box(Modifier.size(40.dp), Alignment.Center) { CircularProgressIndicator(Modifier.size(22.dp), color = Beige, strokeWidth = 2.dp) }
                    Text(status!!, color = Dim, fontSize = 11.sp)
                }
                status == "완료" -> {
                    Box(Modifier.size(40.dp), Alignment.Center) { Icon(Icons.Default.CheckCircle, null, tint = Beige, modifier = Modifier.size(26.dp)) }
                    Text("완료", color = Dim, fontSize = 11.sp)
                }
                else -> {
                    val err = status == "오류"
                    Box(
                        Modifier.size(40.dp).clip(CircleShape).border(1.dp, if (err) ErrorC else Beige, CircleShape)
                            .clickable { vm.download(v) },
                        Alignment.Center,
                    ) { Icon(if (err) Icons.Default.Refresh else Icons.Default.Download, if (err) "재시도" else "받기",
                        tint = if (err) ErrorC else Beige, modifier = Modifier.size(22.dp)) }
                    Text(if (err) "재시도" else "받기", color = if (err) ErrorC else Dim, fontSize = 11.sp)
                }
            }
        }
    }
}

// ---------- 내 노래 ----------
@Composable
private fun UnderlineTab(label: String, selected: Boolean, onClick: () -> Unit) {
    Column(
        Modifier.clickable(onClick = onClick).padding(horizontal = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(label, fontSize = 17.sp, fontWeight = FontWeight.Bold, color = if (selected) TextMain else Dim,
            modifier = Modifier.padding(top = 10.dp, bottom = 10.dp))
        Box(Modifier.height(2.dp).fillMaxWidth().background(if (selected) Beige else Color.Transparent))
    }
}

@Composable
private fun LibraryScreen(vm: MainViewModel) {
    LaunchedEffect(Unit) { vm.loadLibrary(); vm.loadPlaylists() }
    var confirm by remember { mutableStateOf(false) }
    var mode by remember { mutableIntStateOf(0) }            // 0 전체 곡, 1 재생목록
    var openId by remember { mutableStateOf<String?>(null) }
    var addTarget by remember { mutableStateOf<Song?>(null) }
    if (confirm) AppDialog(
        "서버 변경", { confirm = false },
        confirm = { TextButton({ confirm = false; vm.logout() }) { Text("변경", color = Beige) } },
    ) { Text("저장된 연결 정보를 지우고 재생을 멈춰요. 다시 연결할 수 있어요.") }
    addTarget?.let { song -> AddToPlaylistDialog(vm, song) { addTarget = null } }
    Column(Modifier.fillMaxSize()) {
        if (openId == null) {
            Header("내 노래") {
                TextButton({ confirm = true }, Modifier.heightIn(min = 48.dp)) { Text("서버 변경", color = Dim, fontSize = 13.sp) }
            }
            Row(Modifier.padding(start = 20.dp), horizontalArrangement = Arrangement.spacedBy(22.dp)) {
                UnderlineTab("전체 곡", mode == 0) { mode = 0 }
                UnderlineTab("재생목록", mode == 1) { mode = 1 }
            }
            Box(Modifier.fillMaxWidth().height(1.dp).background(Line))
        }
        when {
            openId != null -> PlaylistDetail(vm, openId!!) { openId = null }
            mode == 0 -> SongList(vm) { addTarget = it }
            else -> PlaylistList(vm) { openId = it }
        }
    }
}

@Composable
private fun SongList(vm: MainViewModel, onAdd: (Song) -> Unit) {
    when {
        vm.libraryError != null && vm.library.isEmpty() -> Message(vm.libraryError!!, ErrorC)
        vm.library.isEmpty() -> Message(if (vm.libraryLoading) "불러오는 중…" else "저장된 노래가 없어요. 검색 탭에서 받아보세요")
        else -> LazyColumn(Modifier.fillMaxSize()) {
            itemsIndexed(vm.library, key = { _, s -> s.file }) { i, s ->
                val current = vm.nowFile == s.file
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 72.dp).clickable { vm.play(i) }
                        .padding(start = 20.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Art(56.dp, ArtSong, if (current && vm.isPlaying) Icons.Default.GraphicEq else Icons.Default.MusicNote,
                        if (current) Beige else Color(0xFFCFC3AE))
                    Spacer(Modifier.width(14.dp))
                    Text(s.title, Modifier.weight(1f), maxLines = 2, overflow = TextOverflow.Ellipsis, fontSize = 16.sp,
                        fontWeight = FontWeight.Medium, color = if (current) Beige else TextMain)
                    IconButton({ onAdd(s) }, Modifier.size(48.dp)) {
                        Icon(Icons.AutoMirrored.Filled.PlaylistAdd, "재생목록에 추가", tint = Dim)
                    }
                }
            }
        }
    }
}

@Composable
private fun NameDialog(title: String, initial: String, confirmLabel: String, onDone: (String) -> Unit, onCancel: () -> Unit) {
    var name by remember { mutableStateOf(initial) }
    AppDialog(
        title, onCancel,
        confirm = { TextButton({ if (name.isNotBlank()) onDone(name.trim()) }) { Text(confirmLabel, color = Beige) } },
    ) {
        TextField(name, { if (it.length <= 50) name = it }, singleLine = true,
            placeholder = { Text("재생목록 이름", color = Dim) },
            shape = RoundedCornerShape(12.dp),
            colors = TextFieldDefaults.colors(
                focusedContainerColor = Bg, unfocusedContainerColor = Bg,
                focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent, cursorColor = Beige,
            ))
    }
}

@Composable
private fun AddToPlaylistDialog(vm: MainViewModel, song: Song, onClose: () -> Unit) {
    var creating by remember { mutableStateOf(false) }
    if (creating) {
        NameDialog("새 재생목록", "", "만들고 추가", { vm.createPlaylist(it, song.file); onClose() }, onClose)
        return
    }
    AppDialog("재생목록에 추가", onClose, confirm = null, dismissLabel = "닫기") {
        Column(Modifier.heightIn(max = 320.dp).verticalScroll(rememberScrollState())) {
            TextButton({ creating = true }, Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                Text("＋ 새 재생목록", color = Beige, modifier = Modifier.fillMaxWidth())
            }
            vm.playlists.forEach { p ->
                TextButton({ vm.addToPlaylist(p.id, song.file); onClose() }, Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                    Text(p.name, color = TextMain, modifier = Modifier.fillMaxWidth(), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

@Composable
private fun PlaylistList(vm: MainViewModel, onOpen: (String) -> Unit) {
    var creating by remember { mutableStateOf(false) }
    if (creating) NameDialog("새 재생목록", "", "만들기", { vm.createPlaylist(it); creating = false }, { creating = false })
    LazyColumn(Modifier.fillMaxSize()) {
        item {
            Row(
                Modifier.fillMaxWidth().heightIn(min = 60.dp).clickable { creating = true }.padding(horizontal = 20.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Default.Add, null, tint = TextMain, modifier = Modifier.size(24.dp))
                Spacer(Modifier.width(10.dp))
                Text("새 재생목록", fontSize = 16.sp, fontWeight = FontWeight.Medium)
            }
        }
        if (vm.playlists.isEmpty()) item { Message("재생목록이 없어요. 전체 곡에서 곡 옆 버튼으로 추가할 수 있어요") }
        items(vm.playlists, key = { it.id }) { p ->
            Row(
                Modifier.fillMaxWidth().heightIn(min = 80.dp).clickable { onOpen(p.id) }
                    .padding(start = 20.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Art(64.dp, ArtList, Icons.AutoMirrored.Filled.QueueMusic)
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(p.name, maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                    Text("${p.files.size}곡", color = Dim, fontSize = 13.sp, modifier = Modifier.padding(top = 2.dp))
                }
                IconButton({ vm.playPlaylistAll(p) }, Modifier.size(52.dp), enabled = p.files.isNotEmpty()) {
                    Icon(Icons.Default.PlayArrow, "재생", tint = TextMain, modifier = Modifier.size(34.dp))
                }
            }
        }
    }
}

@Composable
private fun PlaylistDetail(vm: MainViewModel, id: String, onBack: () -> Unit) {
    val pl = vm.playlists.firstOrNull { it.id == id }
    LaunchedEffect(pl == null) { if (pl == null) onBack() }
    if (pl == null) return
    var rename by remember { mutableStateOf(false) }
    var delete by remember { mutableStateOf(false) }
    if (rename) NameDialog("이름 변경", pl.name, "변경", { vm.renamePlaylist(pl.id, it); rename = false }, { rename = false })
    if (delete) AppDialog(
        "재생목록 삭제", { delete = false },
        confirm = { TextButton({ delete = false; vm.deletePlaylist(pl.id) }) { Text("삭제", color = ErrorC) } },
    ) { Text("\"${pl.name}\" 목록만 삭제돼요. 곡 파일은 그대로 남아요.") }
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(start = 4.dp, end = 8.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onBack, Modifier.size(48.dp)) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "뒤로") }
            Text(pl.name, Modifier.weight(1f), fontSize = 22.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            TextButton({ rename = true }, Modifier.heightIn(min = 48.dp)) { Text("이름", color = Dim) }
            TextButton({ delete = true }, Modifier.heightIn(min = 48.dp)) { Text("삭제", color = Dim) }
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(Line))
        if (pl.files.isEmpty()) Message("비어 있어요. 전체 곡에서 곡을 추가하세요")
        LazyColumn(Modifier.fillMaxSize()) {
            itemsIndexed(pl.files, key = { _, f -> f }) { i, f ->
                val song = vm.library.firstOrNull { it.file == f }
                val missing = song == null && !vm.libraryLoading
                val current = vm.nowFile == f
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 68.dp)
                        .clickable(enabled = song != null) { vm.playPlaylist(pl, i) }
                        .padding(start = 20.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Art(52.dp, ArtSong, Icons.Default.MusicNote, if (current) Beige else Color(0xFFCFC3AE))
                    Spacer(Modifier.width(14.dp))
                    Text(
                        song?.title ?: (f.removeSuffix(".mp3") + if (missing) "  (없는 곡)" else ""),
                        Modifier.weight(1f), maxLines = 2, overflow = TextOverflow.Ellipsis, fontSize = 16.sp,
                        fontWeight = FontWeight.Medium,
                        color = when { missing -> Dim.copy(alpha = 0.6f); current -> Beige; else -> TextMain },
                    )
                    IconButton({ vm.removeFromPlaylist(pl.id, f) }, Modifier.size(48.dp)) {
                        Icon(Icons.Default.Close, "목록에서 빼기", tint = Dim)
                    }
                }
            }
        }
    }
}

// ---------- 재생 바 ----------
@Composable
private fun MiniPlayer(vm: MainViewModel) {
    Box(Modifier.fillMaxWidth().height(1.dp).background(Line))
    Row(
        Modifier.fillMaxWidth().heightIn(min = 68.dp).padding(start = 20.dp, end = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(vm.nowTitle.orEmpty(), maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 16.sp, fontWeight = FontWeight.Bold)
            Text(if (vm.isPlaying) "재생 중" else "일시정지", color = Dim, fontSize = 13.sp)
        }
        IconButton(vm::previous, Modifier.size(48.dp)) { Icon(Icons.Default.SkipPrevious, "이전곡", modifier = Modifier.size(30.dp)) }
        IconButton(vm::togglePlay, Modifier.size(56.dp)) {
            Icon(if (vm.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                if (vm.isPlaying) "일시정지" else "재생", modifier = Modifier.size(42.dp))
        }
        IconButton(vm::next, Modifier.size(48.dp)) { Icon(Icons.Default.SkipNext, "다음곡", modifier = Modifier.size(30.dp)) }
    }
}
