package com.rizqing.blueoschibi.chibi

import android.opengl.Matrix
import android.util.Log
import com.google.android.filament.Box
import com.google.android.filament.Engine
import com.google.android.filament.EntityManager
import com.google.android.filament.gltfio.FilamentAsset
import org.json.JSONArray
import org.json.JSONObject
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * GLB loader & Filament model pose helper adapted from BlueOS (https://github.com/m89wppy/BlueOS).
 * Measures posed world-space bounds so every chibi (sample, Blue Archive, custom) shares a consistent height.
 */
object ChibiGlbHelper {
    private const val TAG = "ChibiGlbHelper"
    private const val UNLIT = "KHR_materials_unlit"
    private val RX_I = RegexOption.IGNORE_CASE

    private val IDLE_RX = listOf(
        "(\\d+_)?Cafe_Idle",
        "NonWeapon_Idle",
        "Normal_Idle(01)?",
        "Idle",
        "Formation_Idle",
        ".*idle.*",
    ).map { Regex(it, RX_I) }

    // Safe in-place cafe / cute interaction clips (excludes Exs/Victory_Start/Vital_Death cutscenes that fly off-screen)
    private val ACT_CLIPS = Regex(
        "NonWeapon_(Keyboard|Bass|Guitar|Stretching|Study|DessertTable)|(\\d+_)?(Cafe_Reaction|Normal\\d*_Public\\d*|Public\\d*|Victory_End(_Random)?|Normal_Callsign(_Random)?)",
        RX_I,
    )

    /**
     * Converts a raw .glb byte array into a direct ByteBuffer for Filament.
     * When [unlit] is true, adds KHR_materials_unlit to every material so the model renders with
     * clean cel-shaded game colors (and unescapes "\\/" from org.json so image\/png stays valid).
     */
    fun glbForLoading(bytes: ByteArray, unlit: Boolean): ByteBuffer {
        var out = bytes
        if (unlit && bytes.size >= 20) {
            try {
                val b = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
                if (b.getInt(0) == 0x46546C67 && b.getInt(16) == 0x4E4F534A) {
                    val len = b.getInt(12)
                    if (20 + len <= bytes.size) {
                        val g = JSONObject(String(bytes, 20, len, Charsets.UTF_8))
                        val used = g.optJSONArray("extensionsUsed") ?: JSONArray().also { g.put("extensionsUsed", it) }
                        if ((0 until used.length()).none { used.optString(it) == UNLIT }) {
                            used.put(UNLIT)
                        }
                        g.optJSONArray("materials")?.let { mats ->
                            for (i in 0 until mats.length()) {
                                val mt = mats.getJSONObject(i)
                                val ext = mt.optJSONObject("extensions") ?: JSONObject().also { mt.put("extensions", it) }
                                ext.put(UNLIT, JSONObject())
                            }
                        }
                        var json = g.toString().replace("\\/", "/").toByteArray(Charsets.UTF_8)
                        val pad = (4 - json.size % 4) % 4
                        if (pad > 0) json += ByteArray(pad) { ' '.code.toByte() }
                        val restLen = bytes.size - (20 + len)
                        val nb = ByteBuffer.allocateDirect(20 + json.size + restLen).order(ByteOrder.LITTLE_ENDIAN)
                        nb.putInt(0x46546C67)
                            .putInt(2)
                            .putInt(20 + json.size + restLen)
                            .putInt(json.size)
                            .putInt(0x4E4F534A)
                        nb.put(json)
                        nb.put(bytes, 20 + len, restLen)
                        nb.flip()
                        return nb
                    }
                }
            } catch (e: Exception) {
                Log.w(TAG, "Failed to patch KHR_materials_unlit; loading raw glb", e)
            }
        }
        return ByteBuffer.allocateDirect(out.size).order(ByteOrder.nativeOrder()).put(out).apply { flip() }
    }

    private data class PosedBounds(
        val centerX: Float,
        val minY: Float,
        val centerZ: Float,
        val width: Float,
        val height: Float,
    )

    private data class MeshBox(
        val minX: Float,
        val maxX: Float,
        val minY: Float,
        val maxY: Float,
        val minZ: Float,
        val maxZ: Float,
        val extent: Float,
    )

    private fun measurePosedBounds(engine: Engine, asset: FilamentAsset, headEntity: Int): PosedBounds {
        val rm = engine.renderableManager
        val tm = engine.transformManager
        val rootInst = tm.getInstance(asset.root)
        val identity = FloatArray(16).also { Matrix.setIdentityM(it, 0) }
        if (rootInst != 0) tm.setTransform(rootInst, identity)

        val world = FloatArray(16)
        val localBox = Box()
        val entities = asset.entities
        val coreEntities = entities.filter { e ->
            if (!rm.hasComponent(e) || !tm.hasComponent(e)) return@filter false
            val n = asset.getName(e)?.lowercase().orEmpty()
            !n.contains("prop") && !n.contains("weapon") && !n.contains("shadow") &&
                !n.contains("mouth_") && !n.contains("vehicle") && !n.contains("drone") &&
                !n.contains("heli") && !n.contains("vfx") && !n.contains("effect") && !n.contains("aura")
        }
        val targets = if (coreEntities.isNotEmpty()) coreEntities else entities.toList()

        val meshBoxes = ArrayList<MeshBox>(targets.size)
        for (e in targets) {
            if (!rm.hasComponent(e) || !tm.hasComponent(e)) continue
            rm.getAxisAlignedBoundingBox(rm.getInstance(e), localBox)
            tm.getWorldTransform(tm.getInstance(e), world)
            val cx = localBox.center[0]
            val cy = localBox.center[1]
            val cz = localBox.center[2]
            val hx = localBox.halfExtent[0]
            val hy = localBox.halfExtent[1]
            val hz = localBox.halfExtent[2]
            if (hx <= 0f && hy <= 0f && hz <= 0f) continue

            var bMinX = Float.POSITIVE_INFINITY
            var bMinY = Float.POSITIVE_INFINITY
            var bMinZ = Float.POSITIVE_INFINITY
            var bMaxX = Float.NEGATIVE_INFINITY
            var bMaxY = Float.NEGATIVE_INFINITY
            var bMaxZ = Float.NEGATIVE_INFINITY
            for (sx in -1..1 step 2) {
                for (sy in -1..1 step 2) {
                    for (sz in -1..1 step 2) {
                        val lx = cx + sx * hx
                        val ly = cy + sy * hy
                        val lz = cz + sz * hz
                        val wx = world[0] * lx + world[4] * ly + world[8] * lz + world[12]
                        val wy = world[1] * lx + world[5] * ly + world[9] * lz + world[13]
                        val wz = world[2] * lx + world[6] * ly + world[10] * lz + world[14]
                        bMinX = min(bMinX, wx)
                        bMinY = min(bMinY, wy)
                        bMinZ = min(bMinZ, wz)
                        bMaxX = max(bMaxX, wx)
                        bMaxY = max(bMaxY, wy)
                        bMaxZ = max(bMaxZ, wz)
                    }
                }
            }
            val extent = maxOf(bMaxX - bMinX, bMaxY - bMinY, bMaxZ - bMinZ)
            if (extent > 0.001f) {
                meshBoxes += MeshBox(bMinX, bMaxX, bMinY, bMaxY, bMinZ, bMaxZ, extent)
            }
        }

        // Filter out outlier props/vehicles whose bounding extent exceeds 3x the median mesh extent
        val filteredBoxes = if (meshBoxes.size >= 2) {
            val sortedExtents = meshBoxes.map { it.extent }.sorted()
            val medianExtent = sortedExtents[sortedExtents.size / 2].coerceAtLeast(0.01f)
            meshBoxes.filter { it.extent <= medianExtent * 3f }.ifEmpty { meshBoxes }
        } else {
            meshBoxes
        }

        var minX = Float.POSITIVE_INFINITY
        var minY = Float.POSITIVE_INFINITY
        var minZ = Float.POSITIVE_INFINITY
        var maxX = Float.NEGATIVE_INFINITY
        var maxY = Float.NEGATIVE_INFINITY
        var maxZ = Float.NEGATIVE_INFINITY
        for (mb in filteredBoxes) {
            minX = min(minX, mb.minX)
            minY = min(minY, mb.minY)
            minZ = min(minZ, mb.minZ)
            maxX = max(maxX, mb.maxX)
            maxY = max(maxY, mb.maxY)
            maxZ = max(maxZ, mb.maxZ)
        }

        if (filteredBoxes.isEmpty()) {
            val ab = asset.boundingBox
            minX = ab.center[0] - ab.halfExtent[0]
            maxX = ab.center[0] + ab.halfExtent[0]
            minY = ab.center[1] - ab.halfExtent[1]
            maxY = ab.center[1] + ab.halfExtent[1]
            minZ = ab.center[2] - ab.halfExtent[2]
            maxZ = ab.center[2] + ab.halfExtent[2]
        }

        // If head bone is higher than raw mesh bounds (e.g. skinned mesh bind pose offset), use head bone anchor
        if (headEntity != 0 && tm.hasComponent(headEntity)) {
            tm.getWorldTransform(tm.getInstance(headEntity), world)
            val headCenterY = world[13]
            val headX = world[12]
            val headZ = world[14]
            if (headCenterY.isFinite() && headCenterY > minY + 0.05f) {
                // In Blue Archive SD chibis, head center sits ~68-75% up the total stature
                val estimatedTop = headCenterY + (headCenterY - minY) * 0.34f
                maxY = max(maxY, estimatedTop)
                if (abs(headX - (minX + maxX) * 0.5f) > 0.25f) {
                    minX = headX - 0.25f
                    maxX = headX + 0.25f
                    minZ = headZ - 0.2f
                    maxZ = headZ + 0.2f
                }
            }
        }

        val h = (maxY - minY).coerceAtLeast(0.05f)
        val w = (maxX - minX).coerceAtLeast(0.05f)
        return PosedBounds(
            centerX = (minX + maxX) * 0.5f,
            minY = minY,
            centerZ = (minZ + maxZ) * 0.5f,
            width = w,
            height = h,
        )
    }

    class Model(
        private val engine: Engine,
        val asset: FilamentAsset,
        val name: String,
    ) {
        val animator = asset.instance.animator
        private val names = (0 until animator.animationCount).map { animator.getAnimationName(it) }

        private fun find(vararg rx: Regex): Int {
            for (r in rx) {
                val i = names.indexOfFirst { r.matches(it) }
                if (i >= 0) return i
            }
            return -1
        }

        val idle = find(*IDLE_RX.toTypedArray()).coerceAtLeast(if (names.isEmpty()) -1 else 0)
        val walk = find(
            Regex("(\\d+_)?Cafe_Walk(_Ing)?", RX_I),
            Regex("(\\d+_)?Normal_Walk(_Ing)?", RX_I),
            Regex("Move_Ing(01)?", RX_I),
            Regex("Walk(ing)?", RX_I),
            Regex("Move", RX_I),
            Regex("Run", RX_I),
            Regex(".*(walk|move|run)(?!.*(start|end|stop)).*", RX_I),
            Regex(".*walk.*", RX_I),
        ).let { matched ->
            if (matched >= 0) matched else names.indices.firstOrNull { it != idle } ?: idle
        }
        val react = find(
            Regex("(\\d+_)?Cafe_Reaction", RX_I),
            Regex("Victory_End(_Random)?", RX_I),
            Regex("Normal\\d*_Public\\d*", RX_I),
            Regex("Public\\d*", RX_I),
            Regex("Wave|Yes|ThumbsUp", RX_I),
            Regex(".*(reaction|public).*", RX_I),
        )
        // Prefer happy/playful tap animations instead of Vital_Death which drops/flies off-screen
        val tap = find(
            Regex("(\\d+_)?Cafe_Reaction", RX_I),
            Regex("Normal_Callsign(_Random)?", RX_I),
            Regex("Victory_End(_Random)?", RX_I),
            Regex("Public\\d*", RX_I),
            Regex("Jump", RX_I),
        ).let { if (it < 0) react else it }
        val pick = find(Regex("Formation_Pickup", RX_I), Regex("Jump", RX_I), Regex(".*pickup.*", RX_I))
        val sit = find(Regex("NonWeapon_Sitting", RX_I), Regex("NonWeapon_DessertTable", RX_I), Regex("NonWeapon_Study", RX_I), Regex("Sitting", RX_I), Regex(".*sit.*", RX_I))
        val hop = find(Regex("Jump", RX_I), Regex("Move_Jump(01)?", RX_I), Regex(".*jump.*", RX_I))
        val acts = names.indices.filter { ACT_CLIPS.matches(names[it]) && it != sit }

        private fun has(i: Int) = i in names.indices
        fun duration(i: Int): Float = if (!has(i)) 1f else animator.getAnimationDuration(i).coerceAtLeast(0.05f)

        // Snap unit scale to standard Blue Archive GLB ranges (meters ~0.8-2.0 vs cm ~80-200)
        private val snappedHeight: Float
        private val isCentimeterModel: Boolean
        fun normalizedScale(sizeDp: Float): Float {
            val baseRef = if (isCentimeterModel) sizeDp / 100f else sizeDp
            return (sizeDp / snappedHeight).coerceIn(baseRef * 0.30f, baseRef * 1.80f)
        }

        private val tm = engine.transformManager
        private val wrapper: Int = EntityManager.get().create()
        private val head = asset.getFirstEntityByName("Bip001 Head").let { if (it != 0) it else asset.getFirstEntityByName("Head") }
        private val neck = asset.getFirstEntityByName("Bip001 Neck")
        private val rootBone = asset.getFirstEntityByName("Bip001").let { if (it != 0) it else asset.getFirstEntityByName("ChibiRoot") }
        private val bounds: PosedBounds
        private val baseRootX: Float
        private val baseRootY: Float
        private val baseRootZ: Float

        private val m = FloatArray(16)
        private val tmp = FloatArray(16)
        private val rot = FloatArray(16)
        private val lastHead = FloatArray(16).also { Matrix.setIdentityM(it, 0) }
        private val lastNeck = FloatArray(16).also { Matrix.setIdentityM(it, 0) }
        private var bendApplied = false

        init {
            if (has(idle)) {
                animator.applyAnimation(idle, 0f)
                animator.updateBoneMatrices()
            }
            bounds = measurePosedBounds(engine, asset, head)
            isCentimeterModel = bounds.height >= 25f
            snappedHeight = if (isCentimeterModel) {
                bounds.height.coerceIn(80f, 200f)
            } else {
                bounds.height.coerceIn(0.6f, 2.2f)
            }
            tm.create(wrapper)
            if (tm.hasComponent(asset.root)) {
                tm.setParent(tm.getInstance(asset.root), tm.getInstance(wrapper))
            }
            if (rootBone != 0 && tm.hasComponent(rootBone)) {
                tm.getTransform(tm.getInstance(rootBone), tmp)
                baseRootX = tmp[12]
                baseRootY = tmp[13]
                baseRootZ = tmp[14]
            } else {
                baseRootX = 0f
                baseRootY = 0f
                baseRootZ = 0f
            }
        }

        val widthPerHeight = (bounds.width / bounds.height).coerceIn(0.35f, 1.35f)

        fun pose(
            clip: Int,
            t: Float,
            prev: Int,
            prevT: Float,
            fade: Float,
            pitch: Float,
            roll: Float,
            px: Float,
            py: Float,
            pz: Float,
            tilt: Float,
            turn: Float,
            sizeDp: Float,
            squash: Float,
        ) {
            if (bendApplied) {
                undo(head, lastHead)
                undo(neck, lastNeck)
                bendApplied = false
            }
            if (has(clip)) animator.applyAnimation(clip, t)
            if (has(prev) && prev != clip && fade < 1f) animator.applyCrossFade(prev, prevT, fade)

            // Guard against animations drifting root bone far away or spiking scale 50x mid-clip
            if (rootBone != 0 && tm.hasComponent(rootBone)) {
                val ri = tm.getInstance(rootBone)
                tm.getTransform(ri, tmp)
                val maxDrift = snappedHeight * 0.45f
                val dx = tmp[12] - baseRootX
                val dy = tmp[13] - baseRootY
                val dz = tmp[14] - baseRootZ
                var changed = false
                if (abs(dx) > maxDrift || abs(dy) > maxDrift || abs(dz) > maxDrift) {
                    tmp[12] = baseRootX + dx.coerceIn(-maxDrift, maxDrift)
                    tmp[13] = baseRootY + dy.coerceIn(-maxDrift, maxDrift)
                    tmp[14] = baseRootZ + dz.coerceIn(-maxDrift, maxDrift)
                    changed = true
                }
                val sx = kotlin.math.sqrt(tmp[0] * tmp[0] + tmp[1] * tmp[1] + tmp[2] * tmp[2])
                if (sx.isFinite() && (sx > 2.2f || (sx in 0.0001f..0.3f))) {
                    val targetS = sx.coerceIn(0.45f, 1.85f) / sx
                    for (col in 0..2) {
                        tmp[col * 4] *= targetS
                        tmp[col * 4 + 1] *= targetS
                        tmp[col * 4 + 2] *= targetS
                    }
                    changed = true
                }
                if (changed) tm.setTransform(ri, tmp)
            }

            if (abs(pitch) > 0.002f || abs(roll) > 0.002f) {
                bend(head, pitch, roll, lastHead)
                bend(neck, pitch * 0.4f, roll * 0.4f, lastNeck)
                bendApplied = true
            }
            animator.updateBoneMatrices()

            val k = normalizedScale(sizeDp)
            Matrix.setIdentityM(m, 0)
            Matrix.translateM(m, 0, px, py, pz)
            Matrix.rotateM(m, 0, Math.toDegrees(tilt.toDouble()).toFloat(), 1f, 0f, 0f)
            Matrix.rotateM(m, 0, Math.toDegrees(turn.toDouble()).toFloat(), 0f, 1f, 0f)
            Matrix.scaleM(m, 0, k * (1 + squash * 0.5f), k * (1 - squash), k * (1 + squash * 0.5f))
            Matrix.translateM(m, 0, -bounds.centerX, -bounds.minY, -bounds.centerZ)
            tm.setTransform(tm.getInstance(wrapper), m)
        }

        fun destroyWrapper() {
            if (tm.hasComponent(wrapper)) tm.destroy(wrapper)
            EntityManager.get().destroy(wrapper)
        }

        private fun bend(e: Int, pitch: Float, roll: Float, keep: FloatArray) {
            if (e == 0 || !tm.hasComponent(e)) return
            val i = tm.getInstance(e)
            Matrix.setIdentityM(rot, 0)
            Matrix.rotateM(rot, 0, Math.toDegrees(pitch.toDouble()).toFloat(), 1f, 0f, 0f)
            Matrix.rotateM(rot, 0, Math.toDegrees(roll.toDouble()).toFloat(), 0f, 0f, 1f)
            tm.getTransform(i, tmp)
            Matrix.multiplyMM(m, 0, tmp, 0, rot, 0)
            tm.setTransform(i, m)
            System.arraycopy(rot, 0, keep, 0, 16)
        }

        private fun undo(e: Int, last: FloatArray) {
            if (e == 0 || !tm.hasComponent(e)) return
            val i = tm.getInstance(e)
            tm.getTransform(i, tmp)
            Matrix.transposeM(rot, 0, last, 0)
            Matrix.multiplyMM(m, 0, tmp, 0, rot, 0)
            tm.setTransform(i, m)
            Matrix.setIdentityM(last, 0)
        }

        fun headScreenY(): Float? {
            if (head == 0 || !tm.hasComponent(head)) return null
            tm.getWorldTransform(tm.getInstance(head), tmp)
            return -tmp[13]
        }

        fun headScreenX(): Float? {
            if (head == 0 || !tm.hasComponent(head)) return null
            tm.getWorldTransform(tm.getInstance(head), tmp)
            return tmp[12]
        }
    }
}
