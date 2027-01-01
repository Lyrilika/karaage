package app.karaage.wallpaper.render

import android.graphics.Bitmap
import android.graphics.Color
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.karaage.wallpaper.animation.Scene
import app.karaage.wallpaper.format.CamlParser
import app.karaage.wallpaper.format.TendiesArchive
import app.karaage.wallpaper.format.TendiesPackage
import app.karaage.wallpaper.render.gl.Egl
import app.karaage.wallpaper.render.gl.Target
import app.karaage.wallpaper.scene.WallpaperScene
import java.io.File
import kotlin.math.abs
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class RendererTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val root = File(context.cacheDir, "renderer-test")

    @Before
    fun prepare() {
        root.deleteRecursively()
        root.mkdirs()
    }

    @After
    fun clean() {
        root.deleteRecursively()
    }

    private fun render(sublayers: String, scene: Scene = Scene.LOCKED, rootAttributes: String = "", states: String = ""): Bitmap {
        val bundle = File(root, "main.ca").apply { mkdirs() }
        File(bundle, "assets").mkdirs()
        val image = Bitmap.createBitmap(2, 2, Bitmap.Config.ARGB_8888)
        image.setPixel(0, 0, Color.RED)
        image.setPixel(1, 0, Color.GREEN)
        image.setPixel(0, 1, Color.BLUE)
        image.setPixel(1, 1, Color.WHITE)
        val large = Bitmap.createScaledBitmap(image, 64, 64, false)
        File(bundle, "assets/quad.png").outputStream().use { large.compress(Bitmap.CompressFormat.PNG, 100, it) }
        File(bundle, "main.caml").writeText(
            """<caml><CALayer id="root" bounds="0 0 100 200" position="50 100" backgroundColor="0.2 0.4 0.6" $rootAttributes>
            <sublayers>$sublayers</sublayers><states>$states</states></CALayer></caml>""",
        )
        return Thumbnails.render(TendiesPackage.load(root), 200, 400, listOf(scene)).single()
    }

    private fun expect(bitmap: Bitmap, x: Int, y: Int, r: Double, g: Double, b: Double) {
        val c = bitmap.getPixel(x, y)
        val actual = listOf(Color.red(c), Color.green(c), Color.blue(c))
        val wanted = listOf(r, g, b).map { (it * 255).toInt() }
        assertTrue("at $x,$y wanted $wanted got $actual", actual.zip(wanted).all { (a, w) -> abs(a - w) <= 3 })
    }

    private fun box(color: String, extra: String = "", children: String = "", position: String = "50 100") =
        """<CALayer id="b$position" bounds="0 0 40 40" position="$position" backgroundColor="$color" $extra>$children</CALayer>"""

    private fun blend(mode: String) = """<compositingFilter type="CAFilter" filter="${mode}BlendMode"/>"""

    @Test
    fun originIsBottomLeft() {
        val image = render(box("1 0 0", position = "50 180"))
        expect(image, 100, 40, 1.0, 0.0, 0.0)
        expect(image, 100, 360, 0.2, 0.4, 0.6)
    }

    @Test
    fun flippedRootUsesTopLeftAndKeepsImagesUpright() {
        val child = """<CALayer id="q" bounds="0 0 40 40" position="50 20"><contents><CGImage src="assets/quad.png"/></contents></CALayer>"""
        for (image in listOf(render(child, rootAttributes = "geometryFlipped=\"1\""), render(child.replace("50 20", "50 180")))) {
            expect(image, 80, 20, 1.0, 0.0, 0.0)
            expect(image, 120, 20, 0.0, 1.0, 0.0)
            expect(image, 80, 60, 0.0, 0.0, 1.0)
        }
    }

    @Test
    fun separableBlendModes() {
        expect(render(box("0.5 0.5 0.5", children = blend("multiply"))), 100, 200, 0.1, 0.2, 0.3)
        expect(render(box("0.5 0.5 0.5", children = blend("screen"))), 100, 200, 0.6, 0.7, 0.8)
        expect(render(box("0.5 0.5 0.5", children = blend("lighten"))), 100, 200, 0.5, 0.5, 0.6)
        expect(render(box("0.5 0.5 0.5", children = blend("darken"))), 100, 200, 0.2, 0.4, 0.5)
        expect(render(box("0.5 0.5 0.5", children = blend("difference"))), 100, 200, 0.3, 0.1, 0.1)
        expect(render(box("0.5 0.5 0.5", children = blend("colorDodge"))), 100, 200, 0.4, 0.8, 1.0)
        expect(render(box("0.5 0.5 0.5", children = blend("colorBurn"))), 100, 200, 0.0, 0.0, 0.2)
    }

    @Test
    fun luminosityKeepsBackdropColour() {
        val base = 0.3 * 0.2 + 0.59 * 0.4 + 0.11 * 0.6
        val shift = 0.5 - base
        expect(render(box("0.5 0.5 0.5", children = blend("luminosity"))), 100, 200, 0.2 + shift, 0.4 + shift, 0.6 + shift)
    }

    @Test
    fun blendRespectsOpacity() {
        expect(render(box("0.5 0.5 0.5", "opacity=\"0.5\"", blend("multiply"))), 100, 200, 0.15, 0.3, 0.45)
    }

    @Test
    fun groupOpacityDoesNotDoubleBlendChildren() {
        val child = """<sublayers><CALayer id="c" bounds="0 0 40 40" position="20 20" backgroundColor="0 1 0"/></sublayers>"""
        expect(render(box("1 0 0", "opacity=\"0.5\"", child)), 100, 200, 0.1, 0.7, 0.3)
    }

    @Test
    fun masksClipChildren() {
        val child = """<sublayers><CALayer id="c" bounds="0 0 90 90" position="20 20" backgroundColor="0 1 0"/></sublayers>"""
        val square = render(box("1 0 0", "masksToBounds=\"1\"", child))
        expect(square, 62, 162, 0.0, 1.0, 0.0)
        expect(square, 50, 200, 0.2, 0.4, 0.6)
        val round = render(box("1 0 0", "masksToBounds=\"1\" cornerRadius=\"20\"", child))
        expect(round, 62, 162, 0.2, 0.4, 0.6)
        expect(round, 100, 200, 0.0, 1.0, 0.0)
    }

    @Test
    fun gradientsInterpolate() {
        val image = render(
            """<CAGradientLayer id="g" bounds="0 0 100 200" position="50 100" startPoint="0 0" endPoint="0 1">
            <colors><CGColor value="0 0 0"/><CGColor value="1 1 1"/></colors></CAGradientLayer>""",
        )
        expect(image, 100, 300, 0.25, 0.25, 0.25)
        expect(image, 100, 100, 0.75, 0.75, 0.75)
    }

    @Test
    fun statesMoveLayers() {
        val states = listOf("Locked" to 20, "Unlock" to 80).joinToString("") { (name, x) ->
            """<LKState name="$name"><elements><LKStateSetValue targetId="m" keyPath="position.x">
            <value type="integer" value="$x"/></LKStateSetValue></elements></LKState>"""
        }
        val layer = """<CALayer id="m" bounds="0 0 20 20" position="50 100" backgroundColor="1 0 0"/>"""
        expect(render(layer, Scene.LOCKED, states = states), 40, 200, 1.0, 0.0, 0.0)
        expect(render(layer, Scene.HOME, states = states), 160, 200, 1.0, 0.0, 0.0)
        expect(render(layer, Scene.HOME, states = states), 40, 200, 0.2, 0.4, 0.6)
    }

    @Test
    fun rendersSuppliedPackages() {
        val samples = File(context.filesDir, "samples").listFiles().orEmpty().sortedBy { it.name }
        assumeTrue(samples.isNotEmpty())
        val output = File(context.filesDir, "samples-out").apply { mkdirs() }
        val failures = ArrayList<String>()
        for (sample in samples) {
            try {
                val unpacked = File(root, sample.name).apply { mkdirs() }
                TendiesArchive.extract(sample.inputStream(), unpacked)
                val scene = TendiesPackage.load(TendiesPackage.wallpapers(unpacked).first())
                val started = System.nanoTime()
                val images = Thumbnails.render(scene, 270, 585, listOf(Scene.LOCKED, Scene.HOME, Scene.SLEEP))
                Log.i("KaraageSamples", "${sample.name} ${(System.nanoTime() - started) / 1_000_000}ms ${scene.warnings}")
                images.forEachIndexed { i, image ->
                    File(output, "${sample.nameWithoutExtension}_$i.png").outputStream().use {
                        image.compress(Bitmap.CompressFormat.PNG, 100, it)
                    }
                }
                unpacked.deleteRecursively()
            } catch (e: Exception) {
                failures.add("${sample.name}: $e")
            }
        }
        assertTrue(failures.joinToString("\n"), failures.isEmpty())
    }

    private fun scene(sublayers: String): WallpaperScene {
        render(sublayers).recycle()
        return TendiesPackage.load(root)
    }

    private fun <T> withRenderer(scene: WallpaperScene, block: (SceneRenderer, Target) -> T): T {
        val egl = Egl()
        val renderer = SceneRenderer(scene)
        try {
            renderer.resize(200, 400)
            while (!renderer.isReady()) Thread.sleep(5)
            renderer.moveTo(Scene.LOCKED, false, 0.0, false)
            val target = Target(200, 400)
            return block(renderer, target).also { target.release() }
        } finally {
            renderer.release()
            egl.release()
        }
    }

    private val spinner = """<CALayer id="spin" bounds="0 0 30 30" position="50 30" backgroundColor="0 1 0"><animations>
        <animation type="CABasicAnimation" keyPath="position.x" duration="2" repeatCount="inf"><fromValue><real value="20"/></fromValue>
        <toValue><real value="80"/></toValue></animation></animations></CALayer>"""

    @Test
    fun stillScenesAreDrawnOnce() {
        withRenderer(scene(box("1 0 0"))) { renderer, target ->
            assertTrue(renderer.draw(0.0, target.framebuffer))
            assertTrue((1..30).none { renderer.draw(it / 60.0, target.framebuffer) })
            assertFalse(renderer.animates)
            renderer.resize(200, 401)
            assertTrue(renderer.draw(1.0, target.framebuffer))
        }
    }

    @Test
    fun keptBackgroundsMatchAFreshDrawing() {
        val child = """<sublayers><CALayer id="c" bounds="0 0 40 40" position="20 20" backgroundColor="0 0 1"/></sublayers>"""
        val blurred = """<CALayer id="soft" bounds="0 0 60 60" position="50 150" backgroundColor="1 1 0"><filters>
            <CAFilter filter="gaussianBlur" inputRadius="4"/></filters></CALayer>"""
        val sublayers = box("1 0 0", "opacity=\"0.5\"", child) + blurred + box("0.5 0.5 0.5", children = blend("multiply")) + spinner
        withRenderer(scene(sublayers)) { renderer, _ ->
            repeat(90) { renderer.snapshot(200, 400, it / 60.0).recycle() }
            val kept = renderer.snapshot(200, 400, 1.5)
            renderer.forget()
            val fresh = renderer.snapshot(200, 400, 1.5)
            assertTrue(kept.sameAs(fresh))
            expect(kept, 130, 340, 0.0, 1.0, 0.0)
        }
    }

    @Test
    fun emptyMarginsAreTrimmedWithoutMovingThePicture() {
        render(box("1 0 0")).recycle()
        val frame = Bitmap.createBitmap(200, 400, Bitmap.Config.ARGB_8888)
        for (y in 300 until 340) for (x in 20 until 60) frame.setPixel(x, y, Color.RED)
        val names = (0 until 12).map { "f$it.png" }
        for (name in names) {
            File(root, "main.ca/assets/$name").outputStream().use { frame.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
        val values = names.joinToString("") { """<CGImage src="assets/$it"/>""" }
        File(root, "main.ca/main.caml").writeText(
            """<caml><CALayer id="root" bounds="0 0 100 200" position="50 100" backgroundColor="0 0 0"><sublayers>
            <CALayer id="film" bounds="0 0 100 200" position="50 100"><animations><animation type="CAKeyframeAnimation"
            keyPath="contents" duration="1" repeatCount="inf"><values>$values</values></animation></animations></CALayer>
            </sublayers></CALayer></caml>""",
        )
        withRenderer(TendiesPackage.load(root)) { renderer, _ ->
            renderer.snapshot(200, 400, 0.1).recycle()
            while (renderer.isLoading) {
                Thread.sleep(5)
                renderer.isReady()
            }
            val image = renderer.snapshot(200, 400, 0.1)
            for ((x, y) in listOf(20 to 300, 59 to 339, 40 to 320)) expect(image, x, y, 1.0, 0.0, 0.0)
            for ((x, y) in listOf(19 to 320, 60 to 320, 40 to 299, 40 to 340)) expect(image, x, y, 0.0, 0.0, 0.0)
            assertTrue(renderer.animates)
            assertFalse(renderer.smooth)
        }
    }

    @Test
    fun nestedReplicatorsCannotStallTheRenderer() {
        var body = box("1 0 0")
        repeat(5) { body = """<CAReplicatorLayer id="r$it" bounds="0 0 100 200" position="50 100" instanceCount="200"><sublayers>$body</sublayers></CAReplicatorLayer>""" }
        val started = System.nanoTime()
        render(body).recycle()
        assertTrue(System.nanoTime() - started < 15_000_000_000)
    }

    @Test
    fun entityBombsAreRefused() {
        val levels = (1..9).joinToString("") { i -> "<!ENTITY e$i \"" + "&e${i - 1};".repeat(10) + "\">" }
        val text = "<!DOCTYPE caml [<!ENTITY e0 \"0123456789\">$levels]><caml><CALayer name=\"x\">&e9;</CALayer></caml>"
        assertTrue(runCatching { CamlParser.parse(text.byteInputStream()) }.isFailure)
    }
}
