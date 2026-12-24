package tech.mmarca.openvitals.features.dashboard.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.Hyphens
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import tech.mmarca.openvitals.core.presentation.DisplayValue
import tech.mmarca.openvitals.features.dashboard.DashboardWidgetProgress
import tech.mmarca.openvitals.ui.components.AutoResizeText
import tech.mmarca.openvitals.ui.components.ChartReveal
import tech.mmarca.openvitals.ui.components.OpenVitalsCard
import tech.mmarca.openvitals.ui.theme.Spacing
import tech.mmarca.openvitals.ui.theme.accentSurfaceContainerColor

private val SummaryCardPadding = 12.dp
private val SummaryIconSize = 24.dp
private val SummaryArcStartAngle = 130f
private val SummaryArcSweepAngle = 280f

private const val SummaryCaptionBelowFontScale = 1.3f

/** Two lines of title and two of subtitle, at the line heights of their styles. */
private val SummaryCaptionTextHeight = 72.sp

@Composable
internal fun DashboardSummaryCard(
    title: String,
    value: DisplayValue,
    icon: ImageVector,
    accentColor: Color,
    progress: DashboardWidgetProgress,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
) {
    val progressTrackColor = accentSurfaceContainerColor(
        accentColor = accentColor,
        amoledAlpha = 0.2f,
        fallback = MaterialTheme.colorScheme.surfaceContainerHighest,
    )
    val subtitle = summarySubtitle(value = value, progress = progress)

    OpenVitalsCard(
        modifier = modifier.fillMaxSize(),
        onClick = onClick,
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
        // Rounder than the tiles below: the rings are the page's two headline figures.
        shape = MaterialTheme.shapes.large,
    ) {
        val captionBelow = summaryCaptionSitsBelow()
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(SummaryCardPadding),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentAlignment = Alignment.Center,
            ) {
                val ringSize = minOf(maxWidth, maxHeight)
                val strokeWidth = summaryRingStroke(ringSize)

                Box(
                    modifier = Modifier.size(ringSize),
                    contentAlignment = Alignment.Center,
                ) {
                    // The arc sweeps round to its value: on a goal ring that is the point.
                    ChartReveal { revealProgress ->
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            val strokePx = strokeWidth.toPx()
                            val diameter = size.minDimension - strokePx
                            val topLeft = Offset(
                                x = (size.width - diameter) / 2f,
                                y = (size.height - diameter) / 2f,
                            )
                            val arcSize = Size(diameter, diameter)
                            drawArc(
                                color = progressTrackColor,
                                startAngle = SummaryArcStartAngle,
                                sweepAngle = SummaryArcSweepAngle,
                                useCenter = false,
                                topLeft = topLeft,
                                size = arcSize,
                                style = Stroke(width = strokePx, cap = StrokeCap.Round),
                            )
                            drawArc(
                                color = accentColor,
                                sweepAngle = SummaryArcSweepAngle *
                                    progress.fraction.coerceIn(0f, 1f) * revealProgress,
                                startAngle = SummaryArcStartAngle,
                                useCenter = false,
                                topLeft = topLeft,
                                size = arcSize,
                                style = Stroke(width = strokePx, cap = StrokeCap.Round),
                            )
                        }
                    }
                    // The gauge opens at the bottom, which is where the metric's own mark sits.
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = accentColor,
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(bottom = Spacing.xs)
                            .size(SummaryIconSize),
                    )
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(strokeWidth + Spacing.sm),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        if (!captionBelow) SummaryTitle(title)
                        AutoResizeText(
                            text = value.value,
                            style = MaterialTheme.typography.headlineMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                        )
                        if (!captionBelow) SummarySubtitle(subtitle)
                    }
                }
            }
            if (captionBelow) {
                SummaryTitle(title, maxLines = 2)
                SummarySubtitle(subtitle)
            }
        }
    }
}

@Composable
private fun SummaryTitle(title: String, maxLines: Int = 1) {
    AutoResizeText(
        text = title,
        // Below the ring a long compound may take two lines; it breaks at a syllable.
        style = MaterialTheme.typography.labelLarge.copy(
            hyphens = Hyphens.Auto,
            lineBreak = LineBreak.Paragraph,
        ),
        textAlign = TextAlign.Center,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = maxLines,
    )
}

@Composable
private fun SummarySubtitle(subtitle: String) {
    if (subtitle.isBlank()) return
    AutoResizeText(
        text = subtitle,
        style = MaterialTheme.typography.labelMedium,
        textAlign = TextAlign.Center,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 2,
    )
}

/** Large text does not fit inside the ring, so there the ring keeps only its number. */
@Composable
private fun summaryCaptionSitsBelow(): Boolean =
    LocalDensity.current.fontScale > SummaryCaptionBelowFontScale

/** What a summary card needs on top of its square for a caption under the ring. */
@Composable
internal fun dashboardSummaryCaptionHeight(): Dp =
    if (summaryCaptionSitsBelow()) {
        with(LocalDensity.current) { SummaryCaptionTextHeight.toDp() }
    } else {
        0.dp
    }

private fun summarySubtitle(
    value: DisplayValue,
    progress: DashboardWidgetProgress,
): String = when {
    value.unit.isNotBlank() && progress.label.isNotBlank() -> "${value.unit} ${progress.label}"
    value.unit.isNotBlank() -> value.unit
    else -> progress.label
}

private fun summaryRingStroke(ringSize: Dp): Dp =
    (ringSize * 0.09f).coerceIn(5.dp, 10.dp)
