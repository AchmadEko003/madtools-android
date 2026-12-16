package id.madko.madtools.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Compress
import androidx.compose.material.icons.outlined.Draw
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.MergeType
import androidx.compose.material.icons.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import id.madko.madtools.R
import id.madko.madtools.data.FileRepository
import id.madko.madtools.model.LocalFileItem
import id.madko.madtools.model.ToolId

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FileActionBottomSheet(
    file: LocalFileItem,
    onDismiss: () -> Unit,
    onRunTool: (ToolId, LocalFileItem) -> Unit,
    onOpen: (LocalFileItem) -> Unit,
    onShare: (LocalFileItem) -> Unit
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp)
        ) {
            Text(
                text = file.name,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = FileRepository.formatFileSize(file.sizeBytes),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(14.dp))
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Spacer(modifier = Modifier.height(8.dp))

            SheetActionRow(Icons.Outlined.Compress, stringResource(R.string.action_compress)) {
                onDismiss()
                onRunTool(ToolId.COMPRESS_PDF, file)
            }
            SheetActionRow(Icons.Outlined.Draw, stringResource(R.string.action_sign)) {
                onDismiss()
                onRunTool(ToolId.SIGN_PDF, file)
            }
            SheetActionRow(Icons.Outlined.MergeType, stringResource(R.string.action_merge)) {
                onDismiss()
                onRunTool(ToolId.MERGE_PDF, file)
            }
            SheetActionRow(Icons.Outlined.Lock, stringResource(R.string.action_protect)) {
                onDismiss()
                onRunTool(ToolId.PROTECT_PDF, file)
            }

            HorizontalDivider(
                modifier = Modifier.padding(vertical = 8.dp),
                color = MaterialTheme.colorScheme.outlineVariant
            )

            SheetActionRow(Icons.Outlined.OpenInNew, stringResource(R.string.action_open)) {
                onDismiss()
                onOpen(file)
            }
            SheetActionRow(Icons.Outlined.Share, stringResource(R.string.action_share)) {
                onDismiss()
                onShare(file)
            }
        }
    }
}

@Composable
private fun SheetActionRow(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 12.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(22.dp)
        )
        Spacer(modifier = Modifier.width(16.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge
        )
    }
}
