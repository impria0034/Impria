package com.example.dotbrowser

import android.app.AlertDialog
import android.app.DownloadManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.util.Base64
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.URLUtil
import android.webkit.WebView
import android.widget.Toast
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.util.UUID

/** Связь между WebView и вкладками */
object Hooks { var newTab: (String) -> Unit = {} }

/** Одноразовые ключи: сайт не может сам записать файл через мост */
object DlTokens {
    private val set = HashSet<String>()
    @Synchronized fun create(): String = UUID.randomUUID().toString().also { set.add(it) }
    @Synchronized fun use(t: String): Boolean = set.remove(t)
}

private fun toast(ctx: Context, text: String) {
    Handler(Looper.getMainLooper()).post { Toast.makeText(ctx, text, Toast.LENGTH_SHORT).show() }
}

class DotBridge(private val ctx: Context) {
    @JavascriptInterface
    fun save(token: String, name: String, mime: String, b64: String) {
        if (!DlTokens.use(token)) return
        val bytes = try { Base64.decode(b64, Base64.DEFAULT) } catch (e: Exception) { return }
        if (bytes.size > 100_000_000) return
        saveBytes(ctx, name, mime, bytes)
    }
}

fun saveBytes(ctx: Context, name: String, mime: String, data: ByteArray) {
    val safe = name.map { if (it in "\\/:*?\"<>|") '_' else it }.joinToString("").ifBlank { "file" }
    try {
        if (Build.VERSION.SDK_INT >= 29) {
            val cv = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, safe)
                put(MediaStore.Downloads.MIME_TYPE, mime.ifBlank { "application/octet-stream" })
                put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
            }
            val uri = ctx.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, cv)
            if (uri != null) ctx.contentResolver.openOutputStream(uri)?.use { it.write(data) }
        } else {
            File(ctx.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS), safe).writeBytes(data)
        }
        toast(ctx, "Сохранено в «Загрузки»: $safe")
    } catch (e: Exception) {
        toast(ctx, "Не удалось сохранить файл")
    }
}

private fun blobJs(url: String, name: String): String {
    val tok = DlTokens.create()
    return "(function(){fetch(" + JSONObject.quote(url) + ").then(function(r){return r.blob()}).then(function(b){" +
        "var f=new FileReader();f.onload=function(){var s=f.result;" +
        "DotBridge.save(" + JSONObject.quote(tok) + "," + JSONObject.quote(name) + ",b.type||'',s.substring(s.indexOf(',')+1));};" +
        "f.readAsDataURL(b);}).catch(function(){});})()"
}

/** Скачивание как в Chrome: обычные ссылки, blob: и data: */
fun startDownload(ctx: Context, web: WebView?, url: String, ua: String?, cd: String?, mime: String?) {
    val name = URLUtil.guessFileName(url, cd, mime)
    when {
        url.startsWith("blob:") -> {
            web?.evaluateJavascript(blobJs(url, name), null)
            toast(ctx, "Скачивание: $name")
        }
        url.startsWith("data:") -> {
            val m = Regex("^data:([^;,]*)(;base64)?,(.*)$", RegexOption.DOT_MATCHES_ALL).find(url)
            if (m == null) { toast(ctx, "Не удалось прочитать данные"); return }
            val payload = m.groupValues[3]
            val bytes = try {
                if (m.groupValues[2].isNotEmpty()) Base64.decode(payload, Base64.DEFAULT) else Uri.decode(payload).toByteArray()
            } catch (e: Exception) { toast(ctx, "Не удалось прочитать данные"); return }
            saveBytes(ctx, name, m.groupValues[1], bytes)
        }
        url.startsWith("http") -> {
            val req = DownloadManager.Request(Uri.parse(url))
                .setTitle(name)
                .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                .setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, name)
            if (!mime.isNullOrBlank()) req.setMimeType(mime)
            if (!ua.isNullOrBlank()) req.addRequestHeader("User-Agent", ua)
            CookieManager.getInstance().getCookie(url)?.let { req.addRequestHeader("Cookie", it) }
            try {
                (ctx.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager).enqueue(req)
                toast(ctx, "Скачивание: $name")
            } catch (e: Exception) {
                toast(ctx, "Не удалось начать загрузку")
            }
        }
        else -> toast(ctx, "Этот тип загрузки не поддерживается")
    }
}

/** Меню при долгом нажатии на картинку или ссылку, как в Chrome */
fun pageMenu(ctx: Context, web: WebView, url: String, image: Boolean) {
    val items = if (image) arrayOf("Скачать изображение", "Копировать ссылку")
    else arrayOf("Открыть в новой вкладке", "Скачать по ссылке", "Копировать ссылку")
    AlertDialog.Builder(ctx).setItems(items) { _, i ->
        when (items[i]) {
            "Скачать изображение", "Скачать по ссылке" -> startDownload(ctx, web, url, null, null, null)
            "Открыть в новой вкладке" -> Hooks.newTab(url)
            else -> {
                val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                cm.setPrimaryClip(ClipData.newPlainText("url", url))
                toast(ctx, "Ссылка скопирована")
            }
        }
    }.show()
}

private data class DlItem(val id: Long, val title: String, val status: Int, val done: Long, val total: Long, val mime: String)

private fun queryDownloads(dm: DownloadManager): List<DlItem> {
    val out = ArrayList<DlItem>()
    dm.query(DownloadManager.Query())?.use { c ->
        while (c.moveToNext()) {
            out.add(
                DlItem(
                    c.getLong(c.getColumnIndexOrThrow(DownloadManager.COLUMN_ID)),
                    c.getString(c.getColumnIndexOrThrow(DownloadManager.COLUMN_TITLE)).orEmpty(),
                    c.getInt(c.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS)),
                    c.getLong(c.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR)),
                    c.getLong(c.getColumnIndexOrThrow(DownloadManager.COLUMN_TOTAL_SIZE_BYTES)),
                    c.getString(c.getColumnIndexOrThrow(DownloadManager.COLUMN_MEDIA_TYPE)).orEmpty()
                )
            )
        }
    }
    return out.sortedByDescending { it.id }.take(50)
}

@Composable
fun DownloadsSheet() {
    val ctx = LocalContext.current
    val dm = remember { ctx.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager }
    var items by remember { mutableStateOf(emptyList<DlItem>()) }
    LaunchedEffect(Unit) {
        while (true) {
            items = withContext(Dispatchers.IO) { try { queryDownloads(dm) } catch (e: Exception) { emptyList() } }
            delay(1500)
        }
    }
    val shape = RoundedCornerShape(20.dp)
    LazyColumn(
        Modifier.fillMaxSize().background(Bg),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) { T("Загрузки", 28, bold = true) }
                Chip("Системные") {
                    try { ctx.startActivity(Intent(DownloadManager.ACTION_VIEW_DOWNLOADS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (e: Exception) { }
                }
            }
        }
        if (items.isEmpty()) item { T("Пока пусто", 13, Dim) }
        items(items) { d ->
            val state = when (d.status) {
                DownloadManager.STATUS_SUCCESSFUL -> "Готово, нажми чтобы открыть"
                DownloadManager.STATUS_FAILED -> "Ошибка"
                DownloadManager.STATUS_PAUSED -> "Пауза"
                else -> if (d.total > 0) "${d.done * 100 / d.total}%" else "Идёт…"
            }
            Column(
                Modifier.fillMaxWidth().clip(shape).border(1.dp, Dim, shape)
                    .clickable {
                        if (d.status == DownloadManager.STATUS_SUCCESSFUL) {
                            try {
                                ctx.startActivity(
                                    Intent(Intent.ACTION_VIEW)
                                        .setDataAndType(dm.getUriForDownloadedFile(d.id), d.mime.ifBlank { "*/*" })
                                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
                                )
                            } catch (e: Exception) {
                                Toast.makeText(ctx, "Нет приложения для открытия", Toast.LENGTH_SHORT).show()
                            }
                        }
                    }.padding(14.dp)
            ) {
                T(d.title.ifBlank { "Файл" }, 14)
                T(state, 11, Dim)
            }
        }
    }
}
