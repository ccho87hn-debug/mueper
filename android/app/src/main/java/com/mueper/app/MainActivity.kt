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
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.LibraryMusic
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import coil.compose.AsyncImage

// ---------- 팔레트: FLO 구조 + 베이지/회색 ----------
internal val Bg = Color(0xFF0E0E0E)          // 화면 바탕 (거의 검정)
internal val Bar = Color(0xFF1E1E1E)         // 재생 바
internal val Field = Color(0xFF2A2A2A)       // 검색창, 빈 표지
internal val Line = Color(0xFF262626)        // 구분선
internal val Beige = Color(0xFFD8C3A5)       // 포인트 (밑줄, 버튼, 진행)
internal val OnBeige = Color(0xFF2A241C)
internal val TextMain = Color(0xFFF4F4F4)
internal val Dim = Color(0xFF8C8C8C)
internal val ErrorC = Color(0xFFE07A5F)

private fun thumbOf(id: String?) = id?.let { "https://i.ytimg.com/vi/$it/mqdefault.jpg" }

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
        setContent { MueperTheme { App(vm, notifOk) } }
    }
}

@Composable
internal fun MueperTheme(content: @Composable () -> Unit) = MaterialTheme(
    colorScheme = darkColorScheme(
        primary = Beige, onPrimary = OnBeige, secondary = Beige,
        background = Bg, surface = Bg, surfaceVariant = Field,
        onBackground = TextMain, onSurface = TextMain, onSurfaceVariant = Dim,
    ),
    content = content,
)

@Composable
private fun App(vm: MainViewModel, notifOk: Boolean) {
    if (!vm.connected) ConnectScreen(vm) else MainApp(vm, notifOk)
}

// ---------- 공통 ----------
@Composable
private fun Cover(url: String?, size: Dp, corner: Dp = 6.dp, fallback: ImageVector = Icons.Default.MusicNote) {
    Box(Modifier.size(size).clip(RoundedCornerShape(corner)).background(Field), Alignment.Center) {
        Icon(fallback, null, tint = Color(0xFF5A5A5A), modifier = Modifier.size(size * 0.4f))
        if (url != null) AsyncImage(url, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
    }
}

/** 재생목록 표지: 곡 썸네일 4장을 2x2로 (FLO 리스트 표지처럼). */
@Composable
private fun Mosaic(ids: List<String?>, size: Dp) {
    val urls = ids.mapNotNull(::thumbOf).take(4)
    if (urls.size < 4) { Cover(urls.firstOrNull(), size, fallback = Icons.AutoMirrored.Filled.QueueMusic); return }
    Box(Modifier.size(size).clip(RoundedCornerShape(6.dp)).background(Field), Alignment.Center) {
      Icon(Icons.AutoMirrored.Filled.QueueMusic, null, tint = Color(0xFF5A5A5A), modifier = Modifier.size(size * 0.4f))
      Column(Modifier.fillMaxSize()) {
        for (r in 0..1) Row(Modifier.weight(1f)) {
            for (c in 0..1) AsyncImage(urls[r * 2 + c], null, contentScale = ContentScale.Crop,
                modifier = Modifier.weight(1f).fillMaxHeight())
        }
      }
    }
}

@Composable
private fun Message(text: String, color: Color = Dim) =
    Text(text, color = color, fontSize = 15.sp, modifier = Modifier.padding(horizontal = 20.dp, vertical = 20.dp))

@Composable
private fun AppDialog(
    title: String, onDismiss: () -> Unit, confirm: (@Composable () -> Unit)?,
    dismissLabel: String = "취소", body: @Composable () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss, containerColor = Color(0xFF242424), titleContentColor = TextMain, textContentColor = TextMain,
        shape = RoundedCornerShape(16.dp),
        title = { Text(title, fontWeight = FontWeight.Bold, fontSize = 19.sp) },
        text = body,
        confirmButton = { confirm?.invoke() },
        dismissButton = { TextButton(onDismiss) { Text(dismissLabel, color = Dim) } },
    )
}

@Composable
private fun fieldColors(container: Color = Field) = TextFieldDefaults.colors(
    focusedContainerColor = container, unfocusedContainerColor = container,
    focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent, cursorColor = Beige,
)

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
        Text("Mueper", fontSize = 36.sp, fontWeight = FontWeight.ExtraBold, color = Beige)
        Text("내 음악 서버에 연결하세요", color = Dim, fontSize = 16.sp, modifier = Modifier.padding(top = 6.dp, bottom = 32.dp))
        TextField(
            url, { url = it }, label = { Text("서버 주소 (https://...ts.net)") },
            singleLine = true, shape = RoundedCornerShape(12.dp), colors = fieldColors(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Next),
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(12.dp))
        TextField(
            token, { token = it }, label = { Text("토큰") },
            singleLine = true, shape = RoundedCornerShape(12.dp), colors = fieldColors(),
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { vm.connect(url, token) }),
            modifier = Modifier.fillMaxWidth(),
        )
        vm.connectError?.let { Text(it, color = ErrorC, modifier = Modifier.padding(top = 12.dp)) }
        Spacer(Modifier.height(28.dp))
        Button(
            onClick = { vm.connect(url, token) }, enabled = !vm.connecting,
            colors = ButtonDefaults.buttonColors(containerColor = Beige, contentColor = OnBeige),
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth().heightIn(min = 54.dp),
        ) {
            if (vm.connecting) CircularProgressIndicator(Modifier.size(20.dp), color = OnBeige, strokeWidth = 2.dp)
            else Text("연결", fontSize = 17.sp, fontWeight = FontWeight.Bold)
        }
        OutlinedButton(
            onClick = { camPerm.launch(Manifest.permission.CAMERA) },
            shape = RoundedCornerShape(12.dp), border = BorderStroke(1.dp, Color(0xFF3A3A3A)),
            modifier = Modifier.fillMaxWidth().heightIn(min = 54.dp).padding(top = 10.dp),
        ) {
            Icon(Icons.Default.QrCodeScanner, null, tint = TextMain, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
            Text("QR로 연결", color = TextMain, fontSize = 17.sp)
        }
    }
}

// ---------- 메인 ----------
@Composable
internal fun MainApp(vm: MainViewModel, notifOk: Boolean, startTab: Int = 1, askNotif: Boolean = true, startMode: Int = 0) {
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

    var tab by remember { mutableIntStateOf(startTab) }
    var showPlayer by remember { mutableStateOf(false) }
    if (vm.nowTitle == null) showPlayer = false
    BackHandler(enabled = showPlayer) { showPlayer = false }
    val notif = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    LaunchedEffect(Unit) {
        if (askNotif && Build.VERSION.SDK_INT >= 33) notif.launch(Manifest.permission.POST_NOTIFICATIONS)
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        bottomBar = {
            Column(Modifier.background(Bg).navigationBarsPadding()) {
                if (!notifOk && vm.nowTitle != null) {
                    Row(Modifier.fillMaxWidth().background(Bar).padding(start = 18.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("알림을 허용해야 알림창·잠금화면 컨트롤이 보여요", Modifier.weight(1f), fontSize = 12.sp, color = Dim)
                        TextButton({
                            ctx.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                                .putExtra(Settings.EXTRA_APP_PACKAGE, ctx.packageName))
                        }, Modifier.heightIn(min = 48.dp)) { Text("설정", color = Beige) }
                    }
                }
                if (vm.nowTitle != null) MiniPlayer(vm) { showPlayer = true }
                BottomTabs(tab) { tab = it; if (it == 1) vm.loadLibrary() }
            }
        },
    ) { pad ->
        Box(Modifier.padding(pad).fillMaxSize()) {
            if (tab == 0) SearchScreen(vm) else LibraryScreen(vm, startMode)
        }
    }
    // 재생 바를 누르면 FLO처럼 전체 화면 재생기
    AnimatedVisibility(
        showPlayer,
        enter = slideInVertically(initialOffsetY = { it }),
        exit = slideOutVertically(targetOffsetY = { it }),
    ) { NowPlayingScreen(vm) { showPlayer = false } }
}

/** FLO처럼 아이콘 + 작은 글자, 배경은 화면과 같고 선택은 흰색. */
@Composable
private fun BottomTabs(tab: Int, onSelect: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth().height(64.dp)) {
        listOf(
            Triple("검색", Icons.Default.Search, 0),
            Triple("내 노래", Icons.Outlined.LibraryMusic, 1),
        ).forEach { (label, icon, i) ->
            val sel = tab == i
            Column(
                Modifier.weight(1f).fillMaxHeight().clickable { onSelect(i) },
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
            ) {
                Icon(icon, label, tint = if (sel) TextMain else Dim, modifier = Modifier.size(28.dp))
                Text(label, fontSize = 12.sp, color = if (sel) TextMain else Dim,
                    fontWeight = if (sel) FontWeight.Bold else FontWeight.Normal, modifier = Modifier.padding(top = 2.dp))
            }
        }
    }
}

// ---------- 검색 ----------
@Composable
internal fun SearchScreen(vm: MainViewModel, initialQuery: String = "") {
    var q by remember { mutableStateOf(initialQuery) }
    var ask by remember { mutableStateOf<Video?>(null) }   // 설치 확인 대상
    ask?.let { v ->
        AppDialog(
            "설치할까요?", { ask = null },
            confirm = { TextButton({ ask = null; vm.download(v) }) { Text("네", color = Beige, fontSize = 16.sp, fontWeight = FontWeight.Bold) } },
            dismissLabel = "아니요",
        ) {
            Column {
                Text(v.title, fontSize = 16.sp, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text("서버에 mp3로 저장해요.", color = Dim, fontSize = 14.sp, modifier = Modifier.padding(top = 6.dp))
            }
        }
    }
    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 8.dp)
                .height(52.dp).clip(RoundedCornerShape(10.dp)).background(Field).padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Default.Search, null, tint = Dim, modifier = Modifier.size(26.dp))
            Spacer(Modifier.width(10.dp))
            Box(Modifier.weight(1f)) {
                if (q.isEmpty()) Text("곡 이름이나 아티스트를 검색해보세요.", color = Dim, fontSize = 16.sp, maxLines = 1)
                BasicTextField(
                    q, { q = it }, singleLine = true,
                    textStyle = TextStyle(color = TextMain, fontSize = 16.sp),
                    cursorBrush = SolidColor(Beige),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { vm.search(q) }),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            if (q.isNotEmpty()) IconButton({ q = "" }, Modifier.size(40.dp)) {
                Icon(Icons.Default.Cancel, "지우기", tint = Dim, modifier = Modifier.size(20.dp))
            }
        }
        when {
            vm.searching -> Box(Modifier.fillMaxWidth().padding(48.dp), Alignment.Center) { CircularProgressIndicator(color = Beige) }
            vm.searchError != null -> Message(vm.searchError!!, ErrorC)
            vm.results.isEmpty() -> SearchHint(vm)
            else -> LazyColumn(Modifier.fillMaxSize()) {
                item {
                    Text("검색 결과", fontSize = 20.sp, fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(start = 20.dp, top = 12.dp, bottom = 6.dp))
                }
                items(vm.results, key = { it.id }) { v -> VideoRow(v, vm) { ask = v } }
            }
        }
    }
}

/** 검색 전 화면: FLO의 '급상승 검색어' 자리에 최근 받은 곡을 번호 목록으로. */
@Composable
private fun SearchHint(vm: MainViewModel) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        Box(
            Modifier.padding(16.dp).fillMaxWidth().clip(RoundedCornerShape(12.dp))
                .background(Color(0xFF161616)).padding(18.dp),
        ) {
            Column {
                Text("노래 깔기", fontSize = 17.sp, fontWeight = FontWeight.Bold)
                Text("검색해서 고르면 서버가 mp3로 저장해요. 폰에는 저장하지 않고 스트리밍으로 들어요.",
                    color = Dim, fontSize = 14.sp, modifier = Modifier.padding(top = 6.dp))
            }
        }
        if (vm.library.isNotEmpty()) {
            Text("최근 받은 곡", fontSize = 22.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(start = 20.dp, top = 16.dp, bottom = 8.dp))
            vm.library.take(7).forEachIndexed { i, s ->
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 52.dp).clickable { vm.play(i) }.padding(horizontal = 20.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("${i + 1}", color = Beige, fontSize = 18.sp, modifier = Modifier.width(36.dp))
                    Text(s.title, fontSize = 17.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

private fun fmt(sec: Int?): String =
    if (sec == null) "" else "%d:%02d".format(sec / 60, sec % 60)

@Composable
private fun VideoRow(v: Video, vm: MainViewModel, onRequest: () -> Unit) {
    val job = vm.jobs[v.id]
    val saved = vm.library.any { it.id == v.id }
    val st = job?.status ?: if (saved) "done" else null
    val busy = st == "queued" || st == "downloading"
    Row(
        Modifier.fillMaxWidth().heightIn(min = 72.dp)
            .clickable(enabled = !busy && st != "done") { onRequest() }
            .padding(start = 20.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Cover(v.thumbnail, 56.dp)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(v.title, maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 17.sp)
            val sub = when (st) {
                "queued" -> "대기 중" to Beige
                "downloading" -> "받는 중…" to Beige
                "done" -> "저장됨" to Beige
                "error" -> ("오류: " + (job?.error ?: "")) to ErrorC
                else -> listOf(v.channel, fmt(v.duration)).filter { it.isNotBlank() }.joinToString(" · ") to Dim
            }
            Text(sub.first, color = sub.second, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 3.dp))
        }
        Box(Modifier.size(48.dp), Alignment.Center) {
            when {
                busy -> CircularProgressIndicator(Modifier.size(22.dp), color = Beige, strokeWidth = 2.dp)
                st == "done" -> Icon(Icons.Default.CheckCircle, "저장됨", tint = Beige, modifier = Modifier.size(26.dp))
                st == "error" -> IconButton(onRequest) { Icon(Icons.Default.Refresh, "재시도", tint = ErrorC) }
                else -> IconButton(onRequest) { Icon(Icons.Default.Download, "받기", tint = TextMain, modifier = Modifier.size(28.dp)) }
            }
        }
    }
}

// ---------- 내 노래 (FLO '보관함' 구조) ----------
@Composable
internal fun LibraryScreen(vm: MainViewModel, startMode: Int = 0) {
    LaunchedEffect(Unit) { vm.loadLibrary(); vm.loadPlaylists() }
    var confirm by remember { mutableStateOf(false) }
    var mode by remember { mutableIntStateOf(startMode) }        // 0 내 리스트, 1 전체 곡
    var openId by remember { mutableStateOf<String?>(null) }
    var addTarget by remember { mutableStateOf<Song?>(null) }
    var deleteTarget by remember { mutableStateOf<Song?>(null) }
    var creating by remember { mutableStateOf(false) }
    deleteTarget?.let { song ->
        AppDialog(
            "곡 삭제", { deleteTarget = null },
            confirm = { TextButton({ deleteTarget = null; vm.deleteSong(song) }) { Text("삭제", color = ErrorC) } },
        ) { Text("\"${song.title}\"을(를) 서버에서 삭제할까요?\n파일이 지워져 되돌릴 수 없고, 담긴 리스트에서도 빠져요.") }
    }
    if (confirm) AppDialog(
        "서버 변경", { confirm = false },
        confirm = { TextButton({ confirm = false; vm.logout() }) { Text("변경", color = Beige) } },
    ) { Text("저장된 연결 정보를 지우고 재생을 멈춰요. 다시 연결할 수 있어요.") }
    addTarget?.let { song -> AddToPlaylistDialog(vm, song) { addTarget = null } }
    if (creating) NameDialog("새 리스트", "", "만들기", { vm.createPlaylist(it); creating = false }, { creating = false })

    openId?.let { id -> PlaylistDetail(vm, id) { openId = null }; return }

    LazyColumn(Modifier.fillMaxSize()) {
        item {
            Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 18.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("내 노래", fontSize = 32.sp, fontWeight = FontWeight.ExtraBold, modifier = Modifier.weight(1f))
                IconButton({ confirm = true }, Modifier.size(48.dp)) {
                    Icon(Icons.Outlined.Settings, "서버 변경", tint = TextMain, modifier = Modifier.size(28.dp))
                }
            }
        }
        if (vm.library.isNotEmpty()) item {
            Text("최근 받은 곡", fontSize = 22.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(start = 20.dp, top = 22.dp, bottom = 12.dp))
            LazyRow(contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                itemsIndexed(vm.library.take(10), key = { _, s -> s.file }) { i, s ->
                    Column(Modifier.width(132.dp).clickable { vm.play(i) }) {
                        Cover(thumbOf(s.id), 132.dp, corner = 8.dp)
                        Text(s.title, fontSize = 14.sp, color = Dim, maxLines = 2, overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(top = 8.dp))
                    }
                }
            }
        }
        item {
            Row(Modifier.padding(start = 20.dp, top = 22.dp), horizontalArrangement = Arrangement.spacedBy(26.dp)) {
                UnderlineTab("내 리스트", mode == 0) { mode = 0 }
                UnderlineTab("전체 곡", mode == 1) { mode = 1 }
            }
            Box(Modifier.fillMaxWidth().height(1.dp).background(Line))
        }
        if (mode == 0) {
            item {
                Text("리스트는 서버에 저장돼요. 앱을 지워도 남아 있어요.", color = Dim, fontSize = 14.sp,
                    modifier = Modifier.padding(start = 20.dp, top = 18.dp, bottom = 6.dp))
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 56.dp).clickable { creating = true }.padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Default.Add, null, tint = TextMain, modifier = Modifier.size(30.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("리스트 추가", fontSize = 17.sp)
                }
            }
            if (vm.playlists.isEmpty()) item { Message("아직 리스트가 없어요. '전체 곡'에서 곡 옆 ⋮ → 내 리스트에 담기") }
            items(vm.playlists, key = { it.id }) { p ->
                val ids = p.files.map { f -> vm.library.firstOrNull { it.file == f }?.id }
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 84.dp).clickable { openId = p.id }
                        .padding(start = 20.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Mosaic(ids, 64.dp)
                    Spacer(Modifier.width(16.dp))
                    Column(Modifier.weight(1f)) {
                        Text(p.name, maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 18.sp)
                        Text("${p.files.size}곡", color = Dim, fontSize = 15.sp, modifier = Modifier.padding(top = 4.dp))
                    }
                    IconButton({ vm.playPlaylistAll(p) }, Modifier.size(52.dp), enabled = p.files.isNotEmpty()) {
                        Icon(Icons.Default.PlayArrow, "재생", tint = TextMain, modifier = Modifier.size(34.dp))
                    }
                }
            }
        } else {
            when {
                vm.libraryError != null && vm.library.isEmpty() -> item { Message(vm.libraryError!!, ErrorC) }
                vm.library.isEmpty() -> item {
                    Message(if (vm.libraryLoading) "불러오는 중…" else "저장된 노래가 없어요. 검색 탭에서 받아보세요")
                }
                else -> {
                    item { Spacer(Modifier.height(8.dp)) }
                    itemsIndexed(vm.library, key = { _, s -> s.file }) { i, s ->
                        SongRow(s, vm.nowFile == s.file, vm.isPlaying, onClick = { vm.play(i) }) {
                            SongMenu(onAdd = { addTarget = s }, onDelete = { deleteTarget = s })
                        }
                    }
                }
            }
        }
        item { Spacer(Modifier.height(16.dp)) }
    }
}

/** 곡 옆 ⋮ 메뉴: 리스트에 담기 / 삭제 */
@Composable
private fun SongMenu(onAdd: () -> Unit, onDelete: () -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton({ open = true }, Modifier.size(48.dp)) { Icon(Icons.Default.MoreVert, "메뉴", tint = Dim) }
        DropdownMenu(open, { open = false }, containerColor = Color(0xFF242424)) {
            DropdownMenuItem(
                text = { Text("내 리스트에 담기", fontSize = 16.sp) },
                leadingIcon = { Icon(Icons.Default.Add, null, tint = TextMain) },
                onClick = { open = false; onAdd() },
                modifier = Modifier.heightIn(min = 52.dp),
            )
            DropdownMenuItem(
                text = { Text("삭제", fontSize = 16.sp, color = ErrorC) },
                leadingIcon = { Icon(Icons.Default.Delete, null, tint = ErrorC) },
                onClick = { open = false; onDelete() },
                modifier = Modifier.heightIn(min = 52.dp),
            )
        }
    }
}

@Composable
private fun UnderlineTab(label: String, selected: Boolean, onClick: () -> Unit) {
    Column(Modifier.width(IntrinsicSize.Max).clickable(onClick = onClick)) {
        Text(label, fontSize = 19.sp, fontWeight = FontWeight.Bold, color = if (selected) TextMain else Dim,
            modifier = Modifier.padding(bottom = 12.dp))
        Box(Modifier.fillMaxWidth().height(3.dp).background(if (selected) Beige else Color.Transparent))
    }
}

@Composable
private fun SongRow(
    s: Song?, current: Boolean, playing: Boolean, onClick: (() -> Unit)?,
    titleOverride: String? = null, dim: Boolean = false, trailing: @Composable () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 70.dp)
            .clickable(enabled = onClick != null) { onClick?.invoke() }
            .padding(start = 20.dp, end = 6.dp, top = 7.dp, bottom = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box {
            Cover(thumbOf(s?.id), 56.dp)
            if (current) Box(Modifier.size(56.dp).clip(RoundedCornerShape(6.dp)).background(Color(0x99000000)), Alignment.Center) {
                Icon(if (playing) Icons.Default.GraphicEq else Icons.Default.Pause, null, tint = Beige)
            }
        }
        Spacer(Modifier.width(14.dp))
        Text(
            titleOverride ?: s?.title.orEmpty(), Modifier.weight(1f), maxLines = 2, overflow = TextOverflow.Ellipsis,
            fontSize = 17.sp, color = when { dim -> Dim.copy(alpha = 0.6f); current -> Beige; else -> TextMain },
        )
        trailing()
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
            placeholder = { Text("리스트 이름", color = Dim) },
            shape = RoundedCornerShape(10.dp), colors = fieldColors(Color(0xFF161616)))
    }
}

@Composable
private fun AddToPlaylistDialog(vm: MainViewModel, song: Song, onClose: () -> Unit) {
    var creating by remember { mutableStateOf(false) }
    if (creating) {
        NameDialog("새 리스트", "", "만들고 담기", { vm.createPlaylist(it, song.file); onClose() }, onClose)
        return
    }
    AppDialog("내 리스트에 담기", onClose, confirm = null, dismissLabel = "닫기") {
        Column(Modifier.heightIn(max = 340.dp).verticalScroll(rememberScrollState())) {
            Row(
                Modifier.fillMaxWidth().heightIn(min = 52.dp).clickable { creating = true },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Default.Add, null, tint = Beige)
                Spacer(Modifier.width(10.dp))
                Text("새 리스트", color = Beige, fontSize = 16.sp)
            }
            vm.playlists.forEach { p ->
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 60.dp).clickable { vm.addToPlaylist(p.id, song.file); onClose() },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Mosaic(p.files.map { f -> vm.library.firstOrNull { it.file == f }?.id }, 44.dp)
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Text(p.name, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("${p.files.size}곡", color = Dim, fontSize = 13.sp)
                    }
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
        "리스트 삭제", { delete = false },
        confirm = { TextButton({ delete = false; vm.deletePlaylist(pl.id) }) { Text("삭제", color = ErrorC) } },
    ) { Text("\"${pl.name}\" 리스트만 삭제돼요. 곡 파일은 그대로 남아요.") }
    val ids = pl.files.map { f -> vm.library.firstOrNull { it.file == f }?.id }
    LazyColumn(Modifier.fillMaxSize()) {
        item {
            Row(Modifier.fillMaxWidth().padding(start = 4.dp, end = 4.dp, top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onBack, Modifier.size(48.dp)) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "뒤로") }
                Spacer(Modifier.weight(1f))
                TextButton({ rename = true }, Modifier.heightIn(min = 48.dp)) { Text("이름 변경", color = Dim) }
                TextButton({ delete = true }, Modifier.heightIn(min = 48.dp)) { Text("삭제", color = Dim) }
            }
            Column(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Mosaic(ids, 200.dp)
                Text(pl.name, fontSize = 24.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 18.dp, start = 24.dp, end = 24.dp))
                Text("${pl.files.size}곡", color = Dim, fontSize = 15.sp, modifier = Modifier.padding(top = 4.dp))
                Button(
                    { vm.playPlaylistAll(pl) }, enabled = pl.files.isNotEmpty(),
                    colors = ButtonDefaults.buttonColors(containerColor = Beige, contentColor = OnBeige),
                    shape = RoundedCornerShape(24.dp),
                    modifier = Modifier.padding(top = 18.dp, bottom = 12.dp).heightIn(min = 48.dp).widthIn(min = 160.dp),
                ) {
                    Icon(Icons.Default.PlayArrow, null)
                    Spacer(Modifier.width(4.dp))
                    Text("전체 재생", fontSize = 16.sp, fontWeight = FontWeight.Bold)
                }
            }
            Box(Modifier.fillMaxWidth().height(1.dp).background(Line))
            if (pl.files.isEmpty()) Message("비어 있어요. '전체 곡'에서 곡 옆 ⋮ 버튼으로 담으세요")
        }
        itemsIndexed(pl.files, key = { _, f -> f }) { i, f ->
            val song = vm.library.firstOrNull { it.file == f }
            val missing = song == null && !vm.libraryLoading
            SongRow(
                song, vm.nowFile == f, vm.isPlaying,
                onClick = if (song != null) ({ vm.playPlaylist(pl, i) }) else null,
                titleOverride = if (song == null) f.removeSuffix(".mp3") + if (missing) "  (없는 곡)" else "" else null,
                dim = missing,
            ) {
                IconButton({ vm.removeFromPlaylist(pl.id, f) }, Modifier.size(48.dp)) {
                    Icon(Icons.Default.Close, "리스트에서 빼기", tint = Dim)
                }
            }
        }
    }
}

// ---------- 재생 바 (FLO 하단 미니 플레이어) ----------
private fun mmss(ms: Long): String { val t = ms / 1000; return "%d:%02d".format(t / 60, t % 60) }

/** 재생 바 맨 위의 진행 막대. 누르면 그 위치로, 끌면 놓는 위치로 이동. */
@Composable
private fun SeekLine(vm: MainViewModel) {
    val dur = vm.durationMs
    var dragFrac by remember { mutableStateOf<Float?>(null) }
    val frac = dragFrac ?: if (dur > 0) (vm.positionMs.toFloat() / dur).coerceIn(0f, 1f) else 0f
    var widthPx by remember { mutableFloatStateOf(1f) }
    Box(
        Modifier.fillMaxWidth().height(22.dp)
            .onSizeChanged { widthPx = it.width.toFloat().coerceAtLeast(1f) }
            .pointerInput(dur) {
                if (dur > 0) detectTapGestures { o -> vm.seekTo(((o.x / widthPx).coerceIn(0f, 1f) * dur).toLong()) }
            }
            .pointerInput(dur) {
                if (dur > 0) detectHorizontalDragGestures(
                    onDragStart = { o -> dragFrac = (o.x / widthPx).coerceIn(0f, 1f) },
                    onHorizontalDrag = { change, _ -> change.consume(); dragFrac = (change.position.x / widthPx).coerceIn(0f, 1f) },
                    onDragEnd = { dragFrac?.let { vm.seekTo((it * dur).toLong()) }; dragFrac = null },
                    onDragCancel = { dragFrac = null },
                )
            },
        contentAlignment = Alignment.TopStart,
    ) {
        val h = if (dragFrac != null) 5.dp else 3.dp
        Box(Modifier.fillMaxWidth().height(h).background(Color(0xFF3A3A3A)))
        Box(Modifier.fillMaxWidth(frac).height(h).background(Beige))
        if (dragFrac != null) {
            // 끄는 중: 손잡이와 시간 표시
            Box(Modifier.fillMaxWidth(frac).height(h), contentAlignment = Alignment.CenterEnd) {
                Box(Modifier.offset(x = 7.dp).size(14.dp).clip(CircleShape).background(Beige))
            }
        }
    }
}

@Composable
private fun MiniPlayer(vm: MainViewModel, onOpen: () -> Unit) {
    Column(Modifier.fillMaxWidth().background(Bar)) {
        SeekLine(vm)
        Row(
            Modifier.fillMaxWidth().heightIn(min = 62.dp).padding(start = 18.dp, end = 6.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f).clickable(onClick = onOpen).padding(vertical = 6.dp)) {
                Text(vm.nowTitle.orEmpty(), maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                Text(
                    if (vm.durationMs > 0) "${mmss(vm.positionMs)} / ${mmss(vm.durationMs)}"
                    else if (vm.isPlaying) "재생 중" else "일시정지",
                    color = Dim, fontSize = 14.sp, maxLines = 1, modifier = Modifier.padding(top = 2.dp),
                )
            }
            IconButton(vm::previous, Modifier.size(50.dp)) { Icon(Icons.Default.SkipPrevious, "이전곡", tint = TextMain, modifier = Modifier.size(36.dp)) }
            IconButton(vm::togglePlay, Modifier.size(56.dp)) {
                Icon(if (vm.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                    if (vm.isPlaying) "일시정지" else "재생", tint = TextMain, modifier = Modifier.size(46.dp))
            }
            IconButton(vm::next, Modifier.size(50.dp)) { Icon(Icons.Default.SkipNext, "다음곡", tint = TextMain, modifier = Modifier.size(36.dp)) }
        }
    }
}

// ---------- 전체 화면 재생기 (FLO 플레이어) ----------
@Composable
internal fun NowPlayingScreen(vm: MainViewModel, onClose: () -> Unit) {
    val id = vm.nowFile?.let { f -> Regex("""\[([A-Za-z0-9_-]{11})]\.mp3$""").find(f)?.groupValues?.get(1) }
    var dragFrac by remember { mutableStateOf<Float?>(null) }
    val dur = vm.durationMs
    val frac = dragFrac ?: if (dur > 0) (vm.positionMs.toFloat() / dur).coerceIn(0f, 1f) else 0f
    Column(
        Modifier.fillMaxSize()
            .background(Brush.verticalGradient(listOf(Color(0xFF2B2720), Bg, Bg)))
            .clickable(enabled = false) {}          // 뒤 화면으로 터치가 새지 않게
            .systemBarsPadding(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(Modifier.fillMaxWidth().padding(start = 4.dp, top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClose, Modifier.size(52.dp)) {
                Icon(Icons.Default.KeyboardArrowDown, "닫기", tint = TextMain, modifier = Modifier.size(34.dp))
            }
        }
        Spacer(Modifier.weight(0.6f))
        BigCover(id)
        Spacer(Modifier.weight(0.5f))
        Text(vm.nowTitle.orEmpty(), color = TextMain, fontSize = 22.sp, fontWeight = FontWeight.Bold, maxLines = 2,
            overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center, modifier = Modifier.padding(horizontal = 28.dp))
        Text(if (vm.isPlaying) "재생 중" else "일시정지", color = Dim, fontSize = 15.sp, modifier = Modifier.padding(top = 6.dp))
        Spacer(Modifier.height(24.dp))
        ThinSeekBar(frac, enabled = dur > 0,
            onDrag = { dragFrac = it },
            onSeek = { f -> vm.seekTo((f * dur).toLong()); dragFrac = null },
            modifier = Modifier.fillMaxWidth().padding(horizontal = 22.dp))
        Row(Modifier.fillMaxWidth().padding(horizontal = 28.dp)) {
            Text(mmss(if (dragFrac != null) (frac * dur).toLong() else vm.positionMs), color = Dim, fontSize = 13.sp)
            Spacer(Modifier.weight(1f))
            Text(if (dur > 0) mmss(dur) else "--:--", color = Dim, fontSize = 13.sp)
        }
        Spacer(Modifier.height(20.dp))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(28.dp)) {
            IconButton(vm::previous, Modifier.size(64.dp)) {
                Icon(Icons.Default.SkipPrevious, "이전곡", tint = TextMain, modifier = Modifier.size(48.dp))
            }
            IconButton(vm::togglePlay, Modifier.size(88.dp)) {
                Icon(if (vm.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                    if (vm.isPlaying) "일시정지" else "재생", tint = TextMain, modifier = Modifier.size(76.dp))
            }
            IconButton(vm::next, Modifier.size(64.dp)) {
                Icon(Icons.Default.SkipNext, "다음곡", tint = TextMain, modifier = Modifier.size(48.dp))
            }
        }
        Spacer(Modifier.weight(0.7f))
    }
}

/** FLO 플레이어처럼 얇은 선 + 동그란 손잡이. 누르면 이동, 끌면 놓는 곳으로 이동. */
@Composable
private fun ThinSeekBar(frac: Float, enabled: Boolean, onDrag: (Float) -> Unit, onSeek: (Float) -> Unit, modifier: Modifier = Modifier) {
    var widthPx by remember { mutableFloatStateOf(1f) }
    var dragging by remember { mutableStateOf(false) }
    var last by remember { mutableFloatStateOf(0f) }
    Box(
        modifier.height(36.dp)
            .onSizeChanged { widthPx = it.width.toFloat().coerceAtLeast(1f) }
            .pointerInput(enabled) {
                if (enabled) detectTapGestures { o -> onSeek((o.x / widthPx).coerceIn(0f, 1f)) }
            }
            .pointerInput(enabled) {
                if (enabled) detectHorizontalDragGestures(
                    onDragStart = { o -> dragging = true; last = (o.x / widthPx).coerceIn(0f, 1f); onDrag(last) },
                    onHorizontalDrag = { c, _ -> c.consume(); last = (c.position.x / widthPx).coerceIn(0f, 1f); onDrag(last) },
                    onDragEnd = { dragging = false; onSeek(last) },
                    onDragCancel = { dragging = false; onSeek(last) },
                )
            },
        contentAlignment = Alignment.CenterStart,
    ) {
        Box(Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp)).background(Color(0xFF3A3A3A)))
        Box(Modifier.fillMaxWidth(frac).height(4.dp).clip(RoundedCornerShape(2.dp)).background(Beige))
        val thumb = if (dragging) 18.dp else 13.dp
        Box(Modifier.fillMaxWidth(frac), contentAlignment = Alignment.CenterEnd) {
            Box(Modifier.offset(x = thumb / 2).size(thumb).clip(CircleShape).background(if (enabled) Beige else Color(0xFF5A5A5A)))
        }
    }
}

/** 큰 앨범 표지: 고화질 썸네일(없으면 기본 썸네일)을 정사각형으로. */
@Composable
private fun BigCover(id: String?) {
    var url by remember(id) { mutableStateOf(id?.let { "https://i.ytimg.com/vi/$it/maxresdefault.jpg" }) }
    Box(
        Modifier.fillMaxWidth(0.82f).aspectRatio(1f).clip(RoundedCornerShape(10.dp)).background(Field),
        Alignment.Center,
    ) {
        Icon(Icons.Default.MusicNote, null, tint = Color(0xFF5A5A5A), modifier = Modifier.fillMaxSize(0.35f))
        if (url != null) AsyncImage(
            url, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize(),
            onError = { if (url?.contains("maxres") == true) url = "https://i.ytimg.com/vi/$id/mqdefault.jpg" },
        )
    }
}
