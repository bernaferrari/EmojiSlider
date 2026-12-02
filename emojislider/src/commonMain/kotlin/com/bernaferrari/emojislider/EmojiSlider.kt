package com.bernaferrari.emojislider

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import com.bernaferrari.emojislider.generated.resources.Res
import com.bernaferrari.emojislider.generated.resources.noto_emoji_regular
import org.jetbrains.compose.resources.Font

/**
 * Compose Multiplatform emoji slider.
 *
 * Value is fully controlled via [value] / [onValueChange] (`0f..1f`).
 */
@Composable
fun EmojiSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    emoji: String = DEFAULT_EMOJI,
    onStartTracking: () -> Unit = {},
    onStopTracking: () -> Unit = {},
    colors: EmojiSliderColors = EmojiSliderColors(),
    behavior: EmojiSliderBehavior = EmojiSliderBehavior(),
    sizes: EmojiSliderSizes = EmojiSliderSizes(),
    averageProgress: Float = DEFAULT_AVERAGE_PROGRESS,
    resultBitmap: ImageBitmap? = null,
    selectionState: EmojiSliderSelectionState = rememberEmojiSliderSelectionState(),
    emojiForValue: ((Float) -> String)? = null,
) {
    val density = LocalDensity.current
    val textMeasurer = rememberTextMeasurer()
    val emojiFontFamily = FontFamily(Font(Res.font.noto_emoji_regular))
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()

    val ambientController = LocalFloatingEmojiController.current
    val ambientCoordinates = LocalFloatingEmojiCoordinates.current
    val localController = rememberFloatingEmojiState()
    val floating = ambientController ?: localController
    val tooltip = remember { TooltipState() }
    val handle = remember(floating, tooltip, selectionState) {
        EmojiSliderHandle(value.limitToRange(), floating, tooltip, selectionState)
    }

    val trackInset = sizes.resolvedTrackInset
    handle.config = with(density) {
        EmojiSliderConfig(
            trackHeightPx = sizes.trackHeight.toPx(),
            thumbSizePx = sizes.thumbSize.toPx(),
            sliderHeightPx = sizes.sliderHeight.toPx(),
            trackInsetPx = trackInset.toPx(),
            isUserSeekable = behavior.isUserSeekable,
            allowReselection = behavior.allowReselection,
            shouldDisplayAverage = behavior.displayAverage,
            shouldDisplayTooltip = behavior.displayTooltip,
            minEmojiSize = sizes.minEmojiSize,
            maxEmojiSize = sizes.maxEmojiSize,
            emoji = emoji,
            emojiForValue = emojiForValue,
            direction = behavior.floatingDirection,
            onValueChange = onValueChange,
            onStartTracking = onStartTracking,
            onStopTracking = onStopTracking,
            haptic = haptics,
            mapToOverlay = { local ->
                if (ambientController == null) {
                    local
                } else {
                    mapOffsetToOverlay(local, handle.canvasCoordinates, ambientCoordinates)
                }
            },
        )
    }

    LaunchedEffect(value) { handle.syncFromValue(value) }
    LaunchedEffect(behavior.allowReselection) { handle.onAllowReselectionChanged() }

    val average = averageProgress.limitToRange()
    val thumbScale by animateFloatAsState(
        targetValue = when {
            handle.isValueSelected && !behavior.allowReselection && (resultBitmap != null || !behavior.displayResult) -> 0f
            handle.isDragging -> sizes.thumbPressedScale.limitToRange()
            else -> 1f
        },
        animationSpec = spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMediumLow),
        label = "emoji_thumb_scale",
    )
    val resultScale by animateFloatAsState(
        targetValue = if (handle.isValueSelected && resultBitmap != null && behavior.displayResult && !behavior.allowReselection) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.62f, stiffness = Spring.StiffnessLow),
        label = "result_scale",
    )
    val averageScale by animateFloatAsState(
        targetValue = if (handle.isValueSelected && behavior.displayAverage && !behavior.allowReselection) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.62f, stiffness = Spring.StiffnessLow),
        label = "average_scale",
    )

    var focused by remember { mutableStateOf(false) }
    Box(
        modifier = modifier
            .testTag(EMOJI_SLIDER_TEST_TAG)
            .fillMaxWidth()
            .height(sizes.sliderHeight)
            .semantics {
                progressBarRangeInfo = ProgressBarRangeInfo(handle.progress, 0f..1f)
                if (handle.canInteract) {
                    setProgress { handle.applySemanticsProgress(it) }
                    if (!behavior.allowReselection) onClick(label = "Submit vote") { handle.submitVote() }
                } else {
                    disabled()
                }
            }
            .onFocusChanged { focused = it.isFocused }
            .onKeyEvent { event ->
                if (!handle.canInteract || event.type != KeyEventType.KeyDown) return@onKeyEvent false
                when (event.key) {
                    Key.DirectionLeft, Key.DirectionDown -> handle.applySemanticsProgress(handle.progress - 0.01f)
                    Key.DirectionRight, Key.DirectionUp -> handle.applySemanticsProgress(handle.progress + 0.01f)
                    Key.MoveHome -> handle.applySemanticsProgress(0f)
                    Key.MoveEnd -> handle.applySemanticsProgress(1f)
                    Key.Enter, Key.NumPadEnter, Key.Spacebar -> handle.submitVote()
                    else -> false
                }
            }
            .focusable(enabled = handle.canInteract)
            .then(if (focused) Modifier.border(2.dp, colors.start, RoundedCornerShape(12.dp)) else Modifier),
        contentAlignment = Alignment.Center,
    ) {
        val canvasModifier = Modifier
            .fillMaxWidth()
            .height(sizes.sliderHeight)
            .onGloballyPositioned {
                handle.canvasSize = it.size
                handle.canvasCoordinates = it
            }
            .emojiSliderGestures(
                canInteract = handle.canInteract,
                registerTouchOnTrack = behavior.registerTouchOnTrack,
                allowReselection = behavior.allowReselection,
                thumbSizePx = handle.config.thumbSizePx,
                canvasSize = { handle.canvasSize },
                currentProgress = { handle.progress },
                geometry = handle::geometry,
                onBeginGesture = handle::beginAt,
                onDrag = handle::dragTo,
                onEndGesture = handle::end,
                onScheduleTapRelease = { handle.scheduleTapRelease(scope) },
            )

        Box(Modifier.fillMaxSize()) {
            Canvas(canvasModifier) {
                drawEmojiSlider(
                    progress = handle.progress,
                    geometry = handle.geometry(size.width),
                    emoji = emojiForValue?.invoke(handle.progress) ?: emoji,
                    activeTrackGradient = colors.activeTrack,
                    colorStart = colors.start,
                    colorEnd = colors.end,
                    colorTrack = colors.track,
                    averageProgress = average,
                    shouldDisplayAverage = behavior.displayAverage,
                    shouldDisplayResult = behavior.displayResult,
                    averageScale = averageScale,
                    resultScale = resultScale,
                    thumbScale = thumbScale,
                    resultBitmap = resultBitmap,
                    textMeasurer = textMeasurer,
                    emojiFontFamily = emojiFontFamily,
                    isDragging = handle.isDragging,
                    allowReselection = behavior.allowReselection,
                )
            }
            if (ambientController == null) {
                FloatingEmojiCanvas(controller = localController, modifier = Modifier.matchParentSize())
            }
        }

        val averageAnchorX = handle.canvasSize.width
            .takeIf { it > 0 }
            ?.let { handle.geometry(it.toFloat()).thumbCenter(average).x }
            ?: 0f

        AnimatedVisibility(
            visible = handle.isValueSelected && tooltip.isVisible && behavior.displayAverage && behavior.displayTooltip,
            modifier = Modifier.align(Alignment.TopStart),
            enter = fadeIn(animationSpec = tween(220)),
            exit = fadeOut(animationSpec = tween(260)),
        ) {
            AverageTooltip(
                text = behavior.tooltipText,
                anchorX = averageAnchorX,
                autoDismissDelay = behavior.tooltipAutoDismissMillis,
                onDismiss = tooltip::hide,
                showGeneration = tooltip.showGeneration,
            )
        }
    }
}

/** Binary entry point for callers compiled before selection state could be shared. */
@Deprecated("Use the overload with selectionState", level = DeprecationLevel.HIDDEN)
@Composable
fun EmojiSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    emoji: String = DEFAULT_EMOJI,
    onStartTracking: () -> Unit = {},
    onStopTracking: () -> Unit = {},
    colors: EmojiSliderColors = EmojiSliderColors(),
    behavior: EmojiSliderBehavior = EmojiSliderBehavior(),
    sizes: EmojiSliderSizes = EmojiSliderSizes(),
    averageProgress: Float = DEFAULT_AVERAGE_PROGRESS,
    resultBitmap: ImageBitmap? = null,
) {
    EmojiSlider(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier,
        emoji = emoji,
        onStartTracking = onStartTracking,
        onStopTracking = onStopTracking,
        colors = colors,
        behavior = behavior,
        sizes = sizes,
        averageProgress = averageProgress,
        resultBitmap = resultBitmap,
        selectionState = rememberEmojiSliderSelectionState(),
    )
}
