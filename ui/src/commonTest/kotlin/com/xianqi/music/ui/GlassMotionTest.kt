package com.xianqi.music.ui

import com.xianqi.music.ui.glass.GlassMotion
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class GlassMotionTest {
    @Test
    fun moseCurvesPreserveEndpoints() {
        val curves = listOf(
            GlassMotion.FluidEase,
            GlassMotion.ExitEase,
            GlassMotion.MoseSnapEase,
            GlassMotion.MoseSlideEase,
            GlassMotion.MoseOvershootEase,
        )
        curves.forEach { curve ->
            assertEquals(0f, curve.transform(0f), 1e-4f)
            assertEquals(1f, curve.transform(1f), 1e-4f)
        }
    }

    @Test
    fun moseSnapAndSlideAreMonotonicDecelerationCurves() {
        val snapMid = GlassMotion.MoseSnapEase.transform(0.5f)
        val slideMid = GlassMotion.MoseSlideEase.transform(0.5f)
        assertTrue(snapMid in 0.7f..1f, "MoseSnapEase(0.5) should decelerate cleanly, got $snapMid")
        assertTrue(slideMid in 0.7f..1f, "MoseSlideEase(0.5) should decelerate cleanly, got $slideMid")
        assertTrue(slideMid >= snapMid, "MoseSlideEase should lead slightly ahead of MoseSnapEase")
    }

    @Test
    fun moseOvershootEaseExceedsOneBeforeSettling() {
        val samples = (1..19).map { GlassMotion.MoseOvershootEase.transform(it / 20f) }
        assertTrue(samples.any { it > 1f }, "MoseOvershootEase should overshoot past 1f mid-curve")
    }

    @Test
    fun heartPopSpringMatchesTunedBounciness() {
        assertEquals(0.48f, GlassMotion.HeartPopSpring.dampingRatio)
        assertEquals(560f, GlassMotion.HeartPopSpring.stiffness)
    }
}
