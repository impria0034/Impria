package com.example.dotbrowser

import android.app.DownloadManager
import android.content.Context
import android.content.Intent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import org.json.JSONArray
import org.json.JSONObject

data class Page(val title: String, val url: String)

/** Закладки и история — хранятся на телефоне */
object Store {
    val bookmarks = mutableStateListOf<Page>()
    val history = mutableStateListOf<Page>()
    private var app: Context? = null

    fun init(ctx: Context) {
        app = ctx.applicationContext
        load("bm", bookmarks)
        load("hist", history)
    }

    private fun load(key: String, into: MutableList<Page>) {
        val s = app?.getSharedPreferences("dot", Context.MODE_PRIVATE)?.getString(key, null) ?: return
        try {
            val a = JSONArray(s)
            for (i in 0 until a.length()) {
                val o = a.getJSONObject(i)
                into.add(Page(o.optString("t"), o.optString("u")))
            }
        } catch (e: Exception) { }
    }

    private fun save(key: String, from: List<Page>) {
        val a = JSONArray()
        from.forEach { a.put(JSONObject().put("t", it.title).put("u", it.url)) }
        app?.getSharedPreferences("dot", Context.MODE_PRIVATE)?.edit()?.putString(key, a.toString())?.apply()
    }

    fun addBookmark(p: Page) {
        if (p.url.isBlank() || bookmarks.any { it.url == p.url }) return
        bookmarks.add(0, p); save("bm", bookmarks)
    }

    fun removeBookmark(i: Int) { bookmarks.removeAt(i); save("bm", bookmarks) }

    fun addHistory(p: Page) {
        if (p.url.isBlank() || p.url == "about:blank" || history.firstOrNull()?.url == p.url) return
        history.add(0, p)
        while (history.size > 200) history.removeAt(history.lastIndex)
        save("hist", history)
    }

    fun clearHistory() { history.clear(); save("hist", history) }
}

@Composable
fun MenuRow(label: String, onClick: () -> Unit) {
    val shape = RoundedCornerShape(24.dp)
    Row(
        Modifier.fillMaxWidth().clip(shape).border(1.dp, Theme.accent, shape)
            .clickable(onClick = onClick).padding(18.dp)
    ) { T(label, 15) }
}

@Composable
fun MenuSheet(tab: BTab, sheet: Int, setSheet: (Int) -> Unit, onOpen: (String) -> Unit, onReader: () -> Unit) {
    val ctx = LocalContext.current
    when (sheet) {
        1 -> SettingsSheet()
        2 -> ListSheet("Закладки", Store.bookmarks, onOpen, { Store.removeBookmark(it) }, null)
        3 -> ListSheet("История", Store.history, onOpen, null) { Store.clearHistory() }
        else -> Column(
            Modifier.fillMaxSize().background(Bg).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            T("Меню", 28, bold = true)
            if (tab.started) {
                val saved = Store.bookmarks.any { it.url == tab.url }
                MenuRow(if (saved) "Уже в закладках" else "Добавить в закладки") {
                    if (!saved) Store.addBookmark(Page(tab.title, tab.url))
                }
                MenuRow("Режим чтения", onReader)
                MenuRow("Добавить на главную") {
                    if (Theme.links.none { it.url == tab.url }) {
                        Theme.links.add(QLink(tab.title.take(14).ifBlank { tab.url.take(14) }, tab.url)); Theme.save(ctx)
                    }
                }
            }
            MenuRow("Закладки") { setSheet(2) }
            MenuRow("История") { setSheet(3) }
            MenuRow("Загрузки") {
                try { ctx.startActivity(Intent(DownloadManager.ACTION_VIEW_DOWNLOADS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (e: Exception) { }
            }
            MenuRow("Настройки") { setSheet(1) }
        }
    }
}

@Composable
fun ListSheet(
    title: String, items: List<Page>, onOpen: (String) -> Unit,
    onDelete: ((Int) -> Unit)?, onClear: (() -> Unit)?
) {
    val shape = RoundedCornerShape(20.dp)
    LazyColumn(
        Modifier.fillMaxSize().background(Bg),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) { T(title, 28, bold = true) }
                if (onClear != null && items.isNotEmpty()) Chip("Очистить") { onClear() }
            }
        }
        if (items.isEmpty()) item { T("Пока пусто", 13, Dim) }
        itemsIndexed(items) { i, p ->
            Row(
                Modifier.fillMaxWidth().clip(shape).border(1.dp, Dim, shape)
                    .clickable { onOpen(p.url) }.padding(14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    T(p.title.ifBlank { p.url }, 14)
                    T(p.url.take(40), 11, Dim)
                }
                if (onDelete != null) Box(Modifier.size(32.dp).clip(CircleShape).clickable { onDelete(i) }, Alignment.Center) { T("×", 20) }
            }
        }
    }
}
