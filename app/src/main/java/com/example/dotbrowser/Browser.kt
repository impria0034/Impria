package com.example.dotbrowser

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.view.ViewGroup
import android.webkit.WebChromeClient
import android.webkit.WebSettings
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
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
import androidx.compose.animation.animateContentSize
import java.io.ByteArrayInputStream
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.luminance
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
    settings.loadsImagesAutomatically = Theme.perf < 2
    settings.cacheMode = if (Theme.perf == 2) WebSettings.LOAD_CACHE_ELSE_NETWORK else WebSettings.LOAD_DEFAULT
    if (Build.VERSION.SDK_INT >= 33) settings.isAlgorithmicDarkeningAllowed = Theme.webDark && Theme.perf < 2
    setBackgroundColor(android.graphics.Color.BLACK)
    webViewClient = object : WebViewClient() {
        override fun onPageStarted(v: WebView?, u: String?, f: Bitmap?) { t.url = u ?: t.url }
        override fun onPageCommitVisible(v: WebView?, u: String?) { styleSearch(v, u) }
        override fun shouldInterceptRequest(v: WebView?, r: WebResourceRequest?): WebResourceResponse? =
            if (Theme.adblock && r?.isForMainFrame != true && isAd(r?.url?.host))
                WebResourceResponse("text/plain", "utf-8", ByteArrayInputStream(ByteArray(0)))
            else super.shouldInterceptRequest(v, r)
        override fun onPageFinished(v: WebView?, u: String?) {
            styleSearch(v, u)
            Store.addHistory(Page(v?.title ?: "", u ?: ""))
            t.url = u ?: t.url
            t.canBack = v?.canGoBack() == true
            t.canFwd = v?.canGoForward() == true
        }
        override fun doUpdateVisitedHistory(v: WebView?, u: String?, r: Boolean) {
            styleSearch(v, u)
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
    var sheet by remember { mutableIntStateOf(-1) }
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

    LaunchedEffect(Theme.textZoom, Theme.webDark, Theme.perf, tabs.size, cur) {
        tabs.forEachIndexed { i, t ->
            t.web?.let { w ->
                w.settings.textZoom = Theme.textZoom
                w.settings.loadsImagesAutomatically = Theme.perf < 2
                w.settings.cacheMode = if (Theme.perf == 2) WebSettings.LOAD_CACHE_ELSE_NETWORK else WebSettings.LOAD_DEFAULT
                if (Build.VERSION.SDK_INT >= 33) w.settings.isAlgorithmicDarkeningAllowed = Theme.webDark && Theme.perf < 2
                if (Theme.perf > 0 && i != cur) w.onPause() else w.onResume()
            }
        }
    }

    LaunchedEffect(Theme.accent, Theme.cardColor, Theme.restyle, Theme.adblock, Theme.radius, Theme.mono) {
        tabs.forEach { styleSearch(it.web, it.url) }
    }

    BackHandler(enabled = sheet >= 0 || showTabs || tab.started) {
        when {
            sheet == 0 -> sheet = -1
            sheet > 0 -> sheet = 0
            showTabs -> showTabs = false
            tab.canBack -> tab.web?.goBack()
            else -> tab.home()
        }
    }

    val host = if (tab.url.isEmpty()) "Новая вкладка" else (Uri.parse(tab.url).host ?: tab.url)

    Box(Modifier.fillMaxSize().background(Bg)) {
    Column(Modifier.fillMaxSize().statusBarsPadding().imePadding()) {
        Box(Modifier.fillMaxWidth().height(46.dp).padding(top = 8.dp)) {
            Box(
                Modifier.align(Alignment.CenterStart).padding(start = 16.dp).size(38.dp).clip(CircleShape)
                    .border(1.dp, Theme.accent, CircleShape).clickable { sheet = 0 },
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
            if (Theme.perf < 2 && focused && !showTabs && sheet < 0 && query.isNotBlank() && query != tab.url) {
                Box(Modifier.align(Alignment.TopCenter)) {
                    Suggestions(query) { focus.clearFocus(); query = ""; tab.go(it) }
                }
            }
            if (sheet >= 0) MenuSheet(tab, sheet, { sheet = it }, { tab.go(it); sheet = -1 }, { readerMode(tab.web); sheet = -1 })
        }
        BottomBar(tab, tabs.size, showTabs, { showTabs = !showTabs }, { newTab() })
    }
    Island(tab, host, Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 8.dp)) { readerMode(tab.web) }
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
    return if (engineOf(url) != null)
        uri.getQueryParameter("q") ?: uri.getQueryParameter("text") ?: url else url
}

private fun hex(c: Color) = String.format("#%06X", c.toArgb() and 0xFFFFFF)

private fun engineOf(u: String?): String? {
    val uri = Uri.parse(u ?: return null)
    val h = uri.host ?: return null
    val p = uri.path ?: ""
    return when {
        h.startsWith("www.google.") && p.startsWith("/search") -> "google"
        h == "www.bing.com" && p.startsWith("/search") -> "bing"
        h.endsWith("duckduckgo.com") && uri.getQueryParameter("q") != null -> "ddg"
        h.contains("yandex.") && p.startsWith("/search") -> "yandex"
        else -> null
    }
}

private fun cardSel(e: String) = when (e) {
    "google" -> "#rso>div"
    "bing" -> "#b_results>li.b_algo,#b_results>li.b_ans"
    "ddg" -> "article[data-testid=result],.result:not(.result--ad)"
    else -> ".serp-item,#search-result>li"
}

private fun adSel(e: String) = when (e) {
    "google" -> "#tads,#tadsb,#bottomads,[data-text-ad]"
    "bing" -> "li.b_ad,.b_ad"
    "ddg" -> "[data-testid=ad],.result--ad"
    else -> ""
}

/** Стиль выдачи строится из настроек темы для конкретной поисковой системы */
private fun dotCss(e: String): String {
    val a = hex(Theme.accent)
    val cc = Theme.cardColor
    val outline = cc.alpha == 0f
    val cardBg = if (outline) "transparent" else hex(cc)
    val cardFg = if (outline) a else if (cc.luminance() > 0.5f) "#000" else "#e6e6e6"
    val border = if (outline) "1px solid $a" else "none"
    val r = listOf(8, 18, 28)[Theme.radius.coerceIn(0, 2)]
    val sel = cardSel(e).split(",")
    val cards = sel.joinToString(",")
    val inner = sel.joinToString(",") { "$it,$it *" }
    val links = sel.joinToString(",") { "$it a,$it a *" }
    val adCss = adSel(e)
    val ads = if (Theme.adblock && adCss.isNotEmpty()) "$adCss{display:none!important}" else ""
    val font = if (Theme.mono) "*{font-family:monospace!important}" else ""
    return """
html,body{background:#000!important}
:where(body *:not(img):not(svg):not(path):not(button):not([role=button])){background-color:transparent!important;box-shadow:none!important}
$font
body,body *{color:$a}
a{color:$a!important}
button,[role=button]{color:#fff!important}
input,textarea{color:$a!important;border-radius:999px!important}
form[role=search],[role=search],#sb_form,#search_form{border:1px solid $a!important;border-radius:999px!important}
[role=tab],[aria-current],[aria-selected]{border-radius:999px!important}
[aria-current],[aria-selected=true]{background-color:$a!important;color:#000!important;padding:6px 14px!important}
[aria-current] *,[aria-selected=true] *{color:#000!important}
$cards{background-color:$cardBg!important;border:$border!important;border-radius:${r}px!important;margin:12px 8px!important;padding:14px!important}
$inner{color:$cardFg!important}
$links{color:$cardFg!important}
$ads
"""
}

fun styleSearch(v: WebView?, u: String?) {
    val e = engineOf(u) ?: return
    val js = if (Theme.restyle)
        "(function(){var s=document.getElementById('dotcss');if(!s){s=document.createElement('style');" +
            "s.id='dotcss';(document.head||document.documentElement).appendChild(s);}" +
            "s.textContent=" + JSONObject.quote(dotCss(e)) + ";})()"
    else "(function(){var s=document.getElementById('dotcss');if(s)s.remove();})()"
    v?.evaluateJavascript(js, null)
}

private val AD_HOSTS = listOf(
    "doubleclick.net", "googlesyndication.com", "googleadservices.com", "google-analytics.com",
    "googletagmanager.com", "adservice.google.com", "adnxs.com", "taboola.com", "outbrain.com",
    "criteo.com", "criteo.net", "scorecardresearch.com", "amazon-adsystem.com", "rubiconproject.com",
    "pubmatic.com", "openx.net", "casalemedia.com", "moatads.com", "adsafeprotected.com",
    "mc.yandex.ru", "an.yandex.ru", "yandexadexchange.net", "top-fwz1.mail.ru", "ads.vk.com"
)

private fun isAd(host: String?) = host != null && AD_HOSTS.any { host == it || host.endsWith(".$it") }

private val READER_JS = """
(function(){
 var n=document.querySelector('article')||document.querySelector('main')||document.body;
 var els=[].slice.call(n.querySelectorAll('h1,h2,h3,p,li')).filter(function(e){return e.innerText.trim().length>25||/^H/.test(e.tagName)});
 var h='<div style="max-width:680px;margin:0 auto;padding:24px;font:18px/1.6 monospace;color:ACC">';
 els.forEach(function(e){var t=e.tagName.toLowerCase();h+='<'+t+'>'+e.innerText.replace(/</g,'&lt;')+'</'+t+'>';});
 document.documentElement.style.background='#000';
 document.body.style.background='#000';
 document.body.innerHTML=h+'</div>';
})()
"""

/** Режим чтения: оставляем заголовки и абзацы на чёрном фоне */
fun readerMode(v: WebView?) {
    v?.evaluateJavascript(READER_JS.replace("ACC", hex(Theme.accent)), null)
}

/** «Динамический остров»: капсула сверху, растёт при загрузке и по нажатию */
@Composable
fun Island(tab: BTab, host: String, modifier: Modifier = Modifier, onReader: () -> Unit) {
    var open by remember { mutableStateOf(false) }
    val loading = tab.started && tab.progress < 100
    val expanded = open || loading
    val shape = RoundedCornerShape(26.dp)
    Column(
        modifier.animateContentSize()
            .then(if (expanded) Modifier.fillMaxWidth(0.92f) else Modifier)
            .clip(shape).background(Color.Black).border(1.dp, Theme.accent, shape)
            .clickable { open = !open }.padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(6.dp).clip(CircleShape).background(Theme.accent))
            Spacer(Modifier.width(8.dp))
            T(host, 12)
        }
        if (expanded) {
            Spacer(Modifier.height(8.dp))
            if (loading) {
                Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    val lit = tab.progress / 10
                    repeat(10) {
                        Box(Modifier.size(6.dp).clip(CircleShape).background(if (it < lit) Theme.accent else Color(0xFF222222)))
                    }
                }
                Spacer(Modifier.height(6.dp))
                T("Загрузка ${tab.progress}%", 11, Dim)
            } else {
                T(tab.title, 12, Dim)
                if (tab.started) {
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Chip("↻") { tab.web?.reload(); open = false }
                        Chip("В закладки") { Store.addBookmark(Page(tab.title, tab.url)); open = false }
                        Chip("Чтение") { onReader(); open = false }
                    }
                }
            }
        }
    }
}
