package tech.mmarca.openvitals.features.dashboard

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.DirectionsRun
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import tech.mmarca.openvitals.R
import tech.mmarca.openvitals.ui.components.OpenVitalsButton
import tech.mmarca.openvitals.ui.components.OpenVitalsTextButton
import tech.mmarca.openvitals.ui.components.SectionHeader
import tech.mmarca.openvitals.ui.theme.LayoutMetrics
import tech.mmarca.openvitals.ui.theme.Spacing

private val ActionIconSize = 20.dp

/** The one thing to start from here, then the heading of the grid with its edit switch. */
@Composable
internal fun DashboardQuickActions(
    isEditingDashboard: Boolean,
    onStartActivity: () -> Unit,
    onToggleDashboardEdit: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxWidth()) {
        if (!isEditingDashboard) {
            OpenVitalsButton(
                onClick = onStartActivity,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = DashboardScreenPadding)
                    .heightIn(min = LayoutMetrics.actionRowHeight),
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Outlined.DirectionsRun,
                    contentDescription = null,
                    modifier = Modifier.size(ActionIconSize),
                )
                Spacer(Modifier.width(Spacing.sm))
                Text(stringResource(R.string.dashboard_action_start_workout))
            }
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = Spacing.md, end = Spacing.xs),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SectionHeader(
                text = stringResource(R.string.detail_metrics),
                modifier = Modifier.weight(1f),
            )
            val editDescription = stringResource(
                if (isEditingDashboard) R.string.cd_finish_dashboard_editing else R.string.cd_edit_dashboard,
            )
            OpenVitalsTextButton(
                onClick = onToggleDashboardEdit,
                modifier = Modifier
                    .heightIn(min = LayoutMetrics.minTouchTarget)
                    .semantics { contentDescription = editDescription },
            ) {
                Text(
                    stringResource(
                        if (isEditingDashboard) R.string.settings_csv_import_done else R.string.action_edit,
                    ),
                )
            }
        }
    }
}

/** Opens and closes the tiles that have nothing to show for the day. */
@Composable
internal fun DashboardEmptyTilesToggle(
    expanded: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onToggle)
            .heightIn(min = LayoutMetrics.minTouchTarget)
            .padding(horizontal = DashboardScreenPadding, vertical = Spacing.sm),
        horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = stringResource(
                if (expanded) R.string.dashboard_hide_empty_metrics else R.string.dashboard_show_empty_metrics,
            ),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.weight(1f),
        )
        Icon(
            imageVector = if (expanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
        )
    }
}
