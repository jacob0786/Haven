package tech.mmarca.openvitals.ui.components

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import tech.mmarca.healthcalculations.model.DatePeriod
import tech.mmarca.openvitals.R
import tech.mmarca.openvitals.core.period.TimeRange
import tech.mmarca.openvitals.core.period.WeekPeriodMode

@Composable
fun PeriodNavigator(
    selectedRange: TimeRange,
    period: DatePeriod,
    title: String? = null,
    subtitle: String? = null,
    canGoForward: Boolean,
    onPreviousPeriod: () -> Unit,
    onNextPeriod: () -> Unit,
    onOpenCalendar: () -> Unit,
    modifier: Modifier = Modifier,
    weekPeriodMode: WeekPeriodMode = WeekPeriodMode.MONDAY_TO_SUNDAY,
) {
    DateStepper(
        title = title ?: localizedPeriodTitle(selectedRange, period, weekPeriodMode = weekPeriodMode),
        subtitle = subtitle ?: localizedPeriodSubtitle(selectedRange, period),
        // A week or a custom span runs longer than one day's name.
        titleStyle = MaterialTheme.typography.titleLarge,
        previousDescription = stringResource(R.string.cd_previous_period),
        nextDescription = stringResource(R.string.cd_next_period),
        canGoForward = canGoForward,
        onPrevious = onPreviousPeriod,
        onNext = onNextPeriod,
        onOpenCalendar = onOpenCalendar,
        modifier = modifier,
    )
}
