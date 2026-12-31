package com.example.ui.components

import android.app.Activity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.ui.i18n.tr
import com.example.ui.viewmodel.BigDealViewModel

@Composable
internal fun ExportDialog(viewModel: BigDealViewModel) {
    val context = LocalContext.current
    val current by viewModel.exportChoice.collectAsState()
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val file = viewModel.pendingSave
        viewModel.pendingSave = null
        if (result.resultCode == Activity.RESULT_OK) {
            val uri = result.data?.data
            if (file != null && uri != null) viewModel.saveDocument(context.applicationContext, file, uri)
            else viewModel.session.emitLocalized("Save interrupted. Export again.", "Сохранение прервано. Повторите экспорт.")
        }
    }
    val file = current ?: return
    fun dismiss() { viewModel.exportChoice.value = null }
    AlertDialog(
        onDismissRequest = ::dismiss,
        title = { Text(tr("Export", "Экспорт")) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(file.filename, style = MaterialTheme.typography.bodyMedium)
                Button(
                    modifier = Modifier.fillMaxWidth().testTag("report_save"),
                    onClick = {
                        dismiss()
                        viewModel.pendingSave = file
                        try {
                            picker.launch(file.createIntent())
                        } catch (e: Exception) {
                            viewModel.pendingSave = null
                            viewModel.session.emitLocalized("Cannot open the file picker.", "Не удалось открыть выбор папки.")
                        }
                    }
                ) { Text(tr("Save to device", "Сохранить на устройство")) }
                OutlinedButton(
                    modifier = Modifier.fillMaxWidth().testTag("report_share"),
                    onClick = { dismiss(); viewModel.shareDocument(context, file) }
                ) { Text(tr("Share", "Поделиться")) }
            }
        },
        confirmButton = { TextButton(onClick = ::dismiss) { Text(tr("Cancel", "Отмена")) } }
    )
}
