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
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import id.madko.madtools.R
import id.madko.madtools.data.FileRepository
import id.madko.madtools.data.PdfPreviewRepository
import id.madko.madtools.engine.ImageExportFormat
import id.madko.madtools.engine.ToolOptions
import id.madko.madtools.model.PickedDocument
import id.madko.madtools.model.ToolId
import id.madko.madtools.ui.components.PdfPageThumbnail

@Composable
fun CompareImagesTemplate(
    toolId: ToolId,
    files: List<PickedDocument>,
    options: ToolOptions,
    previewRepository: PdfPreviewRepository,
    onUpdateOptions: ((ToolOptions) -> ToolOptions) -> Unit,
    onAddMoreFiles: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        if (toolId == ToolId.COMPARE_PDF) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                val docA = files.getOrNull(0)
                val docB = files.getOrNull(1)
                Card(
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Text("Versi A", style = MaterialTheme.typography.labelMedium)
                        Spacer(modifier = Modifier.height(6.dp))
                        if (docA != null) {
                            PdfPageThumbnail(docA.cachedFile, 0, previewRepository, Modifier.fillMaxWidth())
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(docA.name, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
                Card(
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Text("Versi B", style = MaterialTheme.typography.labelMedium)
                        Spacer(modifier = Modifier.height(6.dp))
                        if (docB != null) {
                            PdfPageThumbnail(docB.cachedFile, 0, previewRepository, Modifier.fillMaxWidth())
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(docB.name, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        } else {
                            OutlinedButton(onClick = onAddMoreFiles, modifier = Modifier.fillMaxWidth()) {
                                Text("Pilih PDF B")
                            }
                        }
                    }
                }
            }
        } else {
            // IMAGES_TO_PDF, PDF_TO_IMAGES, EXTRACT_IMAGES, REPLACE_IMAGE
            files.forEachIndexed { idx, file ->
                Card(
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp)
                    ) {
                        Text("${idx + 1}. ${file.name}", style = MaterialTheme.typography.bodyMedium)
                        Text(
                            text = FileRepository.formatFileSize(file.sizeBytes),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            if (toolId in listOf(ToolId.IMAGES_TO_PDF, ToolId.REPLACE_IMAGE)) {
                OutlinedButton(onClick = onAddMoreFiles, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.ws_add_more_files))
                }
            }

            if (toolId in listOf(ToolId.PDF_TO_IMAGES, ToolId.EXTRACT_IMAGES)) {
                Text("Format Ekspor Gambar", style = MaterialTheme.typography.titleMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ImageExportFormat.entries.forEach { fmt ->
                        FilterChip(
                            selected = options.imageExportFormat == fmt,
                            onClick = { onUpdateOptions { it.copy(imageExportFormat = fmt) } },
                            label = { Text(fmt.name) }
                        )
                    }
                }
            }
        }
    }
}
