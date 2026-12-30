package app.bioenergetic.desktop

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.colorspace.ColorSpaces
import app.bioenergetic.avatar.AvatarLook
import app.bioenergetic.avatar.Body
import app.bioenergetic.avatar.Hair
import app.bioenergetic.avatar.LENS
import app.bioenergetic.avatar.Performance
import app.bioenergetic.avatar.SkinTone
import app.bioenergetic.avatar.TopColour
import app.bioenergetic.core.motion.Camera
import app.bioenergetic.core.motion.Clip
import app.bioenergetic.core.motion.ClipPlayer
import app.bioenergetic.core.motion.PoseSolver
import app.bioenergetic.core.motion.Prop
import app.bioenergetic.core.motion.Quat
import app.bioenergetic.core.motion.Skeleton
import app.bioenergetic.core.motion.SolvedPose
import app.bioenergetic.core.motion.Vec3
import app.bioenergetic.core.motion.vec
import app.bioenergetic.data.ContentFiles
import io.github.erkko68.filament.AntiAliasing
import io.github.erkko68.filament.BlendMode
import io.github.erkko68.filament.ColorGrading
import io.github.erkko68.filament.Engine
import io.github.erkko68.filament.Filament
import io.github.erkko68.filament.IndirectLight
import io.github.erkko68.filament.InternalFilamentApi
import io.github.erkko68.filament.LightManager
import io.github.erkko68.filament.Material
import io.github.erkko68.filament.MaterialInstance
import io.github.erkko68.filament.RenderTarget
import io.github.erkko68.filament.Renderer
import io.github.erkko68.filament.ShadowType
import io.github.erkko68.filament.SwapChain
import io.github.erkko68.filament.Texture
import io.github.erkko68.filament.TextureSampler
import io.github.erkko68.filament.ToneMapper
import io.github.erkko68.filament.Viewport
import io.github.erkko68.filament.gltfio.AssetConfiguration
import io.github.erkko68.filament.gltfio.AssetLoader
import io.github.erkko68.filament.gltfio.FilamentAsset
import io.github.erkko68.filament.gltfio.ResourceConfiguration
import io.github.erkko68.filament.gltfio.ResourceLoader
import io.github.erkko68.filament.gltfio.createStbProvider
import io.github.erkko68.filament.gltfio.createUbershaderProvider
import io.github.erkko68.filament.utils.Ktx1Bundle
import io.github.erkko68.filament.utils.Ktx1Reader
import java.awt.DisplayMode
import java.awt.GraphicsEnvironment
import java.lang.System.Logger.Level
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.ExecutionException
import java.util.concurrent.TimeoutException
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.ColorAlphaType
import org.jetbrains.skia.ColorType
import org.jetbrains.skia.Data
import org.jetbrains.skia.Image
import org.jetbrains.skia.ImageInfo
import org.jetbrains.skia.impl.use

private val log = System.getLogger("DesktopStage")

/**
 * The guide on a thread of their own, so loading a body never freezes the window.
 * Everything here is called from the window's thread.
 */
class DesktopStage(files: ContentFiles) {
    // Not a daemon: the program must not end while the graphics are still being taken down.
    private val worker = Executors.newSingleThreadExecutor { Thread(it, "guide") }
    private val busy = AtomicBoolean(false)
    private val newest = AtomicReference<Image?>(null)
    private var studio: Studio? = null // Used only on the worker.
    private var released = false
    private var shown: Pair<AvatarLook, Performance>? = null
    private var previous: Image? = null

    /** The latest picture of the guide, on a transparent background. */
    var picture by mutableStateOf<Image?>(null)
        private set

    /** True when this computer cannot draw the guide. The reason is in the log. */
    var failed by mutableStateOf(false)
        private set

    /** False when the desktop asks for less motion: idle guides then hold still. */
    @Volatile var lively = true

    /** Pictures drawn so far, and the quality level in use (0 is best). */
    @Volatile var drawn = 0L
        private set
    @Volatile var level = 0
        private set

    init {
        work { studio = Studio(files) { picture -> newest.getAndSet(picture)?.close() } }
    }

    private fun work(task: () -> Unit) {
        if (released || failed) return
        worker.execute {
            if (failed) return@execute
            try {
                task()
            } catch (e: Throwable) { // A missing native library is an Error, not an Exception.
                log.log(Level.ERROR, "The guide cannot be drawn", e)
                failed = true
            }
        }
    }

    fun show(look: AvatarLook, doing: Performance) {
        val next = look to doing
        if (next == shown) return
        shown = next
        work { studio?.show(look, doing) }
    }

    fun resize(width: Int, height: Int) = work { studio?.resize(width, height) }

    /** Turns the guide by a drag, in dp. */
    fun turn(x: Float, y: Float) = work { studio?.turn(x, y) }

    /** Call when drawing starts again after a pause, so the pause does not count as time. */
    fun wake() = work { studio?.wake() }

    /** Shows the newest picture and starts the next one, unless the last is still being drawn. */
    fun frame(nanos: Long, seconds: Float?) {
        newest.getAndSet(null)?.let {
            // Compose may still replay the picture before this one, so it lives one frame longer.
            previous?.close()
            previous = picture
            picture = it
        }
        if (!busy.compareAndSet(false, true)) return
        work {
            try {
                studio?.let {
                    if (it.draw(nanos, seconds, lively)) drawn++
                    level = it.level
                }
            } finally {
                busy.set(false)
            }
        }
    }

    /** Frees everything. Waits, because the window's native parts must outlive the engine. */
    fun release() {
        if (released) return
        released = true
        val done = worker.submit {
            studio?.release()
            studio = null
        }
        worker.shutdown()
        try {
            done.get(5, TimeUnit.SECONDS)
        } catch (e: TimeoutException) {
            log.log(Level.WARNING, "The guide is still closing", e)
        } catch (e: ExecutionException) {
            log.log(Level.ERROR, "The guide did not close cleanly", e)
        }
        newest.getAndSet(null)?.close()
        previous?.close()
        previous = null
        picture?.close()
        picture = null
    }
}

/** The system's preferred graphics (Vulkan or Metal), or OpenGL on a Linux computer without a Vulkan driver. */
private fun startEngine(): Engine {
    Filament.init()
    // Not on Windows: without a full OpenGL driver, Filament calls a missing function there and the whole app closes.
    val linux = System.getProperty("os.name").startsWith("Linux")
    val engine = Engine.create() ?: if (linux) Engine.create(Engine.Backend.OPENGL) else null
    return checkNotNull(engine) { "No graphics engine for this computer" }
}

/** The scene itself: the desktop twin of Android's AvatarStage. Used from one thread only. */
private class Studio(private val files: ContentFiles, private val deliver: (Image) -> Unit) {
    private val engine = startEngine()
    private val renderer = engine.createRenderer()
    private val scene = engine.createScene()
    private val view = engine.createView()
    private val camera = engine.createCamera(engine.entityManager.create()).apply { setExposure(16f, 1f / 125f, 100f) }
    private val materials = createUbershaderProvider(engine)
    private val loader = AssetLoader.create(AssetConfiguration(engine, materials, engine.entityManager))
    private val images = createStbProvider(engine)
    private val resources = ResourceLoader(ResourceConfiguration(engine, normalizeSkinningWeights = true)).apply {
        addTextureProvider("image/png", images)
        addTextureProvider("image/jpeg", images)
    }
    private val grading = ToneMapper.Filmic().use {
        ColorGrading.Builder()
            .quality(ColorGrading.QualityLevel.HIGH)
            // The same as tools/character/stage/index.html, where the look is judged.
            .toneMapper(it)
            .exposure(-0.7f)
            .build(engine)
    }
    private val room: Texture
    private val roomLight: IndirectLight
    private val key: Int
    private val quality = FrameBudget()
    private val inFlight = AtomicInteger(0)
    private var target: SwapChain? = null
    /** OpenGL loses the see-through background of a [SwapChain], so there the guide is drawn into a texture. */
    private var canvas: RenderTarget? = null
    private var size = 0 to 0
    private var drawing = 0 to 0
    private var resizeAt = 0L

    private val skeletons = Body.entries.associateWith { Skeleton.parse(read("avatar/${it.file}.skeleton.json").decodeToString()) }
    private var guide: Person? = null
    private var partner: Person? = null
    private var props: FilamentAsset? = null
    private var held = emptyList<Pair<Int, Prop>>()
    private var look: AvatarLook? = null
    private var performance: Performance? = null

    private var lively = true
    private var lastNanos = 0L
    private var sinceDraw = 0f
    private var elapsed = 0f
    private var shot = Camera()
    private var settled = false
    private var dragTurn = 0f
    private var dragLift = 0f

    val level get() = quality.level

    init {
        view.scene = scene
        view.camera = camera
        view.blendMode = BlendMode.TRANSLUCENT
        view.colorGrading = grading
        renderer.clearOptions = Renderer.ClearOptions().apply {
            clear = true
            clearColor = doubleArrayOf(0.0, 0.0, 0.0, 0.0)
        }
        val harmonics = FloatArray(27)
        val bundle = Ktx1Bundle(read("avatar/studio_ibl.ktx"))
        check(bundle.getSphericalHarmonics(harmonics)) { "Studio KTX needs spherical harmonics" }
        room = checkNotNull(Ktx1Reader.createTexture(engine, bundle, false)) { "Could not read the studio light" }
        roomLight = IndirectLight.Builder().reflections(room).irradiance(3, harmonics).intensity(20_000f).build(engine)
        scene.indirectLight = roomLight
        // One light only. A second one from behind casts no shadow, so it leaks onto the nose and lips.
        key = engine.entityManager.create()
        LightManager.Builder(LightManager.Type.DIRECTIONAL).direction(-0.58f, -0.64f, -0.8f)
            .intensity(46_000f).castShadows(true).build(engine, key)
        scene.addEntity(key)
        // Screen-space occlusion smudges soft curves such as the chest, so shadows and the studio light do this work.
        view.ambientOcclusionOptions = view.ambientOcclusionOptions.apply { enabled = false }
        applyQuality()
    }

    private fun applyQuality() {
        val level = quality.level
        view.shadowType = if (level == 0) ShadowType.PCSS else ShadowType.PCF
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
        view.antiAliasing = if (level < 3) AntiAliasing.NONE else AntiAliasing.FXAA
        resizeAt = 0L
    }

    fun resize(width: Int, height: Int) {
        // A new target for every step of a window drag would be slow, so wait until it settles.
        if (size != 0 to 0) resizeAt = System.nanoTime() + 150_000_000L
        size = width to height
    }

    /** Gives the target the size it should have now. False while there is nothing to draw on. */
    private fun fitTarget(): Boolean {
        val (width, height) = size
        if (width <= 0 || height <= 0) return false
        val scale = when (quality.level) {
            4 -> 0.85f
            5 -> 0.72f
            else -> 1f
        }
        val wanted = (width * scale).roundToInt().coerceAtLeast(1) to (height * scale).roundToInt().coerceAtLeast(1)
        if (target != null && (wanted == drawing || System.nanoTime() < resizeAt)) return true
        dropTarget()
        val (w, h) = wanted
        target = engine.createSwapChain(w, h, SwapChain.CONFIG_READABLE)
        if (engine.backend == Engine.Backend.OPENGL) canvas = canvas(w, h)
        view.renderTarget = canvas
        drawing = wanted
        view.viewport = Viewport(0, 0, w, h)
        camera.setLensProjection(LENS.toDouble(), w.toDouble() / h, 0.05, 30.0)
        quality.reset()
        return true
    }

    private fun dropTarget() {
        val old = target ?: return
        engine.flushAndWait() // Finishes the pictures still being copied out.
        engine.destroy(old)
        target = null
        canvas?.let {
            view.renderTarget = null
            val texture = it.getTexture(RenderTarget.AttachmentPoint.COLOR)
            engine.destroy(it)
            texture?.let(engine::destroy)
        }
        canvas = null
    }

    private fun canvas(width: Int, height: Int): RenderTarget {
        val texture = Texture.Builder().width(width).height(height).levels(1)
            .sampler(Texture.Sampler.SAMPLER_2D).format(Texture.InternalFormat.RGBA8)
            .usage(Texture.Usage.COLOR_ATTACHMENT or Texture.Usage.SAMPLEABLE or Texture.Usage.BLIT_SRC).build(engine)
        return RenderTarget.Builder().texture(RenderTarget.AttachmentPoint.COLOR, texture).build(engine)
    }

    fun show(next: AvatarLook, doing: Performance) {
        if (next == look && doing === performance) return
        val before = look
        if (guide?.body != next.body) {
            guide?.destroy()
            guide = null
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
        wake() // Loading may have taken a while, and that is not part of the movement.
    }

    private fun read(path: String) = files.open(path).use { it.readBytes() }

    private fun load(bytes: ByteArray, path: String): FilamentAsset {
        val asset = checkNotNull(loader.createAsset(bytes)) { "Could not read $path" }
        check(resources.loadResources(asset)) { "Could not load the pictures in $path" }
        asset.releaseSourceData()
        return asset
    }

    private fun setProps(clip: Clip) {
        if (clip.props.isEmpty() && props == null) return
        val asset = props ?: load(read("avatar/props.glb"), "avatar/props.glb").also { props = it }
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
        private val model = read("avatar/${body.file}.glb")
        private val asset = load(model, "avatar/${body.file}.glb")
        private val original = skeletons.getValue(body)
        private val fitted = original.fitting(madeFor)
        private val solver = PoseSolver(fitted.first)
        private val scale = fitted.second
        private val joints = original.names.map(::entity)
        // filament-kmp cannot tell the name of an entity, only find one by its name.
        private val parts = meshNodes(model).associate { entity(it) to it.removePrefix("mesh:") }
        private val morphs = parts.keys.mapNotNull { entity ->
            val names = List(asset.getMorphTargetCountAt(entity)) { asset.getMorphTargetNameAt(entity, it).orEmpty() }
            if (names.isEmpty()) null else Morphs(entity, names)
        }
        private val skinMaterials = parts.filterValues { it.startsWith("body") }.keys.flatMap { entity ->
            val rm = engine.renderableManager
            val instance = rm.getInstance(entity)
            List(rm.getPrimitiveCount(instance)) { material(entity, it) }
        }
        private val leftEye = original.names.indexOf("eye.L")
        private val rightEye = original.names.indexOf("eye.R")
        private val idle = IdleMotion()
        private var idleGaze = false
        private var idleBreath = false
        private var skin: Texture? = null
        private var skinName: String? = null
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
                val mode = material(it).material.blendingMode
                rm.setCastShadows(instance, mode == Material.BlendingMode.OPAQUE || mode == Material.BlendingMode.MASKED)
                rm.setReceiveShadows(instance, true)
            }
            scene.addEntities(asset.entities)
        }

        private fun entity(name: String) =
            asset.getFirstEntityByName(name).also { check(it != 0) { "The ${body.file} model has no $name" } }

        private fun material(entity: Int, index: Int = 0): MaterialInstance {
            val rm = engine.renderableManager
            return checkNotNull(rm.getMaterialInstanceAt(rm.getInstance(entity), index)) { "A part has no material" }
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
                renderables.setLayerMask(renderables.getInstance(entity), 0xff, if (look.shows(part)) 1 else 0)
                if (part == "outfit:fitted:top") material(entity).tint(look.top.colour)
            }
        }

        private fun paint(tone: SkinTone) {
            if (skinName != tone.texture) {
                val texture = picture("avatar/${body.file}-skin-${tone.texture}.jpg")
                val sampler = TextureSampler(
                    TextureSampler.MinFilter.LINEAR_MIPMAP_LINEAR, TextureSampler.MagFilter.LINEAR, TextureSampler.WrapMode.REPEAT,
                ).apply { anisotropy = 4f }
                skinMaterials.forEach { it.setParameter("baseColorMap", texture, sampler) }
                skin?.let(engine::destroy)
                skin = texture
                skinName = tone.texture
            }
            skinMaterials.forEach { it.tint(tone.tint, 0.5f) }
        }

        private fun MaterialInstance.tint(colour: Color, saturation: Float = 1f) {
            val linear = colour.convert(ColorSpaces.LinearSrgb)
            val y = 0.2126f * linear.red + 0.7152f * linear.green + 0.0722f * linear.blue
            fun channel(c: Float) = y + saturation * (c - y)
            setParameter("baseColorFactor", channel(linear.red), channel(linear.green), channel(linear.blue), 1f)
        }

        fun move(seconds: Float, step: Float) {
            val pose = player?.at(seconds) ?: return
            last = pose
            if (lively) idle.advance(step)
            val gaze = if (lively && idleGaze) idle.gaze else null
            val transforms = engine.transformManager
            joints.forEachIndexed { i, entity ->
                val parent = original.parents[i]
                val at = if (parent < 0) pose.rootPosition * (1 / scale) else original.rest[i] - original.rest[parent]
                val shift = pose.shifts[i] ?: Vec3.ZERO
                val turn = if (gaze != null && (i == leftEye || i == rightEye)) gaze else pose.rotations[i]
                transforms.setTransform(transforms.getInstance(entity), matrix(turn, at + shift))
            }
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
            scene.removeEntities(asset.entities)
            loader.destroyAsset(asset)
            skin?.let(engine::destroy)
            skin = null
        }
    }

    private fun picture(path: String): Texture = Image.makeFromEncoded(read(path)).use { image ->
        Bitmap().use { bitmap ->
            check(bitmap.allocPixels(ImageInfo(image.width, image.height, ColorType.RGBA_8888, ColorAlphaType.OPAQUE)))
            check(image.readPixels(bitmap)) { "Could not read $path" }
            val pixels = checkNotNull(bitmap.readPixels()) { "Could not read $path" }
            Texture.Builder()
                .width(image.width).height(image.height)
                .levels(32 - Integer.numberOfLeadingZeros(maxOf(image.width, image.height)))
                .sampler(Texture.Sampler.SAMPLER_2D).format(Texture.InternalFormat.SRGB8_A8)
                .usage(Texture.Usage.DEFAULT or Texture.Usage.GEN_MIPMAPPABLE).build(engine).apply {
                    setImage(engine, 0, Texture.PixelBufferDescriptor(pixels, pixels.size, Texture.Format.RGBA, Texture.Type.UBYTE))
                    generateMipmaps(engine)
                }
        }
    }

    fun turn(x: Float, y: Float) {
        dragTurn -= x * 0.5f
        dragLift = (dragLift + y * 0.2f).coerceIn(-4f, 14f)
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
            x.toDouble(), y.toDouble(), z.toDouble(),
        )
    }

    fun wake() {
        lastNanos = 0L
        sinceDraw = 0f
        quality.reset()
    }

    /** Draws one picture. False when this frame is left out. */
    fun draw(nanos: Long, given: Float?, lively: Boolean): Boolean {
        this.lively = lively
        // Sixty pictures a second are enough, also on faster screens.
        if (lastNanos != 0L && nanos - lastNanos < 12_000_000L) return false
        // The window was busy with something else, which says nothing about the speed of the drawing.
        if (nanos - lastNanos > 100_000_000L) quality.reset()
        val step = if (lastNanos == 0L) 0f else ((nanos - lastNanos) / 1e9f).coerceAtMost(0.1f)
        lastNanos = nanos
        val doing = performance ?: return false
        if (!fitTarget()) return false
        elapsed += step
        val seconds = given ?: if (lively) elapsed else doing.start
        sinceDraw = (sinceDraw + step).coerceAtMost(0.1f)
        val swapChain = checkNotNull(target)
        val accepted = if (inFlight.get() >= MAX_IN_FLIGHT) {
            // Keeps the engine moving, so the pictures being copied out arrive.
            renderer.skipFrame(nanos, Renderer.SkipFrameHint.DISPLAY_STUFFED)
            false
        } else {
            renderer.beginFrame(swapChain, nanos)
        }
        if (accepted) {
            guide?.move(seconds, sinceDraw)
            partner?.move(seconds, sinceDraw)
            carry()
            aim(doing.clip.camera, sinceDraw)
            sinceDraw = 0f
            renderer.render(view)
            copyOut()
            renderer.endFrame()
        }
        if (quality.record(nanos, accepted)) applyQuality()
        return accepted
    }

    @OptIn(InternalFilamentApi::class) // The public call copies every picture through a Java array first.
    private fun copyOut() {
        val (width, height) = drawing
        val info = ImageInfo(width, height, ColorType.RGBA_8888, ColorAlphaType.PREMUL)
        inFlight.incrementAndGet()
        canvas?.let {
            val pixels = ByteArray(width * height * 4)
            renderer.readPixels(it, 0, 0, width, height, Texture.PixelBufferDescriptor(pixels, pixels.size, Texture.Format.RGBA, Texture.Type.UBYTE) {
                deliver(Image.makeRaster(info, pixels, width * 4))
                inFlight.decrementAndGet()
            })
            return
        }
        val data = Data.makeUninitialized(width * height * 4)
        renderer.readPixels(0, 0, width, height, data.writableData(), data.size, Texture.Format.RGBA, Texture.Type.UBYTE, width) {
            // Runs on one of the engine's own threads.
            deliver(Image.makeRaster(info, data, width * 4))
            data.close()
            inFlight.decrementAndGet()
        }
    }

    fun release() {
        dropTarget()
        guide?.destroy()
        partner?.destroy()
        props?.let {
            scene.removeEntities(it.entities)
            loader.destroyAsset(it)
        }
        resources.destroy()
        images.destroy()
        AssetLoader.destroy(loader)
        materials.destroyMaterials()
        materials.destroy()
        engine.destroy(renderer)
        engine.destroy(view)
        engine.destroy(grading)
        engine.destroy(scene)
        engine.destroy(roomLight)
        engine.destroy(room)
        val entities = engine.entityManager
        engine.destroy(key)
        entities.destroy(key)
        val eye = camera.entity
        engine.destroyCameraComponent(eye)
        entities.destroy(eye)
        engine.close()
    }

    private companion object {
        const val RADIANS = (PI / 180).toFloat()
        const val MAX_IN_FLIGHT = 2
    }
}

/** The names of the visible parts, read from the model's own description. */
private fun meshNodes(glb: ByteArray): List<String> {
    val length = ByteBuffer.wrap(glb).order(ByteOrder.LITTLE_ENDIAN).getInt(12)
    val nodes = Json.parseToJsonElement(glb.decodeToString(20, 20 + length)).jsonObject.getValue("nodes").jsonArray
    return nodes.map { it.jsonObject }.filter { "mesh" in it }.map { it.getValue("name").jsonPrimitive.content }
}

private data class Morphs(val entity: Int, val names: List<String>, val weights: FloatArray = FloatArray(names.size))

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

/** Lowers the quality when this computer cannot keep up, and raises it again when it has time to spare. */
private class FrameBudget {
    private val targetFps = GraphicsEnvironment.getLocalGraphicsEnvironment().defaultScreenDevice.displayMode.refreshRate
        .let { if (it == DisplayMode.REFRESH_RATE_UNKNOWN) 60 else it.coerceAtMost(60) }
    var level = 0
        private set
    private var failures = 0
    private var start = 0L
    private var frames = 0
    private var goodWindows = 0
    private var best = 0 // The highest quality this computer has not already struggled with.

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
        // Slow movements still look smooth at two thirds, and a large screen shows a soft picture more than a few lost frames.
        if (fps < targetFps * 0.67 && level < 5) {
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
