package app.karaage.wallpaper.format

import app.karaage.wallpaper.animation.CalculationMode
import app.karaage.wallpaper.animation.PropertyAnimation
import app.karaage.wallpaper.animation.Scene
import app.karaage.wallpaper.animation.SpringCurve
import app.karaage.wallpaper.animation.TimedCurve
import app.karaage.wallpaper.animation.TimingCurve
import app.karaage.wallpaper.animation.TransitionCurve
import app.karaage.wallpaper.math.Transform
import app.karaage.wallpaper.math.parseNumbers
import app.karaage.wallpaper.scene.CamlDocument
import app.karaage.wallpaper.scene.EmitterCell
import app.karaage.wallpaper.scene.GradientType
import app.karaage.wallpaper.scene.KeyPath
import app.karaage.wallpaper.scene.Layer
import app.karaage.wallpaper.scene.LayerFilter
import app.karaage.wallpaper.scene.LayerKind
import app.karaage.wallpaper.scene.Parallax
import app.karaage.wallpaper.scene.StateTransition
import app.karaage.wallpaper.scene.StateValue
import app.karaage.wallpaper.scene.TextSpec
import app.karaage.wallpaper.scene.TransitionElement
import java.io.InputStream
import java.net.URLDecoder

class CamlException(message: String) : Exception(message)

object CamlParser {
    private const val MAX_LAYERS = 5_000
    private val layerNames = setOf(
        "CALayer", "CATransformLayer", "CAGradientLayer", "CAEmitterLayer", "CATextLayer",
        "CAReplicatorLayer", "CABackdropLayer", "CAShapeLayer", "CAMetalLayer", "CAScrollLayer",
        "CATiledLayer", "CAPortalLayer", "CASDFLayer", "CASDFElementLayer", "CASDFGlassHighlightEffect",
    )
    private val supportedBlends = setOf(
        "normal", "multiply", "screen", "overlay", "darken", "lighten", "colorDodge", "colorBurn",
        "softLight", "hardLight", "difference", "exclusion", "hue", "saturation", "color", "luminosity",
        "plusL", "plusD", "linearDodge", "linearBurn", "lightenSourceOver", "sourceOver",
        "destOut", "destIn",
    )
    private val supportedFilters = setOf(
        "gaussianBlur", "colorHueRotate", "colorSaturate", "colorContrast", "colorBrightness",
        "CISepiaTone", "colorInvert", "colorMonochrome",
    )

    fun parse(stream: InputStream): CamlDocument = Builder().build(XmlTree.parse(stream))

    private class Builder {
        private val warnings = LinkedHashSet<String>()
        private var layerCount = 0
        private val states = LinkedHashMap<String, MutableList<StateValue>>()
        private val transitions = ArrayList<StateTransition>()
        private val parallax = ArrayList<Parallax>()
        private val propertyGroups = ArrayList<XmlNode>()
        private val hiddenRoots = HashSet<String>()

        fun build(document: XmlNode): CamlDocument {
            val rootNode = when (document.name) {
                in layerNames -> document
                "caml" -> document.children.firstOrNull { it.name in layerNames }
                else -> null
            } ?: throw CamlException("No root layer in the CAML document")
            val root = layer(rootNode)
            resolvePropertyGroups(root)
            if (hiddenRoots.isNotEmpty()) root.walk { if (it.name in hiddenRoots) it.base.hidden = true }
            return CamlDocument(root, states, transitions, parallax, warnings)
        }

        private fun layer(node: XmlNode): Layer {
            if (++layerCount > MAX_LAYERS) throw CamlException("Too many layers")
            val kind = when (node.name) {
                "CALayer", "CAScrollLayer" -> LayerKind.PLAIN
                "CATransformLayer" -> LayerKind.TRANSFORM
                "CAGradientLayer" -> LayerKind.GRADIENT
                "CAEmitterLayer" -> LayerKind.EMITTER
                "CATextLayer" -> LayerKind.TEXT
                "CAReplicatorLayer" -> LayerKind.REPLICATOR
                "CABackdropLayer" -> LayerKind.BACKDROP
                else -> LayerKind.UNSUPPORTED
            }
            if (kind == LayerKind.UNSUPPORTED || kind == LayerKind.BACKDROP) warnings.add(node.name)
            val layer = Layer(node.attr("id") ?: "layer-$layerCount", node.attr("name").orEmpty(), kind)
            readProps(node, layer)
            when (kind) {
                LayerKind.GRADIENT -> readGradient(node, layer)
                LayerKind.EMITTER -> readEmitter(node, layer)
                LayerKind.TEXT -> readText(node, layer)
                LayerKind.REPLICATOR -> {
                    layer.instanceCount = (number(node, "instanceCount") ?: 1f).toInt().coerceIn(0, 200)
                    layer.instanceDelay = (number(node, "instanceDelay") ?: 0f).toDouble()
                    layer.instanceTransform = property(node, "instanceTransform")?.let { Transform.toMatrix(it) }
                }
                else -> Unit
            }
            for (child in node.children) {
                when (child.name) {
                    "sublayers" -> child.children.filter { it.name in layerNames }
                        .mapTo(layer.sublayers) { layer(it) }
                    "animations" -> child.children.forEach { animation(it)?.let(layer.animations::add) }
                    "compositingFilter" -> blend(child, layer)
                    "filters" -> child.children.forEach { filter(it, layer) }
                    "states" -> readStates(child)
                    "stateTransitions" -> readTransitions(child)
                    "style" -> readStyle(child)
                    "mask" -> warnings.add("mask layer")
                    "scriptComponents" -> if (child.children.isNotEmpty()) warnings.add("script")
                    "backgroundFilters" -> if (child.children.isNotEmpty()) warnings.add("backgroundFilters")
                }
            }
            return layer
        }

        private fun property(node: XmlNode, key: String): String? =
            node.attr(key) ?: node.child(key)?.let { it.attr("value") ?: it.text.trim().ifEmpty { null } }

        private fun number(node: XmlNode, key: String): Float? =
            parseNumber(property(node, key))?.toFloat()?.takeIf { it.isFinite() }

        private fun flag(node: XmlNode, key: String): Boolean = (number(node, key) ?: 0f) != 0f

        private fun numbers(node: XmlNode, key: String): FloatArray = parseNumbers(property(node, key))

        private fun color(node: XmlNode, key: String): FloatArray? {
            node.attr(key)?.let { return color(it, null) }
            val child = node.child(key) ?: return null
            return colorNode(child.children.firstOrNull { it.name == "CGColor" } ?: child)
        }

        private fun colorNode(node: XmlNode): FloatArray? =
            color(node.attr("value") ?: node.text, node.attr("opacity") ?: node.attr("alpha"))

        private fun color(text: String?, opacity: String?): FloatArray? {
            val n = parseNumbers(text)
            val alpha = parseNumber(opacity)?.toFloat() ?: 1f
            return when (n.size) {
                1 -> floatArrayOf(n[0], n[0], n[0], alpha)
                2 -> floatArrayOf(n[0], n[0], n[0], n[1] * alpha)
                3 -> floatArrayOf(n[0], n[1], n[2], alpha)
                4 -> floatArrayOf(n[0], n[1], n[2], n[3] * alpha)
                else -> null
            }
        }

        private fun readProps(node: XmlNode, layer: Layer) {
            val p = layer.base
            numbers(node, "bounds").takeIf { it.size >= 4 }?.let { p.set(KeyPath.BOUNDS, it) }
            numbers(node, "position").takeIf { it.size >= 2 }?.let { p.set(KeyPath.POSITION, it) }
            numbers(node, "anchorPoint").takeIf { it.size >= 2 }?.let { p.set(KeyPath.ANCHOR, it) }
            number(node, "zPosition")?.let { p.z = it }
            number(node, "opacity")?.let { p.opacity = it.coerceIn(0f, 1f) }
            p.hidden = flag(node, "hidden")
            property(node, "transform")?.let { p.transform.set(Transform.parse(it)) }
            for ((name, value) in node.attributes) {
                if (!name.startsWith("transform.")) continue
                val key = KeyPath.of(name) ?: continue
                parseNumbers(value).takeIf { it.isNotEmpty() }?.let { p.set(key, it) }
            }
            color(node, "backgroundColor")?.let { p.background = it }
            color(node, "borderColor")?.let { p.borderColor = it }
            number(node, "borderWidth")?.let { p.borderWidth = it }
            number(node, "cornerRadius")?.let { p.cornerRadius = it }
            p.contents = imageSource(node.child("contents"))
            layer.masksToBounds = flag(node, "masksToBounds")
            layer.geometryFlipped = flag(node, "geometryFlipped")
            layer.mirrored = flag(node, "flipsHorizontalAxis")
            layer.speed = number(node, "speed") ?: 1f
            layer.beginTime = (number(node, "beginTime") ?: 0f).toDouble()
            layer.timeOffset = (number(node, "timeOffset") ?: 0f).toDouble()
            layer.contentsGravity = property(node, "contentsGravity") ?: "resize"
            layer.sublayerTransform = property(node, "sublayerTransform")?.let { Transform.toMatrix(it) }
        }

        private fun imageSource(node: XmlNode?): String? {
            if (node == null) return null
            val source = node.attr("src") ?: node.children.firstOrNull { it.name == "CGImage" }?.attr("src")
            return source?.trim()?.ifEmpty { null }
        }

        private fun readGradient(node: XmlNode, layer: Layer) {
            val p = layer.base
            numbers(node, "startPoint").takeIf { it.size >= 2 }?.let { p.set(KeyPath.START_POINT, it) }
            numbers(node, "endPoint").takeIf { it.size >= 2 }?.let { p.set(KeyPath.END_POINT, it) }
            node.child("colors")?.let { p.colors = colorList(it) }
            p.locations = node.child("locations")?.children.orEmpty()
                .mapNotNull { parseNumber(it.attr("value"))?.toFloat() }.toFloatArray()
            layer.gradientType = when (property(node, "type")) {
                "radial" -> GradientType.RADIAL
                "conic" -> GradientType.CONIC
                else -> GradientType.AXIAL
            }
        }

        private fun colorList(node: XmlNode): FloatArray =
            node.children.mapNotNull { colorNode(it) }.flatMap { it.asList() }.toFloatArray()

        private fun readEmitter(node: XmlNode, layer: Layer) {
            val p = layer.base
            numbers(node, "emitterPosition").takeIf { it.size >= 2 }?.let { p.set(KeyPath.EMITTER_POSITION, it) }
            numbers(node, "emitterSize").takeIf { it.size >= 2 }?.let { p.set(KeyPath.EMITTER_SIZE, it) }
            number(node, "birthRate")?.let { p.birthRate = it }
            layer.emitterShape = property(node, "emitterShape") ?: "point"
            layer.emitterMode = property(node, "emitterMode") ?: "volume"
            layer.additive = property(node, "renderMode") == "additive"
            layer.cells = node.child("emitterCells")?.children.orEmpty()
                .filter { it.name == "CAEmitterCell" }.take(32).map { cell(it) }
        }

        private fun cell(node: XmlNode): EmitterCell {
            fun n(key: String, default: Float = 0f) = number(node, key) ?: default
            if (node.child("emitterCells")?.children?.isNotEmpty() == true) warnings.add("nested emitter cells")
            return EmitterCell(
                contents = imageSource(node.child("contents")),
                contentsScale = n("contentsScale", 1f).takeIf { it > 0 } ?: 1f,
                birthRate = n("birthRate"),
                lifetime = n("lifetime"),
                lifetimeRange = n("lifetimeRange"),
                velocity = n("velocity"),
                velocityRange = n("velocityRange"),
                emissionLongitude = n("emissionLongitude"),
                emissionRange = n("emissionRange"),
                xAcceleration = n("xAcceleration"),
                yAcceleration = n("yAcceleration"),
                scale = n("scale", 1f),
                scaleRange = n("scaleRange"),
                scaleSpeed = n("scaleSpeed"),
                spin = n("spin"),
                spinRange = n("spinRange"),
                color = color(node, "color") ?: floatArrayOf(1f, 1f, 1f, 1f),
                colorRange = floatArrayOf(n("redRange"), n("greenRange"), n("blueRange"), n("alphaRange")),
                colorSpeed = floatArrayOf(n("redSpeed"), n("greenSpeed"), n("blueSpeed"), n("alphaSpeed")),
            )
        }

        private fun readText(node: XmlNode, layer: Layer) {
            layer.text = TextSpec(
                text = (node.child("string")?.let { it.attr("value") ?: it.text } ?: node.attr("string")).orEmpty()
                    .take(10_000),
                font = property(node, "font").orEmpty(),
                size = number(node, "fontSize") ?: 36f,
                color = color(node, "foregroundColor") ?: floatArrayOf(1f, 1f, 1f, 1f),
                alignment = property(node, "alignmentMode") ?: "natural",
                wrapped = flag(node, "wrapped"),
            )
        }

        private fun blend(node: XmlNode, layer: Layer) {
            val raw = node.attr("filter") ?: node.attr("value") ?: node.attr("name") ?: return
            val name = raw.removeSuffix("BlendMode").removeSuffix("Compositing")
            if (name in supportedBlends) {
                layer.blendMode = name.takeUnless { it == "normal" || it == "sourceOver" }
            } else {
                warnings.add("blend $raw")
            }
        }

        private fun filter(node: XmlNode, layer: Layer) {
            if (parseNumber(node.attr("enabled") ?: "1") == 0.0) return
            val type = node.attr("filter") ?: node.attr("type") ?: return
            if (type !in supportedFilters) {
                warnings.add("filter $type")
                if (type == "vibrantColorMatrix") layer.filtersBackdrop = true
                return
            }
            val amount = listOf("inputRadius", "inputAngle", "inputAmount", "inputIntensity")
                .firstNotNullOfOrNull { number(node, it) } ?: if (type == "colorInvert") 1f else return
            layer.filters.add(LayerFilter(type, amount))
        }

        private fun animation(node: XmlNode): PropertyAnimation? {
            val type = node.attr("type") ?: node.name
            if (type == "CAAnimationGroup") {
                warnings.add(type)
                return null
            }
            val path = property(node, "keyPath")
            val key = KeyPath.of(path)
            if (key == null) {
                warnings.add("animation of ${path.orEmpty()}")
                return null
            }
            val valueNodes = node.child("values")?.children
                ?: listOfNotNull(node.child("fromValue"), node.child("toValue")).map { wrapper ->
                    wrapper.children.firstOrNull() ?: wrapper
                }
            val images = if (key == KeyPath.CONTENTS) valueNodes.mapNotNull { imageSource(it) ?: it.attr("src") } else emptyList()
            val values = if (key == KeyPath.CONTENTS) emptyList() else valueNodes.mapNotNull { value(key, it) }
            if (images.isEmpty() && values.isEmpty()) return null
            val raw = { name: String -> parseNumber(property(node, name)) }
            return PropertyAnimation(
                key = key,
                values = values,
                images = images,
                keyTimes = node.child("keyTimes")?.children.orEmpty()
                    .mapNotNull { parseNumber(it.attr("value") ?: it.text)?.toFloat() },
                duration = (raw("duration") ?: 0.25).takeIf { it.isFinite() && it > 0 } ?: 0.25,
                autoreverses = flag(node, "autoreverses"),
                repeatCount = raw("repeatCount") ?: 1.0,
                repeatDuration = raw("repeatDuration") ?: 0.0,
                speed = raw("speed") ?: 1.0,
                beginTime = raw("beginTime")?.takeIf { it.isFinite() && it > 1e-9 } ?: 0.0,
                timeOffset = raw("timeOffset") ?: 0.0,
                mode = when (property(node, "calculationMode")) {
                    "discrete" -> CalculationMode.DISCRETE
                    "paced", "cubicPaced" -> CalculationMode.PACED
                    "cubic" -> CalculationMode.CUBIC
                    else -> CalculationMode.LINEAR
                },
                timing = TimingCurve.named(property(node, "timingFunction")),
                segmentTiming = node.child("timingFunctions")?.children.orEmpty()
                    .map { TimingCurve.named(it.attr("name") ?: it.attr("value") ?: it.attr("controlPoints")) },
                fillForwards = property(node, "fillMode") in setOf("forwards", "both"),
                fillBackwards = property(node, "fillMode") in setOf("backwards", "both"),
                additive = flag(node, "additive"),
            )
        }

        private fun value(key: KeyPath, node: XmlNode): FloatArray? {
            if (key == KeyPath.COLORS) return colorList(node).takeIf { it.isNotEmpty() }
            if (key == KeyPath.LOCATIONS) {
                return node.children.mapNotNull { parseNumber(it.attr("value"))?.toFloat() }.toFloatArray()
            }
            if (key.isColor) return colorNode(node)
            if (key == KeyPath.TRANSFORM) return Transform.toMatrixOrNumbers(node.attr("value").orEmpty())
            val parsed = parseNumbers(node.attr("value") ?: node.text)
            return parsed.takeIf { it.size >= key.components && it.all { v -> v.isFinite() } }
        }

        private fun readStates(node: XmlNode) {
            for (state in node.children) {
                if (state.name != "LKState") continue
                val list = states.getOrPut(state.attr("name") ?: continue) { ArrayList() }
                for (element in state.child("elements")?.children.orEmpty()) {
                    if (element.name != "LKStateSetValue") {
                        warnings.add(element.name)
                        continue
                    }
                    val path = element.attr("keyPath")
                    val key = KeyPath.of(path)
                    if (key == null || key == KeyPath.CONTENTS || key == KeyPath.TRANSFORM) {
                        warnings.add("state value for ${path.orEmpty()}")
                        continue
                    }
                    val value = element.child("value")?.let { value(key, it) } ?: continue
                    list.add(StateValue(element.attr("targetId") ?: continue, key, value))
                }
            }
        }

        private fun readTransitions(node: XmlNode) {
            for (transition in node.children) {
                if (transition.name != "LKStateTransition") continue
                val elements = transition.child("elements")?.children.orEmpty().mapNotNull { element ->
                    val key = KeyPath.of(element.attr("key") ?: element.child("animation")?.attr("keyPath"))
                    val target = element.attr("targetId")
                    val curve = element.child("animation")?.let { curve(it) }
                    if (key != null && target != null && curve != null) {
                        TransitionElement(target, key, curve)
                    } else {
                        null
                    }
                }
                transitions.add(
                    StateTransition(transition.attr("fromState") ?: "*", transition.attr("toState") ?: "*", elements),
                )
            }
        }

        private fun curve(node: XmlNode): TransitionCurve {
            val delay = parseNumber(property(node, "beginTime"))?.takeIf { it.isFinite() && it in 0.0..60.0 } ?: 0.0
            if (node.attr("type") == "CASpringAnimation") {
                return SpringCurve(
                    mass = (number(node, "mass") ?: 1f).toDouble(),
                    stiffness = (number(node, "stiffness") ?: 100f).toDouble(),
                    damping = (number(node, "damping") ?: 10f).toDouble(),
                    initialVelocity = (number(node, "velocity") ?: 0f).toDouble(),
                    delay = delay,
                )
            }
            val timing = property(node, "timingFunction") ?: "default"
            return TimedCurve((number(node, "duration") ?: 0.25f).toDouble(), TimingCurve.named(timing), delay)
        }

        private fun readStyle(node: XmlNode) {
            node.child("wallpaperParallaxGroups")?.let { readParallax(it) }
            node.child("wallpaperPropertyGroups")?.let { propertyGroups.addAll(it.children) }
            val screens = node.child("wallpapers")?.children.orEmpty()
            if (screens.isEmpty()) return
            val chosen = screens.minByOrNull { screen ->
                val w = number(screen, "idealWidth") ?: 1f
                val h = number(screen, "idealHeight") ?: 1f
                kotlin.math.abs(w / maxOf(h, 1f) - PHONE_ASPECT)
            } ?: return
            val roots = { screen: XmlNode ->
                listOfNotNull(property(screen, "backgroundLayerName"), property(screen, "floatingLayerName"))
            }
            for (screen in screens) if (screen !== chosen) hiddenRoots.addAll(roots(screen))
            hiddenRoots.removeAll(roots(chosen).toSet())
            for (prefix in listOf("background", "floating")) {
                chosen.child("${prefix}ParallaxGroups")?.let { readParallax(it) }
                chosen.child("${prefix}PropertyGroups")?.let { propertyGroups.addAll(it.children) }
            }
        }

        private fun readParallax(node: XmlNode) {
            for (group in node.children) {
                val key = KeyPath.of(property(group, "keyPath")) ?: continue
                if (key.components != 1) continue
                parallax.add(
                    Parallax(
                        layerName = property(group, "layerName") ?: continue,
                        key = key,
                        horizontal = property(group, "axis") != "y",
                        min = number(group, "mapMinTo") ?: continue,
                        max = number(group, "mapMaxTo") ?: continue,
                    ),
                )
            }
        }

        private fun resolvePropertyGroups(root: Layer) {
            if (propertyGroups.isEmpty()) return
            val byName = HashMap<String, MutableList<Layer>>()
            root.walk { byName.getOrPut(it.name) { ArrayList() }.add(it) }
            for (group in propertyGroups) {
                val key = KeyPath.of(property(group, "keyPath"))
                if (key == null || key == KeyPath.CONTENTS || key == KeyPath.TRANSFORM) {
                    warnings.add("state value for ${property(group, "keyPath")}")
                    continue
                }
                val targets = byName[property(group, "layerName")].orEmpty()
                for ((suffix, scene) in listOf("lock" to Scene.LOCKED, "home" to Scene.HOME, "sleep" to Scene.SLEEP)) {
                    val node = group.child("v_$suffix") ?: group.child("portrait_$suffix") ?: continue
                    val value = value(key, node) ?: continue
                    val list = states.getOrPut(scene.stateName) { ArrayList() }
                    targets.forEach { list.add(StateValue(it.id, key, value)) }
                }
            }
        }
    }

    private const val PHONE_ASPECT = 0.46f

    fun cleanPath(source: String): String {
        val path = source.removePrefix("file://").trimStart('/')
        return if ('%' in path) runCatching { URLDecoder.decode(path.replace("+", "%2B"), "UTF-8") }.getOrDefault(path) else path
    }
}
