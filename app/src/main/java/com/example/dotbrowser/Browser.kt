package com.example.dotbrowser

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.view.ViewGroup
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalFocusManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/** Вкладка: своя WebView (движок Chromium) + состояние для UI */
class BTab(val id: Int) {
    var web: WebView? = null
    var pending: String? = null
    var started by mutableStateOf(false)
    var url by mutableStateOf("")
    var title by mutableStateOf("Новая вкладка")
    var progress by mutableIntStateOf(100)
    var canBack by mutableStateOf(false)
    var canFwd by mutableStateOf(false)

    fun go(input: String) {
        val u = resolve(input)
        url = u
        started = true
        web?.loadUrl(u) ?: run { pending = u }
    }

    fun home() {
        web?.destroy(); web = null; pending = null
        started = false; url = ""; title = "Новая вкладка"
        progress = 100; canBack = false; canFwd = false
    }
}

fun resolve(input: String): String {
    val s = input.trim()
    return when {
        s.startsWith("http://") || s.startsWith("https://") -> s
        s.contains(".") && !s.contains(" ") -> "https://$s"
        else -> ENGINES[Theme.engine].second + Uri.encode(s)
    }
}

@SuppressLint("SetJavaScriptEnabled")
fun makeWeb(ctx: Context, t: BTab): WebView = WebView(ctx).apply {
    settings.javaScriptEnabled = true
    settings.domStorageEnabled = true
    settings.textZoom = Theme.textZoom
    if (Build.VERSION.SDK_INT >= 33) settings.isAlgorithmicDarkeningAllowed = Theme.webDark
    setBackgroundColor(android.graphics.Color.BLACK)
    webViewClient = object : WebViewClient() {
        override fun onPageStarted(v: WebView?, u: String?, f: Bitmap?) { t.url = u ?: t.url }
        override fun onPageCommitVisible(v: WebView?, u: String?) { styleGoogle(v, u) }
        override fun onPageFinished(v: WebView?, u: String?) {
            styleGoogle(v, u)
            t.url = u ?: t.url
            t.canBack = v?.canGoBack() == true
            t.canFwd = v?.canGoForward() == true
        }
        override fun doUpdateVisitedHistory(v: WebView?, u: String?, r: Boolean) {
            styleGoogle(v, u)
            t.canBack = v?.canGoBack() == true
            t.canFwd = v?.canGoForward() == true
        }
    }
    webChromeClient = object : WebChromeClient() {
        override fun onProgressChanged(v: WebView?, p: Int) { t.progress = p }
        override fun onReceivedTitle(v: WebView?, title: String?) { t.title = title ?: t.url }
    }
    t.web = this
    t.pending?.let { loadUrl(it); t.pending = null }
}

@Composable
fun Browser() {
    val tabs = remember { mutableStateListOf(BTab(0)) }
    var cur by remember { mutableIntStateOf(0) }
    var nextId by remember { mutableIntStateOf(1) }
    var showTabs by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    var showSettings by remember { mutableStateOf(false) }
    var focused by remember { mutableStateOf(false) }
    val focus = LocalFocusManager.current
    val tab = tabs[cur.coerceIn(0, tabs.lastIndex)]

    fun newTab() { tabs.add(BTab(nextId++)); cur = tabs.lastIndex; showTabs = false }
    fun close(i: Int) {
        tabs[i].web?.destroy()
        tabs.removeAt(i)
        if (tabs.isEmpty()) { tabs.add(BTab(nextId++)); cur = 0 }
        else { if (i < cur) cur--; cur = cur.coerceIn(0, tabs.lastIndex) }
    }

    LaunchedEffect(Theme.textZoom, Theme.webDark, tabs.size) {
        tabs.forEach { t ->
            t.web?.settings?.textZoom = Theme.textZoom
            if (Build.VERSION.SDK_INT >= 33) t.web?.settings?.isAlgorithmicDarkeningAllowed = Theme.webDark
        }
    }

    BackHandler(enabled = showSettings || showTabs || tab.started) {
        when {
            showSettings -> showSettings = false
            showTabs -> showTabs = false
            tab.canBack -> tab.web?.goBack()
            else -> tab.home()
        }
    }

    val host = if (tab.url.isEmpty()) "Новая вкладка" else (Uri.parse(tab.url).host ?: tab.url)

    Column(Modifier.fillMaxSize().background(Bg).statusBarsPadding().imePadding()) {
        Box(Modifier.fillMaxWidth().padding(top = 8.dp), Alignment.Center) {
            Pill(host)
            Box(
                Modifier.align(Alignment.CenterEnd).padding(end = 16.dp).size(38.dp).clip(CircleShape)
                    .border(1.dp, Theme.accent, CircleShape).clickable { showSettings = true },
                Alignment.Center
            ) { T("≡", 18) }
        }
        AddressBar(tab, { query = it }, { focused = it })
        Box(Modifier.weight(1f).fillMaxWidth()) {
            if (!tab.started) NewTab { tab.go(it) }
            else key(tab.id) {
                AndroidView(
                    factory = { ctx ->
                        (tab.web ?: makeWeb(ctx, tab)).also { (it.parent as? ViewGroup)?.removeView(it) }
                    },
                    modifier = Modifier.fillMaxSize()
                )
            }
            if (showTabs) TabsSheet(tabs, cur, { cur = it; showTabs = false }, { close(it) })
            if (focused && !showTabs && !showSettings && query.isNotBlank() && query != tab.url) {
                Box(Modifier.align(Alignment.TopCenter)) {
                    Suggestions(query) { focus.clearFocus(); query = ""; tab.go(it) }
                }
            }
            if (showSettings) SettingsSheet()
        }
        BottomBar(tab, tabs.size, showTabs, { showTabs = !showTabs }, { newTab() })
    }
}

@Composable
fun AddressBar(tab: BTab, onQuery: (String) -> Unit, onFocus: (Boolean) -> Unit) {
    var text by remember(tab.id, tab.url) { mutableStateOf(shown(tab.url)) }
    val focus = LocalFocusManager.current
    Column(Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
        Box(Modifier.fillMaxWidth().border(1.dp, Theme.accent, CircleShape).padding(horizontal = 18.dp, vertical = 12.dp)) {
            if (text.isEmpty()) T("Поиск или адрес", 14, Dim)
            BasicTextField(
                value = text,
                onValueChange = { text = it; onQuery(it) },
                singleLine = true,
                textStyle = TextStyle(color = Theme.accent, fontSize = 14.sp, fontFamily = FontFamily.Monospace),
                cursorBrush = SolidColor(Theme.accent),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go),
                keyboardActions = KeyboardActions(onGo = {
                    if (text.isNotBlank()) { focus.clearFocus(); tab.go(text) }
                }),
                modifier = Modifier.fillMaxWidth().onFocusChanged { onFocus(it.isFocused) }
            )
        }
        if (tab.progress < 100)
            Box(Modifier.padding(top = 6.dp).fillMaxWidth(tab.progress / 100f).height(2.dp).background(Theme.accent))
    }
}

/** Белая карточка с подсказками, как белая карточка «Оценки» в оригинальном дизайне */
@Composable
fun Suggestions(query: String, onPick: (String) -> Unit) {
    var items by remember { mutableStateOf(emptyList<String>()) }
    LaunchedEffect(query) {
        delay(250)
        items = withContext(Dispatchers.IO) { fetchSuggest(query) }
    }
    val rows = listOf("Искать: $query" to query) + items.filter { !it.equals(query, true) }.map { it to it }
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)
            .clip(RoundedCornerShape(28.dp)).background(Theme.accent).padding(vertical = 8.dp)
    ) {
        rows.forEachIndexed { i, (label, value) ->
            if (i > 0) Box(Modifier.padding(horizontal = 20.dp).fillMaxWidth().height(1.dp).background(Color(0xFFE6E6E6)))
            Box(Modifier.fillMaxWidth().clickable { onPick(value) }.padding(horizontal = 20.dp, vertical = 14.dp)) {
                T(label, 14, Color.Black)
            }
        }
    }
}

fun fetchSuggest(q: String): List<String> = try {
    val url = URL("https://suggestqueries.google.com/complete/search?client=firefox&hl=ru&ie=utf8&oe=utf8&q=" + Uri.encode(q))
    val c = url.openConnection() as HttpURLConnection
    c.connectTimeout = 3000
    c.readTimeout = 3000
    val arr = JSONArray(c.inputStream.bufferedReader().readText()).getJSONArray(1)
    List(minOf(arr.length(), 6)) { arr.getString(it) }
} catch (e: Exception) {
    emptyList()
}

@Composable
fun TabsSheet(tabs: List<BTab>, cur: Int, onPick: (Int) -> Unit, onClose: (Int) -> Unit) {
    LazyColumn(
        Modifier.fillMaxSize().background(Bg),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item { T("Вкладки", 28, bold = true) }
        itemsIndexed(tabs) { i, t ->
            val on = i == cur
            val shape = RoundedCornerShape(24.dp)
            Row(
                Modifier.fillMaxWidth().clip(shape).background(if (on) Theme.accent else Color.Transparent)
                    .border(1.dp, if (on) Theme.accent else Dim, shape).clickable { onPick(i) }.padding(16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    T(t.title, 15, if (on) Color.Black else Theme.accent)
                    T(if (t.url.isEmpty()) "—" else t.url.take(40), 11, Color.Gray)
                }
                Box(Modifier.size(32.dp).clip(CircleShape).clickable { onClose(i) }, Alignment.Center) {
                    T("×", 20, if (on) Color.Black else Theme.accent)
                }
            }
        }
    }
}

@Composable
fun Seg(label: String, on: Boolean, enabled: Boolean, onClick: () -> Unit) =
    Box(
        Modifier.clip(CircleShape).background(if (on) Theme.accent else Color.Transparent)
            .clickable(enabled = enabled, onClick = onClick).padding(horizontal = 14.dp, vertical = 10.dp)
    ) { T(label, 13, if (on) Color.Black else if (enabled) Theme.accent else Dim) }

@Composable
fun BottomBar(tab: BTab, count: Int, tabsOpen: Boolean, onTabs: () -> Unit, onNew: () -> Unit) {
    Row(Modifier.fillMaxWidth().navigationBarsPadding().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
        Row(
            Modifier.weight(1f).border(1.dp, Theme.accent, CircleShape).padding(4.dp),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Seg("‹", false, tab.canBack) { tab.web?.goBack() }
            Seg("›", false, tab.canFwd) { tab.web?.goForward() }
            Seg("↻", false, tab.started) { tab.web?.reload() }
            Seg("Вкладки $count", tabsOpen, true, onTabs)
        }
        Spacer(Modifier.width(8.dp))
        Box(Modifier.size(48.dp).clip(CircleShape).background(Theme.accent).clickable { onNew() }, Alignment.Center) {
            T("+", 24, Color.Black)
        }
    }
}

/** В адресной строке на странице поиска показываем сам запрос, а не длинную ссылку */
fun shown(url: String): String {
    val uri = Uri.parse(url)
    return if (uri.host?.startsWith("www.google.") == true && uri.path == "/search")
        uri.getQueryParameter("q") ?: url else url
}

/** Перекрашиваем выдачу Google в стиль приложения: чёрный фон, белые карточки, моно-шрифт */
private val DOT_CSS = """
html,body{background:#000!important}
body *:not(img):not(svg):not(path){background-color:transparent!important;box-shadow:none!important}
*{font-family:monospace!important}
body,body *{color:#fff}
a{color:#fff!important}
input,textarea{color:#fff!important;border-radius:999px!important}
form[role=search],[role=search]{border:1px solid #fff!important;border-radius:999px!important}
[role=tab],[aria-current],[aria-selected]{border-radius:999px!important}
[aria-current],[aria-selected=true]{background-color:#fff!important;color:#000!important;padding:6px 14px!important}
[aria-current] *,[aria-selected=true] *{color:#000!important}
#rso>div{background-color:#fff!important;border-radius:28px!important;margin:12px 8px!important;padding:14px!important}
#rso>div,#rso>div *{color:#000!important}
#rso>div a,#rso>div a *{color:#000!important}
#rso>div h3,#rso>div [role=heading]{font-weight:bold!important}
"""

fun styleGoogle(v: WebView?, u: String?) {
    if (!Theme.restyle) return
    val uri = Uri.parse(u ?: return)
    if (uri.host?.startsWith("www.google.") != true || uri.path?.startsWith("/search") != true) return
    v?.evaluateJavascript(
        "(function(){var s=document.getElementById('dotcss');if(!s){s=document.createElement('style');" +
            "s.id='dotcss';(document.head||document.documentElement).appendChild(s);}" +
            "s.textContent=" + JSONObject.quote(DOT_CSS) + ";})()", null
    )
}
