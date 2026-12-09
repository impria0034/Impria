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
        else -> "https://www.google.com/search?q=" + Uri.encode(s)
    }
}

@SuppressLint("SetJavaScriptEnabled")
fun makeWeb(ctx: Context, t: BTab): WebView = WebView(ctx).apply {
    settings.javaScriptEnabled = true
    settings.domStorageEnabled = true
    if (Build.VERSION.SDK_INT >= 33) settings.isAlgorithmicDarkeningAllowed = true
    setBackgroundColor(android.graphics.Color.BLACK)
    webViewClient = object : WebViewClient() {
        override fun onPageStarted(v: WebView?, u: String?, f: Bitmap?) { t.url = u ?: t.url }
        override fun onPageFinished(v: WebView?, u: String?) {
            t.url = u ?: t.url
            t.canBack = v?.canGoBack() == true
            t.canFwd = v?.canGoForward() == true
        }
        override fun doUpdateVisitedHistory(v: WebView?, u: String?, r: Boolean) {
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
    val tab = tabs[cur.coerceIn(0, tabs.lastIndex)]

    fun newTab() { tabs.add(BTab(nextId++)); cur = tabs.lastIndex; showTabs = false }
    fun close(i: Int) {
        tabs[i].web?.destroy()
        tabs.removeAt(i)
        if (tabs.isEmpty()) { tabs.add(BTab(nextId++)); cur = 0 }
        else { if (i < cur) cur--; cur = cur.coerceIn(0, tabs.lastIndex) }
    }

    BackHandler(enabled = showTabs || tab.started) {
        when {
            showTabs -> showTabs = false
            tab.canBack -> tab.web?.goBack()
            else -> tab.home()
        }
    }

    val host = if (tab.url.isEmpty()) "Новая вкладка" else (Uri.parse(tab.url).host ?: tab.url)

    Column(Modifier.fillMaxSize().background(Bg).statusBarsPadding().imePadding()) {
        Box(Modifier.fillMaxWidth().padding(top = 8.dp), Alignment.Center) { Pill(host) }
        AddressBar(tab)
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
        }
        BottomBar(tab, tabs.size, showTabs, { showTabs = !showTabs }, { newTab() })
    }
}

@Composable
fun AddressBar(tab: BTab) {
    var text by remember(tab.id, tab.url) { mutableStateOf(tab.url) }
    Column(Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
        Box(Modifier.fillMaxWidth().border(1.dp, Color.White, CircleShape).padding(horizontal = 18.dp, vertical = 12.dp)) {
            if (text.isEmpty()) T("Поиск или адрес", 14, Dim)
            BasicTextField(
                value = text,
                onValueChange = { text = it },
                singleLine = true,
                textStyle = TextStyle(color = Color.White, fontSize = 14.sp, fontFamily = FontFamily.Monospace),
                cursorBrush = SolidColor(Color.White),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go),
                keyboardActions = KeyboardActions(onGo = { if (text.isNotBlank()) tab.go(text) }),
                modifier = Modifier.fillMaxWidth()
            )
        }
        if (tab.progress < 100)
            Box(Modifier.padding(top = 6.dp).fillMaxWidth(tab.progress / 100f).height(2.dp).background(Color.White))
    }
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
                Modifier.fillMaxWidth().clip(shape).background(if (on) Color.White else Color.Transparent)
                    .border(1.dp, if (on) Color.White else Dim, shape).clickable { onPick(i) }.padding(16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    T(t.title, 15, if (on) Color.Black else Color.White)
                    T(if (t.url.isEmpty()) "—" else t.url.take(40), 11, Color.Gray)
                }
                Box(Modifier.size(32.dp).clip(CircleShape).clickable { onClose(i) }, Alignment.Center) {
                    T("×", 20, if (on) Color.Black else Color.White)
                }
            }
        }
    }
}

@Composable
fun Seg(label: String, on: Boolean, enabled: Boolean, onClick: () -> Unit) =
    Box(
        Modifier.clip(CircleShape).background(if (on) Color.White else Color.Transparent)
            .clickable(enabled = enabled, onClick = onClick).padding(horizontal = 14.dp, vertical = 10.dp)
    ) { T(label, 13, if (on) Color.Black else if (enabled) Color.White else Dim) }

@Composable
fun BottomBar(tab: BTab, count: Int, tabsOpen: Boolean, onTabs: () -> Unit, onNew: () -> Unit) {
    Row(Modifier.fillMaxWidth().navigationBarsPadding().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
        Row(
            Modifier.weight(1f).border(1.dp, Color.White, CircleShape).padding(4.dp),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Seg("‹", false, tab.canBack) { tab.web?.goBack() }
            Seg("›", false, tab.canFwd) { tab.web?.goForward() }
            Seg("↻", false, tab.started) { tab.web?.reload() }
            Seg("Вкладки $count", tabsOpen, true, onTabs)
        }
        Spacer(Modifier.width(8.dp))
        Box(Modifier.size(48.dp).clip(CircleShape).background(Color.White).clickable { onNew() }, Alignment.Center) {
            T("+", 24, Color.Black)
        }
    }
}
