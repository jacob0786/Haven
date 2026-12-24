package tech.mmarca.openvitals.features.health

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import tech.mmarca.openvitals.ui.components.OpenVitalsListGroup
import tech.mmarca.openvitals.ui.components.OpenVitalsListRow
import tech.mmarca.openvitals.ui.components.SectionHeader
import tech.mmarca.openvitals.ui.theme.LayoutMetrics
import tech.mmarca.openvitals.ui.theme.Spacing

private val HealthMaxContentWidth = 720.dp

/** Every metric by category: the way to a metric the summary does not show. */
@Composable
internal fun HealthScreen(onOpen: (HealthDestination) -> Unit) {
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            modifier = Modifier
                .widthIn(max = HealthMaxContentWidth)
                .fillMaxSize(),
            contentPadding = PaddingValues(bottom = Spacing.xxl),
        ) {
            HealthDirectory.forEach { (category, entries) ->
                item(key = category.name) {
                    val headingRes = category.titleRes
                    if (headingRes != null) SectionHeader(stringResource(headingRes))
                    OpenVitalsListGroup(
                        items = entries,
                        modifier = Modifier.padding(
                            start = LayoutMetrics.screenGutter,
                            end = LayoutMetrics.screenGutter,
                            top = if (headingRes == null) Spacing.lg else Spacing.xs,
                            bottom = Spacing.sm,
                        ),
                    ) { entry ->
                        OpenVitalsListRow(
                            title = stringResource(entry.titleRes),
                            icon = entry.icon,
                            iconTint = entry.accentColor ?: MaterialTheme.colorScheme.primary,
                            onClick = { onOpen(entry.destination) },
                        )
                    }
                }
            }
        }
    }
}
