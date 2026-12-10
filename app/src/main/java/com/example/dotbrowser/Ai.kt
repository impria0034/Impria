package com.example.dotbrowser

import android.content.Context
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

class Msg(val role: String, val text: String)

/** ИИ-ассистент: любой сервис с форматом OpenAI (DeepSeek, OpenRouter, Groq...). Ключ хранится только на телефоне. */
object Ai {
    var url by mutableStateOf("https://api.deepseek.com/chat/completions")
    var key by mutableStateOf("")
    var model by mutableStateOf("deepseek-flash")
    var busy by mutableStateOf(false)
    val chat = mutableStateListOf<Msg>()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    fun load(ctx: Context) {
        val p = ctx.getSharedPreferences("dot_ai", Context.MODE_PRIVATE)
        url = p.getString("url", url) ?: url
        key = p.getString("key", "") ?: ""
        model = p.getString("model", model) ?: model
    }

    fun save(ctx: Context) {
        ctx.getSharedPreferences("dot_ai", Context.MODE_PRIVATE).edit()
            .putString("url", url).putString("key", key).putString("model", model).apply()
    }

    fun send(q: String, pageText: String?) {
        chat.add(Msg("user", q))
        busy = true
        val hist = chat.toList()
        scope.launch {
            val r = withContext(Dispatchers.IO) { ask(hist, pageText) }
            chat.add(Msg("assistant", r))
            busy = false
        }
    }

    private fun ask(history: List<Msg>, page: String?): String {
        if (key.isBlank()) return "Сначала впиши ключ API: меню «≡» → Настройки → ИИ-ассистент."
        val arr = JSONArray()
        val sys = "Ты помощник, встроенный в браузер. Отвечай кратко и по-русски, если не просят иначе." +
            (if (page != null) "\n\nТекст открытой страницы:\n$page" else "")
        arr.put(JSONObject().put("role", "system").put("content", sys))
        history.forEach { arr.put(JSONObject().put("role", it.role).put("content", it.text)) }
        val body = JSONObject().put("model", model).put("messages", arr).put("stream", false).toString()
        return try {
            val c = URL(url).openConnection() as HttpURLConnection
            c.requestMethod = "POST"
            c.connectTimeout = 15000
            c.readTimeout = 90000
            c.doOutput = true
            c.setRequestProperty("Content-Type", "application/json")
            c.setRequestProperty("Authorization", "Bearer $key")
            c.outputStream.use { it.write(body.toByteArray()) }
            val code = c.responseCode
            val txt = (if (code in 200..299) c.inputStream else c.errorStream)?.bufferedReader()?.readText().orEmpty()
            if (code in 200..299)
                JSONObject(txt).getJSONArray("choices").getJSONObject(0).getJSONObject("message").getString("content")
            else "Ошибка $code: " + txt.take(300)
        } catch (e: Exception) {
            "Нет связи: " + (e.message ?: "")
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AiSheet(tab: BTab, onOpen: (String) -> Unit) {
    var input by remember { mutableStateOf("") }
    var withPage by remember { mutableStateOf(false) }
    val state = rememberLazyListState()
    LaunchedEffect(Ai.chat.size, Ai.busy) {
        if (Ai.chat.isNotEmpty()) state.animateScrollToItem(Ai.chat.size)
    }

    fun go() {
        val q = input.trim()
        if (q.isEmpty() || Ai.busy) return
        input = ""
        val w = tab.web
        if (withPage && tab.started && w != null) {
            w.evaluateJavascript("document.body.innerText.slice(0,6000)") { res ->
                Ai.send(q, try { JSONArray("[$res]").getString(0) } catch (e: Exception) { null })
            }
        } else Ai.send(q, null)
    }

    Column(Modifier.fillMaxSize().background(Bg).padding(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) { T("ИИ", 28, bold = true) }
            Chip("Очистить") { Ai.chat.clear() }
        }
        Spacer(Modifier.height(8.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (tab.started) Chip("С текстом страницы", withPage) { withPage = !withPage }
            Chip("DeepSeek (бесплатный сайт)") { onOpen("chat.deepseek.com") }
        }
        Spacer(Modifier.height(8.dp))
        LazyColumn(Modifier.weight(1f), state = state, verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (Ai.chat.isEmpty()) item { T("Спроси что угодно. Нужен ключ API: «≡» → Настройки → ИИ-ассистент.", 12, Dim, lines = 5) }
            items(Ai.chat.toList()) { m ->
                val mine = m.role == "user"
                val shape = RoundedCornerShape(22.dp)
                Box(Modifier.fillMaxWidth(), contentAlignment = if (mine) Alignment.CenterEnd else Alignment.CenterStart) {
                    Box(
                        Modifier.widthIn(max = 320.dp).clip(shape)
                            .then(if (mine) Modifier.border(1.dp, Theme.accent, shape) else Modifier.background(Theme.accent))
                            .padding(14.dp)
                    ) { T(m.text, 14, if (mine) Theme.accent else Color.Black, lines = 500) }
                }
            }
            if (Ai.busy) item { T("…", 18, Dim) }
        }
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) { Field(input, "Спроси что угодно") { input = it } }
            Spacer(Modifier.width(8.dp))
            Chip("→", !Ai.busy) { go() }
        }
    }
}
