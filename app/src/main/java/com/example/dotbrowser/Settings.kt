package com.example.dotbrowser

import android.content.Context
import android.util.Base64
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.json.JSONObject

val ENGINES = listOf(
    "Google" to "https://www.google.com/search?q=",
    "DuckDuckGo" to "https://duckduckgo.com/?q=",
    "Bing" to "https://www.bing.com/search?q=",
    "Яндекс" to "https://yandex.ru/search/?text="
)
private val ACCENTS = listOf(
    Color.White, Color(0xFF7CFFB2), Color(0xFFFFC857), Color(0xFF7CC7FF), Color(0xFFFF8AD8)
)

/** Все настройки внешнего вида и поведения. Хранятся на телефоне, можно перенести кодом. */
object Theme {
    var accent by mutableStateOf(Color.White)
    var showClock by mutableStateOf(true)
    var showLinks by mutableStateOf(true)
    var engine by mutableIntStateOf(0)
    var textZoom by mutableIntStateOf(100)
    var webDark by mutableStateOf(true)
    var restyle by mutableStateOf(true)
    var profile by mutableStateOf("")

    fun toJson(): String = JSONObject()
        .put("accent", accent.toArgb()).put("clock", showClock).put("links", showLinks)
        .put("engine", engine).put("zoom", textZoom).put("dark", webDark)
        .put("restyle", restyle).put("name", profile).toString()

    fun fromJson(s: String) {
        val o = JSONObject(s)
        accent = Color(o.optInt("accent", Color.White.toArgb()))
        showClock = o.optBoolean("clock", true)
        showLinks = o.optBoolean("links", true)
        engine = o.optInt("engine", 0).coerceIn(0, ENGINES.lastIndex)
        textZoom = o.optInt("zoom", 100).coerceIn(70, 150)
        webDark = o.optBoolean("dark", true)
        restyle = o.optBoolean("restyle", true)
        profile = o.optString("name", "")
    }

    fun reset() = fromJson("{}")

    fun exportCode(): String = Base64.encodeToString(toJson().toByteArray(), Base64.NO_WRAP)

    fun importCode(code: String): Boolean = try {
        fromJson(String(Base64.decode(code.trim(), Base64.NO_WRAP)))
        true
    } catch (e: Exception) {
        false
    }

    fun load(ctx: Context) {
        val s = ctx.getSharedPreferences("dot", Context.MODE_PRIVATE).getString("cfg", null) ?: return
        try { fromJson(s) } catch (e: Exception) { }
    }

    fun save(ctx: Context) {
        ctx.getSharedPreferences("dot", Context.MODE_PRIVATE).edit().putString("cfg", toJson()).apply()
    }
}

@Composable
fun Chip(label: String, on: Boolean = false, onClick: () -> Unit) =
    Box(
        Modifier.clip(CircleShape).background(if (on) Theme.accent else Color.Transparent)
            .border(1.dp, Theme.accent, CircleShape).clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp)
    ) { T(label, 13, if (on) Color.Black else Theme.accent) }

@Composable
fun Toggle(label: String, on: Boolean, onChange: (Boolean) -> Unit) =
    Row(Modifier.fillMaxWidth().clickable { onChange(!on) }.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.weight(1f)) { T(label, 14) }
        Box(
            Modifier.width(48.dp).height(26.dp).clip(CircleShape).border(1.dp, Theme.accent, CircleShape).padding(3.dp),
            contentAlignment = if (on) Alignment.CenterEnd else Alignment.CenterStart
        ) { Box(Modifier.size(18.dp).clip(CircleShape).background(if (on) Theme.accent else Dim)) }
    }

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsSheet() {
    val ctx = LocalContext.current
    val clip = LocalClipboardManager.current
    var msg by remember { mutableStateOf("") }
    fun save() = Theme.save(ctx)

    LazyColumn(
        Modifier.fillMaxSize().background(Bg),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item { T("Настройки", 28, bold = true) }

        item { T("ПРОФИЛЬ", 12, Dim) }
        item {
            Box(Modifier.fillMaxWidth().border(1.dp, Theme.accent, CircleShape).padding(horizontal = 18.dp, vertical = 12.dp)) {
                if (Theme.profile.isEmpty()) T("Твоё имя", 14, Dim)
                BasicTextField(
                    value = Theme.profile,
                    onValueChange = { Theme.profile = it.take(20); save() },
                    singleLine = true,
                    textStyle = TextStyle(color = Theme.accent, fontSize = 14.sp, fontFamily = FontFamily.Monospace),
                    cursorBrush = SolidColor(Theme.accent),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
        item {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Chip("Скопировать код") {
                    clip.setText(AnnotatedString(Theme.exportCode())); msg = "Код скопирован"
                }
                Chip("Вставить код") {
                    val ok = Theme.importCode(clip.getText()?.text.orEmpty())
                    if (ok) save()
                    msg = if (ok) "Настройки применены" else "В буфере нет кода настроек"
                }
            }
        }
        item {
            T(if (msg.isEmpty()) "Профиль хранится на этом телефоне. Код переносит настройки на другое устройство." else msg, 11, Dim)
        }

        item { T("ЦВЕТ", 12, Dim) }
        item {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                ACCENTS.forEach { c ->
                    Box(Modifier.size(40.dp).clip(CircleShape).background(c).clickable { Theme.accent = c; save() }, Alignment.Center) {
                        if (Theme.accent == c) Box(Modifier.size(12.dp).clip(CircleShape).background(Color.Black))
                    }
                }
            }
        }

        item { T("ПОИСК", 12, Dim) }
        item {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                ENGINES.forEachIndexed { i, e -> Chip(e.first, Theme.engine == i) { Theme.engine = i; save() } }
            }
        }

        item { T("СТАРТОВАЯ СТРАНИЦА", 12, Dim) }
        item { Toggle("Точечные часы", Theme.showClock) { Theme.showClock = it; save() } }
        item { Toggle("Быстрые ссылки", Theme.showLinks) { Theme.showLinks = it; save() } }

        item { T("САЙТЫ", 12, Dim) }
        item { Toggle("Тёмная тема сайтов", Theme.webDark) { Theme.webDark = it; save() } }
        item { Toggle("Стиль выдачи Google (после смены обнови страницу)", Theme.restyle) { Theme.restyle = it; save() } }
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                T("Размер текста", 14)
                Spacer(Modifier.width(16.dp))
                Chip("−") { Theme.textZoom = (Theme.textZoom - 10).coerceAtLeast(70); save() }
                Box(Modifier.padding(horizontal = 12.dp)) { T("${Theme.textZoom}%", 14) }
                Chip("+") { Theme.textZoom = (Theme.textZoom + 10).coerceAtMost(150); save() }
            }
        }

        item { Chip("Сбросить всё") { Theme.reset(); save(); msg = "Настройки сброшены" } }
    }
}
