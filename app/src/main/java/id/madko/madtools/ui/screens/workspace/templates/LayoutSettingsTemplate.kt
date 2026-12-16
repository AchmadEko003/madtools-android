package id.madko.madtools.ui.screens.workspace.templates

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import id.madko.madtools.engine.LayoutMode
import id.madko.madtools.engine.PageNumberAlignment
import id.madko.madtools.engine.ToolOptions
import id.madko.madtools.model.ToolId

@Composable
fun LayoutSettingsTemplate(
    toolId: ToolId,
    options: ToolOptions,
    onUpdateOptions: ((ToolOptions) -> ToolOptions) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        if (toolId == ToolId.PAGE_NUMBERS) {
            // Mini footer alignment preview
            Card(
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = "Pratinjau Posisi Footer",
                        style = MaterialTheme.typography.titleMedium
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Box(
                        modifier = Modifier
                            .size(width = 160.dp, height = 210.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color.White)
                            .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(10.dp))
                            .padding(14.dp)
                    ) {
                        val align = when (options.pageNumberAlignment) {
                            PageNumberAlignment.LEFT -> Alignment.BottomStart
                            PageNumberAlignment.CENTER -> Alignment.BottomCenter
                            PageNumberAlignment.RIGHT -> Alignment.BottomEnd
                        }
                        Text(
                            text = "${options.pageNumberStart}",
                            style = MaterialTheme.typography.labelMedium,
                            color = Color.Black,
                            modifier = Modifier.align(align)
                        )
                    }
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(
                    PageNumberAlignment.LEFT to "Kiri",
                    PageNumberAlignment.CENTER to "Tengah",
                    PageNumberAlignment.RIGHT to "Kanan"
                ).forEach { (align, label) ->
                    FilterChip(
                        selected = options.pageNumberAlignment == align,
                        onClick = { onUpdateOptions { it.copy(pageNumberAlignment = align) } },
                        label = { Text(label) }
                    )
                }
            }

            OutlinedTextField(
                value = options.pageNumberStart.toString(),
                onValueChange = { raw ->
                    val num = raw.toIntOrNull()?.coerceAtLeast(1) ?: 1
                    onUpdateOptions { it.copy(pageNumberStart = num) }
                },
                label = { Text("Mulai dari nomor") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        } else {
            // PAGE_LAYOUT
            Text(
                text = "Pilih Tata Letak Halaman",
                style = MaterialTheme.typography.titleMedium
            )
            val modes = listOf(
                LayoutMode.NUP_2X1 to "N-up 2x1 (2 halaman per lembar)",
                LayoutMode.NORMALIZE_A4 to "Standarisasi Ukuran A4",
                LayoutMode.CROP_MARGINS to "Crop Margin (6%)",
                LayoutMode.SPLIT_HALF to "Bagi 2 Halaman (Kiri / Kanan)"
            )
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                modes.forEach { (mode, label) ->
                    FilterChip(
                        selected = options.layoutMode == mode,
                        onClick = { onUpdateOptions { it.copy(layoutMode = mode) } },
                        label = { Text(label) },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
    }
}
