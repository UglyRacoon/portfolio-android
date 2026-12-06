package ru.portfolio.app.ui.importer

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ru.portfolio.app.ui.common.rememberViewModel
import ru.portfolio.app.ui.operations.AccountPicker

private fun readName(context: Context, uri: Uri): String? =
    context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
        val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
        if (idx >= 0 && c.moveToFirst()) c.getString(idx) else null
    }

@Composable
fun ImportPickScreen(
    onClose: () -> Unit,
    vm: ImportViewModel,
) {
    val s by vm.state.collectAsState()
    if (s.preview != null) {
        ImportPreviewScreen(vm = vm, onClose = onClose)
        return
    }

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                val name = withContext(Dispatchers.IO) {
                    try { readName(context, uri) } catch (e: Exception) { null }
                } ?: uri.lastPathSegment ?: "report"
                val data = withContext(Dispatchers.IO) {
                    try {
                        context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                    } catch (e: Exception) {
                        null
                    }
                }
                if (data == null || data.isEmpty()) {
                    vm.onFileError("Не удалось прочитать файл")
                } else {
                    vm.onFilePicked(name, data)
                }
            }
        }
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("Импорт отчёта", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.weight(1f))
            TextButton(onClick = onClose) { Text("Закрыть") }
        }
        Text(
            "Поддерживаются XLSX, PDF Т-Банка, HTML СберИнвестиций и CSV Snowball. " +
                "Повторно загруженные операции будут помечены как дубликаты.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        AccountPicker(s.accounts, s.account, vm::setAccount)

        OutlinedButton(
            onClick = { picker.launch(arrayOf("*/*")) },
            enabled = !s.busy,
            modifier = Modifier.fillMaxWidth(),
        ) { Text(if (s.fileName == null) "Выбрать файл" else "Выбрать другой файл") }

        val name = s.fileName
        if (name != null) Text("Файл: $name", style = MaterialTheme.typography.bodyMedium)

        val err = s.error
        if (err != null) Text(err, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
        if (s.busy) {
            LinearProgressIndicator(Modifier.fillMaxWidth())
            Text("Разбор файла…", style = MaterialTheme.typography.bodySmall)
        }

        Button(
            onClick = vm::parse,
            enabled = !s.busy && s.fileName != null && s.account != null,
            modifier = Modifier.fillMaxWidth(),
        ) { Text("Разобрать") }
    }
}
