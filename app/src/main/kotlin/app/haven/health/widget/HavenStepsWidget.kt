package app.haven.health.widget

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.action.clickable
import androidx.glance.appwidget.AppWidgetId
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.state.updateAppWidgetState
import androidx.glance.background
import androidx.glance.currentState
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.state.GlanceStateDefinition
import androidx.glance.state.PreferencesGlanceStateDefinition
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextAlign
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import java.text.NumberFormat
import java.time.LocalDate
import java.time.format.TextStyle as DayStyle
import java.util.Locale
import tech.mmarca.healthcalculations.insights.MetricDailyGoalKey
import tech.mmarca.openvitals.data.repository.PreferencesRepository
import tech.mmarca.openvitals.data.repository.contract.ActivityRepository
import tech.mmarca.openvitals.features.homewidgets.UpdatingHomeWidgetReceiver
import tech.mmarca.openvitals.features.homewidgets.homeMetricWidgetRoute
import tech.mmarca.openvitals.features.homewidgets.openMetricIntent
import tech.mmarca.openvitals.features.dashboard.DashboardWidgetId

/**
 * Haven's steps widget: today's steps against your daily goal, and the last seven days,
 * in the spirit of Samsung Health's steps widget. Its layout follows the size the launcher
 * gives it (Niagara included): a ring alone when tiny, ring and numbers when short, ring
 * beside a week of bars when there is room.
 */
class HavenStepsWidget : GlanceAppWidget() {
    // Exact: one layout for the size actually placed, so only one ring image is ever sent.
    override val sizeMode: SizeMode = SizeMode.Exact
    override val stateDefinition: GlanceStateDefinition<Preferences> = PreferencesGlanceStateDefinition

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        provideContent { StepsContent(StepsSnapshot.from(currentState())) }
    }
}

class HavenStepsWidgetReceiver : UpdatingHomeWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = HavenStepsWidget()
}

@EntryPoint
@InstallIn(SingletonComponent::class)
interface HavenStepsWidgetEntryPoint {
    fun activityRepository(): ActivityRepository
    fun preferencesRepository(): PreferencesRepository
}

/** What the widget shows, kept in its Glance state between refreshes. */
data class StepsSnapshot(
    val day: LocalDate,
    val today: Long,
    val goal: Int,
    /** Oldest first, the last entry is [day]; null for a day with nothing recorded. */
    val week: List<Long?>,
) {
    companion object {
        private val DAY = stringPreferencesKey("haven_steps_day")
        private val TODAY = longPreferencesKey("haven_steps_today")
        private val GOAL = intPreferencesKey("haven_steps_goal")
        private val WEEK = stringPreferencesKey("haven_steps_week")

        fun from(p: Preferences): StepsSnapshot? {
            val day = p[DAY]?.let { runCatching { LocalDate.parse(it) }.getOrNull() } ?: return null
            val week = p[WEEK].orEmpty().split(',').map { it.toLongOrNull()?.takeIf { v -> v >= 0 } }
            val snap = StepsSnapshot(day, p[TODAY] ?: 0, p[GOAL] ?: 8000, week)
            // A snapshot from an earlier day rolls forward until the next read replaces it.
            val now = LocalDate.now()
            if (day == now || day.isAfter(now)) return snap
            val shift = java.time.temporal.ChronoUnit.DAYS.between(day, now).toInt().coerceAtMost(7)
            return snap.copy(day = now, today = 0, week = (week.drop(shift) + List(shift) { null }).takeLast(7))
        }

        fun write(p: androidx.datastore.preferences.core.MutablePreferences, s: StepsSnapshot) {
            p[DAY] = s.day.toString()
            p[TODAY] = s.today
            p[GOAL] = s.goal
            p[WEEK] = s.week.joinToString(",") { it?.toString() ?: "-1" }
        }
    }
}

/** Reads the last seven days from Health Connect and redraws one placed widget. */
suspend fun refreshHavenStepsWidget(context: Context, appWidgetId: Int) {
    val entry = EntryPointAccessors.fromApplication(context.applicationContext, HavenStepsWidgetEntryPoint::class.java)
    val today = LocalDate.now()
    val days = entry.activityRepository().loadDailySteps(today.minusDays(6), today, includeWheelchairPushes = false)
    if (days.isEmpty()) return // no permission or no read: keep the last picture rather than drawing zeros
    val byDay = days.associate { it.date to it.steps }
    val week = (6 downTo 0).map { byDay[today.minusDays(it.toLong())] }
    val snapshot = StepsSnapshot(
        day = today,
        today = byDay[today] ?: 0,
        goal = entry.preferencesRepository().dailyGoalFor(MetricDailyGoalKey.STEPS).toInt(),
        week = week,
    )
    val glanceId = AppWidgetId(appWidgetId)
    updateAppWidgetState(context, glanceId) { prefs -> StepsSnapshot.write(prefs, snapshot) }
    HavenStepsWidget().update(context, glanceId)
}

// ---------------------------------------------------------------- look

private val Background = Color(0xFF101820)
private val PrimaryText = Color(0xFFF7FAFC)
private val MutedText = Color(0xFFA9BBC1)
private val Accent = Color(0xFF3CC2B0)       // Haven teal
private val GoalMet = Color(0xFF5CCB8A)      // the day's goal reached
private val BarIdle = Color(0xFF2B4148)      // past days under goal
private val Track = Color(0xFF22323A)

private fun fmt(n: Long): String = NumberFormat.getIntegerInstance().format(n)

@Composable
private fun StepsContent(s: StepsSnapshot?) {
    val context = LocalContext.current
    val size = LocalSize.current
    val open = actionStartActivity(openMetricIntent(context, homeMetricWidgetRoute(DashboardWidgetId.STEPS, LocalDate.now())))
    val root = GlanceModifier.fillMaxSize().background(ColorProvider(Background)).cornerRadius(20.dp).clickable(open)

    if (s == null) {
        Box(root.padding(12.dp), contentAlignment = Alignment.Center) {
            Text(
                "Open Haven to load your steps",
                style = TextStyle(color = ColorProvider(MutedText), fontSize = 13.sp, textAlign = TextAlign.Center),
            )
        }
        return
    }
    val progress = if (s.goal > 0) s.today.toFloat() / s.goal else 0f
    val ringColor = if (progress >= 1f) GoalMet else Accent
    val w = size.width.value
    val h = size.height.value

    when {
        // Tiny (1x1, or a sliver): the ring with the count inside.
        w < 130 || h < 64 -> Box(root.padding(6.dp), contentAlignment = Alignment.Center) {
            val d = (minOf(w, h) - 12).coerceIn(36f, 120f)
            Ring(context, d.dp, progress, ringColor)
            Text(
                compact(s.today),
                style = TextStyle(color = ColorProvider(PrimaryText), fontSize = (d / 4.2f).coerceIn(10f, 22f).sp, fontWeight = FontWeight.Bold),
            )
        }

        // Short: ring, numbers, and a mini week when wide enough.
        h < 120 -> Row(root.padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            val d = (h - 24).coerceIn(40f, 72f)
            Box(contentAlignment = Alignment.Center) {
                Ring(context, d.dp, progress, ringColor)
                Text("${(progress * 100).toInt().coerceAtMost(999)}%", style = TextStyle(color = ColorProvider(MutedText), fontSize = 11.sp))
            }
            Spacer(GlanceModifier.width(12.dp))
            Column(GlanceModifier.defaultWeight()) {
                Text("Steps", style = TextStyle(color = ColorProvider(MutedText), fontSize = 12.sp))
                Text(fmt(s.today), maxLines = 1, style = TextStyle(color = ColorProvider(PrimaryText), fontSize = 26.sp, fontWeight = FontWeight.Bold))
                Text("of ${fmt(s.goal.toLong())}", maxLines = 1, style = TextStyle(color = ColorProvider(MutedText), fontSize = 12.sp))
            }
            if (w >= 270) {
                Spacer(GlanceModifier.width(10.dp))
                WeekBars(s, widthDp = (w * 0.45f).coerceAtMost(200f), barAreaDp = (h - 40).coerceAtLeast(28f), labels = true)
            }
        }

        // Tall and wide: Samsung-style, ring beside the week.
        w >= 250 -> Column(root.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = GlanceModifier.fillMaxWidth()) {
                Text("Steps", modifier = GlanceModifier.defaultWeight(), style = TextStyle(color = ColorProvider(MutedText), fontSize = 13.sp, fontWeight = FontWeight.Medium))
                Text("Avg ${fmt(average(s.week))}", style = TextStyle(color = ColorProvider(MutedText), fontSize = 12.sp))
            }
            Spacer(GlanceModifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically, modifier = GlanceModifier.fillMaxWidth().defaultWeight()) {
                val d = (h - 64).coerceIn(64f, 132f)
                Box(contentAlignment = Alignment.Center) {
                    Ring(context, d.dp, progress, ringColor)
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(fmt(s.today), maxLines = 1, style = TextStyle(color = ColorProvider(PrimaryText), fontSize = (d / 5.2f).coerceIn(14f, 26f).sp, fontWeight = FontWeight.Bold))
                        Text("/${fmt(s.goal.toLong())}", maxLines = 1, style = TextStyle(color = ColorProvider(MutedText), fontSize = 11.sp))
                    }
                }
                Spacer(GlanceModifier.width(14.dp))
                WeekBars(s, widthDp = w - d - 14 - 28, barAreaDp = (h - 88).coerceAtLeast(40f), labels = true)
            }
        }

        // Tall and narrow: numbers on top, week below.
        else -> Column(root.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = GlanceModifier.fillMaxWidth()) {
                Column(GlanceModifier.defaultWeight()) {
                    Text(fmt(s.today), maxLines = 1, style = TextStyle(color = ColorProvider(PrimaryText), fontSize = 22.sp, fontWeight = FontWeight.Bold))
                    Text("of ${fmt(s.goal.toLong())} steps", maxLines = 1, style = TextStyle(color = ColorProvider(MutedText), fontSize = 11.sp))
                }
                Ring(context, 36.dp, progress, ringColor)
            }
            Spacer(GlanceModifier.height(8.dp))
            WeekBars(s, widthDp = w - 24, barAreaDp = (h - 96).coerceAtLeast(30f), labels = true)
        }
    }
}

/** Seven bars, today on the right, a faint line at the goal. Native views: sharp at any size. */
@Composable
private fun WeekBars(s: StepsSnapshot, widthDp: Float, barAreaDp: Float, labels: Boolean) {
    val values = s.week.takeLast(7).let { List(7 - it.size) { null } + it }
    val top = maxOf(values.maxOf { it ?: 0L }, s.goal.toLong(), 1L) * 1.08f
    val slot = widthDp / 7f
    val barW = (slot * 0.5f).coerceIn(4f, 18f)
    val goalY = barAreaDp * (s.goal / top)
    Column(GlanceModifier.width(widthDp.dp)) {
        Box(GlanceModifier.width(widthDp.dp).height(barAreaDp.dp)) {
            // Goal line, behind the bars.
            Column(GlanceModifier.fillMaxSize()) {
                Spacer(GlanceModifier.height((barAreaDp - goalY).coerceAtLeast(0f).dp))
                Box(GlanceModifier.fillMaxWidth().height(1.dp).background(ColorProvider(MutedText.copy(alpha = 0.35f)))) {}
            }
            Row(GlanceModifier.fillMaxSize(), verticalAlignment = Alignment.Bottom) {
                values.forEachIndexed { i, v ->
                    val isToday = i == 6
                    val met = v != null && v >= s.goal
                    val color = when {
                        isToday && met -> GoalMet
                        isToday -> Accent
                        met -> GoalMet.copy(alpha = 0.75f)
                        else -> BarIdle
                    }
                    val barH = if (v == null || v <= 0) 2f else (barAreaDp * (v / top)).coerceAtLeast(3f)
                    Box(GlanceModifier.width(slot.dp).height(barAreaDp.dp), contentAlignment = Alignment.BottomCenter) {
                        Box(GlanceModifier.width(barW.dp).height(barH.dp).background(ColorProvider(color)).cornerRadius((barW / 2).coerceAtMost(4f).dp)) {}
                    }
                }
            }
        }
        if (labels) {
            Spacer(GlanceModifier.height(3.dp))
            Row(GlanceModifier.width(widthDp.dp)) {
                for (i in 0 until 7) {
                    val d = s.day.minusDays((6 - i).toLong())
                    Text(
                        d.dayOfWeek.getDisplayName(DayStyle.NARROW, Locale.getDefault()),
                        modifier = GlanceModifier.width(slot.dp),
                        style = TextStyle(
                            color = ColorProvider(if (i == 6) PrimaryText else MutedText),
                            fontSize = 10.sp,
                            fontWeight = if (i == 6) FontWeight.Bold else FontWeight.Normal,
                            textAlign = TextAlign.Center,
                        ),
                    )
                }
            }
        }
    }
}

/** The progress ring: one small image (2x scale at most), so the update stays well under Android's limit. */
@Composable
private fun Ring(context: Context, size: Dp, progress: Float, color: Color) {
    val scale = minOf(context.resources.displayMetrics.density, 2f)
    val px = (size.value * scale).toInt().coerceAtLeast(16)
    val bmp = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888)
    val c = Canvas(bmp)
    val stroke = px * 0.11f
    val r = RectF(stroke / 2, stroke / 2, px - stroke / 2, px - stroke / 2)
    val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = stroke; strokeCap = Paint.Cap.ROUND }
    p.color = Track.toArgb()
    c.drawArc(r, 0f, 360f, false, p)
    p.color = color.toArgb()
    val sweep = (progress.coerceIn(0f, 1f) * 360f)
    if (sweep > 0f) c.drawArc(r, -90f, sweep.coerceAtLeast(4f), false, p)
    Image(ImageProvider(bmp), contentDescription = "${(progress * 100).toInt()} percent of step goal", modifier = GlanceModifier.size(size))
}

private fun average(week: List<Long?>): Long {
    val v = week.filterNotNull().filter { it > 0 }
    return if (v.isEmpty()) 0 else v.sum() / v.size
}

private fun compact(n: Long): String = when {
    n >= 100_000 -> "${n / 1000}k"
    n >= 10_000 -> String.format(Locale.getDefault(), "%.1fk", n / 1000.0)
    else -> fmt(n)
}
