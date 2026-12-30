package app.bioenergetic.studio

import app.bioenergetic.core.Content
import app.bioenergetic.core.Exercise
import app.bioenergetic.core.motion.ClipPlayer
import app.bioenergetic.core.motion.PoseSolver
import app.bioenergetic.core.motion.Prop
import app.bioenergetic.core.motion.Quat
import app.bioenergetic.core.motion.Skeleton
import app.bioenergetic.core.motion.SolvedPose
import app.bioenergetic.core.motion.Vec3
import app.bioenergetic.core.motion.vec
import java.awt.Color
import java.awt.RenderingHints
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO
import kotlin.math.acos
import kotlin.system.exitProcess

private const val USAGE = """studio check <exercise.json>...            report impossible or unsafe positions
studio sheet <exercise.json> <out.png> [t,t,...]  render the movement from the front and the side
studio where <exercise.json> <t>                  print where the main joints are, in metres
studio cards <exercise.json>...            draw the picture for each exercise's card"""

private val KEY_JOINTS = listOf("root", "spine03", "spine01", "head") +
    listOf("upperarm01", "lowerarm01", "wrist", "upperleg01", "lowerleg01", "foot", "toe").flatMap { listOf("$it.L", "$it.R") }

private class Person(val file: String, val hair: String, val content: File) {
    val solver = PoseSolver(Skeleton.parse(File(content, "avatar/$file.skeleton.json").readText()))
    val parts by lazy {
        readGlb(File(content, "avatar/$file.glb")).filter {
            when (it.name.substringBefore(':')) {
                "hair" -> it.name == "hair:$hair"
                "outfit" -> it.name.startsWith("outfit:fitted")
                "lashes" -> false
                else -> !it.name.startsWith("body:under:") || "fitted" !in it.name
            }
        }
    }
}

fun main(args: Array<String>) {
    if (args.size < 2) {
        println(USAGE)
        exitProcess(2)
    }
    val file = File(args[1]).absoluteFile
    val content = generateSequence(file.parentFile) { it.parentFile }.first { File(it, "avatar").isDirectory }
    val poses = Content.poses(File(content, "poses.json").readText())
    val people = mapOf("guide" to Person("woman", "afro", content), "partner" to Person("man", "short", content))
    fun players(exercise: Exercise) = exercise.clip.actors.map { actor ->
        val person = people[actor.who] ?: error("Unknown actor '${actor.who}'")
        person to ClipPlayer(exercise.clip, person.solver, actor.who, poses)
    }
    when (args[0]) {
        "check" -> {
            var failed = false
            args.drop(1).forEach { path ->
                val problems = runCatching {
                    val exercise = Content.exercise(File(path).readText())
                    review(exercise) + players(exercise).flatMap { (person, player) -> inspect(person, player, exercise) }
                }.getOrElse { listOf("ERROR ${it.message?.lines()?.first()}") }
                println(if (problems.isEmpty()) "OK   $path" else "FAIL $path\n" + problems.joinToString("\n") { "     $it" })
                failed = failed || problems.isNotEmpty()
            }
            if (failed) exitProcess(1)
        }
        "sheet" -> {
            val exercise = Content.exercise(file.readText())
            val times = args.getOrNull(3)?.split(",")?.map { it.toFloat() } ?: List(5) { it * exercise.clip.end / 4f }
            sheet(exercise, players(exercise), content, times, File(args[2]))
        }
        "cards" -> args.drop(1).forEach { path ->
            val exercise = Content.exercise(File(path).readText())
            card(exercise, players(exercise), content)
        }
        "where" -> {
            val exercise = Content.exercise(file.readText())
            players(exercise).forEach { (person, player) ->
                val skeleton = person.solver.skeleton
                val frames = person.solver.worldFrames(player.at(args.getOrNull(2)?.toFloat() ?: 0f))
                println(person.file)
                KEY_JOINTS.forEach { name ->
                    val at = frames[skeleton.index(name)].second
                    println("  %-14s x %6.3f  y %6.3f  z %6.3f".format(name, at.x, at.y, at.z))
                }
            }
        }
        else -> error(USAGE)
    }
}

private fun review(e: Exercise): List<String> = buildList {
    if (e.cues.isEmpty() || e.cues.first().at > 1f) add("the first cue should be spoken straight away")
    e.cues.zipWithNext().forEach { (a, b) ->
        val needed = a.say.split(" ").size / 2.4f
        if (b.at - a.at < needed) add("cue at ${a.at}s needs %.1fs to say but the next starts at ${b.at}s".format(needed))
    }
    if (e.cues.any { it.at > e.seconds }) add("a cue comes after the exercise ends")
    if (e.partner != e.clip.actors.any { it.who == "partner" }) add("'partner' does not match the people in the clip")
}

private fun inspect(person: Person, player: ClipPlayer, e: Exercise): List<String> {
    val solver = person.solver
    val s = solver.skeleton
    val found = linkedMapOf<String, String>()
    var t = 0f
    while (t < e.clip.end) {
        val pose = player.at(t)
        val frames = solver.worldFrames(pose)
        fun note(kind: String, text: String) = found.putIfAbsent("$kind ${(t / 10).toInt()}", "%.1fs ${person.file}: $text".format(t))
        pose.misses.forEach { (limb, miss) -> note(limb, "$limb cannot reach its target by %.0f cm".format(miss * 100)) }
        val deepest = s.data.surface.minBy { solver.skinPoint(frames, it).y }
        val low = solver.skinPoint(frames, deepest).y
        if (low < -0.025f) note("floor", "${s.names[deepest[0].toInt()]} is %.0f cm below the floor".format(-low * 100))
        for (side in listOf("L", "R")) {
            fun bend(a: String, b: String, c: String): Float {
                val p = frames[s.index("$b.$side")].second
                val u = (p - frames[s.index("$a.$side")].second).normalized()
                val v = (frames[s.index("$c.$side")].second - p).normalized()
                return Math.toDegrees(acos((u dot v).coerceIn(-1f, 1f)).toDouble()).toFloat()
            }
            if (bend("upperleg01", "lowerleg01", "foot") > 158f) note("knee$side", "knee $side is bent too far")
            if (bend("upperarm01", "lowerarm01", "wrist") > 150f) note("elbow$side", "elbow $side is bent too far")
            val wrist = pose.rotations[s.index("wrist.$side")]
            val angle = Math.toDegrees(2.0 * acos(kotlin.math.abs(wrist.w).coerceAtMost(1f).toDouble()))
            if (angle > 110) note("wrist$side", "wrist $side is turned %.0f degrees".format(angle))
        }
        t += 0.2f
    }
    return found.values.toList()
}

private fun sheet(e: Exercise, players: List<Pair<Person, ClipPlayer>>, content: File, times: List<Float>, out: File) {
    val (w, h) = 380 to 460
    val props = readGlb(File(content, "avatar/props.glb")).groupBy { it.name }
    val image = BufferedImage(w * times.size, h * 2, BufferedImage.TYPE_INT_RGB)
    val cells = times.indices.toList().parallelStream().map { i ->
        listOf(0f, if (e.clip.camera.turn > 45) -65f else 65f).map { extra -> frame(e, players, props, times[i], extra, w, h) }
    }.toList()
    val g = image.createGraphics()
    g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON)
    cells.forEachIndexed { i, views ->
        views.forEachIndexed { row, view -> g.drawImage(view, i * w, row * h, null) }
        g.color = Color.DARK_GRAY
        g.drawString("%.1f s".format(times[i]), i * w + 8, 16)
    }
    g.dispose()
    ImageIO.write(image, "png", out)
    println("wrote $out")
}

/** A see-through grey picture, cut to the figure. The app colours it to match the exercise. */
private fun card(e: Exercise, players: List<Pair<Person, ClipPlayer>>, content: File) {
    val close = e.clip.camera.distance < 1.2f
    val props = readGlb(File(content, "avatar/props.glb")).groupBy { it.name }
    // Step back far enough to fit the whole body, except when the face is the point.
    val seen = if (close) e.copy(clip = e.clip.copy(props = emptyList()))
    else e.copy(clip = e.clip.copy(camera = e.clip.camera.copy(distance = e.clip.camera.distance * 1.4f)))
    val big = frame(seen, players, props, e.still, 0f, 2400, 2400, backdrop = false)
    fun solid(x: Int, y: Int) = big.getRGB(x, y) ushr 24 != 0
    val xs = (0 until big.width).filter { x -> (0 until big.height).any { solid(x, it) } }
    val ys = (0 until big.height).filter { y -> (0 until big.width).any { solid(it, y) } }
    val cut = big.getSubimage(
        xs.first(), ys.first(), xs.last() - xs.first() + 1,
        // A close-up keeps the head and shoulders.
        ((ys.last() - ys.first() + 1) * if (close) 0.62f else 1f).toInt(),
    )
    val scale = 420f / maxOf(cut.width, cut.height)
    val w = (cut.width * scale).toInt()
    val h = (cut.height * scale).toInt()
    val out = BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB)
    // Averaging every covered pixel keeps the edges smooth.
    fun span(i: Int, size: Int) = (i / scale).toInt().let { it..(((i + 1) / scale).toInt() - 1).coerceIn(it, size - 1) }
    for (y in 0 until h) for (x in 0 until w) {
        var light = 0f
        var hits = 0
        var all = 0
        for (sy in span(y, cut.height)) {
            for (sx in span(x, cut.width)) {
                all++
                val c = cut.getRGB(sx, sy)
                if (c ushr 24 == 0) continue
                hits++
                light += 0.3f * ((c shr 16) and 255) + 0.59f * ((c shr 8) and 255) + 0.11f * (c and 255)
            }
        }
        if (hits == 0) continue
        val grey = (light / hits).toInt().coerceIn(0, 255)
        out.setRGB(x, y, ((255 * hits / all) shl 24) or (grey shl 16) or (grey shl 8) or grey)
    }
    val file = File(content, "cards/${e.id}.png")
    file.parentFile.mkdirs()
    ImageIO.write(out, "png", file)
    println("wrote $file ($w x $h)")
}

private fun frame(
    e: Exercise, players: List<Pair<Person, ClipPlayer>>, props: Map<String, List<Part>>,
    time: Float, extra: Float, w: Int, h: Int, backdrop: Boolean = true,
): BufferedImage {
    val raster = Raster(w, h, e.clip.camera, extra, backdrop)
    val holders = e.clip.actors.map { it.who }.zip(players).toMap()
    e.clip.props.forEach { prop ->
        val held = prop.hold?.split(".")?.let { (who, side) ->
            val (person, player) = holders[who] ?: error("Nobody called '$who' to hold the ${prop.kind}")
            person.solver.grip(person.solver.worldFrames(player.at(time)), side)
        }
        (props[prop.kind] ?: error("Unknown prop '${prop.kind}'")).forEach { raster.place(it, prop, held) }
    }
    players.forEach { (person, player) ->
        val pose = player.at(time)
        val frames = person.solver.worldFrames(pose)
        person.parts.forEach { raster.skin(it, person.solver.skeleton, frames, pose) }
    }
    return raster.finish()
}

private fun Raster.place(part: Part, prop: Prop, held: Pair<Quat, Vec3>?) {
    val turn = (held?.first ?: Quat.IDENTITY) * Quat.euler(0f, prop.turn, 0f)
    val size = vec(prop.size)
    val at = held?.second ?: vec(prop.pos)
    val count = part.positions.size / 3
    fun read(a: FloatArray, i: Int) = Vec3(a[i * 3], a[i * 3 + 1], a[i * 3 + 2])
    draw(
        part,
        Array(count) { val p = read(part.positions, it); at + turn * Vec3(p.x * size.x, p.y * size.y, p.z * size.z) },
        Array(count) { turn * read(part.normals, it) },
    )
}

private fun Raster.skin(part: Part, skeleton: Skeleton, frames: List<Pair<Quat, Vec3>>, pose: SolvedPose) {
    val base = part.positions.copyOf()
    pose.face.forEach { (name, weight) ->
        val delta = part.morphs[name] ?: return@forEach
        if (weight != 0f) for (i in base.indices) base[i] += delta[i] * weight
    }
    val count = base.size / 3
    val joints = part.joints!!
    val weights = part.weights!!
    val positions = Array(count) { Vec3.ZERO }
    val normals = Array(count) { Vec3.ZERO }
    for (v in 0 until count) {
        val p = Vec3(base[v * 3], base[v * 3 + 1], base[v * 3 + 2])
        val n = Vec3(part.normals[v * 3], part.normals[v * 3 + 1], part.normals[v * 3 + 2])
        var sum = Vec3.ZERO
        var turned = Vec3.ZERO
        for (k in 0..3) {
            val weight = weights[v * 4 + k]
            if (weight == 0f) continue
            val j = joints[v * 4 + k]
            val (turn, at) = frames[j]
            sum += (at + turn * (p - skeleton.rest[j])) * weight
            turned += (turn * n) * weight
        }
        positions[v] = sum
        normals[v] = turned
    }
    draw(part, positions, normals)
}

