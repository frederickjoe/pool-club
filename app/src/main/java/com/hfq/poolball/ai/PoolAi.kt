package com.hfq.poolball.ai

import com.hfq.poolball.game.Difficulty
import com.hfq.poolball.game.Phase
import com.hfq.poolball.game.Players
import com.hfq.poolball.game.PoolMatch
import com.hfq.poolball.physics.PoolSpec
import com.hfq.poolball.physics.PoolWorld
import java.util.Random
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/** AI 的一次完整出杆方案（含自由球放置位置）。 */
data class AiPlan(
    val placeX: Double? = null,
    val placeZ: Double? = null,
    val dirX: Double,
    val dirZ: Double,
    val power: Double,
    val sideTip: Double = 0.0,
    val topTip: Double = 0.0,
    val targetBall: Int = -1,
    val pocket: Int = -1,
    val isSafety: Boolean = false,
)

/**
 * 八球 AI：几何候选（目标球 × 袋口 × 假想球）→ 真实物理推演验证 → 按难度加入瞄准/力度误差。
 *
 * 三档难度梯度：
 * - EASY：只看几何、从前几个候选中随机挑，误差大（约 1.6° / 14% 力度），不推演。
 * - NORMAL：推演前 10 个候选，误差约 0.45° / 5.5%，选能进球且走位不错的一杆。
 * - HARD：推演前 24 个候选（含加力重试），误差约 0.09° / 2.2%，按下一杆机会评估走位，
 *   无进球机会时用推演筛选安全球。
 */
object PoolAi {
    private const val SIM_MAX_SECONDS = 14.0
    private const val GEOM_MARGIN = 0.0024

    private data class Params(
        val sigmaDeg: Double,
        val powerErr: Double,
        val maxCandidates: Int,
        val maxSims: Int,
        val margin: Double,
        val minCut: Double,
    )

    private fun paramsFor(d: Difficulty): Params = when (d) {
        Difficulty.EASY -> Params(sigmaDeg = 0.80, powerErr = 0.12, maxCandidates = 4, maxSims = 0, margin = 0.0020, minCut = 0.12)
        Difficulty.NORMAL -> Params(sigmaDeg = 0.30, powerErr = 0.04, maxCandidates = 12, maxSims = 28, margin = 0.0022, minCut = 0.23)
        Difficulty.HARD -> Params(sigmaDeg = 0.055, powerErr = 0.015, maxCandidates = 24, maxSims = 72, margin = 0.0028, minCut = 0.22)
    }

    private data class PotGeom(
        val target: Int,
        val pocket: Int,
        val dirX: Double,
        val dirZ: Double,
        val cueDist: Double,
        val potDist: Double,
        val cutCos: Double,
        val score: Double,
        val placeX: Double?,
        val placeZ: Double?,
    )

    private data class PlaceSpot(val x: Double, val z: Double)

    // ------------------------------------------------------------ 入口

    /**
     * 为当前行动方规划一杆。不会修改 [match]；可安全地在后台线程运行。
     * [match] 应处于 AIM / AI_THINKING / PLACE_CUE 等稳定状态。
     */
    fun plan(match: PoolMatch, rng: Random): AiPlan {
        val player = match.currentPlayer
        val targets = match.legalTargets(player)
        if (targets.isEmpty()) {
            // 理论上不会出现（只剩母球）；仍给出一个安全方向避免崩溃
            return AiPlan(placeX = if (match.ballInHand) match.placeX else null, placeZ = if (match.ballInHand) match.placeZ else null, dirX = 1.0, dirZ = 0.0, power = 0.35)
        }
        val params = paramsFor(match.difficulty)
        val needsPlacement = match.ballInHand || match.phase == Phase.PLACE_CUE

        val candidates = ArrayList<PotGeom>()
        if (needsPlacement) {
            for (t in targets) {
                for (p in PoolSpec.pockets) {
                    val g = bestPlacementForPot(match, t, p.index, params.margin, params.minCut)
                    if (g != null) candidates.add(g)
                }
            }
        } else {
            val cue = match.world.cue()
            for (t in targets) {
                for (p in PoolSpec.pockets) {
                    val g = potGeometry(match.world, cue.x, cue.z, t, p.index, params.minCut, params.margin, false)
                    if (g != null) candidates.add(g)
                }
            }
        }
        candidates.sortByDescending { it.score }

        when (match.difficulty) {
            Difficulty.EASY -> {
                if (candidates.isNotEmpty()) {
                    val top = min(params.maxCandidates, candidates.size)
                    // 前几个候选随机、略偏向高分；不做物理推演，直接带误差出杆
                    val r = rng.nextDouble().pow(1.55)
                    val idx = (r * top).toInt().coerceIn(0, top - 1)
                    val g = candidates[idx]
                    return noisyPlan(g, rng, params, primarySpinFor(g.cutCos), 1.03, isSafety = false)
                }
                return safetyPlan(match, rng, targets, params)
            }

            Difficulty.NORMAL, Difficulty.HARD -> {
                val pool = candidates.take(params.maxCandidates)
                var best: AiPlan? = null
                var bestScore = Double.NEGATIVE_INFINITY
                var sims = 0
                val hard = match.difficulty == Difficulty.HARD
                for (g in pool) {
                    if (sims >= params.maxSims) break
                    // 直球用低杆避免母球跟进摔袋；切球先试自然跟进，再试低杆控制走位
                    val spins = if (hard) doubleArrayOf(primarySpinFor(g.cutCos), secondarySpinFor(g.cutCos)) else doubleArrayOf(primarySpinFor(g.cutCos))
                    val factors = doubleArrayOf(1.0, 1.15)
                    var candidateDone = false
                    for (spin in spins) {
                        if (candidateDone || sims >= params.maxSims) break
                        for (f in factors) {
                            if (sims >= params.maxSims) break
                            sims++
                            val plan = noisyPlan(g, rng, params, spin, f, isSafety = false)
                            val sim = applyPlan(match, plan) ?: continue
                            val won = sim.winner == player
                            val lost = sim.winner == 1 - player
                            val pottedTarget = g.target in sim.lastPotted
                            val legalPot = !lost && !sim.lastShotFoul && pottedTarget &&
                                (won || sim.phase != Phase.GAME_OVER)
                            if (!legalPot) continue
                            val score = if (won) {
                                5000.0 + g.score * 0.1
                            } else {
                                val next = bestGeomThreatScore(sim, player)
                                1000.0 + g.score * 0.6 + next * 0.85
                            }
                            if (score > bestScore) {
                                bestScore = score
                                best = plan
                            }
                            if (!hard) {
                                // 标准难度：找到第一个可验证进球即采纳
                                candidateDone = true
                                break
                            }
                            // 高手：同候选再尝试另一种杆法与力度，择优走位
                        }
                    }
                    if (best != null && !hard) break
                }
                if (best != null) return best
                return safetyPlan(match, rng, targets, params)
            }
        }
    }

    /**
     * 把方案应用到一份深拷贝上并跑完整杆，返回推演后的对局；方案非法时返回 null。
     * 同时服务于 AI 规划与测试中的自动对弈。
     */
    fun applyPlan(base: PoolMatch, plan: AiPlan): PoolMatch? {
        val sim = base.deepCopy(silent = true)
        // 人工/测试可能传入不匹配的阶段：统一恢复到该玩家的稳定击球前状态
        if (sim.winner != null) return null
        if (sim.phase == Phase.GAME_OVER) return null
        if (sim.ballInHand || sim.phase == Phase.PLACE_CUE) {
            if (plan.placeX == null || plan.placeZ == null) return null
            sim.movePlacement(plan.placeX, plan.placeZ)
            // 规划阶段使用的合法性判定比 confirmPlacement 略严格，正常不会失败
            if (!sim.isPlacementValid()) return null
            if (!sim.confirmPlacement()) return null
        }
        // 人类出杆需在 AIM，AI 出杆需在 AI_THINKING
        val human = sim.currentPlayer == Players.HUMAN
        if (human && sim.phase != Phase.AIM) {
            if (sim.phase == Phase.AI_THINKING) sim.phase = Phase.AIM else return null
        }
        if (!human && sim.phase != Phase.AI_THINKING) {
            if (sim.phase == Phase.AIM) sim.phase = Phase.AI_THINKING else return null
        }
        if (!sim.strike(plan.dirX, plan.dirZ, plan.power, plan.sideTip, plan.topTip)) return null
        sim.runToRest(SIM_MAX_SECONDS)
        if (sim.phase == Phase.MOVING) return null
        return sim
    }

    // ------------------------------------------------------------ 候选与评分

    /** 直球（切角很小）默认带低杆，避免母球沿目标球线路跟进摔袋；有切角时用接近自然滚动的高杆跟进。 */
    private fun primarySpinFor(cutCos: Double): Double = if (cutCos > 0.975) -0.30 else 0.34

    /** 备选杆法：直球减一点低杆（更接近定杆）；切球减小跟进以控制母球。 */
    private fun secondarySpinFor(cutCos: Double): Double = if (cutCos > 0.975) -0.14 else 0.10

    private fun noisyPlan(g: PotGeom, rng: Random, params: Params, topSpin: Double, powerFactor: Double, isSafety: Boolean): AiPlan {
        val ang = (rng.nextDouble() * 2.0 - 1.0) * params.sigmaDeg
        val (dx, dz) = rotate(g.dirX, g.dirZ, ang)
        val t = (topSpin + (rng.nextDouble() * 2.0 - 1.0) * 0.02).coerceIn(-0.5, 0.5)
        // 杆法决定起杆速度：低杆会先滑动消耗更多动能，需要更大初速；力度误差按速度相对量施加
        val baseSpeed = potSpeed(g.cueDist, g.potDist, g.cutCos, t)
        val speed = baseSpeed * (1.0 + (rng.nextDouble() * 2.0 - 1.0) * params.powerErr) * powerFactor
        val p = PoolSpec.speedToPower(speed.coerceIn(0.9, PoolSpec.MAX_POWER_SPEED))
        return AiPlan(
            placeX = g.placeX,
            placeZ = g.placeZ,
            dirX = dx, dirZ = dz,
            power = p,
            topTip = t,
            targetBall = g.target,
            pocket = g.pocket,
            isSafety = isSafety,
        )
    }

    private fun rotate(dx: Double, dz: Double, deg: Double): Pair<Double, Double> {
        val rad = deg * PI / 180.0
        val c = cos(rad); val s = sin(rad)
        return (dx * c - dz * s) to (dx * s + dz * c)
    }

    /**
     * 给定杆法偏心（topTip：+ 高杆，- 低杆，单位 R）估算母球初始速度。
     * 目标球到袋所需速度 → 碰撞后母球所需滚动速度 → 加上沿途滚动损耗 →
     * 再除以该杆法滑动结束后能保留的滚动速度比例（中杆约 5/7，低杆明显更低）。
     */
    private fun potSpeed(cueDist: Double, potDist: Double, cutCos: Double, topTip: Double): Double {
        val objSpeed = 1.08 * sqrt(potDist + 0.10) + 0.18
        // 碰撞后目标球速度 ≈ 母球碰前速度 × cos(切角) × 0.94
        val cueAtContact = objSpeed / (0.94 * max(cutCos, 0.25))
        val rollNeeded = cueAtContact + 0.24 * cueDist + 0.22
        // 滑动摩擦把初始速度转为滚动的保留比例：高杆接近 1，中杆 5/7，低杆更低
        val keep = ((5.0 / 7.0) * (1.0 + topTip.coerceIn(-0.48, 0.40))).coerceAtLeast(0.34)
        return (rollNeeded / keep).coerceIn(0.9, 7.2)
    }

    private fun potGeometry(
        world: PoolWorld,
        cueX: Double,
        cueZ: Double,
        targetId: Int,
        pocketIndex: Int,
        minCut: Double,
        margin: Double,
        placementMode: Boolean,
    ): PotGeom? {
        val target = world.balls[targetId]
        if (target.pocketed) return null
        val pocket = PoolSpec.pockets[pocketIndex]
        var ox = pocket.captureX - target.x
        var oz = pocket.captureZ - target.z
        val potDist = hypot(ox, oz)
        if (potDist < 1e-4) return null
        ox /= potDist; oz /= potDist
        // 假想球：母球碰到目标球瞬间的球心位置
        val ghostX = target.x - ox * PoolSpec.BALL_D
        val ghostZ = target.z - oz * PoolSpec.BALL_D
        // 假想球必须位于台内可停留区域
        val maxX = PoolSpec.PLAY_L - PoolSpec.BALL_R + 0.001
        val maxZ = PoolSpec.PLAY_W - PoolSpec.BALL_R + 0.001
        if (abs(ghostX) > maxX || abs(ghostZ) > maxZ) return null
        var dx = ghostX - cueX
        var dz = ghostZ - cueZ
        val cueDist = hypot(dx, dz)
        if (cueDist < PoolSpec.BALL_R * 1.5) return null
        dx /= cueDist; dz /= cueDist
        val cutCos = dx * ox + dz * oz
        if (cutCos < minCut) return null

        if (!pathClear(world, cueX, cueZ, ghostX, ghostZ, targetId, margin)) return null
        if (!pathClear(world, target.x, target.z, pocket.captureX, pocket.captureZ, targetId, margin * 0.8)) return null

        val sideBonus = if (pocket.corner) 10.0 else -6.0
        val score = 270.0 * cutCos * cutCos - 52.0 * cueDist - 68.0 * potDist + sideBonus
        return PotGeom(
            target = targetId, pocket = pocketIndex,
            dirX = dx, dirZ = dz,
            cueDist = cueDist, potDist = potDist, cutCos = cutCos,
            score = score,
            placeX = if (placementMode) cueX else null,
            placeZ = if (placementMode) cueZ else null,
        )
    }

    /**
     * 线段 A→B 是否不被其他活动球挡住：其他球心到线段距离须大于 2R + margin。
     * 忽略 [ignoreBall]（通常是目标球自身）与母球；母球被视为起点。
     */
    private fun pathClear(world: PoolWorld, ax: Double, az: Double, bx: Double, bz: Double, ignoreBall: Int, margin: Double): Boolean {
        val need = PoolSpec.BALL_D + margin
        val need2 = need * need
        for (j in 1..15) {
            if (j == ignoreBall) continue
            val b = world.balls[j]
            if (b.pocketed) continue
            val d2 = pointSegmentDist2(b.x, b.z, ax, az, bx, bz)
            if (d2 < need2) return false
        }
        return true
    }

    private fun pointSegmentDist2(px: Double, pz: Double, ax: Double, az: Double, bx: Double, bz: Double): Double {
        val vx = bx - ax; val vz = bz - az
        val wx = px - ax; val wz = pz - az
        val len2 = vx * vx + vz * vz
        val t = if (len2 < 1e-12) 0.0 else ((wx * vx + wz * vz) / len2).coerceIn(0.0, 1.0)
        val cx = ax + vx * t
        val cz = az + vz * t
        val dx = px - cx; val dz = pz - cz
        return dx * dx + dz * dz
    }

    private fun placementValid(world: PoolWorld, x: Double, z: Double, kitchenOnly: Boolean): Boolean {
        val maxX = PoolSpec.PLAY_L - PoolSpec.BALL_R - 0.003
        val maxZ = PoolSpec.PLAY_W - PoolSpec.BALL_R - 0.003
        if (abs(x) > maxX || abs(z) > maxZ) return false
        if (kitchenOnly && x > PoolSpec.HEAD_X - 0.001) return false
        for (p in PoolSpec.pockets) {
            if (hypot(x - p.captureX, z - p.captureZ) <= p.captureRadius + 0.014) return false
        }
        for (i in 1..15) {
            val b = world.balls[i]
            if (b.pocketed) continue
            if (hypot(x - b.x, z - b.z) < PoolSpec.BALL_D + 0.0035) return false
        }
        return true
    }

    /** 自由球：沿「目标球 → 袋口」反向延长线找母球位置，保证直线进球。 */
    private fun bestPlacementForPot(match: PoolMatch, targetId: Int, pocketIndex: Int, margin: Double, minCut: Double): PotGeom? {
        val world = match.world
        val target = world.balls[targetId]
        if (target.pocketed) return null
        val pocket = PoolSpec.pockets[pocketIndex]
        var ox = pocket.captureX - target.x
        var oz = pocket.captureZ - target.z
        val pl = hypot(ox, oz)
        if (pl < 1e-4) return null
        ox /= pl; oz /= pl
        val ghostX = target.x - ox * PoolSpec.BALL_D
        val ghostZ = target.z - oz * PoolSpec.BALL_D
        val distances = doubleArrayOf(0.46, 0.70, 0.30, 0.95, 1.20, 1.45, 0.22, 1.75)
        val kitchen = match.kitchenOnly
        for (d in distances) {
            val cx = ghostX - ox * d
            val cz = ghostZ - oz * d
            if (!placementValid(world, cx, cz, kitchen)) continue
            val g = potGeometry(world, cx, cz, targetId, pocketIndex, minCut, margin, placementMode = true)
            if (g != null) return g
        }
        return null
    }

    /** 估算某方在当前局面下的最佳几何进球机会，用于走位/安全球评分。 */
    private fun bestGeomThreatScore(match: PoolMatch, player: Int): Double {
        val cue = match.world.cue()
        if (cue.pocketed) return 0.0
        val targets = match.legalTargets(player)
        if (targets.isEmpty()) return 0.0
        val params = paramsFor(Difficulty.HARD)
        var best = 0.0
        for (t in targets) {
            val tb = match.world.balls[t]
            if (tb.pocketed) continue
            // 只信任合理的几何机会，用于评分时放宽切角下限
            for (p in PoolSpec.pockets) {
                val g = potGeometry(match.world, cue.x, cue.z, t, p.index, 0.28, GEOM_MARGIN, false)
                if (g != null) best = max(best, g.score)
            }
        }
        return best
    }

    // ------------------------------------------------------------ 安全球与兜底

    private fun safetyPlan(match: PoolMatch, rng: Random, targets: List<Int>, params: Params): AiPlan {
        val player = match.currentPlayer
        val opp = 1 - player
        val needsPlacement = match.ballInHand || match.phase == Phase.PLACE_CUE

        // 1) 直接瞄准各目标球球心的安全球候选（自由球时同时挑选放球点）
        data class SafetyCand(val target: Int, val place: PlaceSpot?, val dirX: Double, val dirZ: Double, val power: Double)

        val placements: List<PlaceSpot?> = if (needsPlacement) {
            val spots = ArrayList<PlaceSpot>()
            fun add(x: Double, z: Double) {
                if (placementValid(match.world, x, z, match.kitchenOnly)) {
                    if (spots.none { hypot(it.x - x, it.z - z) < 0.08 }) spots.add(PlaceSpot(x, z))
                }
            }
            add(match.placeX, match.placeZ)
            val kitchen = match.kitchenOnly
            val xs = if (kitchen) doubleArrayOf(-0.9, -0.8, -0.75) else doubleArrayOf(0.0, -0.35, 0.35, -0.7, 0.7, 0.9, -0.95)
            val zs = if (kitchen) doubleArrayOf(0.0, -0.22, 0.22, -0.42, 0.42) else doubleArrayOf(0.0, -0.22, 0.22, -0.42, 0.42)
            for (x in xs) for (z in zs) add(x, z)
            spots.take(18).map { it as PlaceSpot? }
        } else {
            listOf(null)
        }

        val direct = ArrayList<SafetyCand>()
        for (spot in placements) {
            val cx = spot?.x ?: match.world.cue().x
            val cz = spot?.z ?: match.world.cue().z
            for (t in targets) {
                val tb = match.world.balls[t]
                if (tb.pocketed) continue
                var dx = tb.x - cx
                var dz = tb.z - cz
                val dist = hypot(dx, dz)
                if (dist < PoolSpec.BALL_R * 1.8) continue
                dx /= dist; dz /= dist
                val ghostX = tb.x - dx * PoolSpec.BALL_D
                val ghostZ = tb.z - dz * PoolSpec.BALL_D
                if (abs(ghostX) > PoolSpec.PLAY_L - PoolSpec.BALL_R + 0.0005 ||
                    abs(ghostZ) > PoolSpec.PLAY_W - PoolSpec.BALL_R + 0.0005
                ) continue
                if (!pathClear(match.world, cx, cz, ghostX, ghostZ, t, 0.0008)) continue
                val power = (0.40 + 0.10 * dist).coerceIn(0.44, 0.68)
                direct.add(SafetyCand(t, spot, dx, dz, power))
            }
        }
        direct.sortBy { c ->
            val cx = c.place?.x ?: match.world.cue().x
            val cz = c.place?.z ?: match.world.cue().z
            val tb = match.world.balls[c.target]
            hypot(tb.x - cx, tb.z - cz)
        }

        var bestPlan: AiPlan? = null
        var bestScore = Double.NEGATIVE_INFINITY
        var sims = 0
        val maxDirectSims = when (match.difficulty) {
            Difficulty.HARD -> 18
            Difficulty.NORMAL -> 10
            Difficulty.EASY -> 4
        }
        for (c in direct.take(maxDirectSims)) {
            sims++
            val sigma = params.sigmaDeg * 0.75
            val (dx, dz) = rotate(c.dirX, c.dirZ, (rng.nextDouble() * 2.0 - 1.0) * sigma)
            val p = (c.power * (1.0 + (rng.nextDouble() * 2.0 - 1.0) * params.powerErr * 0.7)).coerceIn(0.08, 1.0)
            val plan = AiPlan(
                placeX = c.place?.x, placeZ = c.place?.z,
                dirX = dx, dirZ = dz, power = p,
                targetBall = c.target, isSafety = true,
            )
            val sim = applyPlan(match, plan) ?: continue
            val score = evaluateSafety(match, sim, player, opp, rng) ?: continue
            if (score > bestScore) {
                bestScore = score
                bestPlan = plan
            }
        }
        if (bestPlan != null) return bestPlan

        // 2) 被斯诺克/无直接线路：围绕各合法目标球的假想球接触角采样，再退化为全角度扫描
        val dirs = ArrayList<Pair<Double, Double>>()
        val baseSpots: List<PlaceSpot?> = if (needsPlacement) {
            // 复用少量已验证的放球点；若一个都没有，再网格扫描
            val spots = ArrayList<PlaceSpot>()
            fun add(x: Double, z: Double) {
                if (placementValid(match.world, x, z, match.kitchenOnly)) {
                    if (spots.none { hypot(it.x - x, it.z - z) < 0.12 }) spots.add(PlaceSpot(x, z))
                }
            }
            add(match.placeX, match.placeZ)
            val kitchen = match.kitchenOnly
            val xs = if (kitchen) doubleArrayOf(-0.9, -0.8, -0.72) else doubleArrayOf(0.0, -0.35, 0.35, -0.7, 0.7, 0.9, -0.95)
            val zs = if (kitchen) doubleArrayOf(0.0, -0.25, 0.25) else doubleArrayOf(0.0, -0.25, 0.25, -0.45, 0.45)
            for (x in xs) for (z in zs) add(x, z)
            spots.take(8).map { it as PlaceSpot? }
        } else listOf(null)

        var attempts = 0
        val maxAttempts = 90
        for (spot in baseSpots) {
            val cx = spot?.x ?: match.world.cue().x
            val cz = spot?.z ?: match.world.cue().z
            val cand = ArrayList<Pair<Double, Double>>()
            for (t in targets) {
                val tb = match.world.balls[t]
                if (tb.pocketed) continue
                val ang = atan2(tb.z - cz, tb.x - cx)
                val dist = hypot(tb.x - cx, tb.z - cz)
                if (dist < PoolSpec.BALL_D) continue
                val half = asin(min(0.95, PoolSpec.BALL_D / dist))
                val offsets = doubleArrayOf(-0.92, -0.55, -0.22, 0.0, 0.22, 0.55, 0.92)
                for (o in offsets) {
                    val a = ang + o * half
                    cand.add(cos(a) to sin(a))
                }
            }
            // 粗角度扫描（用于解球/反弹）
            val base = rng.nextDouble() * PI / 36.0
            for (k in 0 until 48) {
                val a = base + k * (PI / 24.0)
                cand.add(cos(a) to sin(a))
            }
            for ((dx0, dz0) in cand) {
                for (power in doubleArrayOf(0.55, 0.82)) {
                    if (attempts >= maxAttempts) break
                    attempts++
                    val sigma = params.sigmaDeg * 0.6
                    val (dx, dz) = rotate(dx0, dz0, (rng.nextDouble() * 2.0 - 1.0) * sigma)
                    val plan = AiPlan(
                        placeX = spot?.x, placeZ = spot?.z,
                        dirX = dx, dirZ = dz, power = power,
                        targetBall = -1, isSafety = true,
                    )
                    val sim = applyPlan(match, plan) ?: continue
                    if (sim.winner == player) {
                        // 意外直接赢下 8 号球，直接采用
                        return plan
                    }
                    val score = evaluateSafety(match, sim, player, opp, rng) ?: continue
                    if (bestPlan == null || score > bestScore) {
                        bestScore = score
                        bestPlan = plan
                    }
                    // 已经找到可行的安全球；HARD 多留一点，其余立即采用
                    if (match.difficulty != Difficulty.HARD) return bestPlan
                    if (attempts > 0 && score > 40.0) return bestPlan
                }
                if (attempts >= maxAttempts) break
            }
            if (bestPlan != null || attempts >= maxAttempts) break
        }
        if (bestPlan != null) return bestPlan

        // 3) 最后的保底：朝最近合法目标球方向中等力度击打，保证有动作可执行
        val px = if (needsPlacement) {
            placementValid(match.world, match.placeX, match.placeZ, match.kitchenOnly).let { ok ->
                if (ok) match.placeX else {
                    var found: Double? = null
                    var x = -match.maxPlaceX()
                    while (x <= match.maxPlaceX() && found == null) {
                        var z = -match.maxPlaceZ()
                        while (z <= match.maxPlaceZ()) {
                            if (placementValid(match.world, x, z, match.kitchenOnly)) { found = x; break }
                            z += 0.06
                        }
                        if (found == null) x += 0.06
                    }
                    found ?: match.placeX
                }
            }
        } else null
        val pxFinal = px
        val pzFinal = if (needsPlacement) {
            if (placementValid(match.world, pxFinal ?: 0.0, match.placeZ, match.kitchenOnly)) match.placeZ else 0.0
        } else null
        val cx = pxFinal ?: match.world.cue().x
        val cz = pzFinal ?: match.world.cue().z
        val t = match.world.balls[targets.first()]
        val d = hypot(t.x - cx, t.z - cz).coerceAtLeast(1e-6)
        return AiPlan(
            placeX = pxFinal, placeZ = pzFinal,
            dirX = (t.x - cx) / d, dirZ = (t.z - cz) / d,
            power = 0.52, targetBall = t.id, isSafety = true,
        )
    }

    /** 安全球结果评分；犯规/输球返回 null。分越高越好（留给对手的威胁越小）。 */
    private fun evaluateSafety(base: PoolMatch, sim: PoolMatch, player: Int, opp: Int, rng: Random): Double? {
        if (sim.winner == opp) return null
        if (sim.winner == player) return 4000.0 + rng.nextDouble() * 10.0
        if (sim.phase == Phase.GAME_OVER) return null
        if (sim.lastShotFoul) return null
        var score = 0.0
        if (sim.currentPlayer == player) {
            // 安全球意外进球并连击：不坏
            score += 130.0
        } else {
            val threat = bestGeomThreatScore(sim, opp)
            score -= threat * 0.85
            // 对手若获得自由球，威胁会更大；这是严重扣分项
            if (sim.ballInHand) score -= 400.0
        }
        // 母球贴库通常让对手更难进攻，轻微加分
        val cue = sim.world.cue()
        if (!cue.pocketed) {
            val edgeDist = min(
                PoolSpec.PLAY_L - PoolSpec.BALL_R - abs(cue.x),
                PoolSpec.PLAY_W - PoolSpec.BALL_R - abs(cue.z),
            )
            if (edgeDist < 0.12) score += 25.0
        }
        score += (rng.nextDouble() - 0.5) * 12.0
        return score
    }
}
