package com.ququla89.ququlaworld.fisher.service

import com.ququla89.ququlaworld.fisher.config.FishSpecies
import com.ququla89.ququlaworld.fisher.config.WorldFisherConfig
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.round
import kotlin.random.Random

enum class AnomalyTier {
    NORMAL,
    ODD,
    LEGENDARY_ODD,
}

enum class AnomalyDirection {
    BALANCED,
    LIGHT,
    HEAVY,
}

data class CaughtFish(
    val species: FishSpecies,
    val sizeCm: Double,
    val weightKg: Double,
    val anomalyScore: Double,
    val anomalyTier: AnomalyTier,
    val anomalyDirection: AnomalyDirection,
    val biomeKey: String,
)

data class AnomalyEvaluation(
    val anomalyScore: Double,
    val tier: AnomalyTier,
    val direction: AnomalyDirection,
)

object FishGenerator {
    private const val EXTREME_LOW_CAP = 0.55
    private const val EXTREME_HIGH_FLOOR = 1.70
    private const val NORMAL_LOW_FLOOR = 0.65
    private const val NORMAL_HIGH_CAP = 1.45

    fun candidatesForBiome(
        speciesList: Collection<FishSpecies>,
        biomeKey: String,
    ): List<FishSpecies> {
        val normalized = biomeKey.trim().lowercase()
        val matched = speciesList.filter { it.biomes.isEmpty() || normalized in it.biomes }
        return if (matched.isNotEmpty()) matched else speciesList.toList()
    }

    fun pickWeightedSpecies(
        candidates: List<FishSpecies>,
        random: Random = Random.Default,
    ): FishSpecies {
        require(candidates.isNotEmpty()) { "candidates must not be empty" }
        val totalWeight = candidates.sumOf { it.weight.coerceAtLeast(1) }
        var roll = random.nextInt(totalWeight)
        for (species in candidates) {
            roll -= species.weight.coerceAtLeast(1)
            if (roll < 0) return species
        }
        return candidates.last()
    }

    fun rollFactor(
        min: Double,
        max: Double,
        extremeChance: Double,
        random: Random = Random.Default,
    ): Double {
        if (max <= min) return min
        return if (random.nextDouble() < extremeChance.coerceIn(0.0, 1.0)) {
            if (random.nextBoolean()) {
                val lowMax = minOf(EXTREME_LOW_CAP, max).coerceAtLeast(min)
                lerp(min, lowMax, random.nextDouble())
            } else {
                val highMin = maxOf(EXTREME_HIGH_FLOOR, min).coerceAtMost(max)
                lerp(highMin, max, random.nextDouble())
            }
        } else {
            val normalLow = maxOf(NORMAL_LOW_FLOOR, min)
            val normalHigh = minOf(NORMAL_HIGH_CAP, max)
            val tri = (random.nextDouble() + random.nextDouble()) / 2.0
            if (normalLow <= normalHigh) {
                lerp(normalLow, normalHigh, tri)
            } else {
                lerp(min, max, tri)
            }
        }
    }

    fun evaluateAnomaly(
        species: FishSpecies,
        sizeCm: Double,
        weightKg: Double,
        config: WorldFisherConfig,
    ): AnomalyEvaluation {
        val rS = (sizeCm / species.baseSizeCm).coerceAtLeast(1e-6)
        val rW = (weightKg / species.baseWeightKg).coerceAtLeast(1e-6)
        val signedDiscrepancy = ln(rS / rW)
        val score = abs(signedDiscrepancy)
        val tier =
            when {
                score >= config.legendaryThreshold -> AnomalyTier.LEGENDARY_ODD
                score >= config.oddThreshold -> AnomalyTier.ODD
                else -> AnomalyTier.NORMAL
            }
        val direction =
            when {
                tier == AnomalyTier.NORMAL -> AnomalyDirection.BALANCED
                signedDiscrepancy >= 0.0 -> AnomalyDirection.LIGHT
                else -> AnomalyDirection.HEAVY
            }
        return AnomalyEvaluation(
            anomalyScore = score,
            tier = tier,
            direction = direction,
        )
    }

    fun generate(
        config: WorldFisherConfig,
        biomeKey: String,
        random: Random = Random.Default,
    ): CaughtFish {
        val normalizedBiome = biomeKey.trim().lowercase()
        val candidates = candidatesForBiome(config.fishes.values, normalizedBiome)
        val species = pickWeightedSpecies(candidates, random)

        val sizeFactor = rollFactor(config.sizeFactorMin, config.sizeFactorMax, config.extremeRollChance, random)
        val weightFactor = rollFactor(config.weightFactorMin, config.weightFactorMax, config.extremeRollChance, random)

        val sizeCm = (round(species.baseSizeCm * sizeFactor * 10.0) / 10.0).coerceAtLeast(0.5)
        val weightKg = (round(species.baseWeightKg * weightFactor * 100.0) / 100.0).coerceAtLeast(0.01)

        val anomaly = evaluateAnomaly(species, sizeCm, weightKg, config)
        return CaughtFish(
            species = species,
            sizeCm = sizeCm,
            weightKg = weightKg,
            anomalyScore = anomaly.anomalyScore,
            anomalyTier = anomaly.tier,
            anomalyDirection = anomaly.direction,
            biomeKey = normalizedBiome,
        )
    }

    fun calculateDeliveryPoints(
        species: FishSpecies,
        sizeCm: Double,
        tier: AnomalyTier,
        config: WorldFisherConfig,
    ): Long {
        val rS = (sizeCm / species.baseSizeCm).coerceAtLeast(0.0)
        val sizeBonus = (0.75 + 0.25 * rS).coerceIn(0.75, 2.0)
        val tierMultiplier =
            when (tier) {
                AnomalyTier.NORMAL -> 1.0
                AnomalyTier.ODD -> config.oddMultiplier
                AnomalyTier.LEGENDARY_ODD -> config.legendaryMultiplier
            }
        return maxOf(1L, round(species.basePoints.toDouble() * sizeBonus * tierMultiplier).toLong())
    }

    private fun lerp(
        start: Double,
        end: Double,
        t: Double,
    ): Double = start + (end - start) * t
}
