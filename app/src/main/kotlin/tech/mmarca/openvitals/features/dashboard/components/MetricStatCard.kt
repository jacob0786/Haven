package tech.mmarca.openvitals.features.dashboard.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import tech.mmarca.openvitals.core.presentation.DisplayValue
import tech.mmarca.openvitals.ui.components.AutoResizeText
import tech.mmarca.openvitals.ui.components.OpenVitalsCard
import tech.mmarca.openvitals.ui.theme.LayoutMetrics
import tech.mmarca.openvitals.ui.theme.Spacing
import tech.mmarca.openvitals.ui.theme.accentSurfaceContainerColor

private val MetricStatIconSize = 18.dp
private val MetricStatProgressHeight = 4.dp

/** The unit against its number: small enough that the number is what reads across the grid. */
private val MetricStatUnitScale = 0.64.em

/** While editing, a tile keeps its top corner clear for the remove badge. */
internal val LocalDashboardTileEditing = compositionLocalOf { false }

/** One metric for the day: its name, its number, and how far along it is. */
@Composable
internal fun MetricStatCard(
    title: String,
    value: DisplayValue,
    icon: ImageVector,
    accentColor: Color,
    modifier: Modifier = Modifier,
    message: String? = null,
    subtitle: String? = null,
    subtitleColor: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    progressFraction: Float? = null,
    /** Optional action pinned to the tile's trailing edge (the watch's sync). */
    trailing: (@Composable () -> Unit)? = null,
    onClick: (() -> Unit)? = null,
) {
    OpenVitalsCard(
        modifier = modifier.fillMaxWidth(),
        onClick = onClick,
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            Row(
                // fillMaxSize: a wrap-height Row in a fixed-height Box pins to the top.
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = LayoutMetrics.metricTilePadding, vertical = Spacing.sm),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.Center,
                ) {
                    Row(
                        modifier = Modifier.padding(
                            end = if (LocalDashboardTileEditing.current) MetricStatIconSize else 0.dp,
                        ),
                        horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            tint = accentColor,
                            modifier = Modifier.size(MetricStatIconSize),
                        )
                        AutoResizeText(
                            text = title,
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                        )
                    }
                    if (message == null) {
                        AutoResizeText(
                            text = valueWithUnit(value),
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                        )
                    } else {
                        AutoResizeText(
                            text = message,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                        )
                    }
                    if (message == null && subtitle != null) {
                        AutoResizeText(
                            text = subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = subtitleColor,
                            maxLines = 1,
                        )
                    }
                }
                trailing?.invoke()
            }
            if (progressFraction != null) {
                MetricStatProgress(
                    fraction = progressFraction,
                    accentColor = accentColor,
                    modifier = Modifier.align(Alignment.BottomStart),
                )
            }
        }
    }
}

/** The goal line along the tile's foot: the part still to go shows as the empty track. */
@Composable
private fun MetricStatProgress(fraction: Float, accentColor: Color, modifier: Modifier = Modifier) {
    val trackColor = accentSurfaceContainerColor(
        accentColor = accentColor,
        amoledAlpha = 0.2f,
        fallback = MaterialTheme.colorScheme.surfaceContainerHighest,
    )
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(MetricStatProgressHeight)
            .background(trackColor),
    ) {
        Box(
            modifier = Modifier
                .fillMaxHeight()
                .fillMaxWidth(fraction.coerceIn(0f, 1f))
                .background(accentColor),
        )
    }
}

@Composable
private fun valueWithUnit(value: DisplayValue): AnnotatedString {
    val unitStyle = SpanStyle(
        fontSize = MetricStatUnitScale,
        fontWeight = FontWeight.Medium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    return buildAnnotatedString {
        append(value.value)
        if (value.unit.isNotBlank()) {
            append(" ")
            withStyle(unitStyle) { append(value.unit) }
        }
    }
}
