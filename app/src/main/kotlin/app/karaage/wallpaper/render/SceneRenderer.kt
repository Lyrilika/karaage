package app.karaage.wallpaper.render

import android.graphics.Bitmap
import android.opengl.GLES30
import app.karaage.wallpaper.animation.CalculationMode
import app.karaage.wallpaper.animation.EmitterSimulation
import app.karaage.wallpaper.animation.Scene
import app.karaage.wallpaper.animation.StateController
import app.karaage.wallpaper.animation.evaluate
import app.karaage.wallpaper.math.Mat4
import app.karaage.wallpaper.render.gl.Target
import app.karaage.wallpaper.render.texture.ImageDecoding
import app.karaage.wallpaper.render.texture.Slot
import app.karaage.wallpaper.render.texture.Strip
import app.karaage.wallpaper.render.texture.TextRaster
import app.karaage.wallpaper.render.texture.Texture
import app.karaage.wallpaper.render.texture.TextureStore
import app.karaage.wallpaper.scene.KeyPath
import app.karaage.wallpaper.scene.Layer
import app.karaage.wallpaper.scene.LayerFilter
import app.karaage.wallpaper.scene.LayerKind
import app.karaage.wallpaper.scene.Parallax
import app.karaage.wallpaper.scene.Props
import app.karaage.wallpaper.scene.SceneDocument
import app.karaage.wallpaper.scene.WallpaperScene
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.IdentityHashMap
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

class SceneRenderer(scene: WallpaperScene) {
    private class Part(val source: SceneDocument) {
        val controller = StateController(source.document)
        val root: Layer = source.document.root
        val parallax: Map<String, List<Parallax>> = source.document.parallax.groupBy { it.layerName }
        val emitters = HashMap<Layer, EmitterSimulation>()
        val sizes = HashMap<Layer, FloatArray>()
        val frames = HashMap<Layer, Slot>()
        val strips = HashMap<Layer, Strip>()
        val pinned = ArrayList<Slot>()
        val world = Mat4()

        init {
            root.walk { layer ->
                if (layer.kind == LayerKind.EMITTER && layer.cells.isNotEmpty()) emitters[layer] = EmitterSimulation(layer)
                if (layer.name in parallax) layer.steered = true
            }
        }
    }

    private val parts = scene.documents.map { Part(it) }
    private val textures = TextureStore()
    private val painter = Painter()
    private val texts = HashMap<Layer, Texture>()
    private val filters = IdentityHashMap<List<LayerFilter>, Boolean>()
    private val matrices = ArrayList<Mat4>()
    private var depth = 0
    private var next = DisplayList()
    private var shown = DisplayList()
    private var width = 0
    private var height = 0
    private var left = 0
    private var bottom = 0
    private var right = 0
    private var top = 0
    private var time = 0.0
    private var fresh = false
    private var matched = 0
    private var visits = 0

    var tiltX = 0f
    var tiltY = 0f

    var animates = true
        private set
    var smooth = true
        private set
    var cycle = 0.0
        private set
    val isLoading: Boolean get() = textures.isLoading

    fun resize(w: Int, h: Int) {
        if (w == width && h == height) return
        width = w
        height = h
        fresh = false
        painter.resize(w, h, next, shown)
        texts.values.forEach { GLES30.glDeleteTextures(1, intArrayOf(it.id), 0) }
        texts.clear()
        for (part in parts) {
            val p = part.root.base
            val canvas = part.source.canvas
            val scale = if (canvas.first > 0 && canvas.second > 0) max(w / canvas.first, h / canvas.second) else 1f
            part.world.setIdentity().translate(w / 2f, h / 2f).scale(scale, scale)
                .translate(-(p.boundsX + p.width / 2), -(p.boundsY + p.height / 2))
            measure(part, part.root, scale)
        }
    }

    private fun measure(part: Part, layer: Layer, inherited: Float) {
        fun largest(key: KeyPath, index: Int, start: Float): Float {
            var value = abs(start)
            layer.animations.filter { it.key == key }.forEach { a ->
                a.values.forEach { v -> v.getOrNull(index)?.let { value = max(value, abs(it)) } }
            }
            part.source.document.states.values.forEach { list ->
                list.forEach { if (it.targetId == layer.id && it.key == key) value = max(value, abs(it.value[index])) }
            }
            return value
        }
        val t = layer.base.transform
        val own = max(
            largest(KeyPath.SCALE, 0, max(abs(t.sx), abs(t.sy))),
            max(largest(KeyPath.SCALE_X, 0, 0f), largest(KeyPath.SCALE_Y, 0, 0f)),
        ).coerceIn(0.01f, 50f)
        val scale = inherited * own
        val w = max(largest(KeyPath.BOUNDS, 2, layer.base.width), largest(KeyPath.BOUNDS_WIDTH, 0, 0f)) * scale
        val h = max(largest(KeyPath.BOUNDS, 3, layer.base.height), largest(KeyPath.BOUNDS_HEIGHT, 0, 0f)) * scale
        part.sizes[layer] = floatArrayOf(w, h)
        layer.base.contents?.let { pin(part, it, w, h) }
        val images = layer.animations.flatMap { it.images }.distinct()
        if (images.size <= STATIC_FRAMES) images.forEach { pin(part, it, w, h) }
        layer.cells.forEach { cell -> cell.contents?.let { pin(part, it, MAX_PARTICLE_PIXELS, MAX_PARTICLE_PIXELS) } }
        layer.sublayers.forEach { measure(part, it, scale) }
    }

    private fun pin(part: Part, source: String, w: Float, h: Float) {
        val slot = textures.slot(part.source, source)
        if (!slot.pinned && slot.texture == null) {
            slot.pinned = true
            part.pinned.add(slot)
        }
        textures.request(slot, w, h)
    }

    fun isReady(): Boolean {
        textures.uploadReady()
        return parts.all { part -> part.pinned.all { it.isResolved } }
    }

    fun moveTo(target: Scene, dark: Boolean, now: Double, animated: Boolean) {
        parts.forEach { it.controller.moveTo(target, dark, now, animated) }
    }

    fun isTransitioning(now: Double): Boolean = parts.any { it.controller.isTransitioning(now) }

    fun trim() {
        textures.trim()
        forget()
    }

    fun forget() {
        painter.forget(next, shown)
        matched = 0
        fresh = false
    }

    fun update(now: Double): Boolean {
        textures.tick()
        textures.uploadReady()
        time = now
        depth = 0
        left = 0
        bottom = 0
        right = width
        top = height
        visits = 0
        animates = false
        smooth = false
        cycle = 0.0
        next.clear()
        for (part in parts) {
            val root = part.root
            val localTime = root.localTime(now)
            root.evaluate(part.controller, now, localTime)
            tilt(part, root)
            root.current.x = root.current.boundsX + root.current.anchorX * root.current.width
            root.current.y = root.current.boundsY + root.current.anchorY * root.current.height
            build(part, root, part.world, false, now, 1f, next, true)
        }
        if (fresh && next.matches(shown)) return false
        matched = min(matched, painter.carry(next, shown))
        val last = shown
        shown = next
        next = last
        fresh = true
        return true
    }

    fun render(target: Int = 0) {
        painter.draw(shown, matched, target)
        matched = shown.size
    }

    fun draw(now: Double, target: Int = 0, force: Boolean = false): Boolean {
        val changed = update(now)
        if (changed || force) render(target)
        return changed
    }

    private fun push(): Mat4 {
        if (depth == matrices.size) matrices.add(Mat4())
        return matrices[depth++]
    }

    private fun note(layer: Layer, layerTime: Double, visible: Boolean) {
        if (layer.speed == 0f) return
        for (a in layer.animations) {
            if (!visible && a.key != KeyPath.OPACITY && a.key != KeyPath.HIDDEN) continue
            if (!a.isRunning(layerTime)) continue
            animates = true
            val rate = abs(a.speed * layer.speed)
            val length = if (a.loops) a.duration * (if (a.autoreverses) 2 else 1) else a.activeDuration
            cycle = max(cycle, length / rate)
            val stepped = a.key == KeyPath.CONTENTS || a.key == KeyPath.HIDDEN || a.mode == CalculationMode.DISCRETE
            if (!stepped || a.count / a.duration * rate > MAX_STEPPED_RATE) smooth = true
        }
    }

    private fun build(
        part: Part,
        layer: Layer,
        parent: Mat4,
        flipped: Boolean,
        parentTime: Double,
        inherited: Float,
        out: DisplayList,
        base: Boolean,
    ) {
        if (++visits > MAX_VISITS) return
        val p = layer.current
        val layerTime = layer.localTime(parentTime)
        val visible = !p.hidden && p.opacity > 0f && layer.kind != LayerKind.UNSUPPORTED
        if (layer.animations.isNotEmpty()) note(layer, layerTime, visible)
        if (!visible) return
        val level = depth
        val m = push().set(parent)
        m.translate(p.x, p.y, if (layer.sublayerTransform != null) 0f else p.z)
        p.transform.applyTo(m)
        m.translate(-(p.anchorX * p.width + p.boundsX), -(p.anchorY * p.height + p.boundsY))

        val hasOwn = drawsOwnContent(layer, p)
        val hasChildren = layer.sublayers.isNotEmpty() && (layer.kind != LayerKind.REPLICATOR || layer.instanceCount > 0)
        val extras = layer.kind == LayerKind.EMITTER
        val mode = layer.blendMode
        val masks = layer.masksToBounds && (hasChildren || extras)
        val scissored = masks && p.cornerRadius <= 0f && isAxisAligned(m)
        val opacity = p.opacity * inherited
        val isolated = (hasChildren || extras) && (p.opacity < 1f || mode != null) ||
            masks && !scissored || layer.blurs ||
            layer.filters.isNotEmpty() && (hasChildren || extras) ||
            layer.isolates && layer.sublayers.any { it.cuts && !it.current.hidden }

        if (isolated) {
            group(part, layer, m, flipped, layerTime, opacity, mode, hasOwn, out)
        } else {
            if (hasOwn) own(part, layer, m, flipped, opacity, mode, layer.filters, layerTime, out, base)
            if (hasChildren || extras) {
                val l = left
                val b = bottom
                val r = right
                val t = top
                if (scissored) narrow(m, p)
                if (right > left && top > bottom) {
                    emitter(part, layer, m, layerTime, opacity, out)
                    children(part, layer, m, flipped, layerTime, out, base)
                }
                left = l
                bottom = b
                right = r
                top = t
            }
        }
        depth = level
    }

    private fun group(
        part: Part,
        layer: Layer,
        m: Mat4,
        flipped: Boolean,
        layerTime: Double,
        opacity: Float,
        mode: String?,
        hasOwn: Boolean,
        out: DisplayList,
    ) {
        val p = layer.current
        val op = out.add(OpKind.GROUP)
        val inner = op.children
        if (hasOwn) own(part, layer, m, flipped, 1f, null, emptyList(), layerTime, inner, false)
        emitter(part, layer, m, layerTime, 1f, inner)
        children(part, layer, m, flipped, layerTime, inner, false)
        op.opacity = opacity
        op.mode = mode
        op.filters = visibleFilters(layer.filters)
        op.mask = layer.masksToBounds
        if (layer.blurs) {
            for (filter in layer.filters) {
                if (filter.type != "gaussianBlur") continue
                val sigma = filter.amount * scaleOf(m)
                if (sigma >= MIN_SIGMA) op.sigma = sigma
            }
        }
        val visible = if (op.mask) {
            p.width > 0f && p.height > 0f && place(op, m, p, 1.5f / scaleOf(m))
        } else {
            placeFully(op)
            true
        }
        if (!visible || !cover(op, mode == "destIn")) out.removeLast()
    }

    private fun cover(op: Op, everything: Boolean): Boolean {
        val inner = op.children
        val area = op.area
        if (everything) {
            op.clip.copyInto(area)
            return true
        }
        area[0] = Int.MAX_VALUE
        area[1] = Int.MAX_VALUE
        area[2] = 0
        area[3] = 0
        for (i in 0 until inner.size) {
            val box = inner[i].box
            area[0] = min(area[0], box[0])
            area[1] = min(area[1], box[1])
            area[2] = max(area[2], box[2])
            area[3] = max(area[3], box[3])
        }
        if (area[2] <= area[0] || area[3] <= area[1]) return false
        val spread = if (op.sigma > 0f) Painter.blurFactor(op.sigma) * BLUR_REACH else 0
        val box = op.box
        box[0] = max(box[0], area[0] - spread)
        box[1] = max(box[1], area[1] - spread)
        box[2] = min(box[2], area[2] + spread)
        box[3] = min(box[3], area[3] + spread)
        return box[2] > box[0] && box[3] > box[1]
    }

    private fun drawsOwnContent(layer: Layer, p: Props): Boolean {
        if (layer.filtersBackdrop || layer.kind == LayerKind.TRANSFORM || p.width <= 0f || p.height <= 0f) return false
        return p.background[3] > 0f || p.contents != null || p.borderWidth > 0f ||
            layer.kind == LayerKind.GRADIENT && p.colors.isNotEmpty() || layer.text != null
    }

    private fun children(
        part: Part,
        layer: Layer,
        m: Mat4,
        flipped: Boolean,
        layerTime: Double,
        out: DisplayList,
        base: Boolean,
    ) {
        val sublayers = layer.sublayers
        if (sublayers.isEmpty()) return
        val p = layer.current
        val origin = push().set(m)
        val ax = p.boundsX + p.anchorX * p.width
        val ay = p.boundsY + p.anchorY * p.height
        layer.sublayerTransform?.let { origin.translate(ax, ay).multiply(it).translate(-ax, -ay) }
        if (layer.geometryFlipped) origin.translate(0f, 2 * p.boundsY + p.height).scale(1f, -1f)
        val parity = flipped != layer.geometryFlipped
        val copies = if (layer.kind == LayerKind.REPLICATOR) layer.instanceCount else 1
        for (copy in 0 until copies) {
            val childTime = layerTime - copy * layer.instanceDelay
            var ordered = true
            var previous = -Float.MAX_VALUE
            for (i in sublayers.indices) {
                val child = sublayers[i]
                child.evaluate(part.controller, time, child.localTime(childTime))
                tilt(part, child)
                if (child.current.z < previous) ordered = false
                previous = child.current.z
            }
            val sequence = if (ordered) sublayers else sublayers.sortedBy { it.current.z }
            for (i in sequence.indices) build(part, sequence[i], origin, parity, childTime, 1f, out, base)
            val step = layer.instanceTransform
            if (copy < copies - 1 && step != null) origin.translate(ax, ay).multiply(step).translate(-ax, -ay)
        }
    }

    private fun tilt(part: Part, layer: Layer) {
        if (part.parallax.isEmpty()) return
        for (link in part.parallax[layer.name] ?: return) {
            val amount = if (link.horizontal) tiltX else tiltY
            var value = link.min + (link.max - link.min) * (amount + 1) / 2
            if (link.key == KeyPath.ROTATION_X || link.key == KeyPath.ROTATION_Y || link.key == KeyPath.ROTATION_Z) {
                value += layer.current.get(link.key)!![0]
            }
            layer.current.set(link.key, floatArrayOf(value))
        }
    }

    private fun scaleOf(m: Mat4): Float {
        val a = m.m
        return max(sqrt(a[0] * a[0] + a[1] * a[1]), sqrt(a[4] * a[4] + a[5] * a[5])).coerceAtLeast(1e-4f)
    }

    private fun isAxisAligned(m: Mat4): Boolean {
        val a = m.m
        return abs(a[1]) <= 1e-4f && abs(a[4]) <= 1e-4f && a[3] == 0f && a[7] == 0f
    }

    private fun narrow(m: Mat4, p: Props) {
        val x0 = m.mapX(p.boundsX, p.boundsY)
        val x1 = m.mapX(p.boundsX + p.width, p.boundsY)
        val y0 = m.mapY(p.boundsX, p.boundsY)
        val y1 = m.mapY(p.boundsX, p.boundsY + p.height)
        left = max(left, Math.round(min(x0, x1)))
        bottom = max(bottom, Math.round(min(y0, y1)))
        right = min(right, Math.round(max(x0, x1)))
        top = min(top, Math.round(max(y0, y1)))
    }

    private fun clipTo(op: Op) {
        op.clip[0] = left
        op.clip[1] = bottom
        op.clip[2] = right
        op.clip[3] = top
        op.clip.copyInto(op.box)
    }

    private fun placeFully(op: Op) {
        clipTo(op)
        op.bounds[0] = 0f
        op.bounds[1] = 0f
        op.bounds[2] = width.toFloat()
        op.bounds[3] = height.toFloat()
    }

    private fun place(op: Op, m: Mat4, p: Props, pad: Float): Boolean {
        clipTo(op)
        m.m.copyInto(op.matrix)
        op.bounds[0] = p.boundsX
        op.bounds[1] = p.boundsY
        op.bounds[2] = p.width
        op.bounds[3] = p.height
        op.pad = pad
        op.radius = max(0f, p.cornerRadius)
        op.perspective = m.m[3] != 0f || m.m[7] != 0f
        var behind = false
        var x0 = Float.MAX_VALUE
        var y0 = Float.MAX_VALUE
        var x1 = -Float.MAX_VALUE
        var y1 = -Float.MAX_VALUE
        for (i in 0..3) {
            val x = if (i and 1 == 0) p.boundsX - pad else p.boundsX + p.width + pad
            val y = if (i and 2 == 0) p.boundsY - pad else p.boundsY + p.height + pad
            if (m.w(x, y) <= 0.01f) behind = true
            val px = m.mapX(x, y)
            val py = m.mapY(x, y)
            op.corners[i * 2] = px
            op.corners[i * 2 + 1] = py
            x0 = min(x0, px)
            x1 = max(x1, px)
            y0 = min(y0, py)
            y1 = max(y1, py)
        }
        if (!behind) {
            op.box[0] = max(left, floor(x0).toInt())
            op.box[1] = max(bottom, floor(y0).toInt())
            op.box[2] = min(right, ceil(x1).toInt())
            op.box[3] = min(top, ceil(y1).toInt())
        }
        return op.box[2] > op.box[0] && op.box[3] > op.box[1]
    }

    private fun visibleFilters(list: List<LayerFilter>): List<LayerFilter> {
        if (list.isEmpty()) return emptyList()
        return if (filters.getOrPut(list) { ColorFilters.combine(list) != null }) list else emptyList()
    }

    private fun own(
        part: Part,
        layer: Layer,
        m: Mat4,
        flipped: Boolean,
        opacity: Float,
        mode: String?,
        filters: List<LayerFilter>,
        layerTime: Double,
        out: DisplayList,
        base: Boolean,
    ) {
        val p = layer.current
        val texture = contentTexture(part, layer, p, layerTime)
        val op = out.add(OpKind.QUAD)
        if (!place(op, m, p, 1.5f / scaleOf(m))) {
            out.removeLast()
            return
        }
        op.opacity = opacity
        op.mode = mode
        op.mask = layer.masksToBounds
        op.background = p.background
        op.borderColor = p.borderColor
        op.borderWidth = p.borderWidth
        op.filters = visibleFilters(filters)
        if (texture != null) {
            op.texture = texture
            contentRect(layer, p, texture, m, op.rect)
            texture.crop?.let { shrink(op.rect, it, flipped, layer.mirrored) }
            op.flipped = flipped
            op.mirrored = layer.mirrored
        }
        if (layer.kind == LayerKind.GRADIENT && p.colors.size >= 4) {
            op.gradient = layer.gradientType
            op.colors = p.colors
            op.locations = p.locations
            op.line[0] = p.startX
            op.line[1] = p.startY
            op.line[2] = p.endX
            op.line[3] = p.endY
        }
        if (base && isSolid(op, m)) {
            op.solid = true
            out.dropBefore(out.size - 1)
        }
    }

    private fun isSolid(op: Op, m: Mat4): Boolean {
        if (op.opacity < 1f || op.radius > 0f || op.borderWidth > 0f || op.perspective) return false
        if (op.filters.isNotEmpty() || op.mode != null && op.mode != "normal") return false
        if (left > 0 || bottom > 0 || right < width || top < height || m.m[1] != 0f || m.m[4] != 0f) return false
        val x0 = m.mapX(op.bounds[0], op.bounds[1])
        val y0 = m.mapY(op.bounds[0], op.bounds[1])
        val x1 = m.mapX(op.bounds[0] + op.bounds[2], op.bounds[1] + op.bounds[3])
        val y1 = m.mapY(op.bounds[0] + op.bounds[2], op.bounds[1] + op.bounds[3])
        if (min(x0, x1) > EDGE || min(y0, y1) > EDGE) return false
        if (max(x0, x1) < width - EDGE || max(y0, y1) < height - EDGE) return false
        if (op.texture?.opaque == true && fills(op)) return true
        if (op.gradient == null) return op.background[3] >= 1f
        for (i in 3 until op.colors.size step 4) if (op.colors[i] < 1f) return false
        return true
    }

    private fun fills(op: Op): Boolean {
        val b = op.bounds
        val r = op.rect
        return r[0] <= b[0] && r[1] <= b[1] && r[0] + r[2] >= b[0] + b[2] && r[1] + r[3] >= b[1] + b[3]
    }

    private fun contentTexture(part: Part, layer: Layer, p: Props, layerTime: Double): Texture? {
        layer.text?.let { text ->
            return texts.getOrPut(layer) {
                val bitmap = TextRaster.draw(text, p.width, p.height, scaleOf(part.world))
                textures.upload(ImageDecoding.Decoded(bitmap, bitmap.width, bitmap.height), mipmaps = true).also { bitmap.recycle() }
            }
        }
        val source = p.contents ?: return null
        val size = part.sizes[layer]
        val w = size?.get(0) ?: p.width
        val h = size?.get(1) ?: p.height
        val slot = textures.slot(part.source, source)
        val last = part.frames[layer]
        val sequence = layer.sequence
        if (sequence != null && sequence.images.size > STATIC_FRAMES && (slot !== last || slot.texture == null)) {
            for (i in 0 until LOOK_AHEAD) {
                val image = sequence.imageAt(layerTime + i * LOOK_AHEAD_STEP) ?: continue
                textures.request(textures.slot(part.source, image), w, h, part.strips.getOrPut(layer) { Strip() })
            }
        }
        if (slot.texture != null) {
            part.frames[layer] = slot
            textures.touch(slot)
            return slot.texture
        }
        textures.request(slot, w, h)
        if (last != null) textures.touch(last)
        return last?.texture
    }

    private fun contentRect(layer: Layer, p: Props, texture: Texture, m: Mat4, out: FloatArray) {
        val gravity = layer.contentsGravity
        var cw = p.width
        var ch = p.height
        var fx = 0.5f
        var fy = 0.5f
        if (gravity != "resize") {
            val w = texture.sourceWidth.toFloat()
            val h = texture.sourceHeight.toFloat()
            when (gravity) {
                "resizeAspect" -> min(p.width / w, p.height / h).let { cw = w * it; ch = h * it }
                "resizeAspectFill" -> max(p.width / w, p.height / h).let { cw = w * it; ch = h * it }
                "center", "top", "bottom", "left", "right", "topLeft", "topRight", "bottomLeft", "bottomRight" -> {
                    val natural = if (layer.text != null) 1f / scaleOf(m) else 1f
                    cw = w * natural
                    ch = h * natural
                }
            }
            fx = if (gravity.contains("left", true)) 0f else if (gravity.contains("right", true)) 1f else 0.5f
            fy = if (gravity.contains("bottom", true)) 0f else if (gravity.contains("top", true)) 1f else 0.5f
        }
        out[0] = p.boundsX + (p.width - cw) * fx
        out[1] = p.boundsY + (p.height - ch) * fy
        out[2] = cw
        out[3] = ch
    }

    private fun shrink(rect: FloatArray, crop: FloatArray, flipped: Boolean, mirrored: Boolean) {
        val x = if (mirrored) 1f - crop[2] else crop[0]
        val y = if (flipped) crop[1] else 1f - crop[3]
        rect[0] += rect[2] * x
        rect[1] += rect[3] * y
        rect[2] *= crop[2] - crop[0]
        rect[3] *= crop[3] - crop[1]
    }

    private fun emitter(part: Part, layer: Layer, m: Mat4, layerTime: Double, opacity: Float, out: DisplayList) {
        if (layer.kind != LayerKind.EMITTER) return
        val simulation = part.emitters[layer] ?: return
        simulation.advance(layerTime, layer.current)
        if (layer.speed != 0f && simulation.isActive(layer.current)) {
            animates = true
            smooth = true
            cycle = Double.POSITIVE_INFINITY
        }
        if (simulation.isEmpty) return
        val op = out.add(OpKind.PARTICLES)
        clipTo(op)
        m.m.copyInto(op.matrix)
        op.opacity = opacity
        op.simulation = simulation
        op.additive = layer.additive
        op.sprites.clear()
        for (set in simulation.sets) {
            op.sprites.add(set.cell.contents?.let { textures.slot(part.source, it).texture })
        }
    }

    fun snapshot(w: Int, h: Int, now: Double): Bitmap {
        resize(w, h)
        val target = Target(w, h)
        draw(now, target.framebuffer, force = true)
        val pixels = ByteBuffer.allocateDirect(w * h * 4).order(ByteOrder.nativeOrder())
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, target.framebuffer)
        GLES30.glReadPixels(0, 0, w, h, GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, pixels)
        target.release()
        pixels.rewind()
        val raw = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        raw.copyPixelsFromBuffer(pixels)
        val upright = android.graphics.Matrix().apply { setScale(1f, -1f) }
        return Bitmap.createBitmap(raw, 0, 0, w, h, upright, false)
    }

    fun release() {
        painter.release(next, shown)
        textures.release()
        texts.values.forEach { GLES30.glDeleteTextures(1, intArrayOf(it.id), 0) }
        texts.clear()
    }

    private companion object {
        const val STATIC_FRAMES = 8
        const val LOOK_AHEAD = 8
        const val LOOK_AHEAD_STEP = 0.035
        const val MAX_PARTICLE_PIXELS = 512f
        const val MAX_STEPPED_RATE = 61.0
        const val MIN_SIGMA = 0.3f
        const val BLUR_REACH = 17
        const val EDGE = 0.01f
        const val MAX_VISITS = 20_000
    }
}
