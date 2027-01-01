package app.karaage.wallpaper.animation

import app.karaage.wallpaper.Fixtures
import app.karaage.wallpaper.scene.CamlDocument
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StateControllerTest {
    private val states = Fixtures.state("Locked", Triple("box", "position.x", 100)) +
        Fixtures.state("Unlock", Triple("box", "position.x", 300)) +
        Fixtures.state("Sleep", Triple("box", "position.x", -50), Triple("box", "opacity", 0))

    private fun position(document: CamlDocument, controller: StateController, time: Double): Float {
        val box = document.layersById.getValue("box")
        box.evaluate(controller, time, time)
        return box.current.x
    }

    @Test
    fun jumpsWithoutAnimation() {
        val document = Fixtures.parse(Fixtures.caml(Fixtures.BOX, states))
        val controller = StateController(document)
        controller.moveTo(Scene.LOCKED, false, 0.0, animated = false)
        assertEquals(100f, position(document, controller, 0.0), 0f)
        assertFalse(controller.isTransitioning(0.0))
    }

    @Test
    fun emptyTransitionUsesTheStandardSpring() {
        val document = Fixtures.parse(Fixtures.caml(Fixtures.BOX, states))
        val controller = StateController(document)
        controller.moveTo(Scene.LOCKED, false, 0.0, animated = false)
        controller.moveTo(Scene.HOME, false, 10.0, animated = true)
        assertEquals(100f, position(document, controller, 10.0), 1e-3f)
        val samples = (0..100).map { position(document, controller, 10.0 + it * 0.01) }
        assertTrue(samples.zipWithNext().all { (a, b) -> b >= a - 1e-2f })
        assertTrue(samples[20] in 180f..290f)
        assertEquals(300f, samples[80], 0.5f)
        assertTrue(controller.isTransitioning(10.5))
        assertFalse(controller.isTransitioning(12.0))
    }

    @Test
    fun interruptedTransitionKeepsPositionAndVelocity() {
        val document = Fixtures.parse(Fixtures.caml(Fixtures.BOX, states))
        val controller = StateController(document)
        controller.moveTo(Scene.LOCKED, false, 0.0, animated = false)
        controller.moveTo(Scene.HOME, false, 1.0, animated = true)
        val before = position(document, controller, 1.1)
        val speed = (before - position(document, controller, 1.099)) / 0.001f
        controller.moveTo(Scene.LOCKED, false, 1.1, animated = true)
        assertEquals(before, position(document, controller, 1.1), 1e-2f)
        val after = (position(document, controller, 1.101) - position(document, controller, 1.1)) / 0.001f
        assertTrue(abs(after - speed) < abs(speed) * 0.1f)
    }

    @Test
    fun valuesMissingFromTheNextStateReturnToTheModel() {
        val document = Fixtures.parse(Fixtures.caml(Fixtures.BOX, states))
        val controller = StateController(document)
        controller.moveTo(Scene.SLEEP, false, 0.0, animated = false)
        position(document, controller, 0.0)
        assertEquals(0f, document.layersById.getValue("box").current.opacity, 0f)
        controller.moveTo(Scene.LOCKED, false, 1.0, animated = true)
        position(document, controller, 5.0)
        assertEquals(1f, document.layersById.getValue("box").current.opacity, 1e-4f)
    }

    @Test
    fun declaredTransitionCurveWins() {
        val transition = """<LKStateTransition fromState="Locked" toState="Unlock"><elements>
            <LKStateTransitionElement targetId="box" key="position.x">
            <animation type="CABasicAnimation" duration="2" timingFunction="linear" keyPath="position.x"/>
            </LKStateTransitionElement></elements></LKStateTransition>"""
        val document = Fixtures.parse(Fixtures.caml(Fixtures.BOX, states, transition))
        val controller = StateController(document)
        controller.moveTo(Scene.LOCKED, false, 0.0, animated = false)
        controller.moveTo(Scene.HOME, false, 0.0, animated = true)
        assertEquals(150f, position(document, controller, 0.5), 1e-2f)
        assertEquals(200f, position(document, controller, 1.0), 1e-2f)
    }

    @Test
    fun loopingAnimationOverridesTheStateValue() {
        val body = """<CALayer id="box" bounds="0 0 1 1" position="0 0"><animations>
            <animation type="CAKeyframeAnimation" keyPath="position.y" duration="2" repeatCount="inf">
            <values><integer value="10"/><integer value="20"/></values></animation></animations></CALayer>"""
        val state = Fixtures.state("Locked", Triple("box", "position.x", 5), Triple("box", "position.y", 999))
        val document = Fixtures.parse(Fixtures.caml(body, state))
        val controller = StateController(document)
        controller.moveTo(Scene.LOCKED, false, 0.0, animated = false)
        assertEquals(5f, position(document, controller, 1.0), 0f)
        assertEquals(15f, document.layersById.getValue("box").current.y, 1e-4f)
    }

    @Test
    fun darkVariantIsUsedWhenPresent() {
        val variants = Fixtures.state("Locked", Triple("box", "position.x", 1)) +
            Fixtures.state("Locked Dark", Triple("box", "position.x", 2))
        val controller = StateController(Fixtures.parse(Fixtures.caml(Fixtures.BOX, variants)))
        assertEquals("Locked Dark", controller.resolve(Scene.LOCKED, true))
        assertEquals("Locked", controller.resolve(Scene.LOCKED, false))
    }

    @Test
    fun underdampedSpringOvershootsAndSettles() {
        val spring = SpringCurve(mass = 1.0, stiffness = 200.0, damping = 5.0)
        val samples = (0..400).map { spring.displacement(it * 0.01, 1.0, 0.0) }
        assertTrue(samples.any { it < -0.1 })
        assertEquals(0.0, spring.displacement(spring.length, 1.0, 0.0), 0.0)
    }

    @Test
    fun finishedChannelsRestExactlyOnTheirTarget() {
        val document = Fixtures.parse(Fixtures.caml(Fixtures.BOX, states))
        val controller = StateController(document)
        controller.moveTo(Scene.LOCKED, false, 0.0, animated = false)
        controller.moveTo(Scene.HOME, false, 1.0, animated = true)
        assertEquals(300f, position(document, controller, 50.0), 0f)
        controller.moveTo(Scene.LOCKED, false, 60.0, animated = true)
        assertEquals(300f, position(document, controller, 60.0), 1e-3f)
        assertEquals(100f, position(document, controller, 90.0), 0f)
    }

    @Test
    fun layersOutsideAnyStateStayAtTheirBase() {
        val still = """<CALayer id="still" bounds="0 0 5 5" position="7 8"/>"""
        val document = Fixtures.parse(Fixtures.caml(Fixtures.BOX + still, states))
        val controller = StateController(document)
        controller.moveTo(Scene.LOCKED, false, 0.0, animated = false)
        val layer = document.layersById.getValue("still")
        for (time in listOf(0.0, 1.0, 2.0)) {
            layer.evaluate(controller, time, time)
            assertEquals(7f, layer.current.x, 0f)
            controller.moveTo(Scene.HOME, false, time, animated = true)
        }
        assertFalse(layer.steered)
        assertTrue(document.layersById.getValue("box").steered)
    }
}
