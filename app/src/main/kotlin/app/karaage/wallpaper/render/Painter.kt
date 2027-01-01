package app.karaage.wallpaper.render

import android.opengl.GLES30
import android.opengl.Matrix
import android.util.SparseArray
import app.karaage.wallpaper.animation.ParticleSet
import app.karaage.wallpaper.math.Mat4
import app.karaage.wallpaper.render.gl.Blend
import app.karaage.wallpaper.render.gl.Pipeline
import app.karaage.wallpaper.render.gl.Program
import app.karaage.wallpaper.render.gl.Shaders
import app.karaage.wallpaper.render.gl.Target
import app.karaage.wallpaper.render.texture.Texture
import app.karaage.wallpaper.render.texture.TileMap
import app.karaage.wallpaper.scene.GradientType
import app.karaage.wallpaper.scene.LayerFilter
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.util.IdentityHashMap
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

class Painter {
    private class Spare(val target: Target, var age: Int)

    private class Shape(val array: Int, val buffer: Int, val opaque: Int, val mixed: Int, val edge: Int)

    private val pipeline = Pipeline()
    private val shapes = IdentityHashMap<TileMap, Array<Shape?>>()
    private val programs = SparseArray<Program>()
    private var particles: Program? = null
    private var blur: Program? = null
    private val colors = IdentityHashMap<List<LayerFilter>, ColorTransform>()
    private val spares = ArrayList<Spare>()
    private var liveBytes = 0L
    private var backdrop = 0
    private val buffers = IntArray(2)
    private val arrays = IntArray(2)
    private val toClip = Mat4()
    private val scratch = Mat4()
    private val stops = FloatArray(Shaders.MAX_STOPS * 4)
    private val locations = FloatArray(Shaders.MAX_STOPS)
    private var vertices = FloatArray(0)
    private var vertexBuffer: FloatBuffer = floats(0)
    private var width = 0
    private var height = 0
    private var framebuffer = 0
    private var originX = 0
    private var originY = 0
    private var baked: Target? = null
    private var bakedCount = 0
    private var steadyCount = 0
    private var steadyAge = 0
    private var fetching = 0

    init {
        GLES30.glGenBuffers(2, buffers, 0)
        GLES30.glGenVertexArrays(2, arrays, 0)
        GLES30.glBindVertexArray(arrays[0])
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, buffers[0])
        val quad = floats(16).apply {
            put(floatArrayOf(0f, 0f, -1f, -1f, 1f, 0f, 1f, -1f, 0f, 1f, -1f, 1f, 1f, 1f, 1f, 1f))
            position(0)
        }
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, 64, quad, GLES30.GL_STATIC_DRAW)
        attribute(0, 4, 16, 0)
        GLES30.glBindVertexArray(arrays[1])
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, buffers[1])
        attribute(0, 2, PARTICLE_STRIDE, 0)
        attribute(1, 2, PARTICLE_STRIDE, 8)
        attribute(2, 4, PARTICLE_STRIDE, 16)
        GLES30.glDisable(GLES30.GL_DEPTH_TEST)
        GLES30.glDisable(GLES30.GL_CULL_FACE)
        GLES30.glDisable(GLES30.GL_DITHER)
        fetching = supported ?: chooseFetch().also { supported = it }
    }

    private fun chooseFetch(): Int {
        val names = GLES30.glGetString(GLES30.GL_EXTENSIONS).orEmpty().split(' ')
        val candidate = when {
            "GL_EXT_shader_framebuffer_fetch" in names -> Shaders.FETCH
            "GL_ARM_shader_framebuffer_fetch" in names -> Shaders.FETCH_ARM
            else -> return 0
        }
        val works = runCatching {
            val expected = sample(0)
            val actual = sample(candidate)
            expected.indices.all { abs((expected[it].toInt() and 255) - (actual[it].toInt() and 255)) <= ROUNDING }
        }.getOrDefault(false)
        while (GLES30.glGetError() != GLES30.GL_NO_ERROR) continue
        return if (works) candidate else 0
    }

    private fun sample(mode: Int): ByteArray {
        fetching = mode
        resize(SAMPLE, SAMPLE)
        val target = Target(SAMPLE, SAMPLE)
        pipeline.reset()
        begin(target.framebuffer, 0, 0)
        GLES30.glDisable(GLES30.GL_SCISSOR_TEST)
        GLES30.glClearColor(0.2f, 0.5f, 0.7f, 1f)
        GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT)
        GLES30.glEnable(GLES30.GL_SCISSOR_TEST)
        for ((i, name) in listOf("luminosity", "lighten", "overlay").withIndex()) {
            val op = Op()
            Matrix.setIdentityM(op.matrix, 0)
            op.mode = name
            op.pad = 1f
            op.bounds[0] = i.toFloat()
            op.bounds[2] = SAMPLE - i.toFloat()
            op.bounds[3] = SAMPLE.toFloat()
            op.background = floatArrayOf(0.9f - i * 0.3f, 0.3f, 0.1f + i * 0.4f, 0.6f)
            op.clip[2] = SAMPLE
            op.clip[3] = SAMPLE
            op.clip.copyInto(op.box)
            content(op)
        }
        val pixels = ByteBuffer.allocateDirect(SAMPLE * SAMPLE * 4)
        GLES30.glReadPixels(0, 0, SAMPLE, SAMPLE, GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, pixels)
        target.release()
        forget()
        width = 0
        height = 0
        return ByteArray(pixels.capacity()).also { pixels.get(it) }
    }

    private fun attribute(index: Int, size: Int, stride: Int, offset: Int) {
        GLES30.glEnableVertexAttribArray(index)
        GLES30.glVertexAttribPointer(index, size, GLES30.GL_FLOAT, false, stride, offset)
    }

    fun resize(w: Int, h: Int, vararg lists: DisplayList) {
        width = w
        height = h
        toClip.setIdentity().translate(-1f, -1f).scale(2f / w, 2f / h)
        forget(*lists)
    }

    fun forget(vararg lists: DisplayList) {
        lists.forEach { list ->
            list.everyPooled {
                it.target?.release()
                it.target = null
            }
        }
        spares.forEach { it.target.release() }
        spares.clear()
        baked?.release()
        baked = null
        bakedCount = 0
        steadyCount = 0
        steadyAge = 0
        liveBytes = 0
        if (backdrop != 0) GLES30.glDeleteTextures(1, intArrayOf(backdrop), 0)
        backdrop = 0
    }

    fun carry(next: DisplayList, last: DisplayList): Int {
        var prefix = 0
        for (i in 0 until min(next.size, last.size)) {
            val fresh = next[i]
            val old = last[i]
            if (fresh.matches(old)) {
                next.trade(last, i)
                old.nested?.everyPooled { recycle(it) }
                if (prefix == i) prefix++
            } else if (fresh.kind == OpKind.GROUP && old.kind == OpKind.GROUP) {
                if (fresh.contentMatches(old)) {
                    fresh.adopt(old)
                    fresh.nested?.everyPooled { recycle(it) }
                } else {
                    carry(fresh.children, old.children)
                }
            }
        }
        last.everyPooled { recycle(it) }
        return prefix
    }

    private fun recycle(op: Op) {
        op.target?.let { spares.add(Spare(it, 0)) }
        op.target = null
    }

    private fun acquire(w: Int, h: Int): Target {
        for (i in spares.indices.reversed()) {
            val target = spares[i].target
            if (target.width == w && target.height == h) {
                spares.removeAt(i)
                return target
            }
        }
        return Target(w, h).also {
            liveBytes += it.bytes
            pipeline.forgetTextures()
        }
    }

    private fun retire() {
        for (i in spares.indices.reversed()) {
            val spare = spares[i]
            if (++spare.age <= SPARE_FRAMES) continue
            liveBytes -= spare.target.bytes
            spare.target.release()
            spares.removeAt(i)
        }
    }

    fun draw(list: DisplayList, matched: Int, target: Int) {
        pipeline.reset()
        if (matched < bakedCount) bakedCount = 0
        if (matched < steadyCount) {
            steadyCount = matched
            steadyAge = 0
        } else if (++steadyAge >= BAKE_AFTER) {
            if (steadyCount > bakedCount && isWorthBaking(list, steadyCount)) bake(list, steadyCount)
            steadyCount = matched
            steadyAge = 0
        }
        prepare(list, bakedCount)
        begin(target, 0, 0)
        GLES30.glDisable(GLES30.GL_SCISSOR_TEST)
        GLES30.glClearColor(0f, 0f, 0f, 1f)
        GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT)
        val base = baked
        if (bakedCount > 0 && base != null) {
            copy(base)
        } else if (base != null) {
            base.release()
            baked = null
        }
        GLES30.glEnable(GLES30.GL_SCISSOR_TEST)
        paint(list, bakedCount, list.size)
        retire()
    }

    private fun isWorthBaking(list: DisplayList, count: Int): Boolean {
        var covered = 0L
        for (i in 0 until count) {
            val op = list[i]
            val area = (op.box[2] - op.box[0]).toLong() * (op.box[3] - op.box[1])
            covered += if (Blend.code(op.mode) != 0) area * 3 else area
        }
        return covered > width.toLong() * height * 3 / 2
    }

    private fun bake(list: DisplayList, count: Int) {
        prepare(list, 0, count)
        val target = baked ?: Target(width, height).also {
            baked = it
            pipeline.forgetTextures()
        }
        begin(target.framebuffer, 0, 0)
        GLES30.glDisable(GLES30.GL_SCISSOR_TEST)
        GLES30.glClearColor(0f, 0f, 0f, 1f)
        GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT)
        GLES30.glEnable(GLES30.GL_SCISSOR_TEST)
        paint(list, 0, count)
        bakedCount = count
        for (i in 0 until count) recycle(list[i])
    }

    private fun copy(source: Target) {
        val program = program(Shaders.GROUP)
        pipeline.replace()
        pipeline.use(program)
        everywhere(program)
        program.opacity.set(1f)
        program.mask.set(0)
        program.hasColorMatrix.set(0)
        program.shift.set(0, 0)
        pipeline.texture(0, source.texture)
        quad()
    }

    private fun everywhere(program: Program) {
        program.matrix.matrix(toClip.m)
        program.area.set(0f, 0f, width.toFloat(), height.toFloat())
        program.pad.set(0f, 0f)
    }

    private fun prepare(list: DisplayList, from: Int, to: Int = list.size) {
        for (i in from until to) {
            val op = list[i]
            if (op.kind == OpKind.GROUP && op.target == null && liveBytes < GROUP_BUDGET) render(op)
        }
    }

    private fun begin(target: Int, x: Int, y: Int) {
        framebuffer = target
        originX = x
        originY = y
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, target)
        GLES30.glViewport(-x, -y, width, height)
    }

    private fun render(op: Op) {
        val inner = op.children
        prepare(inner, 0)
        val area = op.area
        val blurred = op.sigma > 0f
        val x = if (blurred) 0 else area[0]
        val y = if (blurred) 0 else area[1]
        val w = if (blurred) width else roomy(area[2] - x, width)
        val h = if (blurred) height else roomy(area[3] - y, height)
        val target = acquire(w, h)
        begin(target.framebuffer, x, y)
        GLES30.glDisable(GLES30.GL_SCISSOR_TEST)
        GLES30.glClearColor(0f, 0f, 0f, 0f)
        GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT)
        GLES30.glEnable(GLES30.GL_SCISSOR_TEST)
        paint(inner, 0, inner.size)
        op.origin[0] = x
        op.origin[1] = y
        op.target = if (blurred) blurred(target, op.sigma, op.box) else target
    }

    private fun roomy(size: Int, limit: Int): Int = min(limit, (size + ROOM - 1) / ROOM * ROOM)

    private fun paint(list: DisplayList, from: Int, to: Int) {
        for (i in from until to) {
            val op = list[i]
            when (op.kind) {
                OpKind.QUAD -> content(op)
                OpKind.PARTICLES -> particles(op)
                OpKind.GROUP -> {
                    val inline = op.target == null
                    if (inline) {
                        val outer = framebuffer
                        val x = originX
                        val y = originY
                        render(op)
                        begin(outer, x, y)
                    }
                    composite(op)
                    if (inline) recycle(op)
                }
            }
        }
    }

    private fun scissor(box: IntArray) {
        pipeline.scissor(box[0] - originX, box[1] - originY, box[2] - box[0], box[3] - box[1])
    }

    private fun program(variant: Int): Program = programs[variant]
        ?: Program(Shaders.LAYER_VERTEX, Shaders.layerFragment(variant)).also { programs.put(variant, it) }

    private fun blending(code: Int): Int = if (code == 0) 0 else Shaders.blending(code) or fetching

    private fun content(op: Op) {
        val code = Blend.code(op.mode)
        val texture = op.texture
        scissor(op.clip)
        if (op.solid && texture != null && texture.opaque) {
            pipeline.replace()
            image(op, texture, 1f)
            quad()
            return
        }
        val variant = blending(code) or (if (op.gradient != null) Shaders.GRADIENT else 0)
        val shape = shape(op)
        if (shape == null) {
            mix(op, code)
            layer(op, program(variant), false)
            quad()
            return
        }
        val inner = shape.opaque + shape.mixed
        pipeline.array(shape.array)
        if (texture != null && code == 0 && op.filters.isEmpty()) {
            val replaces = op.opacity >= 1f && (op.mode == null || op.mode == "normal")
            image(op, texture, op.opacity)
            if (replaces && shape.opaque > 0) {
                pipeline.replace()
                triangles(0, shape.opaque)
                mix(op, 0)
                triangles(shape.opaque, shape.mixed)
            } else {
                mix(op, 0)
                triangles(0, inner)
            }
        } else {
            mix(op, code)
            if (code == 0 && covers(op)) pipeline.replace()
            layer(op, program(variant or Shaders.INNER), true)
            triangles(0, inner)
            if (code == 0) mix(op, 0)
        }
        if (shape.edge > 0) {
            layer(op, program(variant), true)
            triangles(inner, shape.edge)
        }
    }

    private fun covers(op: Op): Boolean {
        if (op.texture != null || op.opacity < 1f || op.filters.isNotEmpty()) return false
        if (op.mode != null && op.mode != "normal") return false
        if (op.gradient == null) return op.background[3] >= 1f
        for (i in 3 until op.colors.size step 4) if (op.colors[i] < 1f) return false
        return true
    }

    private fun shape(op: Op): Shape? {
        if (op.perspective || op.pad <= 0f || op.borderWidth > 0f || op.mode == "destIn") return null
        val texture = op.texture
        if (texture != null && (op.background[3] > 0f || op.gradient != null)) return null
        if (op.radius > 0f && (op.mask || texture == null)) return null
        val m = op.matrix
        val across = hypot(m[0], m[1])
        val up = hypot(m[4], m[5])
        if (min(across, up) < max(across, up) * 0.5f) return null
        if (abs(m[0] * m[4] + m[1] * m[5]) > across * up * 0.2f) return null
        val area = if (texture != null) op.rect else op.bounds
        val w = area[2] * across
        val h = area[3] * up
        if (!(w >= SMALLEST && h >= SMALLEST)) return null
        if (texture == null) return shape(TileMap.WHOLE, true)
        val tiles = texture.tiles ?: return null
        if (texture.mipmapped && (texture.width > w * FINEST || texture.height > h * FINEST)) return null
        val slack = op.pad / 2
        val b = op.bounds
        if (area[0] < b[0] - slack || area[0] + area[2] > b[0] + b[2] + slack) return null
        if (area[1] < b[1] - slack || area[1] + area[3] > b[1] + b[3] + slack) return null
        return shape(tiles, m[1] == 0f && m[4] == 0f)
    }

    private fun shape(tiles: TileMap, merged: Boolean): Shape {
        if (shapes.size > MAX_SHAPES) forgetShapes()
        val pair = shapes.getOrPut(tiles) { arrayOfNulls(2) }
        val index = if (merged) 1 else 0
        return pair[index] ?: upload(Mesh.of(tiles, merged)).also { pair[index] = it }
    }

    private fun upload(mesh: Mesh): Shape {
        val array = IntArray(1)
        val buffer = IntArray(1)
        GLES30.glGenVertexArrays(1, array, 0)
        GLES30.glGenBuffers(1, buffer, 0)
        pipeline.array(array[0])
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, buffer[0])
        val data = floats(mesh.vertices.size).apply {
            put(mesh.vertices)
            position(0)
        }
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, mesh.vertices.size * 4, data, GLES30.GL_STATIC_DRAW)
        attribute(0, 4, 16, 0)
        return Shape(array[0], buffer[0], mesh.opaque, mesh.mixed, mesh.edge)
    }

    private fun forgetShapes() {
        for (pair in shapes.values) for (shape in pair) {
            if (shape == null) continue
            GLES30.glDeleteVertexArrays(1, intArrayOf(shape.array), 0)
            GLES30.glDeleteBuffers(1, intArrayOf(shape.buffer), 0)
        }
        shapes.clear()
        pipeline.reset()
    }

    private fun triangles(from: Int, count: Int) {
        if (count > 0) GLES30.glDrawArrays(GLES30.GL_TRIANGLES, from, count)
    }

    private fun place(program: Program, op: Op, textured: Boolean) {
        program.matrix.matrix(scratch.set(toClip).multiply(op.matrix).m)
        if (!textured) {
            program.area.set(op.bounds[0], op.bounds[1], op.bounds[2], op.bounds[3])
            program.pad.set(op.pad, op.pad)
            return
        }
        val r = op.rect
        val x = if (op.mirrored) -1f else 1f
        val y = if (op.flipped) 1f else -1f
        program.area.set(if (op.mirrored) r[0] + r[2] else r[0], if (op.flipped) r[1] else r[1] + r[3], r[2] * x, r[3] * y)
        program.pad.set(op.pad * x, op.pad * y)
    }

    private fun image(op: Op, texture: Texture, opacity: Float) {
        val program = program(Shaders.IMAGE)
        pipeline.use(program)
        place(program, op, true)
        program.opacity.set(opacity)
        pipeline.texture(0, texture.id)
    }

    private fun layer(op: Op, program: Program, shaped: Boolean) {
        pipeline.use(program)
        place(program, op, shaped && op.texture != null)
        common(program, op)
        val bg = op.background
        program.background.set(bg[0] * bg[3], bg[1] * bg[3], bg[2] * bg[3], bg[3])
        val bc = op.borderColor
        program.borderColor.set(bc[0] * bc[3], bc[1] * bc[3], bc[2] * bc[3], bc[3])
        program.borderWidth.set(op.borderWidth)
        val texture = op.texture
        program.hasTexture.set(if (texture != null) 1 else 0)
        if (op.gradient != null) gradient(program, op)
        filters(program, op.filters)
        if (texture == null) return
        pipeline.texture(0, texture.id)
        program.textureRect.set(op.rect[0], op.rect[1], op.rect[2], op.rect[3])
        program.flip.set(if (op.flipped) 0f else 1f)
        program.mirror.set(if (op.mirrored) 1f else 0f)
    }

    private fun composite(op: Op) {
        val target = op.target ?: return
        val code = Blend.code(op.mode)
        mix(op, code)
        val smooth = op.sigma > 0f
        val program = program(Shaders.GROUP or blending(code) or (if (smooth) Shaders.SMOOTH else 0))
        pipeline.use(program)
        if (op.mask) place(program, op, false) else everywhere(program)
        common(program, op)
        program.shift.set(originX - op.origin[0], originY - op.origin[1])
        pipeline.texture(0, target.texture)
        filters(program, op.filters)
        scissor(op.box)
        quad()
    }

    private fun common(program: Program, op: Op) {
        program.bounds.set(op.bounds[0], op.bounds[1], op.bounds[2], op.bounds[3])
        program.viewport.set(width.toFloat(), height.toFloat())
        program.radius.set(op.radius)
        program.opacity.set(op.opacity)
        program.mask.set(if (op.mask) 1 else 0)
    }

    private fun mix(op: Op, code: Int) {
        if (op.solid || code != 0) {
            pipeline.replace()
            if (code != 0 && fetching == 0) copyBackdrop(op.box)
            return
        }
        when {
            op.mode == "destOut" -> pipeline.mix(GLES30.GL_ZERO, GLES30.GL_ONE_MINUS_SRC_ALPHA)
            op.mode == "destIn" -> pipeline.mix(GLES30.GL_ZERO, GLES30.GL_SRC_ALPHA)
            Blend.isAdditive(op.mode) -> pipeline.mix(GLES30.GL_ONE, GLES30.GL_ONE)
            else -> pipeline.mix(GLES30.GL_ONE, GLES30.GL_ONE_MINUS_SRC_ALPHA)
        }
    }

    private fun copyBackdrop(box: IntArray) {
        if (backdrop == 0) {
            val ids = IntArray(1)
            GLES30.glGenTextures(1, ids, 0)
            backdrop = ids[0]
            pipeline.texture(1, backdrop)
            GLES30.glTexStorage2D(GLES30.GL_TEXTURE_2D, 1, GLES30.GL_RGBA8, width, height)
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_NEAREST)
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_NEAREST)
        }
        pipeline.texture(1, backdrop)
        pipeline.activate(1)
        val x = box[0] - originX
        val y = box[1] - originY
        GLES30.glCopyTexSubImage2D(GLES30.GL_TEXTURE_2D, 0, x, y, x, y, box[2] - box[0], box[3] - box[1])
    }

    private fun quad() {
        pipeline.array(arrays[0])
        GLES30.glDrawArrays(GLES30.GL_TRIANGLE_STRIP, 0, 4)
    }

    private fun gradient(program: Program, op: Op) {
        val count = min(op.colors.size / 4, Shaders.MAX_STOPS)
        for (i in 0 until count) {
            val a = op.colors[i * 4 + 3]
            for (c in 0..2) stops[i * 4 + c] = op.colors[i * 4 + c] * a
            stops[i * 4 + 3] = a
            locations[i] = if (op.locations.size >= count) op.locations[i] else i.toFloat() / max(1, count - 1)
        }
        program.gradientType.set(
            when (op.gradient) {
                GradientType.RADIAL -> 1
                GradientType.CONIC -> 2
                else -> 0
            },
        )
        program.stopCount.set(count)
        program.stops.vectors(stops, count)
        program.locations.floats(locations, count)
        program.gradientLine.set(op.line[0], op.line[1], op.line[2], op.line[3])
    }

    private fun filters(program: Program, filters: List<LayerFilter>) {
        program.hasColorMatrix.set(if (filters.isEmpty()) 0 else 1)
        if (filters.isEmpty()) return
        val combined = colors.getOrPut(filters) { ColorFilters.combine(filters)!! }
        program.colorMatrix.matrix(combined.matrix)
        program.colorBias.vectors(combined.bias, 1)
    }

    private fun blurred(source: Target, sigma: Float, box: IntArray): Target {
        val factor = blurFactor(sigma)
        val w = max(1, width / factor)
        val h = max(1, height / factor)
        val side = acquire(w, h)
        val result = acquire(w, h)
        val scaled = sigma / factor
        val x0 = max(0, floor(box[0].toFloat() * w / width).toInt() - 1)
        val y0 = max(0, floor(box[1].toFloat() * h / height).toInt() - 1)
        val x1 = min(w, ceil(box[2].toFloat() * w / width).toInt() + 1)
        val y1 = min(h, ceil(box[3].toFloat() * h / height).toInt() + 1)
        val program = blur ?: Program(Shaders.BLUR_VERTEX, Shaders.BLUR_FRAGMENT).also { blur = it }
        pipeline.use(program)
        pipeline.replace()
        GLES30.glViewport(0, 0, w, h)
        fun pass(texture: Int, target: Target, dx: Float, dy: Float, amount: Float) {
            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, target.framebuffer)
            GLES30.glDisable(GLES30.GL_SCISSOR_TEST)
            GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT)
            GLES30.glEnable(GLES30.GL_SCISSOR_TEST)
            pipeline.scissor(x0, y0, x1 - x0, y1 - y0)
            pipeline.texture(0, texture)
            program.step.set(dx, dy)
            program.sigma.set(amount)
            quad()
        }
        GLES30.glClearColor(0f, 0f, 0f, 0f)
        pass(source.texture, result, 0f, 0f, 0f)
        pass(result.texture, side, 1f / w, 0f, scaled)
        pass(side.texture, result, 0f, 1f / h, scaled)
        spares.add(Spare(source, 0))
        spares.add(Spare(side, 0))
        return result
    }

    private fun particles(op: Op) {
        val simulation = op.simulation ?: return
        val program = particles ?: Program(Shaders.PARTICLE_VERTEX, Shaders.PARTICLE_FRAGMENT).also { particles = it }
        pipeline.mix(GLES30.GL_ONE, if (op.additive) GLES30.GL_ONE else GLES30.GL_ONE_MINUS_SRC_ALPHA)
        pipeline.use(program)
        program.matrix.matrix(scratch.set(toClip).multiply(op.matrix).m)
        scissor(op.clip)
        pipeline.array(arrays[1])
        for (i in simulation.sets.indices) {
            val set = simulation.sets[i]
            val texture = op.sprites[i] ?: continue
            if (set.count == 0) continue
            val size = sprites(set, texture, op.opacity)
            if (size == 0) continue
            pipeline.texture(0, texture.id)
            GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, buffers[1])
            GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, size * 4, vertexBuffer, GLES30.GL_STREAM_DRAW)
            GLES30.glDrawArrays(GLES30.GL_TRIANGLES, 0, size / 8)
        }
    }

    private fun sprites(set: ParticleSet, texture: Texture, opacity: Float): Int {
        val needed = set.count * 48
        if (vertices.size < needed) {
            vertices = FloatArray(needed * 2)
            vertexBuffer = floats(needed * 2)
        }
        val out = vertices
        val d = set.data
        var n = 0
        for (i in 0 until set.count) {
            val o = i * ParticleSet.STRIDE
            val scale = max(0f, d[o + ParticleSet.SCALE]) / set.cell.contentsScale
            val alpha = d[o + ParticleSet.ALPHA].coerceIn(0f, 1f) * opacity
            if (scale <= 0f || alpha <= 0f) continue
            val hw = texture.sourceWidth * scale / 2
            val hh = texture.sourceHeight * scale / 2
            val angle = d[o + ParticleSet.ANGLE]
            val c = if (angle == 0f) 1f else cos(angle)
            val s = if (angle == 0f) 0f else sin(angle)
            val r = d[o + ParticleSet.RED].coerceIn(0f, 1f)
            val g = d[o + ParticleSet.GREEN].coerceIn(0f, 1f)
            val b = d[o + ParticleSet.BLUE].coerceIn(0f, 1f)
            for (corner in CORNERS) {
                val u = corner and 1
                val v = corner shr 1
                val x = if (u == 0) -hw else hw
                val y = if (v == 0) -hh else hh
                out[n++] = d[o + ParticleSet.X] + x * c - y * s
                out[n++] = d[o + ParticleSet.Y] + x * s + y * c
                out[n++] = u.toFloat()
                out[n++] = 1f - v
                out[n++] = r
                out[n++] = g
                out[n++] = b
                out[n++] = alpha
            }
        }
        vertexBuffer.clear()
        vertexBuffer.put(out, 0, n)
        vertexBuffer.position(0)
        return n
    }

    fun release(vararg lists: DisplayList) {
        forget(*lists)
        forgetShapes()
        for (i in 0 until programs.size()) GLES30.glDeleteProgram(programs.valueAt(i).id)
        programs.clear()
        particles?.let { GLES30.glDeleteProgram(it.id) }
        blur?.let { GLES30.glDeleteProgram(it.id) }
        particles = null
        blur = null
        GLES30.glBindVertexArray(0)
        GLES30.glDeleteVertexArrays(2, arrays, 0)
        GLES30.glDeleteBuffers(2, buffers, 0)
    }

    private fun floats(count: Int): FloatBuffer =
        ByteBuffer.allocateDirect(count * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()

    companion object {
        private const val PARTICLE_STRIDE = 32
        private const val SPARE_FRAMES = 60
        private const val BAKE_AFTER = 24
        private const val ROOM = 64
        private const val MAX_SHAPES = 600
        private const val SMALLEST = 16f
        private const val FINEST = 4f
        private const val SAMPLE = 8
        private const val ROUNDING = 3
        private const val GROUP_BUDGET = 128L * 1024 * 1024
        private val CORNERS = intArrayOf(0, 1, 2, 2, 1, 3)

        @Volatile
        private var supported: Int? = null

        fun blurFactor(sigma: Float): Int = ceil(sigma / 4f).toInt().coerceIn(1, 16)
    }
}
