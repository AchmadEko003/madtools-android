package id.madko.madtools.ui.screens.workspace.templates

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import id.madko.madtools.data.FileRepository
import id.madko.madtools.engine.PaperSize
import id.madko.madtools.engine.ToolOptions
import id.madko.madtools.model.PickedDocument
import id.madko.madtools.model.ToolId

@Composable
fun ConversionMarkdownTemplate(
    toolId: ToolId,
    files: List<PickedDocument>,
    options: ToolOptions,
    onUpdateOptions: ((ToolOptions) -> ToolOptions) -> Unit,
    modifier: Modifier = Modifier
) {
    var htmlTabIndex by remember { mutableIntStateOf(0) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        if (toolId == ToolId.WEB_TO_PDF || toolId == ToolId.HTML_TO_MD) {
            TabRow(selectedTabIndex = htmlTabIndex) {
                Tab(selected = htmlTabIndex == 0, onClick = { htmlTabIndex = 0 }, text = { Text("Tempel HTML") })
                Tab(selected = htmlTabIndex == 1, onClick = { htmlTabIndex = 1 }, text = { Text("File .html") })
            }

            if (htmlTabIndex == 0) {
                OutlinedTextField(
                    value = options.htmlContent,
                    onValueChange = { html -> onUpdateOptions { it.copy(htmlContent = html) } },
                    label = { Text("Tempel kode HTML di sini...") },
                    minLines = 6,
                    maxLines = 12,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            if (toolId == ToolId.WEB_TO_PDF) {
                Text("Ukuran Kertas", style = MaterialTheme.typography.titleMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PaperSize.entries.forEach { size ->
                        FilterChip(
                            selected = options.paperSize == size,
                            onClick = { onUpdateOptions { it.copy(paperSize = size) } },
                            label = { Text(size.name) }
                        )
                    }
                }
            }
        }

        files.forEach { doc ->
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp)
                ) {
                    Text(doc.name, style = MaterialTheme.typography.titleMedium)
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = buildString {
                            append(FileRepository.formatFileSize(doc.sizeBytes))
                            if (doc.pageCount > 0) append(" • ${doc.pageCount} halaman")
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}
