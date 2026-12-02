package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.LocalAeroPalette

/**
 * Full-bleed atmospheric aurora background with gently breathing translucent orbs
 * that give frosted glass cards real depth in both Dark & Light modes.
 */
@Composable
fun LiquidGlassBackground(
  boostActive: Boolean,
  modifier: Modifier = Modifier,
  content: @Composable BoxScope.() -> Unit,
) {
  val palette = LocalAeroPalette.current
  val infiniteTransition = rememberInfiniteTransition(label = "aurora")
  val drift by
    infiniteTransition.animateFloat(
      initialValue = 0f,
      targetValue = 1f,
      animationSpec =
        infiniteRepeatable(
          animation = tween(durationMillis = 9000, easing = FastOutSlowInEasing),
          repeatMode = RepeatMode.Reverse,
        ),
      label = "orb_drift",
    )

  val orb1Color by
    animateColorAsState(
      targetValue = if (boostActive) palette.accentGreen else palette.orbPrimary,
      animationSpec = tween(700),
      label = "orb1",
    )
  val orb2Color by
    animateColorAsState(
      targetValue = if (boostActive) palette.accentCyan else palette.orbSecondary,
      animationSpec = tween(700),
      label = "orb2",
    )

  Box(
    modifier =
      modifier
        .fillMaxSize()
        .background(
          Brush.verticalGradient(
            colors = listOf(palette.bgTop, palette.bgMid, palette.bgBottom)
          )
        )
  ) {
    Canvas(modifier = Modifier.fillMaxSize()) {
      val w = size.width
      val h = size.height

      drawCircle(
        brush =
          Brush.radialGradient(
            colors =
              listOf(
                orb1Color.copy(alpha = if (palette.isDark) 0.28f else 0.24f),
                Color.Transparent,
              ),
            center = Offset(w * (0.18f + drift * 0.14f), h * (0.14f + drift * 0.05f)),
            radius = w * 0.72f,
          ),
        center = Offset(w * (0.18f + drift * 0.14f), h * (0.14f + drift * 0.05f)),
        radius = w * 0.72f,
      )

      drawCircle(
        brush =
          Brush.radialGradient(
            colors =
              listOf(
                orb2Color.copy(alpha = if (palette.isDark) 0.24f else 0.20f),
                Color.Transparent,
              ),
            center = Offset(w * (0.86f - drift * 0.16f), h * (0.36f - drift * 0.06f)),
            radius = w * 0.68f,
          ),
        center = Offset(w * (0.86f - drift * 0.16f), h * (0.36f - drift * 0.06f)),
        radius = w * 0.68f,
      )

      drawCircle(
        brush =
          Brush.radialGradient(
            colors =
              listOf(
                palette.orbTertiary.copy(alpha = if (palette.isDark) 0.18f else 0.14f),
                Color.Transparent,
              ),
            center = Offset(w * (0.42f + drift * 0.12f), h * 0.85f),
            radius = w * 0.70f,
          ),
        center = Offset(w * (0.42f + drift * 0.12f), h * 0.85f),
        radius = w * 0.70f,
      )
    }

    content()
  }
}

/**
 * iOS-inspired frosted glass surface with diagonal specular rim border and subtle inner highlight.
 */
@Composable
fun GlassCard(
  modifier: Modifier = Modifier,
  cornerRadius: Dp = 24.dp,
  elevated: Boolean = false,
  accentGlow: Color? = null,
  contentPadding: PaddingValues = PaddingValues(18.dp),
  onClick: (() -> Unit)? = null,
  content: @Composable BoxScope.() -> Unit,
) {
  val palette = LocalAeroPalette.current
  val shape = RoundedCornerShape(cornerRadius)
  val fill = if (elevated) palette.glassFillElevated else palette.glassFill

  val borderBrush =
    Brush.linearGradient(
      colors =
        listOf(
          accentGlow?.copy(alpha = 0.55f) ?: palette.glassBorderTop,
          palette.glassBorderBottom,
          accentGlow?.copy(alpha = 0.22f) ?: palette.glassBorderTop.copy(alpha = 0.25f),
        )
    )

  val innerSheen =
    Brush.verticalGradient(
      colors =
        listOf(
          Color.White.copy(alpha = if (palette.isDark) 0.08f else 0.35f),
          Color.Transparent,
        )
    )

  val clickModifier =
    if (onClick != null) {
      Modifier.clickable(onClick = onClick)
    } else {
      Modifier
    }

  Box(
    modifier =
      modifier
        .clip(shape)
        .background(fill, shape)
        .background(innerSheen, shape)
        .border(width = 1.dp, brush = borderBrush, shape = shape)
        .then(clickModifier)
        .padding(contentPadding),
    content = content,
  )
}

@Composable
fun GlassPill(
  text: String,
  color: Color,
  modifier: Modifier = Modifier,
  leadingIcon: ImageVector? = null,
) {
  val palette = LocalAeroPalette.current
  Row(
    modifier =
      modifier
        .clip(CircleShape)
        .background(color.copy(alpha = if (palette.isDark) 0.18f else 0.13f))
        .border(0.8.dp, color.copy(alpha = 0.45f), CircleShape)
        .padding(horizontal = 10.dp, vertical = 5.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(5.dp),
  ) {
    if (leadingIcon != null) {
      Icon(
        imageVector = leadingIcon,
        contentDescription = null,
        tint = color,
        modifier = Modifier.size(13.dp),
      )
    }
    Text(
      text = text,
      style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
      color = color,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
    )
  }
}

@Composable
fun AeroTopHeader(
  title: String,
  subtitle: String,
  isDarkMode: Boolean,
  isBoostActive: Boolean,
  onToggleDarkMode: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val palette = LocalAeroPalette.current
  Row(
    modifier = modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 10.dp),
    horizontalArrangement = Arrangement.SpaceBetween,
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Column(modifier = Modifier.weight(1f)) {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        Text(
          text = title,
          style = MaterialTheme.typography.headlineMedium,
          color = palette.textPrimary,
        )
        GlassPill(
          text = if (isBoostActive) "BOOST ON" else "STANDBY",
          color = if (isBoostActive) palette.accentGreen else palette.textSecondary,
        )
      }
      Spacer(Modifier.height(2.dp))
      Text(
        text = subtitle,
        style = MaterialTheme.typography.bodyMedium,
        color = palette.textSecondary,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    }

    Spacer(Modifier.width(12.dp))

    Box(
      modifier =
        Modifier
          .size(48.dp)
          .clip(CircleShape)
          .background(palette.glassFillElevated)
          .border(1.dp, palette.glassBorderTop, CircleShape),
      contentAlignment = Alignment.Center,
    ) {
      IconButton(
        onClick = onToggleDarkMode,
        modifier = Modifier.size(48.dp).testTag("dark_mode_toggle"),
      ) {
        Icon(
          imageVector = if (isDarkMode) Icons.Rounded.LightMode else Icons.Rounded.DarkMode,
          contentDescription = if (isDarkMode) "Switch to Light Mode" else "Switch to Dark Mode",
          tint = if (isDarkMode) palette.accentAmber else palette.accentBlue,
        )
      }
    }
  }
}

data class GlassNavItem(
  val route: String,
  val label: String,
  val icon: ImageVector,
  val testTag: String,
)

@Composable
fun FloatingGlassNavBar(
  items: List<GlassNavItem>,
  currentRoute: String,
  onSelect: (String) -> Unit,
  modifier: Modifier = Modifier,
) {
  val palette = LocalAeroPalette.current
  Box(
    modifier =
      modifier
        .fillMaxWidth()
        .windowInsetsPadding(WindowInsets.navigationBars)
        .padding(horizontal = 16.dp, vertical = 10.dp),
    contentAlignment = Alignment.Center,
  ) {
    Row(
      modifier =
        Modifier
          .fillMaxWidth()
          .clip(RoundedCornerShape(30.dp))
          .background(
            if (palette.isDark) Color(0xD9101930) else Color(0xEBFFFFFF)
          )
          .border(
            width = 1.dp,
            brush =
              Brush.linearGradient(
                listOf(palette.glassBorderTop, palette.glassBorderBottom)
              ),
            shape = RoundedCornerShape(30.dp),
          )
          .padding(horizontal = 8.dp, vertical = 6.dp),
      horizontalArrangement = Arrangement.SpaceEvenly,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      items.forEach { item ->
        val selected = currentRoute == item.route
        val scale by
          animateFloatAsState(
            targetValue = if (selected) 1.04f else 1f,
            animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy),
            label = "nav_scale",
          )
        val pillAlpha by
          animateFloatAsState(
            targetValue = if (selected) 1f else 0f,
            animationSpec = tween(220),
            label = "nav_alpha",
          )

        Column(
          modifier =
            Modifier
              .weight(1f)
              .scale(scale)
              .clip(RoundedCornerShape(22.dp))
              .background(
                palette.accentCyan.copy(
                  alpha = pillAlpha * (if (palette.isDark) 0.18f else 0.14f)
                )
              )
              .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = { onSelect(item.route) },
              )
              .padding(vertical = 8.dp)
              .testTag(item.testTag),
          horizontalAlignment = Alignment.CenterHorizontally,
        ) {
          Icon(
            imageVector = item.icon,
            contentDescription = item.label,
            tint = if (selected) palette.accentCyan else palette.textSecondary,
            modifier = Modifier.size(22.dp),
          )
          Spacer(Modifier.height(3.dp))
          Text(
            text = item.label,
            style =
              MaterialTheme.typography.labelSmall.copy(
                fontFamily = MaterialTheme.typography.labelLarge.fontFamily,
                fontSize = 10.5.sp,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
              ),
            color = if (selected) palette.accentCyan else palette.textSecondary,
            maxLines = 1,
          )
        }
      }
    }
  }
}

/**
 * Smooth glowing sparkline chart drawn on Compose Canvas for live ping or packet throughput.
 */
@Composable
fun GlassSparklineChart(
  values: List<Float>,
  lineColor: Color,
  modifier: Modifier = Modifier,
  unitSuffix: String = "ms",
) {
  val palette = LocalAeroPalette.current
  if (values.size < 2) {
    Box(modifier = modifier, contentAlignment = Alignment.Center) {
      Text(
        text = "Collecting live samples...",
        style = MaterialTheme.typography.labelSmall,
        color = palette.textSecondary,
      )
    }
    return
  }

  val minVal = (values.minOrNull() ?: 0f) * 0.85f
  val maxVal = ((values.maxOrNull() ?: 10f) * 1.15f).coerceAtLeast(minVal + 5f)

  Column(modifier = modifier) {
    Canvas(modifier = Modifier.fillMaxWidth().weight(1f)) {
      val w = size.width
      val h = size.height
      val stepX = w / (values.size - 1).coerceAtLeast(1)

      val strokePath = Path()
      val fillPath = Path()

      values.forEachIndexed { idx, v ->
        val norm = ((v - minVal) / (maxVal - minVal)).coerceIn(0f, 1f)
        val x = idx * stepX
        val y = h - (norm * (h * 0.82f) + h * 0.08f)
        if (idx == 0) {
          strokePath.moveTo(x, y)
          fillPath.moveTo(x, h)
          fillPath.lineTo(x, y)
        } else {
          val prevNorm = ((values[idx - 1] - minVal) / (maxVal - minVal)).coerceIn(0f, 1f)
          val prevX = (idx - 1) * stepX
          val prevY = h - (prevNorm * (h * 0.82f) + h * 0.08f)
          val midX = (prevX + x) / 2f
          strokePath.cubicTo(midX, prevY, midX, y, x, y)
          fillPath.cubicTo(midX, prevY, midX, y, x, y)
        }
      }

      fillPath.lineTo(w, h)
      fillPath.close()

      drawPath(
        path = fillPath,
        brush =
          Brush.verticalGradient(
            colors = listOf(lineColor.copy(alpha = 0.34f), Color.Transparent)
          ),
      )

      drawPath(
        path = strokePath,
        color = lineColor,
        style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
      )

      // Latest sample dot
      val lastNorm = ((values.last() - minVal) / (maxVal - minVal)).coerceIn(0f, 1f)
      val lastY = h - (lastNorm * (h * 0.82f) + h * 0.08f)
      drawCircle(color = lineColor.copy(alpha = 0.28f), radius = 8.dp.toPx(), center = Offset(w, lastY))
      drawCircle(color = lineColor, radius = 4.dp.toPx(), center = Offset(w, lastY))
    }

    Spacer(Modifier.height(4.dp))
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
      Text(
        text = "Min ${values.minOrNull()?.toInt() ?: 0}$unitSuffix",
        style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFamily),
        color = palette.textSecondary,
      )
      Text(
        text = "Latest ${values.last().toInt()}$unitSuffix",
        style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFamily),
        color = lineColor,
      )
      Text(
        text = "Max ${values.maxOrNull()?.toInt() ?: 0}$unitSuffix",
        style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFamily),
        color = palette.textSecondary,
      )
    }
  }
}
