package com.rizqing.blueoschibi.chibi

import android.opengl.Matrix
import android.util.Log
import com.google.android.filament.Box
import com.google.android.filament.Engine
import com.google.android.filament.gltfio.FilamentAsset
import org.json.JSONArray
import org.json.JSONObject
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * GLB loader & Filament model pose helper adapted from BlueOS (https://github.com/m89wppy/BlueOS).
 */
object ChibiGlbHelper {
    private const val TAG = "ChibiGlbHelper"
    private const val UNLIT = "KHR_materials_unlit"
    private val RX_I = RegexOption.IGNORE_CASE

    private val IDLE_RX = listOf(
        "(\\d+_)?Cafe_Idle",
        "NonWeapon_Idle",
        "Normal_Idle",
        "Idle",
        "Formation_Idle",
        ".*idle.*",
    ).map { Regex(it, RX_I) }

    private val ACT_CLIPS = Regex(
        "NonWeapon_(Keyboard|Bass|Guitar|Stretching|Study|DessertTable)|(\\d+_)?(Public(01|_01)?|Victory_Start|Normal(01)?_Callsign|Exs)",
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
                        val rest = bytes.copyOfRange(20 + len, bytes.size)
                        val nb = ByteBuffer.allocate(20 + json.size + rest.size).order(ByteOrder.LITTLE_ENDIAN)
                        nb.putInt(0x46546C67)
                            .putInt(2)
                            .putInt(20 + json.size + rest.size)
                            .putInt(json.size)
                            .putInt(0x4E4F534A)
                        nb.put(json)
                        nb.put(rest)
                        out = nb.array()
                    }
                }
            } catch (e: Exception) {
                Log.w(TAG, "Failed to patch KHR_materials_unlit; loading raw glb", e)
            }
        }
        return ByteBuffer.allocateDirect(out.size).order(ByteOrder.nativeOrder()).put(out).apply { flip() }
    }

    fun bodyBox(engine: Engine, asset: FilamentAsset): Box {
        val rm = engine.renderableManager
        var best: Box? = null
        var bestVolume = 0f
        for (e in asset.entities) {
            if (!rm.hasComponent(e)) continue
            val b = rm.getAxisAlignedBoundingBox(rm.getInstance(e), Box())
            val v = b.halfExtent[0] * b.halfExtent[1] * b.halfExtent[2]
            if (best == null || v > bestVolume) {
                best = b
                bestVolume = v
            }
        }
        return best ?: asset.boundingBox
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
        val walk = find(Regex("(\\d+_)?Cafe_Walk", RX_I), Regex("Walk(ing)?", RX_I), Regex(".*walk.*", RX_I), Regex("Move_Ing", RX_I))
            .let { if (it < 0) idle else it }
        val react = find(Regex("(\\d+_)?Cafe_Reaction", RX_I), Regex("Victory_Start|Victory_End|Wave|Yes|ThumbsUp", RX_I), Regex(".*(reaction|victory).*", RX_I))
        val tap = find(Regex("Vital_Death", RX_I), Regex("Death", RX_I), Regex(".*(death|die).*", RX_I))
        val pick = find(Regex("Formation_Pickup", RX_I), Regex("Jump", RX_I), Regex(".*pickup.*", RX_I))
        val sit = find(Regex("NonWeapon_Sitting", RX_I), Regex("NonWeapon_DessertTable", RX_I), Regex("NonWeapon_Study", RX_I), Regex("Sitting", RX_I), Regex(".*sit.*", RX_I))
        val hop = find(Regex("Move_Jump", RX_I), Regex("Jump", RX_I), Regex(".*jump.*", RX_I))
        val acts = names.indices.filter { ACT_CLIPS.matches(names[it]) && it != sit }

        private fun has(i: Int) = i in names.indices
        fun duration(i: Int): Float = if (!has(i)) 1f else animator.getAnimationDuration(i).coerceAtLeast(0.05f)

        private val tm = engine.transformManager
        private val box = bodyBox(engine, asset)
        private val up = if (box.halfExtent[2] > box.halfExtent[1] * 1.3f) 2 else 1
        private val minUp = box.center[up] - box.halfExtent[up]
        private val height = (box.halfExtent[up] * 2).coerceAtLeast(0.001f)
        val widthPerHeight = ((box.halfExtent[0] * 2) / height).coerceIn(0.3f, 1.5f)

        private val head = asset.getFirstEntityByName("Bip001 Head").let { if (it != 0) it else asset.getFirstEntityByName("Head") }
        private val neck = asset.getFirstEntityByName("Bip001 Neck")
        private val m = FloatArray(16)
        private val tmp = FloatArray(16)
        private val rot = FloatArray(16)
        private val lastHead = FloatArray(16).also { Matrix.setIdentityM(it, 0) }
        private val lastNeck = FloatArray(16).also { Matrix.setIdentityM(it, 0) }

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
            undo(head, lastHead)
            undo(neck, lastNeck)
            if (has(clip)) animator.applyAnimation(clip, t)
            if (has(prev) && fade < 1f) animator.applyCrossFade(prev, prevT, fade)
            bend(head, pitch, roll, lastHead)
            bend(neck, pitch * 0.4f, roll * 0.4f, lastNeck)
            animator.updateBoneMatrices()

            val k = sizeDp / height
            Matrix.setIdentityM(m, 0)
            Matrix.translateM(m, 0, px, py, pz)
            Matrix.rotateM(m, 0, Math.toDegrees(tilt.toDouble()).toFloat(), 1f, 0f, 0f)
            Matrix.rotateM(m, 0, Math.toDegrees(turn.toDouble()).toFloat(), 0f, 1f, 0f)
            Matrix.scaleM(m, 0, k * (1 + squash * 0.5f), k * (1 - squash), k * (1 + squash * 0.5f))
            Matrix.translateM(m, 0, -box.center[0], -minUp, -box.center[2])
            tm.setTransform(tm.getInstance(asset.root), m)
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
