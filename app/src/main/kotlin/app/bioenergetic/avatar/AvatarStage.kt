package app.bioenergetic.avatar

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.Choreographer
import android.view.MotionEvent
import android.view.Surface
import android.view.TextureView
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.colorspace.ColorSpaces
import app.bioenergetic.core.motion.Camera
import app.bioenergetic.core.motion.Clip
import app.bioenergetic.core.motion.ClipPlayer
import app.bioenergetic.core.motion.PoseSolver
import app.bioenergetic.core.motion.vec
import app.bioenergetic.core.motion.Prop
import app.bioenergetic.core.motion.Quat
import app.bioenergetic.core.motion.Skeleton
import app.bioenergetic.core.motion.SolvedPose
import app.bioenergetic.core.motion.Vec3
import com.google.android.filament.ColorGrading
import com.google.android.filament.Engine
import com.google.android.filament.EntityManager
import com.google.android.filament.LightManager
import com.google.android.filament.Material
import com.google.android.filament.MaterialInstance
import com.google.android.filament.Renderer
import com.google.android.filament.SwapChain
import com.google.android.filament.Texture
import com.google.android.filament.TextureSampler
import com.google.android.filament.ToneMapper
import com.google.android.filament.View
import com.google.android.filament.Viewport
import com.google.android.filament.android.DisplayHelper
import com.google.android.filament.android.TextureHelper
import com.google.android.filament.android.UiHelper
import com.google.android.filament.gltfio.AssetLoader
import com.google.android.filament.gltfio.FilamentAsset
import com.google.android.filament.gltfio.ResourceLoader
import com.google.android.filament.gltfio.UbershaderProvider
import com.google.android.filament.utils.KTX1Loader
import com.google.android.filament.utils.Utils
import java.io.IOException
import java.nio.ByteBuffer
import java.util.concurrent.Executors
import java.util.concurrent.Future
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

private const val RADIANS = (PI / 180).toFloat()

/** Draws the guide, their partner and the props over a transparent background. */
@SuppressLint("ViewConstructor")
class AvatarStage(context: Context) : TextureView(context), Choreographer.FrameCallback {
    private val engine: Engine
    private val renderer: Renderer
    private val scene: com.google.android.filament.Scene
    private val view: View
    private val camera: com.google.android.filament.Camera
    private val materials: UbershaderProvider
    private val loader: AssetLoader
    private val resources: ResourceLoader
    private val room: KTX1Loader.IndirectLightBundle
    private val grading: ColorGrading
    private val key: Int
    private val quality = FrameBudget()
    private val decoder = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())
    private val helper = UiHelper(UiHelper.ContextErrorPolicy.DONT_CHECK)
    private val display = DisplayHelper(context)
    private var swapChain: SwapChain? = null

    private val choreographer = Choreographer.getInstance()
    private val skeletons = Body.entries.associateWith { body ->
        Skeleton.parse(context.assets.open("avatar/${body.file}.skeleton.json").bufferedReader().use { it.readText() })
    }
    private var guide: Person? = null
    private var partner: Person? = null
    private var props: FilamentAsset? = null
    private var held = emptyList<Pair<Int, Prop>>()
    private var look: AvatarLook? = null
    private var performance: Performance? = null

    private var running = false
    private var released = false
    private var lastNanos = 0L
    private var sinceDraw = 0f
    private var elapsed = 0f
    private var shot = Camera()
    private var settled = false
    private var dragTurn = 0f
    private var dragLift = 0f
    private var touch = 0f to 0f

    /** Nothing is drawn while a screen without the guide is open. */
    var shown = true

    /** False when the phone asks for less motion: idle guides then hold still. */
    var lively = true

    init {
        Utils.init()
        engine = Engine.create()
        renderer = engine.createRenderer()
        scene = engine.createScene()
        view = engine.createView()
        camera = engine.createCamera(EntityManager.get().create()).apply { setExposure(16f, 1f / 125f, 100f) }
        materials = UbershaderProvider(engine)
        loader = AssetLoader(engine, materials, EntityManager.get())
        resources = ResourceLoader(engine)
        view.scene = scene
        view.camera = camera
        view.blendMode = View.BlendMode.TRANSLUCENT
        grading = ColorGrading.Builder()
            .quality(ColorGrading.QualityLevel.HIGH)
            // The same as tools/character/stage/index.html, where the look is judged.
            .toneMapper(ToneMapper.Filmic())
            .exposure(-0.7f)
            .build(engine)
        view.colorGrading = grading
        renderer.clearOptions = renderer.clearOptions.apply {
            clear = true
            clearColor = doubleArrayOf(0.0, 0.0, 0.0, 0.0)
        }
        room = KTX1Loader.createIndirectLight(engine, readAsset("avatar/studio_ibl.ktx"))
        scene.indirectLight = checkNotNull(room.indirectLight) { "Studio KTX needs spherical harmonics" }
            .apply { intensity = 20_000f }
        // One light only. A second one from behind casts no shadow, so it leaks onto the nose and lips.
        key = sun(-0.58f, -0.64f, -0.8f, 46_000f)
        // Screen-space occlusion smudges soft curves such as the chest, so shadows and the studio light do this work.
        view.ambientOcclusionOptions = view.ambientOcclusionOptions.apply { enabled = false }
        applyQuality()
        isOpaque = false
        helper.isOpaque = false
        helper.renderCallback = Window()
        helper.attachTo(this)
    }

    private fun sun(x: Float, y: Float, z: Float, strength: Float): Int {
        val entity = EntityManager.get().create()
        LightManager.Builder(LightManager.Type.DIRECTIONAL).direction(x, y, z)
            .intensity(strength).castShadows(true).build(engine, entity)
        scene.addEntity(entity)
        return entity
    }

    private fun applyQuality() {
        val level = quality.level
        view.shadowType = if (level == 0) View.ShadowType.PCSS else View.ShadowType.PCF
        val manager = engine.lightManager
        manager.setShadowOptions(manager.getInstance(key), LightManager.ShadowOptions().apply {
            mapSize = if (level == 0) 2048 else 1024
            shadowBulbRadius = 0.14f // Tangent of the key's angular radius, about eight degrees.
        })
        // Masked hair can use alpha-to-coverage. Blended strands retain their continuous alpha.
        view.multiSampleAntiAliasingOptions = view.multiSampleAntiAliasingOptions.apply {
            enabled = level < 3
            sampleCount = if (enabled) 4 else 1
        }
        view.antiAliasing = if (level < 3) View.AntiAliasing.NONE else View.AntiAliasing.FXAA
        resizeBuffer()
    }

    private fun resizeBuffer() {
        if (width <= 0 || height <= 0) return
        val scale = when (quality.level) {
            4 -> 0.85f
            5 -> 0.72f
            else -> 1f
        }
        val w = (width * scale).roundToInt()
        val h = (height * scale).roundToInt()
        if (w != helper.desiredWidth || h != helper.desiredHeight) helper.setDesiredSize(w, h)
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (!released) resizeBuffer()
    }

    private inner class Window : UiHelper.RendererCallback {
        override fun onNativeWindowChanged(surface: Surface) {
            swapChain?.let(engine::destroySwapChain)
            swapChain = engine.createSwapChain(surface, helper.swapChainFlags)
            display.attach(renderer, getDisplay())
            quality.targetFps = DisplayHelper.getRefreshRate(getDisplay()).coerceIn(1f, 60f)
        }

        override fun onDetachedFromSurface() {
            display.detach()
            swapChain?.let {
                engine.destroySwapChain(it)
                engine.flushAndWait()
            }
            swapChain = null
        }

        override fun onResized(width: Int, height: Int) {
            val w = helper.desiredWidth.takeIf { it > 0 } ?: width
            val h = helper.desiredHeight.takeIf { it > 0 } ?: height
            if (w <= 0 || h <= 0) return
            view.viewport = Viewport(0, 0, w, h)
            camera.setLensProjection(LENS.toDouble(), w.toDouble() / h, 0.05, 30.0)
            quality.reset()
        }
    }

    fun show(next: AvatarLook, doing: Performance) {
        if (next == look && doing === performance) return
        val before = look
        if (guide?.body != next.body) {
            guide?.destroy()
            guide = Person(next.body, skeletons.getValue(Body.Woman))
        }
        guide?.wear(next)
        val needsPartner = doing.clip.actors.any { it.who == "partner" }
        val friend = AvatarLook(
            if (next.body == Body.Woman) Body.Man else Body.Woman, next.skin,
            hair = if (next.body == Body.Woman) Hair.Short else Hair.Braid, top = TopColour.Stone,
        )
        if (partner != null && (!needsPartner || partner?.body != friend.body)) {
            partner?.destroy()
            partner = null
        }
        if (needsPartner) {
            val person = partner ?: Person(friend.body, skeletons.getValue(Body.Man)).also { partner = it }
            person.wear(friend)
        }
        look = next
        if (doing !== performance) {
            performance = doing
            elapsed = doing.start
            dragTurn = 0f
            dragLift = 0f
            guide?.learn(doing, "guide")
            partner?.learn(doing, "partner")
            setProps(doing.clip)
        } else if (before?.body != next.body) {
            guide?.learn(doing, "guide")
            partner?.learn(doing, "partner")
        }
    }

    private fun readAsset(path: String) = context.assets.open(path).use {
        val bytes = it.readBytes()
        ByteBuffer.allocateDirect(bytes.size).put(bytes).apply { rewind() }
    }

    private fun load(path: String): FilamentAsset {
        val asset = checkNotNull(loader.createAsset(readAsset(path))) { "Could not read $path" }
        resources.loadResources(asset)
        asset.releaseSourceData()
        return asset
    }

    private fun setProps(clip: Clip) {
        if (clip.props.isEmpty() && props == null) return
        val asset = props ?: load("avatar/props.glb").also { props = it }
        scene.removeEntities(asset.entities)
        clip.props.forEach { prop ->
            val entity = asset.getFirstEntityByName("prop:${prop.kind}")
            check(entity != 0) { "Unknown prop '${prop.kind}'" }
            place(entity, prop, Quat.IDENTITY, vec(prop.pos))
            scene.addEntity(entity)
        }
        held = clip.props.filter { it.hold != null }.map { asset.getFirstEntityByName("prop:${it.kind}") to it }
    }

    private fun place(entity: Int, prop: Prop, turn: Quat, at: Vec3) {
        val transforms = engine.transformManager
        transforms.setTransform(transforms.getInstance(entity), matrix(turn * Quat.euler(0f, prop.turn, 0f), at, vec(prop.size)))
    }

    /** Moves a racket and the like with the hands that hold them. */
    private fun carry() = held.forEach { (entity, prop) ->
        val (who, side) = checkNotNull(prop.hold).split(".")
        val (turn, at) = (if (who == "partner") partner else guide)?.grip(side) ?: return@forEach
        place(entity, prop, turn, at)
    }

    private inner class Person(val body: Body, madeFor: Skeleton) {
        private val asset = load("avatar/${body.file}.glb")
        private val original = skeletons.getValue(body)
        private val fitted = original.fitting(madeFor)
        private val solver = PoseSolver(fitted.first)
        private val scale = fitted.second
        private val joints = original.names.map { name ->
            asset.getFirstEntityByName(name).also { check(it != 0) { "The model has no joint $name" } }
        }
        private val parts = asset.renderableEntities.associateWith { asset.getName(it).orEmpty().removePrefix("mesh:") }
        private val morphs = parts.keys.mapNotNull { entity ->
            val names = asset.getMorphTargetNames(entity)
            if (names.isEmpty()) null else Morphs(entity, names)
        }
        private val skinMaterials = parts.filterValues { it.startsWith("body") }.keys.flatMap { entity ->
            val rm = engine.renderableManager
            val instance = rm.getInstance(entity)
            List(rm.getPrimitiveCount(instance)) { rm.getMaterialInstanceAt(instance, it) }
        }
        private val leftEye = original.names.indexOf("eye.L")
        private val rightEye = original.names.indexOf("eye.R")
        private val idle = IdleMotion()
        private var idleGaze = false
        private var idleBreath = false
        private var skin: Texture? = null
        private var skinName: String? = null
        private var wanted: SkinTone? = null
        private var pending: Future<*>? = null
        private var requestId = 0
        val ready get() = skin != null || pending == null
        private var faceMorph: String? = null
        private var player: ClipPlayer? = null
        private var last: SolvedPose? = null

        init {
            val transforms = engine.transformManager
            transforms.setTransform(transforms.getInstance(asset.root), matrix(Quat.IDENTITY, Vec3.ZERO, Vec3(scale, scale, scale)))
            // Skinned bodies move far from their resting bounds, so never cull them.
            val rm = engine.renderableManager
            parts.keys.forEach {
                val instance = rm.getInstance(it)
                rm.setCulling(instance, false)
                // A blended hair or lash card must not cast a solid rectangular shadow.
                val mode = rm.getMaterialInstanceAt(instance, 0).material.blendingMode
                rm.setCastShadows(instance, mode == Material.BlendingMode.OPAQUE || mode == Material.BlendingMode.MASKED)
                rm.setReceiveShadows(instance, true)
            }
            scene.addEntities(asset.entities)
        }

        fun learn(performance: Performance, role: String) {
            player = ClipPlayer(performance.clip, solver, role, performance.poses)
            val frames = performance.clip.actors.first { it.who == role }.frames
            val cues = frames.flatMap { listOfNotNull(it.set, it.base?.let(performance.poses::get)) }
            idleGaze = cues.none { it.eyes != null }
            idleBreath = cues.none { it.breath != null }
        }

        fun wear(look: AvatarLook) {
            faceMorph = look.face.morph
            paint(look.skin)
            val renderables = engine.renderableManager
            parts.forEach { (entity, part) ->
                val instance = renderables.getInstance(entity)
                renderables.setLayerMask(instance, 0xff, if (look.shows(part)) 1 else 0)
                if (part == "outfit:fitted:top") {
                    renderables.getMaterialInstanceAt(instance, 0).tint(look.top.colour)
                }
            }
        }

        private fun paint(tone: SkinTone) {
            val previous = wanted
            wanted = tone
            if (pending != null && previous?.texture == tone.texture) return
            val id = ++requestId
            pending?.cancel(false)
            pending = null
            if (skinName == tone.texture) {
                skinMaterials.forEach { it.tint(tone.tint, 0.5f) }
                return
            }
            val path = "avatar/${body.file}-skin-${tone.texture}.jpg"
            pending = decoder.submit {
                val bitmap = try {
                    context.assets.open(path).use(BitmapFactory::decodeStream)
                } catch (e: IOException) {
                    Log.w("AvatarStage", "Cannot read $path", e)
                    null
                }
                main.post {
                    val current = wanted
                    if (current == null || requestId != id) {
                        bitmap?.recycle()
                        return@post
                    }
                    pending = null
                    if (bitmap != null) upload(bitmap, current)
                }
            }
        }

        private fun upload(bitmap: Bitmap, tone: SkinTone) {
            val texture = Texture.Builder()
                .width(bitmap.width).height(bitmap.height)
                .levels(32 - Integer.numberOfLeadingZeros(maxOf(bitmap.width, bitmap.height)))
                .sampler(Texture.Sampler.SAMPLER_2D).format(Texture.InternalFormat.SRGB8_A8)
                .usage(Texture.Usage.DEFAULT or Texture.Usage.GEN_MIPMAPPABLE).build(engine)
            TextureHelper.setBitmap(engine, texture, 0, bitmap, main) { bitmap.recycle() }
            texture.generateMipmaps(engine)
            val sampler = TextureSampler(
                TextureSampler.MinFilter.LINEAR_MIPMAP_LINEAR, TextureSampler.MagFilter.LINEAR, TextureSampler.WrapMode.REPEAT,
            ).apply { anisotropy = 4f }
            skinMaterials.forEach {
                it.setParameter("baseColorMap", texture, sampler)
                it.tint(tone.tint, 0.5f)
            }
            skin?.let(engine::destroyTexture)
            skin = texture
            skinName = tone.texture
        }

        private fun MaterialInstance.tint(colour: Color, saturation: Float = 1f) {
            val linear = colour.convert(ColorSpaces.LinearSrgb)
            val y = 0.2126f * linear.red + 0.7152f * linear.green + 0.0722f * linear.blue
            fun channel(c: Float) = y + saturation * (c - y)
            setParameter("baseColorFactor", channel(linear.red), channel(linear.green), channel(linear.blue), 1f)
        }

        @Suppress("DEPRECATION") // Batches the joint updates; Filament has no replacement in Java.
        fun move(seconds: Float, step: Float) {
            val pose = player?.at(seconds) ?: return
            last = pose
            if (lively) idle.advance(step)
            val gaze = if (lively && idleGaze) idle.gaze else null
            val transforms = engine.transformManager
            transforms.openLocalTransformTransaction()
            joints.forEachIndexed { i, entity ->
                val parent = original.parents[i]
                val at = if (parent < 0) pose.rootPosition * (1 / scale) else original.rest[i] - original.rest[parent]
                val shift = pose.shifts[i] ?: Vec3.ZERO
                val turn = if (gaze != null && (i == leftEye || i == rightEye)) gaze else pose.rotations[i]
                transforms.setTransform(transforms.getInstance(entity), matrix(turn, at + shift))
            }
            transforms.commitLocalTransformTransaction()
            asset.instance.animator.updateBoneMatrices()
            express(pose)
        }

        fun grip(side: String) = last?.let { solver.grip(solver.worldFrames(it), side) }

        private fun express(pose: SolvedPose) {
            val face = pose.face
            val scripted = "blinkL" in face || "blinkR" in face || "eyesWide" in face
            val blink = if (lively && !scripted) idle.blink else 0f
            var effort = 0f
            face.forEach { (name, weight) -> if (!name.endsWith("Breath")) effort = maxOf(effort, weight) }
            val renderables = engine.renderableManager
            morphs.forEach { (entity, names, weights) ->
                for (i in names.indices) {
                    val name = names[i]
                    val set = face[name]
                    weights[i] = when (name) {
                        "blinkL", "blinkR" -> set ?: blink
                        "smile" -> set ?: (0.16f * (1f - effort).coerceAtLeast(0f))
                        // ClipPlayer already supplies a resting cycle as well as authored holds.
                        "bellyBreath", "chestBreath" -> (set ?: 0f) * if (idleBreath) 0.4f else 1f
                        faceMorph -> 1f
                        else -> set ?: 0f
                    }
                }
                renderables.setMorphWeights(renderables.getInstance(entity), weights, 0)
            }
        }

        fun destroy() {
            wanted = null
            pending?.cancel(false)
            scene.removeEntities(asset.entities)
            loader.destroyAsset(asset)
            skin?.let(engine::destroyTexture)
            skin = null
        }
    }

    private fun aim(goal: Camera, step: Float) {
        val k = if (settled) 1f - exp(-step * 4f) else 1f
        settled = true
        fun mix(a: Float, b: Float) = a + (b - a) * k
        shot = Camera(
            shot.target.zip(goal.target) { a, b -> mix(a, b) },
            mix(shot.turn, goal.turn), mix(shot.lift, goal.lift), mix(shot.distance, goal.distance),
        )
        val turn = (shot.turn + dragTurn) * RADIANS
        val lift = (shot.lift + dragLift) * RADIANS
        val (x, y, z) = shot.target
        camera.lookAt(
            (x + sin(turn) * cos(lift) * shot.distance).toDouble(), (y + sin(lift) * shot.distance).toDouble(),
            (z + cos(turn) * cos(lift) * shot.distance).toDouble(),
            x.toDouble(), y.toDouble(), z.toDouble(), 0.0, 1.0, 0.0,
        )
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> parent?.requestDisallowInterceptTouchEvent(true)
            MotionEvent.ACTION_MOVE -> {
                val density = resources().displayMetrics.density
                dragTurn -= (event.x - touch.first) / density * 0.5f
                dragLift = (dragLift + (event.y - touch.second) / density * 0.2f).coerceIn(-4f, 14f)
            }
        }
        touch = event.x to event.y
        return true
    }

    private fun resources() = context.resources

    override fun doFrame(frameTimeNanos: Long) {
        if (!running) return
        choreographer.postFrameCallback(this)
        val step = if (lastNanos == 0L) 0f else ((frameTimeNanos - lastNanos) / 1e9f).coerceAtMost(0.1f)
        lastNanos = frameTimeNanos
        val target = swapChain
        if (!shown || target == null || !helper.isReadyToRender || guide?.ready != true || partner?.ready == false) {
            sinceDraw = 0f
            quality.reset()
            return
        }
        elapsed += step
        val doing = performance ?: return
        val seconds = doing.seconds?.invoke() ?: if (lively) elapsed else doing.start
        sinceDraw = (sinceDraw + step).coerceAtMost(0.1f)
        val accepted = renderer.beginFrame(target, frameTimeNanos)
        if (accepted) {
            guide?.move(seconds, sinceDraw)
            partner?.move(seconds, sinceDraw)
            carry()
            aim(doing.clip.camera, sinceDraw)
            sinceDraw = 0f
            renderer.render(view)
            renderer.endFrame()
        }
        if (quality.record(frameTimeNanos, accepted)) applyQuality()
    }

    fun resume() {
        if (running || released) return
        running = true
        lastNanos = 0L
        sinceDraw = 0f
        quality.reset()
        choreographer.postFrameCallback(this)
    }

    fun pause() {
        running = false
        choreographer.removeFrameCallback(this)
    }

    fun release() {
        if (released) return
        pause()
        released = true
        helper.detach()
        guide?.destroy()
        partner?.destroy()
        decoder.shutdownNow()
        props?.let {
            scene.removeEntities(it.entities)
            loader.destroyAsset(it)
        }
        resources.destroy()
        loader.destroy()
        materials.destroyMaterials()
        materials.destroy()
        engine.destroyRenderer(renderer)
        engine.destroyView(view)
        engine.destroyColorGrading(grading)
        engine.destroyScene(scene)
        room.indirectLight?.let(engine::destroyIndirectLight)
        room.cubemap?.let(engine::destroyTexture)
        engine.destroyEntity(key)
        EntityManager.get().destroy(key)
        val id = camera.entity
        engine.destroyCameraComponent(id)
        EntityManager.get().destroy(id)
        engine.destroy()
    }
}

private data class Morphs(val entity: Int, val names: Array<String>, val weights: FloatArray = FloatArray(names.size))

private class IdleMotion(private val random: Random = Random.Default) {
    private var untilBlink = 1f + random.nextFloat() * 3f
    private var second = false
    private var untilLook = 0f
    private var target = Quat.IDENTITY
    var gaze = Quat.IDENTITY
        private set
    var blink = 0f
        private set

    fun advance(step: Float) {
        untilBlink -= step
        val t = -untilBlink
        blink = when {
            t <= 0f -> 0f
            t < 0.075f -> smooth(t / 0.075f)
            t < 0.105f -> 1f
            t < 0.24f -> smooth((0.24f - t) / 0.135f)
            else -> {
                second = !second && random.nextFloat() < 0.13f
                untilBlink = if (second) 0.10f + random.nextFloat() * 0.10f else 2.4f + random.nextFloat() * 4.2f
                0f
            }
        }
        untilLook -= step
        if (untilLook <= 0f) {
            untilLook = 0.9f + random.nextFloat() * 2.4f
            target = Quat.euler((random.nextFloat() - 0.5f) * 1.2f, (random.nextFloat() - 0.5f) * 3f, 0f)
        }
        gaze = gaze.slerp(target, 1f - exp(-step * 32f))
    }

    private fun smooth(t: Float) = t * t * (3f - 2f * t)
}

/** Count submitted frames against real vsync time, including skipped and missed callbacks. */
private class FrameBudget {
    var targetFps = 60f
    var level = 0
        private set
    private var failures = 0
    private var start = 0L
    private var frames = 0
    private var goodWindows = 0
    private var best = 0 // The highest quality this phone has not already struggled with.

    fun reset() {
        start = 0L
        frames = 0
        goodWindows = 0
    }

    fun record(now: Long, accepted: Boolean): Boolean {
        if (start == 0L) {
            start = now
            return false
        }
        if (accepted) frames++
        val duration = now - start
        if (duration < 1_500_000_000L) return false
        val fps = frames * 1e9 / duration
        start = now
        frames = 0
        goodWindows = if (fps >= targetFps * 0.98) goodWindows + 1 else 0
        val before = level
        if (fps < targetFps * 0.90 && level < 5) {
            if (failures++ > 0) best = level + 1
            level++
        }
        if (goodWindows >= 10 && level > best) level--
        if (before == level) return false
        reset()
        return true
    }
}

private fun matrix(q: Quat, at: Vec3, size: Vec3 = Vec3(1f, 1f, 1f)): FloatArray {
    val x = q * Vec3(size.x, 0f, 0f)
    val y = q * Vec3(0f, size.y, 0f)
    val z = q * Vec3(0f, 0f, size.z)
    return floatArrayOf(x.x, x.y, x.z, 0f, y.x, y.y, y.z, 0f, z.x, z.y, z.z, 0f, at.x, at.y, at.z, 1f)
}
