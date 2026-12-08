package com.example.ui.components

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.domain.analytics.DailyTrendPoint
import com.example.ui.theme.LocalFocusGuardColors
import com.example.ui.theme.MonoLabel
import com.example.ui.theme.MonoTitle
import java.util.Locale

object DurationFormatter {
    fun formatMinutes(millis: Long): String {
        val totalMinutes = (millis / 60_000L).coerceAtLeast(0L)
        val hours = totalMinutes / 60L
        val mins = totalMinutes % 60L
        return when {
            hours > 0L && mins > 0L -> "${hours}h ${mins}m"
            hours > 0L -> "${hours}h"
            totalMinutes == 0L && millis in 1_000L..59_999L -> "${millis / 1_000L}s"
            else -> "${mins}m"
        }
    }

    fun formatCountdown(millis: Long): String {
        val totalSec = ((millis + 999L) / 1_000L).coerceAtLeast(0L)
        val hours = totalSec / 3600L
        val mins = (totalSec % 3600L) / 60L
        val secs = totalSec % 60L
        return if (hours > 0L) {
            String.format(Locale.US, "%02d:%02d:%02d", hours, mins, secs)
        } else {
            String.format(Locale.US, "%02d:%02d", mins, secs)
        }
    }

    fun formatMinutesInt(minutes: Int): String {
        val safe = minutes.coerceAtLeast(0)
        val hours = safe / 60
        val mins = safe % 60
        return when {
            hours > 0 && mins > 0 -> "${hours}h ${mins}m"
            hours > 0 -> "${hours}h"
            else -> "${mins}m"
        }
    }
}

@Composable
fun FocusCard(
    modifier: Modifier = Modifier,
    borderColor: Color? = null,
    containerColor: Color? = null,
    content: @Composable () -> Unit
) {
    val semantic = LocalFocusGuardColors.current
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = containerColor ?: semantic.cardSurface
        ),
        border = BorderStroke(1.dp, borderColor ?: semantic.borderSubtle),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
    ) {
        content()
    }
}

@Composable
fun StatusPill(
    label: String,
    accentColor: Color,
    containerColor: Color,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(999.dp))
            .background(containerColor)
            .padding(horizontal = 10.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Box(
            modifier = Modifier
                .size(7.dp)
                .clip(CircleShape)
                .background(accentColor)
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = accentColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun SemanticProgressBar(
    progress: Float,
    modifier: Modifier = Modifier,
    height: Dp = 6.dp,
    forceColor: Color? = null
) {
    val semantic = LocalFocusGuardColors.current
    val clamped = progress.coerceIn(0f, 1f)
    val animatedProgress by animateFloatAsState(
        targetValue = clamped,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "usage_progress"
    )
    val fillColor = forceColor ?: when {
        clamped >= 1f -> semantic.red
        clamped >= 0.75f -> semantic.amber
        else -> semantic.emerald
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .clip(RoundedCornerShape(999.dp))
            .background(semantic.elevatedSurface)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth(animatedProgress)
                .height(height)
                .clip(RoundedCornerShape(999.dp))
                .background(fillColor)
        )
    }
}

@Composable
fun AppIconAvatar(
    packageName: String,
    appName: String,
    size: Dp = 40.dp,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val semantic = LocalFocusGuardColors.current
    val bitmap = remember(packageName) {
        runCatching {
            val drawable = context.packageManager.getApplicationIcon(packageName)
            drawableToBitmap(drawable)
        }.getOrNull()
    }

    if (bitmap != null) {
        Image(
            bitmap = bitmap.asImageBitmap(),
            contentDescription = "$appName icon",
            modifier = modifier
                .size(size)
                .clip(RoundedCornerShape(10.dp))
        )
    } else {
        Box(
            modifier = modifier
                .size(size)
                .clip(RoundedCornerShape(10.dp))
                .background(semantic.elevatedSurface),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = appName.firstOrNull()?.uppercase() ?: "A",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
    }
}

private fun drawableToBitmap(drawable: Drawable): Bitmap {
    if (drawable is BitmapDrawable && drawable.bitmap != null) {
        return drawable.bitmap
    }
    val width = drawable.intrinsicWidth.takeIf { it > 0 } ?: 96
    val height = drawable.intrinsicHeight.takeIf { it > 0 } ?: 96
    val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    drawable.setBounds(0, 0, canvas.width, canvas.height)
    drawable.draw(canvas)
    return bitmap
}

@Composable
fun InteractiveUsageBarChart(
    points: List<DailyTrendPoint>,
    modifier: Modifier = Modifier
) {
    val semantic = LocalFocusGuardColors.current
    if (points.isEmpty() || points.all { it.totalScreenMillis == 0L && it.shortFormMillis == 0L }) {
        Column(
            modifier = modifier
                .fillMaxWidth()
                .padding(vertical = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = "No usage recorded yet",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "Daily and weekly trends appear automatically as FocusGuard observes real screen activity.",
                style = MaterialTheme.typography.bodySmall,
                color = semantic.textSecondary
            )
        }
        return
    }

    var selectedIndex by remember(points.size) { mutableIntStateOf(points.lastIndex) }
    val selected = points.getOrNull(selectedIndex) ?: points.last()
    val maxMillis = points.maxOf { maxOf(it.totalScreenMillis, it.shortFormMillis) }.coerceAtLeast(60_000L)

    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text(
                    text = "${selected.dayLabel} · ${selected.dateKey}",
                    style = MaterialTheme.typography.labelMedium,
                    color = semantic.textSecondary
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = DurationFormatter.formatMinutes(selected.totalScreenMillis),
                    style = MonoTitle,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    text = "Short-form",
                    style = MaterialTheme.typography.labelSmall,
                    color = semantic.textSecondary
                )
                Text(
                    text = DurationFormatter.formatMinutes(selected.shortFormMillis),
                    style = MonoLabel,
                    color = if (selected.shortFormMillis > 0L) semantic.amber else semantic.textSecondary
                )
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(140.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.Bottom
        ) {
            points.forEachIndexed { index, point ->
                val isSelected = index == selectedIndex
                val totalFraction = (point.totalScreenMillis.toFloat() / maxMillis.toFloat()).coerceIn(0.04f, 1f)
                val shortFormFraction = if (point.totalScreenMillis > 0L) {
                    (point.shortFormMillis.toFloat() / maxMillis.toFloat()).coerceIn(0f, totalFraction)
                } else {
                    0f
                }

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { selectedIndex = index }
                        .padding(vertical = 4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Bottom
                ) {
                    Canvas(
                        modifier = Modifier
                            .fillMaxWidth(0.68f)
                            .weight(1f)
                    ) {
                        val barWidth = size.width
                        val totalBarHeight = if (point.totalScreenMillis == 0L) 6f else size.height * totalFraction
                        val topY = size.height - totalBarHeight
                        val primaryBarColor = if (isSelected) semantic.emerald else semantic.emerald.copy(alpha = 0.45f)

                        drawRoundRect(
                            color = primaryBarColor,
                            topLeft = Offset(0f, topY),
                            size = Size(barWidth, totalBarHeight),
                            cornerRadius = CornerRadius(10f, 10f)
                        )

                        if (shortFormFraction > 0f) {
                            val sfHeight = (size.height * shortFormFraction).coerceAtLeast(8f)
                            drawRoundRect(
                                color = if (isSelected) semantic.amber else semantic.amber.copy(alpha = 0.65f),
                                topLeft = Offset(0f, size.height - sfHeight),
                                size = Size(barWidth, sfHeight),
                                cornerRadius = CornerRadius(10f, 10f)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = point.dayLabel,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                        color = if (isSelected) MaterialTheme.colorScheme.onSurface else semantic.textSecondary,
                        maxLines = 1
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))
        Row(
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            ChartLegendItem(label = "Total screen time", color = semantic.emerald)
            ChartLegendItem(label = "Reels & Shorts", color = semantic.amber)
        }
    }
}

@Composable
private fun ChartLegendItem(label: String, color: Color) {
    val semantic = LocalFocusGuardColors.current
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(color)
        )
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = semantic.textSecondary
        )
    }
}
