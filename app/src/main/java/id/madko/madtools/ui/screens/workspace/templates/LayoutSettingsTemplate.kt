package id.madko.madtools.ui.screens.workspace.templates

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import id.madko.madtools.engine.LayoutMode
import id.madko.madtools.engine.PageNumberAlignment
import id.madko.madtools.engine.ToolOptions
import id.madko.madtools.model.ToolId

@Composable
fun LayoutSettingsTemplate(
    toolId: ToolId,
    options: ToolOptions,
    onOpenFormSheet: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(
                start = 16.dp,
                top = 12.dp,
                end = 16.dp,
                bottom = navBottom + 88.dp
            ),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        if (toolId == ToolId.PAGE_NUMBERS) {
            Card(
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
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
        } else {
            val modeLabel = when (options.layoutMode) {
                LayoutMode.NUP_2X1 -> "N-up 2x1 (2 halaman per lembar)"
                LayoutMode.NORMALIZE_A4 -> "Standarisasi Ukuran A4"
                LayoutMode.CROP_MARGINS -> "Crop Margin (6%)"
                LayoutMode.SPLIT_HALF -> "Bagi 2 Halaman (Kiri / Kanan)"
            }
            Card(
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text("Mode Tata Letak Aktif", style = MaterialTheme.typography.labelMedium)
                    Text(modeLabel, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}
