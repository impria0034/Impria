@file:OptIn(androidx.compose.ui.text.ExperimentalTextApi::class)

package com.example.dotbrowser

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Base64
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

val ENGINES = listOf(
    "Google" to "https://www.google.com/search?q=",
    "DuckDuckGo" to "https://duckduckgo.com/?q=",
    "Bing" to "https://www.bing.com/search?q=",
    "Яндекс" to "https://yandex.ru/search/?text="
)
private val ACCENTS = listOf(
    Color.White, Color(0xFF7CFFB2), Color(0xFFFFC857), Color(0xFF7CC7FF), Color(0xFFFF8AD8)
)
private val CARDS = ACCENTS + listOf(Color(0xFF1A1A1A), Color.Transparent)
private val ORDER = listOf("date", "greeting", "clock", "links", "bookmarks", "history")
private val ORDER_NAMES = mapOf(
    "date" to "Дата", "greeting" to "Приветствие", "clock" to "Часы",
    "links" to "Быстрые ссылки", "bookmarks" to "Закладки", "history" to "История"
)
private val DEFAULT_HIDDEN = listOf("bookmarks", "history")
private val DEFAULT_LINKS = listOf(
    QLink("Google", "google.com"), QLink("YouTube", "youtube.com"), QLink("Wiki", "wikipedia.org"),
    QLink("GitHub", "github.com"), QLink("Карты", "maps.google.com"), QLink("Почта", "mail.google.com")
)
private val BUILTIN_FONTS = listOf("mono" to "Моно", "sans" to "Без засечек", "serif" to "С засечками", "cursive" to "Рукописный")

data class QLink(val name: String, val url: String)
data class Extra(val label: String, val template: String)

private fun <E> MutableList<E>.setAll(n: List<E>) { clear(); addAll(n) }

/** Все настройки внешнего вида и поведения. Хранятся на телефоне, можно перенести кодом. */
object Theme {
    var accent by mutableStateOf(Color.White)
    var engine by mutableIntStateOf(0)
    var textZoom by mutableIntStateOf(100)
    var webDark by mutableStateOf(true)
    var restyle by mutableStateOf(true)
    var profile by mutableStateOf("")
    var cardColor by mutableStateOf(Color.White)
    var adblock by mutableStateOf(true)
    var perf by mutableIntStateOf(1)
    var radius by mutableIntStateOf(2)
    var useFont by mutableStateOf(true)
    var font by mutableStateOf("mono")
    var cardParts by mutableIntStateOf(15)
    val homeOrder = mutableStateListOf(*ORDER.toTypedArray())
    val homeHidden = mutableStateListOf(*DEFAULT_HIDDEN.toTypedArray())
    val links = mutableStateListOf(*DEFAULT_LINKS.toTypedArray())
    val extras = mutableStateListOf<Extra>()

    fun toJson(): String {
        val l = JSONArray()
        links.forEach { l.put(JSONObject().put("n", it.name).put("u", it.url)) }
        val x = JSONArray()
        extras.forEach { x.put(JSONObject().put("l", it.label).put("t", it.template)) }
        return JSONObject()
            .put("accent", accent.toArgb()).put("engine", engine).put("zoom", textZoom)
            .put("dark", webDark).put("restyle", restyle).put("name", profile)
            .put("card", cardColor.toArgb()).put("ads", adblock).put("perf", perf)
            .put("radius", radius).put("mono", useFont).put("font", font).put("parts", cardParts)
            .put("order", homeOrder.joinToString(",")).put("hidden", homeHidden.joinToString(","))
            .put("links", l).put("extras", x).toString()
    }

    fun fromJson(s: String) {
        val o = JSONObject(s)
        accent = Color(o.optInt("accent", Color.White.toArgb()))
        engine = o.optInt("engine", 0).coerceIn(0, ENGINES.lastIndex)
        textZoom = o.optInt("zoom", 100).coerceIn(70, 150)
        webDark = o.optBoolean("dark", true)
        restyle = o.optBoolean("restyle", true)
        profile = o.optString("name", "")
        cardColor = Color(o.optInt("card", Color.White.toArgb()))
        adblock = o.optBoolean("ads", true)
        perf = o.optInt("perf", 1).coerceIn(0, 2)
        radius = o.optInt("radius", 2).coerceIn(0, 2)
        useFont = o.optBoolean("mono", true)
        font = o.optString("font", "mono")
        cardParts = o.optInt("parts", 15)
        val ord = o.optString("order", "").split(",").filter { it in ORDER }.distinct()
        homeOrder.setAll(ord + ORDER.filter { it !in ord })
        homeHidden.setAll(
            if (o.has("hidden")) o.optString("hidden").split(",").filter { it in ORDER } else DEFAULT_HIDDEN
        )
        links.setAll(
            o.optJSONArray("links")?.let { a ->
                List(a.length()) { i -> a.getJSONObject(i).let { QLink(it.optString("n"), it.optString("u")) } }
            } ?: DEFAULT_LINKS
        )
        extras.setAll(
            o.optJSONArray("extras")?.let { a ->
                List(a.length()) { i -> a.getJSONObject(i).let { Extra(it.optString("l"), it.optString("t")) } }
            } ?: emptyList()
        )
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

/** Свои шрифты: файлы .ttf/.otf копируются во внутреннюю папку приложения */
object Fonts {
    private var dir: File? = null
    val files = mutableStateListOf<String>()
    private val cache = HashMap<String, FontFamily>()

    fun init(ctx: Context) {
        val d = File(ctx.filesDir, "fonts")
        d.mkdirs()
        dir = d
        files.setAll(d.list()?.sorted().orEmpty())
    }

    fun file(name: String): File? = dir?.let { File(it, name) }?.takeIf { it.exists() }

    private fun displayName(ctx: Context, uri: Uri): String? =
        ctx.contentResolver.query(uri, null, null, null, null)?.use { c ->
            val i = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (i >= 0 && c.moveToFirst()) c.getString(i) else null
        }

    fun add(ctx: Context, uri: Uri): String? {
        val d = dir ?: return null
        val name = displayName(ctx, uri) ?: return null
        val ext = name.substringAfterLast('.', "").lowercase()
        if (ext != "ttf" && ext != "otf") return null
        val safe = name.replace(Regex("[^A-Za-z0-9._-]"), "_")
        val out = File(d, safe)
        try {
            ctx.contentResolver.openInputStream(uri)?.use { i -> out.outputStream().use { o -> i.copyTo(o) } } ?: return null
        } catch (e: Exception) {
            return null
        }
        cache.remove(safe)
        if (safe !in files) files.add(safe)
        return safe
    }

    fun delete(name: String) {
        file(name)?.delete()
        files.remove(name)
        cache.remove(name)
        if (Theme.font == name) Theme.font = "mono"
    }

    fun family(name: String): FontFamily = when (name) {
        "mono" -> FontFamily.Monospace
        "sans" -> FontFamily.SansSerif
        "serif" -> FontFamily.Serif
        "cursive" -> FontFamily.Cursive
        else -> {
            val f = file(name)
            if (f == null) FontFamily.Monospace
            else cache.getOrPut(name) { try { FontFamily(Font(f)) } catch (e: Exception) { FontFamily.Monospace } }
        }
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

@Composable
fun Field(value: String, hint: String, secret: Boolean = false, onChange: (String) -> Unit) =
    Box(Modifier.fillMaxWidth().border(1.dp, Theme.accent, CircleShape).padding(horizontal = 18.dp, vertical = 12.dp)) {
        if (value.isEmpty()) T(hint, 14, Dim)
        BasicTextField(
            value = value,
            onValueChange = onChange,
            singleLine = true,
            visualTransformation = if (secret) PasswordVisualTransformation() else VisualTransformation.None,
            textStyle = TextStyle(color = Theme.accent, fontSize = 14.sp, fontFamily = Fonts.family(Theme.font)),
            cursorBrush = SolidColor(Theme.accent),
            modifier = Modifier.fillMaxWidth()
        )
    }

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsSheet() {
    val ctx = LocalContext.current
    val clip = LocalClipboardManager.current
    var msg by remember { mutableStateOf("") }
    var lName by remember { mutableStateOf("") }
    var lUrl by remember { mutableStateOf("") }
    var xLabel by remember { mutableStateOf("") }
    var xTpl by remember { mutableStateOf("") }
    fun save() = Theme.save(ctx)

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        val n = uris.count { Fonts.add(ctx, it) != null }
        msg = if (n > 0) "Добавлено шрифтов: $n" else "Нужны файлы .ttf или .otf"
    }

    fun LazyListScope.section(title: String, body: LazyListScope.() -> Unit) {
        item(key = "h_$title") { Box(Modifier.padding(top = 10.dp)) { T(title, 12, Dim) } }
        body()
    }

    LazyColumn(
        Modifier.fillMaxSize().background(Bg),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item { T("Настройки", 28, bold = true) }
        if (msg.isNotEmpty()) item { T(msg, 12, Dim) }

        section("РЕЖИМ РАБОТЫ") {
            item {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("Качество", "Баланс", "Эконом").forEachIndexed { i, n ->
                        Chip(n, Theme.perf == i) { Theme.perf = i; save() }
                    }
                }
            }
            item {
                T(
                    when (Theme.perf) {
                        0 -> "Всё на максимум: часы тикают каждую секунду, фоновые вкладки работают."
                        1 -> "Часы обновляются реже, фоновые вкладки засыпают."
                        else -> "Без картинок на сайтах и подсказок, кэш вместо сети. Экономит трафик и батарею."
                    }, 11, Dim
                )
            }
        }

        section("ПРОФИЛЬ") {
            item { Field(Theme.profile, "Твоё имя") { Theme.profile = it.take(20); save() } }
            item {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Chip("Скопировать код") { clip.setText(AnnotatedString(Theme.exportCode())); msg = "Код скопирован" }
                    Chip("Вставить код") {
                        val ok = Theme.importCode(clip.getText()?.text.orEmpty())
                        if (ok) save()
                        msg = if (ok) "Настройки применены" else "В буфере нет кода настроек"
                    }
                }
            }
            item { T("Профиль хранится на этом телефоне. Код переносит настройки (кроме файлов шрифтов) на другое устройство.", 11, Dim) }
        }

        section("ЦВЕТ И ШРИФТ") {
            item {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    ACCENTS.forEach { c ->
                        Box(Modifier.size(40.dp).clip(CircleShape).background(c).clickable { Theme.accent = c; save() }, Alignment.Center) {
                            if (Theme.accent == c) Box(Modifier.size(12.dp).clip(CircleShape).background(Color.Black))
                        }
                    }
                }
            }
            item { T("ШРИФТ", 12, Dim) }
            item {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    BUILTIN_FONTS.forEach { (k, n) -> Chip(n, Theme.font == k) { Theme.font = k; save() } }
                    Fonts.files.toList().forEach { f ->
                        Chip(f.substringBeforeLast('.'), Theme.font == f) { Theme.font = f; save() }
                    }
                }
            }
            item { Chip("Добавить шрифты из файлов (.ttf, .otf)") { picker.launch(arrayOf("*/*")) } }
            Fonts.files.toList().forEach { f ->
                item(key = "f_$f") {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.weight(1f)) { T(f, 12, Dim) }
                        Chip("Удалить") { Fonts.delete(f); save() }
                    }
                }
            }
            item { Toggle("Применять шрифт на странице выдачи", Theme.useFont) { Theme.useFont = it; save() } }
        }

        section("ГЛАВНАЯ СТРАНИЦА") {
            item { T("Нажми на название, чтобы скрыть или показать блок. Стрелки меняют порядок.", 11, Dim) }
            Theme.homeOrder.toList().forEachIndexed { i, b ->
                item(key = "o_$b") {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.weight(1f)) {
                            Toggle(ORDER_NAMES.getValue(b), b !in Theme.homeHidden) { on ->
                                if (on) Theme.homeHidden.remove(b) else Theme.homeHidden.add(b)
                                save()
                            }
                        }
                        Chip("↑") {
                            if (i > 0) { val x = Theme.homeOrder.removeAt(i); Theme.homeOrder.add(i - 1, x); save() }
                        }
                        Spacer(Modifier.width(6.dp))
                        Chip("↓") {
                            if (i < Theme.homeOrder.lastIndex) { val x = Theme.homeOrder.removeAt(i); Theme.homeOrder.add(i + 1, x); save() }
                        }
                    }
                }
            }
        }

        section("БЫСТРЫЕ ССЫЛКИ") {
            Theme.links.toList().forEachIndexed { i, l ->
                item(key = "l_${i}_${l.url}") {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) { T(l.name, 14); T(l.url.take(36), 11, Dim) }
                        Chip("×") { Theme.links.removeAt(i); save() }
                    }
                }
            }
            item { Field(lName, "Название") { lName = it } }
            item { Field(lUrl, "Адрес, например site.com") { lUrl = it } }
            item {
                Chip("Добавить ссылку") {
                    if (lName.isNotBlank() && lUrl.isNotBlank()) {
                        Theme.links.add(QLink(lName.trim(), lUrl.trim())); lName = ""; lUrl = ""; save()
                    }
                }
            }
        }

        section("КАРТОЧКИ ВЫДАЧИ") {
            item { T("ЦВЕТ КАРТОЧЕК", 12, Dim) }
            item {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    CARDS.forEach { c ->
                        Box(
                            Modifier.size(40.dp).clip(CircleShape).background(c)
                                .border(1.dp, if (c.luminance() < 0.2f) Theme.accent else Color.Transparent, CircleShape)
                                .clickable { Theme.cardColor = c; save() },
                            Alignment.Center
                        ) {
                            if (Theme.cardColor == c)
                                Box(Modifier.size(12.dp).clip(CircleShape).background(if (c.luminance() > 0.5f) Color.Black else Color.White))
                        }
                    }
                }
            }
            item { T("УГЛЫ", 12, Dim) }
            item {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("Острые", "Средние", "Круглые").forEachIndexed { i, n ->
                        Chip(n, Theme.radius == i) { Theme.radius = i; save() }
                    }
                }
            }
            item { T("ЧТО ПОКАЗЫВАТЬ НА КАРТОЧКЕ", 12, Dim) }
            listOf(1 to "Описание", 2 to "Адрес сайта", 4 to "Картинки и иконки", 8 to "Доп. ссылки").forEach { (bit, name) ->
                item(key = "p_$bit") {
                    Toggle(name, (Theme.cardParts and bit) != 0) { on ->
                        Theme.cardParts = if (on) Theme.cardParts or bit else Theme.cardParts and bit.inv()
                        save()
                    }
                }
            }
            item { T("СВОИ ЭЛЕМЕНТЫ НА КАРТОЧКЕ", 12, Dim) }
            item { T("Появляются под каждым результатом. В шаблоне ссылки можно писать {url}, {eurl} (закодированный адрес) и {host}. Без шаблона будет просто надпись.", 11, Dim) }
            Theme.extras.toList().forEachIndexed { i, x ->
                item(key = "x_${i}_${x.label}") {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) { T(x.label, 14); T(x.template.ifBlank { "только надпись" }.take(36), 11, Dim) }
                        Chip("×") { Theme.extras.removeAt(i); save() }
                    }
                }
            }
            item { Field(xLabel, "Надпись, например Архив") { xLabel = it } }
            item { Field(xTpl, "https://web.archive.org/web/{url}") { xTpl = it } }
            item {
                Chip("Добавить элемент") {
                    if (xLabel.isNotBlank()) {
                        Theme.extras.add(Extra(xLabel.trim(), xTpl.trim())); xLabel = ""; xTpl = ""; save()
                    }
                }
            }
        }

        section("ПОИСК И САЙТЫ") {
            item {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    ENGINES.forEachIndexed { i, e -> Chip(e.first, Theme.engine == i) { Theme.engine = i; save() } }
                }
            }
            item { Toggle("Стиль выдачи (Google, Bing, DuckDuckGo, Яндекс)", Theme.restyle) { Theme.restyle = it; save() } }
            item { Toggle("Блокировка рекламы и трекеров", Theme.adblock) { Theme.adblock = it; save() } }
            item { Toggle("Тёмная тема сайтов", Theme.webDark) { Theme.webDark = it; save() } }
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    T("Размер текста", 14)
                    Spacer(Modifier.width(16.dp))
                    Chip("−") { Theme.textZoom = (Theme.textZoom - 10).coerceAtLeast(70); save() }
                    Box(Modifier.padding(horizontal = 12.dp)) { T("${Theme.textZoom}%", 14) }
                    Chip("+") { Theme.textZoom = (Theme.textZoom + 10).coerceAtMost(150); save() }
                }
            }
        }

        if (BuildConfig.PERSONAL) {
            section("ИИ-АССИСТЕНТ (ЛИЧНАЯ ВЕРСИЯ)") {
                item {
                    T(
                        "Бесплатного ИИ без лимитов через API не бывает. Бесплатно работает сайт chat.deepseek.com (кнопка в разделе ИИ). " +
                            "Чтобы чат работал внутри приложения, нужен ключ API: у DeepSeek оплата за использование. " +
                            "Ключ хранится только на этом телефоне и не попадает в код настроек.", 11, Dim, lines = 8
                    )
                }
                item {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Chip("DeepSeek") { Ai.url = "https://api.deepseek.com/chat/completions"; Ai.model = "deepseek-flash"; Ai.save(ctx) }
                        Chip("OpenRouter") { Ai.url = "https://openrouter.ai/api/v1/chat/completions"; Ai.save(ctx) }
                        Chip("Groq") { Ai.url = "https://api.groq.com/openai/v1/chat/completions"; Ai.save(ctx) }
                    }
                }
                item { Field(Ai.url, "Адрес API") { Ai.url = it.trim(); Ai.save(ctx) } }
                item { Field(Ai.key, "Ключ API", secret = true) { Ai.key = it.trim(); Ai.save(ctx) } }
                item { Field(Ai.model, "Название модели") { Ai.model = it.trim(); Ai.save(ctx) } }
            }
        }

        item { Chip("Сбросить всё") { Theme.reset(); save(); msg = "Настройки сброшены" } }
    }
}
