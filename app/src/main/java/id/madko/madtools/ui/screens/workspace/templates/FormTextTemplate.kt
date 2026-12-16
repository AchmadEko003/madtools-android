package id.madko.madtools.ui.screens.workspace.templates

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import id.madko.madtools.data.FileRepository
import id.madko.madtools.engine.ToolOptions
import id.madko.madtools.model.PickedDocument
import id.madko.madtools.model.ToolId

@Composable
fun FormTextTemplate(
    toolId: ToolId,
    files: List<PickedDocument>,
    options: ToolOptions,
    onUpdateOptions: ((ToolOptions) -> ToolOptions) -> Unit,
    modifier: Modifier = Modifier
) {
    val doc = files.firstOrNull() ?: return

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Card(
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(text = doc.name, style = MaterialTheme.typography.titleMedium)
                Text(
                    text = "${FileRepository.formatFileSize(doc.sizeBytes)} • ${doc.pageCount} halaman",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        when (toolId) {
            ToolId.PROTECT_PDF, ToolId.UNLOCK_PDF -> {
                OutlinedTextField(
                    value = options.password,
                    onValueChange = { pwd -> onUpdateOptions { it.copy(password = pwd) } },
                    label = {
                        Text(if (toolId == ToolId.PROTECT_PDF) "Password Enkripsi (AES-256)" else "Password PDF")
                    },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            ToolId.EDIT_TEXT -> {
                OutlinedTextField(
                    value = options.findText,
                    onValueChange = { f -> onUpdateOptions { it.copy(findText = f) } },
                    label = { Text("Cari teks") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = options.replaceText,
                    onValueChange = { r -> onUpdateOptions { it.copy(replaceText = r) } },
                    label = { Text("Ganti dengan") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            ToolId.EDIT_METADATA -> {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(
                        checked = options.clearMetadata,
                        onCheckedChange = { c -> onUpdateOptions { it.copy(clearMetadata = c) } }
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Hapus seluruh metadata (anonimisasi)")
                }
                if (!options.clearMetadata) {
                    OutlinedTextField(
                        value = options.metaTitle,
                        onValueChange = { v -> onUpdateOptions { it.copy(metaTitle = v) } },
                        label = { Text("Judul (Title)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = options.metaAuthor,
                        onValueChange = { v -> onUpdateOptions { it.copy(metaAuthor = v) } },
                        label = { Text("Penulis (Author)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = options.metaSubject,
                        onValueChange = { v -> onUpdateOptions { it.copy(metaSubject = v) } },
                        label = { Text("Subjek (Subject)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }

            ToolId.REPAIR_PDF -> {
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
                ) {
                    Text(
                        text = "Siap memulihkan struktur dokumen dan membangun ulang tabel xref secara lokal.",
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(16.dp)
                    )
                }
            }

            else -> Unit
        }
    }
}
