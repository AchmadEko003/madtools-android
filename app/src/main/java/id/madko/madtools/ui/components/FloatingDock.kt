package id.madko.madtools.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.Build
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import id.madko.madtools.R
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

enum class DockTab {
    HOME,
    TOOLS,
    FILES,
    SETTINGS
}

private data class TabMeasure(val x: Float, val width: Float)

@Composable
fun FloatingDock(
    selectedTab: DockTab,
    onTabSelected: (DockTab) -> Unit,
    onFabClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val tabMeasures = remember { mutableStateMapOf<DockTab, TabMeasure>() }
    val activeMeasure = tabMeasures[selectedTab]
    val indicatorX = remember { Animatable(0f) }
    val indicatorWidth = remember { Animatable(0f) }
    var hasInitializedIndicator by remember { mutableStateOf(false) }

    LaunchedEffect(activeMeasure) {
        val measure = activeMeasure ?: return@LaunchedEffect
        val animSpec = spring<Float>(
            dampingRatio = Spring.DampingRatioLowBouncy,
            stiffness = Spring.StiffnessMediumLow
        )
        if (!hasInitializedIndicator) {
            indicatorX.snapTo(measure.x)
            indicatorWidth.snapTo(measure.width)
            hasInitializedIndicator = true
        } else {
            launch { indicatorX.animateTo(measure.x, animSpec) }
            launch { indicatorWidth.animateTo(measure.width, animSpec) }
        }
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(vertical = 12.dp),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 0.dp,
            shadowElevation = 0.dp,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.wrapContentWidth()
        ) {
            Row(
                modifier = Modifier.padding(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(contentAlignment = Alignment.CenterStart) {
                    if (activeMeasure != null) {
                        Box(
                            modifier = Modifier
                                .layout { measurable, constraints ->
                                    val w = indicatorWidth.value.roundToInt().coerceAtLeast(0)
                                    val x = indicatorX.value.roundToInt()
                                    val placeable = measurable.measure(
                                        Constraints.fixed(w, constraints.maxHeight.coerceAtMost(44.dp.roundToPx()))
                                    )
                                    layout(w, placeable.height) {
                                        placeable.placeRelative(x, 0)
                                    }
                                }
                                .height(44.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primary)
                        )
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        DockNavItem(
                            icon = if (selectedTab == DockTab.HOME) Icons.Filled.Home else Icons.Outlined.Home,
                            contentDescription = stringResource(R.string.nav_home),
                            selected = selectedTab == DockTab.HOME,
                            onMeasured = { x, w -> tabMeasures[DockTab.HOME] = TabMeasure(x, w) },
                            onClick = { onTabSelected(DockTab.HOME) }
                        )
                        DockNavItem(
                            icon = if (selectedTab == DockTab.TOOLS) Icons.Filled.Build else Icons.Outlined.Build,
                            contentDescription = stringResource(R.string.nav_tools),
                            selected = selectedTab == DockTab.TOOLS,
                            onMeasured = { x, w -> tabMeasures[DockTab.TOOLS] = TabMeasure(x, w) },
                            onClick = { onTabSelected(DockTab.TOOLS) }
                        )

                        Box(
                            modifier = Modifier
                                .padding(horizontal = 2.dp)
                                .size(44.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.onBackground)
                                .clickable(onClick = onFabClick),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Add,
                                contentDescription = stringResource(R.string.action_pick_file),
                                tint = MaterialTheme.colorScheme.surface,
                                modifier = Modifier.size(21.dp)
                            )
                        }

                        DockNavItem(
                            icon = if (selectedTab == DockTab.FILES) Icons.Filled.Folder else Icons.Outlined.Folder,
                            contentDescription = stringResource(R.string.nav_files),
                            selected = selectedTab == DockTab.FILES,
                            onMeasured = { x, w -> tabMeasures[DockTab.FILES] = TabMeasure(x, w) },
                            onClick = { onTabSelected(DockTab.FILES) }
                        )
                        DockNavItem(
                            icon = if (selectedTab == DockTab.SETTINGS) Icons.Filled.Settings else Icons.Outlined.Settings,
                            contentDescription = stringResource(R.string.nav_settings),
                            selected = selectedTab == DockTab.SETTINGS,
                            onMeasured = { x, w -> tabMeasures[DockTab.SETTINGS] = TabMeasure(x, w) },
                            onClick = { onTabSelected(DockTab.SETTINGS) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DockNavItem(
    icon: ImageVector,
    contentDescription: String,
    selected: Boolean,
    onMeasured: (x: Float, width: Float) -> Unit,
    onClick: () -> Unit
) {
    val tint by animateColorAsState(
        targetValue = if (selected) MaterialTheme.colorScheme.onPrimary
        else MaterialTheme.colorScheme.onSurfaceVariant,
        label = "dockItemTint"
    )
    val interactionSource = remember { MutableInteractionSource() }

    Box(
        modifier = Modifier
            .size(width = 48.dp, height = 44.dp)
            .clip(CircleShape)
            .onGloballyPositioned { coords ->
                onMeasured(coords.positionInParent().x, coords.size.width.toFloat())
            }
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = tint,
            modifier = Modifier.size(21.dp)
        )
    }
}
