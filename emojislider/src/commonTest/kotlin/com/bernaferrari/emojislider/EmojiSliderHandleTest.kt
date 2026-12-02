package com.bernaferrari.emojislider

import androidx.compose.ui.unit.IntSize
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class EmojiSliderHandleTest {

    private fun handle(allowReselection: Boolean = false): EmojiSliderHandle {
        val session = EmojiSliderHandle(0.25f, FloatingEmojiController(), TooltipState())
        session.config = EmojiSliderConfig(
            trackHeightPx = 8f,
            thumbSizePx = 40f,
            sliderHeightPx = 80f,
            trackInsetPx = 0f,
            allowReselection = allowReselection,
        )
        session.canvasSize = IntSize(200, 80)
        return session
    }

    @Test
    fun oneShotVoteSurvivesRemountAndCanBeReset() {
        val selection = EmojiSliderSelectionState()
        fun mount() = EmojiSliderHandle(0.28f, FloatingEmojiController(), TooltipState(), selection)

        val first = mount()
        assertTrue(first.applySemanticsProgress(0.28f))
        assertTrue(first.submitVote())
        assertTrue(first.tooltip.isVisible)
        val resized = mount()
        assertFalse(resized.applySemanticsProgress(0.87f))
        assertFalse(resized.submitVote())
        selection.reset()
        assertTrue(resized.applySemanticsProgress(0.87f))
    }

    @Test
    fun cancelledDragLeavesVoteOpen() {
        val session = handle()
        session.beginAt(100f)
        session.end(commitSelection = false)
        assertFalse(session.isValueSelected)
        assertFalse(session.tooltip.isVisible)
        assertTrue(session.canInteract)
    }

    @Test
    fun reactionUsesTheFinalMoodEvenBeforeRecomposition() {
        val session = handle()
        session.config = session.config.copy(emojiForValue = { if (it < 0.5f) "😢" else "😍" })
        session.beginAt(20f)
        assertEquals("😢", session.floating.emoji)
        session.dragTo(190f)
        session.end(commitSelection = true)
        assertEquals("😍", session.floating.emoji)
    }

    @Test
    fun beginAt_startsTrackingAndNotifies() {
        val session = handle()
        var value = 0.25f
        var starts = 0
        session.config = session.config.copy(
            onValueChange = { value = it },
            onStartTracking = { starts += 1 },
        )

        session.beginAt(160f)

        assertTrue(session.isDragging)
        assertTrue(session.floating.isTracking)
        assertEquals(1, starts)
        assertTrue(value > 0.7f, "expected beginAt near the right edge, got $value")
    }

    @Test
    fun end_oneShot_locksAndShowsTooltip() {
        val session = handle(allowReselection = false)
        session.beginAt(160f)
        session.end(commitSelection = true)

        assertFalse(session.isDragging)
        assertTrue(session.isValueSelected)
        assertTrue(session.tooltip.isVisible)
        assertFalse(session.canInteract)
        assertFalse(session.applySemanticsProgress(0.1f))
        assertTrue(session.progress > 0.7f)
    }

    @Test
    fun end_reselection_staysInteractiveWithoutTooltip() {
        val session = handle(allowReselection = true)
        session.beginAt(160f)
        session.end(commitSelection = true)

        assertFalse(session.isValueSelected)
        assertTrue(session.canInteract)
        assertFalse(session.tooltip.isVisible)
        assertTrue(session.applySemanticsProgress(0.4f))
        assertEquals(0.4f, session.progress)
    }

    @Test
    fun end_honorsExternalValueRejectedDuringDrag() {
        val session = handle(allowReselection = true)
        session.beginAt(160f)
        assertTrue(session.progress > 0.7f)
        session.syncFromValue(0.5f)
        assertTrue(session.progress > 0.7f)
        session.end(commitSelection = true)
        assertEquals(0.5f, session.progress)
    }

    @Test
    fun end_keepsGestureProgressWhenParentHasNotUpdatedYet() {
        val session = handle(allowReselection = true)
        session.beginAt(160f)
        val gestured = session.progress
        session.end(commitSelection = true)
        assertEquals(gestured, session.progress)
    }
}
