package dev.anilbeesetti.nextplayer.feature.player.buttons

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonGroup
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.anilbeesetti.nextplayer.core.model.PlayerControlsStyle
import dev.anilbeesetti.nextplayer.feature.player.LocalPlayerControlsStyle
import dev.anilbeesetti.nextplayer.feature.player.LocalUseMaterialYouControls

internal enum class ExpressiveGroupPosition {
    STANDALONE,
    LEADING,
    MIDDLE,
    TRAILING,
}

@Immutable
internal data class ExpressiveButtonGroupItemState(
    val position: ExpressiveGroupPosition,
    val interactionSource: MutableInteractionSource,
)

internal val LocalExpressiveButtonItem = compositionLocalOf<ExpressiveButtonGroupItemState?> {
    null
}

@Composable
internal fun rememberEffectiveControlsStyle(): PlayerControlsStyle {
    val explicitStyle = LocalPlayerControlsStyle.current
    val legacyMaterialYou = LocalUseMaterialYouControls.current
    return when {
        explicitStyle != PlayerControlsStyle.NORMAL -> explicitStyle
        legacyMaterialYou -> PlayerControlsStyle.MATERIAL_YOU
        else -> PlayerControlsStyle.NORMAL
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun <T> ExpressiveButtonGroup(
    items: List<T>,
    modifier: Modifier = Modifier,
    connected: Boolean = true,
    expandedRatio: Float = 0.12f,
    horizontalSpacing: Dp = 3.dp,
    itemContent: @Composable (item: T, itemModifier: Modifier) -> Unit,
) {
    if (items.isEmpty()) return
    if (items.size == 1) {
        val interactionSource = remember { MutableInteractionSource() }
        val itemState = remember(interactionSource) {
            ExpressiveButtonGroupItemState(
                position = ExpressiveGroupPosition.STANDALONE,
                interactionSource = interactionSource,
            )
        }
        CompositionLocalProvider(value = LocalExpressiveButtonItem provides itemState) {
            itemContent(
                items.first(),
                modifier,
            )
        }
        return
    }

    ButtonGroup(
        overflowIndicator = {},
        modifier = modifier,
        expandedRatio = expandedRatio,
        horizontalArrangement = Arrangement.spacedBy(space = horizontalSpacing),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        items.forEachIndexed { index, item ->
            val position = when {
                !connected -> ExpressiveGroupPosition.STANDALONE
                index == 0 -> ExpressiveGroupPosition.LEADING
                index == items.lastIndex -> ExpressiveGroupPosition.TRAILING
                else -> ExpressiveGroupPosition.MIDDLE
            }
            customItem(
                buttonGroupContent = {
                    val interactionSource = remember { MutableInteractionSource() }
                    val itemState = remember(
                        position,
                        interactionSource,
                    ) {
                        ExpressiveButtonGroupItemState(
                            position = position,
                            interactionSource = interactionSource,
                        )
                    }
                    CompositionLocalProvider(value = LocalExpressiveButtonItem provides itemState) {
                        itemContent(
                            item,
                            Modifier.animateWidth(interactionSource = interactionSource),
                        )
                    }
                },
                menuContent = {},
            )
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun rememberExpressiveButtonShape(
    position: ExpressiveGroupPosition,
    isPressed: Boolean,
    isActive: Boolean,
    isHero: Boolean,
): Shape {
    val outerCorner = 50.dp
    val targetTopStart: Dp
    val targetTopEnd: Dp
    val targetBottomEnd: Dp
    val targetBottomStart: Dp

    when (position) {
        ExpressiveGroupPosition.STANDALONE -> {
            val radius = when {
                isPressed && isHero -> 14.dp
                isPressed -> 12.dp
                isHero && isActive -> 20.dp
                isHero -> outerCorner
                isActive -> 16.dp
                else -> outerCorner
            }
            targetTopStart = radius
            targetTopEnd = radius
            targetBottomEnd = radius
            targetBottomStart = radius
        }

        ExpressiveGroupPosition.LEADING -> {
            val inner = when {
                isPressed -> 5.dp
                isActive -> outerCorner
                else -> 10.dp
            }
            val outer = if (isPressed && isHero) 24.dp else outerCorner
            targetTopStart = outer
            targetTopEnd = inner
            targetBottomEnd = inner
            targetBottomStart = outer
        }

        ExpressiveGroupPosition.MIDDLE -> {
            val radius = when {
                isPressed && isHero -> 12.dp
                isPressed -> 5.dp
                isHero && isActive -> 20.dp
                isHero -> outerCorner
                isActive -> outerCorner
                else -> 10.dp
            }
            targetTopStart = radius
            targetTopEnd = radius
            targetBottomEnd = radius
            targetBottomStart = radius
        }

        ExpressiveGroupPosition.TRAILING -> {
            val inner = when {
                isPressed -> 5.dp
                isActive -> outerCorner
                else -> 10.dp
            }
            val outer = if (isPressed && isHero) 24.dp else outerCorner
            targetTopStart = inner
            targetTopEnd = outer
            targetBottomEnd = outer
            targetBottomStart = inner
        }
    }

    val motionSpec = MaterialTheme.motionScheme.fastSpatialSpec<Dp>()
    val topStart by animateDpAsState(
        targetValue = targetTopStart,
        animationSpec = motionSpec,
        label = "expressiveTopStart",
    )
    val topEnd by animateDpAsState(
        targetValue = targetTopEnd,
        animationSpec = motionSpec,
        label = "expressiveTopEnd",
    )
    val bottomEnd by animateDpAsState(
        targetValue = targetBottomEnd,
        animationSpec = motionSpec,
        label = "expressiveBottomEnd",
    )
    val bottomStart by animateDpAsState(
        targetValue = targetBottomStart,
        animationSpec = motionSpec,
        label = "expressiveBottomStart",
    )
    return remember(
        topStart,
        topEnd,
        bottomEnd,
        bottomStart,
    ) {
        RoundedCornerShape(
            topStart = topStart,
            topEnd = topEnd,
            bottomEnd = bottomEnd,
            bottomStart = bottomStart,
        )
    }
}
