package app.karaage.wallpaper.format

import app.karaage.wallpaper.Fixtures
import app.karaage.wallpaper.math.Transform
import app.karaage.wallpaper.scene.KeyPath
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class CamlParserTest {
    @Test
    fun readsLayerGeometryImagesAndBlend() {
        val document = Fixtures.parse(
            Fixtures.caml(
                """
                <CALayer id="a" name="A" bounds="1 2 30 40" position="5 -6.5" anchorPoint="0.5 1" zPosition="3"
                    opacity="0.5" transform.rotation.z="0.5" transform="rotate(28.6478897565deg) scale(2, 3, 1)"
                    backgroundColor="0.1 0.2 0.3" masksToBounds="1" cornerRadius="4">
                  <compositingFilter type="CAFilter" filter="luminosityBlendMode" name="luminosityBlendMode"/>
                  <contents><CGImage src="assets/a.png"/></contents>
                </CALayer>
                """,
            ),
        )
        val layer = document.layersById.getValue("a")
        val p = layer.base
        assertArrayEquals(floatArrayOf(1f, 2f, 30f, 40f), p.get(KeyPath.BOUNDS), 0f)
        assertArrayEquals(floatArrayOf(5f, -6.5f), p.get(KeyPath.POSITION), 0f)
        assertEquals(1f, p.anchorY, 0f)
        assertEquals(0.5f, p.opacity, 0f)
        assertEquals(0.5f, p.transform.rz, 1e-5f)
        assertEquals(2f, p.transform.sx, 0f)
        assertEquals(3f, p.transform.sy, 0f)
        assertArrayEquals(floatArrayOf(0.1f, 0.2f, 0.3f, 1f), p.background, 0f)
        assertEquals("assets/a.png", p.contents)
        assertEquals("luminosity", layer.blendMode)
        assertTrue(layer.masksToBounds)
        assertEquals(setOf("assets/a.png"), document.imageSources())
    }

    @Test
    fun readsAnimationsWrittenAsPElements() {
        val document = Fixtures.parse(
            Fixtures.caml(
                """
                <CALayer id="a" bounds="0 0 1 1" position="0 0"><animations>
                  <animation type="CAKeyframeAnimation" keyPath="position" duration="4" beginTime="1e-100"
                    repeatCount="inf"><values><CGPoint value="0 0"/><CGPoint value="10 20"/></values></animation>
                  <p type="CAKeyframeAnimation" keyPath="opacity" duration="2" repeatCount="inf" autoreverses="1">
                    <keyTimes><real value="0"/><real value="1"/></keyTimes>
                    <values><real value="0"/><real value="1"/></values></p>
                </animations></CALayer>
                """,
            ),
        )
        val animations = document.layersById.getValue("a").animations
        assertEquals(listOf(KeyPath.POSITION, KeyPath.OPACITY), animations.map { it.key })
        assertArrayEquals(floatArrayOf(5f, 10f), animations[0].valueAt(2.0), 1e-4f)
        assertEquals(0.5f, animations[1].valueAt(3.0)!![0], 1e-4f)
        assertTrue(animations.all { it.loops })
    }

    @Test
    fun readsStatesAndTransitions() {
        val document = Fixtures.parse(
            Fixtures.caml(
                Fixtures.BOX,
                Fixtures.state("Locked", Triple("box", "position.x", 7)),
                """<LKStateTransition fromState="*" toState="Locked"><elements>
                    <LKStateTransitionElement targetId="box" key="position.x">
                    <animation type="CABasicAnimation" duration="2" timingFunction="linear" keyPath="position.x"/>
                    </LKStateTransitionElement></elements></LKStateTransition>""",
            ),
        )
        val value = document.states.getValue("Locked").single()
        assertEquals("box", value.targetId)
        assertEquals(7f, value.value[0], 0f)
        val curve = document.transitions.single().elements.single().curve
        assertEquals(2.0, curve.length, 0.0)
    }

    @Test
    fun mapsPropertyGroupsToStatesByLayerName() {
        val document = Fixtures.parse(
            Fixtures.caml(
                Fixtures.BOX,
                style = """
                <style><wallpaperPropertyGroups type="NSArray"><NSDictionary>
                  <keyPath type="string" value="position.y"/><layerName type="string" value="Box"/>
                  <v_home type="real" value="1"/><v_lock type="real" value="2"/><v_sleep type="real" value="3"/>
                </NSDictionary></wallpaperPropertyGroups>
                <wallpaperParallaxGroups type="NSArray"><NSDictionary>
                  <axis type="string" value="y"/><keyPath type="string" value="position.y"/>
                  <layerName type="string" value="Box"/><mapMaxTo type="integer" value="50"/>
                  <mapMinTo type="integer" value="-20"/></NSDictionary></wallpaperParallaxGroups></style>
                """,
            ),
        )
        assertEquals(2f, document.states.getValue("Locked").single().value[0], 0f)
        assertEquals(1f, document.states.getValue("Unlock").single().value[0], 0f)
        assertEquals(3f, document.states.getValue("Sleep").single().value[0], 0f)
        val parallax = document.parallax.single()
        assertEquals(-20f, parallax.min, 0f)
        assertEquals(false, parallax.horizontal)
    }

    @Test
    fun reportsUnsupportedFeaturesInsteadOfFailing() {
        val document = Fixtures.parse(
            Fixtures.caml("""<CAShapeLayer id="s"/><CALayer id="b"><compositingFilter filter="weirdMode"/></CALayer>"""),
        )
        assertTrue("CAShapeLayer" in document.warnings)
        assertTrue("blend weirdMode" in document.warnings)
        assertNull(document.layersById.getValue("b").blendMode)
    }

    @Test
    fun externalEntitiesAreNotLoaded() {
        val text = """<!DOCTYPE caml [<!ENTITY x SYSTEM "file:///etc/hostname">]>
            <caml><CALayer id="r" bounds="0 0 1 1"><sublayers><CATextLayer id="t"><string>&x;</string>
            </CATextLayer></sublayers></CALayer></caml>"""
        val parsed = runCatching { Fixtures.parse(text) }.getOrNull() ?: return
        assertEquals("", parsed.layersById.getValue("t").text!!.text.trim())
    }

    @Test
    fun matrixTransformsAreDecomposed() {
        val t = Transform.parse("0 2 0 0 -3 0 0 0 0 0 1 0 5 6 0 1")
        assertEquals(2f, t.sx, 1e-5f)
        assertEquals(3f, t.sy, 1e-5f)
        assertEquals((Math.PI / 2).toFloat(), t.rz, 1e-5f)
        assertEquals(5f, t.tx, 0f)
    }

    @Test
    fun refusesEntityBombs() {
        val levels = (1..9).joinToString("") { i -> "<!ENTITY e$i \"" + "&e${i - 1};".repeat(10) + "\">" }
        val text = "<!DOCTYPE caml [<!ENTITY e0 \"0123456789\">$levels]><caml><CALayer name=\"&e9;\"/></caml>"
        assertThrows(Exception::class.java) { Fixtures.parse(text) }
    }
}
