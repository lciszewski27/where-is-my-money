package dev.lciszewski27.whereismymoney.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import dev.lciszewski27.whereismymoney.domain.util.MoneyFormatter
import dev.lciszewski27.whereismymoney.ui.theme.LocalAnimationsEnabled

/**
 * Animated counter that slides numbers up/down when the amount changes.
 * Uses spring physics for fluid motion.
 */
@Composable
fun AnimatedAmountText(
    amountCents: Long,
    currency: String,
    modifier: Modifier = Modifier,
    style: androidx.compose.ui.text.TextStyle = MaterialTheme.typography.headlineMedium,
    fontWeight: FontWeight = FontWeight.Bold
) {
    val displayText = MoneyFormatter.formatWithSymbol(amountCents, currency)
    val animationsEnabled = LocalAnimationsEnabled.current
    // Captured for transitionSpec: that lambda is not @Composable, so
    // MaterialTheme.motionScheme cannot be read inside it.
    val motionScheme = MaterialTheme.motionScheme

    AnimatedContent(
        targetState = displayText,
        modifier = modifier,
        transitionSpec = {
            if (animationsEnabled) {
                val direction = if (targetState > initialState) -1 else 1
                ContentTransform(
                    // Expressive number pop: slides in the value direction
                    // while scaling up from 92% — reads as the digits
                    // rolling to the new amount rather than blinking.
                    targetContentEnter = slideInVertically(
                        animationSpec = motionScheme.defaultSpatialSpec(),
                        initialOffsetY = { it * direction }
                    ) + fadeIn(animationSpec = motionScheme.defaultEffectsSpec()) +
                        scaleIn(initialScale = 0.92f, animationSpec = motionScheme.fastSpatialSpec()),
                    initialContentExit = slideOutVertically(
                        animationSpec = motionScheme.defaultSpatialSpec(),
                        targetOffsetY = { it * -direction }
                    ) + fadeOut(animationSpec = motionScheme.defaultEffectsSpec()) +
                        scaleOut(targetScale = 0.92f, animationSpec = motionScheme.fastSpatialSpec())
                )
            } else {
                ContentTransform(EnterTransition.None, ExitTransition.None)
            }
        },
        label = "AnimatedAmount"
    ) { text ->
        Text(
            text = text,
            style = style,
            fontWeight = fontWeight,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}

/**
 * Simple integer/text animated counter without currency.
 */
@Composable
fun AnimatedCounter(
    targetValue: Int,
    modifier: Modifier = Modifier,
    style: androidx.compose.ui.text.TextStyle = MaterialTheme.typography.titleLarge,
    fontWeight: FontWeight = FontWeight.Bold
) {
    val animationsEnabled = LocalAnimationsEnabled.current
    // Captured for transitionSpec: that lambda is not @Composable, so
    // MaterialTheme.motionScheme cannot be read inside it.
    val motionScheme = MaterialTheme.motionScheme
    AnimatedContent(
        targetState = targetValue,
        modifier = modifier,
        transitionSpec = {
            if (animationsEnabled) {
                val direction = if (targetState > initialState) -1 else 1
                ContentTransform(
                    // Expressive number pop: slides in the value direction
                    // while scaling up from 92% — reads as the digits
                    // rolling to the new amount rather than blinking.
                    targetContentEnter = slideInVertically(
                        animationSpec = motionScheme.defaultSpatialSpec(),
                        initialOffsetY = { it * direction }
                    ) + fadeIn(animationSpec = motionScheme.defaultEffectsSpec()) +
                        scaleIn(initialScale = 0.92f, animationSpec = motionScheme.fastSpatialSpec()),
                    initialContentExit = slideOutVertically(
                        animationSpec = motionScheme.defaultSpatialSpec(),
                        targetOffsetY = { it * -direction }
                    ) + fadeOut(animationSpec = motionScheme.defaultEffectsSpec()) +
                        scaleOut(targetScale = 0.92f, animationSpec = motionScheme.fastSpatialSpec())
                )
            } else {
                ContentTransform(EnterTransition.None, ExitTransition.None)
            }
        },
        label = "AnimatedCounter"
    ) { value ->
        Text(
            text = value.toString(),
            style = style,
            fontWeight = fontWeight,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}

