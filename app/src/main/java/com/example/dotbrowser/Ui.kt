package com.example.dotbrowser

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale

val Bg = Color.Black
val Dim = Color(0xFF8A8A8A)
private val Off = Color(0xFF222222)

@Composable
fun T(s: String, size: Int = 14, color: Color = Theme.accent, bold: Boolean = false, lines: Int = 2) =
    Text(
        s, color = color, fontSize = size.sp, fontFamily = Fonts.family(Theme.font),
        fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal, maxLines = lines
    )

/** Пилюля со статусом и точкой — как «● Уроки окончены» в оригинале */
@Composable
fun Pill(s: String) = Row(
    Modifier.border(1.dp, Theme.accent, CircleShape).padding(horizontal = 14.dp, vertical = 6.dp),
    verticalAlignment = Alignment.CenterVertically
) {
    Box(Modifier.size(6.dp).clip(CircleShape).background(Theme.accent))
    Spacer(Modifier.width(8.dp))
    T(s, 12)
}

private val GLYPHS = mapOf(
    '0' to "01110 10001 10011 10101 11001 10001 01110",
    '1' to "00100 01100 00100 00100 00100 00100 01110",
    '2' to "01110 10001 00001 00010 00100 01000 11111",
    '3' to "11110 00001 00001 01110 00001 00001 11110",
    '4' to "00010 00110 01010 10010 11111 00010 00010",
    '5' to "11111 10000 11110 00001 00001 10001 01110",
    '6' to "00110 01000 10000 11110 10001 10001 01110",
    '7' to "11111 00001 00010 00100 01000 01000 01000",
    '8' to "01110 10001 10001 01110 10001 10001 01110",
    '9' to "01110 10001 10001 01111 00001 00010 01100",
    ':' to "0 0 1 0 1 0 0"
)

/** Точечные часы 5x7 */
@Composable
fun DotClock(time: String) {
    val cols = time.sumOf { GLYPHS.getValue(it).split(" ")[0].length } + time.length - 1
    Canvas(Modifier.fillMaxWidth().aspectRatio(cols / 7f)) {
        val cell = size.width / cols
        var x = 0
        for (ch in time) {
            val rows = GLYPHS.getValue(ch).split(" ")
            rows.forEachIndexed { r, line ->
                line.forEachIndexed { c, dot ->
                    drawCircle(
                        if (dot == '1') Theme.accent else Off,
                        cell * 0.36f,
                        Offset((x + c + 0.5f) * cell, (r + 0.5f) * cell)
                    )
                }
            }
            x += rows[0].length + 1
        }
    }
}

@Composable
fun PageRow(p: Page, shape: RoundedCornerShape, onGo: (String) -> Unit) =
    Column(Modifier.fillMaxWidth().clip(shape).border(1.dp, Dim, shape).clickable { onGo(p.url) }.padding(14.dp)) {
        T(p.title.ifBlank { p.url }, 14)
        T(p.url.take(40), 11, Dim)
    }

/** Стартовая страница: блоки идут в том порядке, который выбран в настройках */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun NewTab(onGo: (String) -> Unit) {
    var now by remember { mutableStateOf(LocalTime.now()) }
    LaunchedEffect(Unit) {
        while (true) {
            now = LocalTime.now()
            delay(when (Theme.perf) { 0 -> 1000L; 1 -> 15000L; else -> 30000L })
        }
    }
    val date = DateTimeFormatter.ofPattern("EEE, d MMMM", Locale.forLanguageTag("ru"))
        .format(LocalDate.now()).uppercase()
    val shape = RoundedCornerShape(20.dp)
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Theme.homeOrder.filter { it !in Theme.homeHidden }.forEach { block ->
            when (block) {
                "date" -> { item { T(date, 12, Dim) } }
                "greeting" -> { if (Theme.profile.isNotBlank()) item { T("Привет, ${Theme.profile}", 16) } }
                "clock" -> { item { DotClock("%02d:%02d".format(now.hour, now.minute)) } }
                "links" -> {
                    item { T("БЫСТРЫЕ ССЫЛКИ", 12, Dim) }
                    item {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Theme.links.forEachIndexed { i, l ->
                                Box(
                                    Modifier.size((76 + (i % 3) * 10).dp).clip(CircleShape).background(Theme.accent)
                                        .clickable { onGo(l.url) },
                                    Alignment.Center
                                ) { T(l.name, 12, Color.Black) }
                            }
                        }
                    }
                }
                "bookmarks" -> {
                    item { T("ЗАКЛАДКИ", 12, Dim) }
                    items(Store.bookmarks.take(5)) { p -> PageRow(p, shape, onGo) }
                }
                "history" -> {
                    item { T("НЕДАВНИЕ", 12, Dim) }
                    items(Store.history.take(5)) { p -> PageRow(p, shape, onGo) }
                }
            }
        }
    }
}
