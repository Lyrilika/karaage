package app.karaage.wallpaper.animation

import app.karaage.wallpaper.Fixtures
import app.karaage.wallpaper.scene.Layer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EmitterTest {
    private fun emitter(attributes: String = ""): Layer {
        val cell = """<CAEmitterCell birthRate="20" lifetime="2" velocity="10" $attributes/>"""
        val body = """<CAEmitterLayer id="e" bounds="0 0 10 10" position="5 5"><emitterCells>$cell</emitterCells></CAEmitterLayer>"""
        return Fixtures.parse(Fixtures.caml(body)).layersById.getValue("e").also { it.evaluate(null, 0.0, 0.0) }
    }

    @Test
    fun startsAlreadyRunningAndIgnoresStepsBack() {
        val layer = emitter()
        val simulation = EmitterSimulation(layer)
        assertTrue(simulation.isEmpty)
        simulation.advance(10.0, layer.current)
        assertFalse(simulation.isEmpty)
        val before = simulation.sets[0].data.copyOf()
        simulation.advance(9.0, layer.current)
        assertTrue(before.contentEquals(simulation.sets[0].data))
        simulation.advance(10.0, layer.current)
        assertTrue(before.contentEquals(simulation.sets[0].data))
        simulation.advance(10.1, layer.current)
        assertFalse(before.contentEquals(simulation.sets[0].data))
    }

    @Test
    fun restsOnceNothingCanBeBorn() {
        val layer = emitter()
        val simulation = EmitterSimulation(layer)
        simulation.advance(1.0, layer.current)
        layer.current.birthRate = 0f
        assertTrue(simulation.isActive(layer.current))
        for (i in 1..5) simulation.advance(1.0 + i, layer.current)
        assertEquals(0, simulation.sets[0].count)
        assertFalse(simulation.isActive(layer.current))
    }
}
