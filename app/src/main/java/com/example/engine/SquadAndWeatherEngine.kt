package com.example.engine

object SquadAndWeatherEngine {

    fun evaluate(
        homeTeam: String,
        awayTeam: String,
        ctx: SquadAndWeatherContext,
    ): SquadWeatherAdjustment {
        val notes = mutableListOf<String>()
        var homeAttack = 1.0
        var awayAttack = 1.0
        var homeConcede = 1.0
        var awayConcede = 1.0
        var homeStrength = 1.0
        var awayStrength = 1.0

        if (ctx.homeMissingScorer > 0) {
            val k = ctx.homeMissingScorer.coerceIn(1, 3)
            homeAttack *= (1.0 - 0.14 * k).coerceAtLeast(0.62)
            homeStrength *= (1.0 - 0.08 * k).coerceAtLeast(0.76)
            notes += "$homeTeam $k as golcüsünden yoksun olduğu için hücum gücü düşüyor"
        }
        if (ctx.homeMissingPlaymaker > 0) {
            val k = ctx.homeMissingPlaymaker.coerceIn(1, 3)
            homeAttack *= (1.0 - 0.09 * k).coerceAtLeast(0.74)
            homeStrength *= (1.0 - 0.06 * k).coerceAtLeast(0.82)
            notes += "$homeTeam $k oyun kurucusundan yoksun"
        }
        if (ctx.homeMissingDefenseGk > 0) {
            val k = ctx.homeMissingDefenseGk.coerceIn(1, 3)
            homeConcede *= (1.0 + 0.17 * k).coerceAtMost(1.52)
            homeStrength *= (1.0 - 0.09 * k).coerceAtLeast(0.75)
            notes += "$homeTeam savunma/kaleci eksiği nedeniyle gol yemeye daha açık"
        }

        if (ctx.awayMissingScorer > 0) {
            val k = ctx.awayMissingScorer.coerceIn(1, 3)
            awayAttack *= (1.0 - 0.14 * k).coerceAtLeast(0.62)
            awayStrength *= (1.0 - 0.08 * k).coerceAtLeast(0.76)
            notes += "$awayTeam $k as golcüsünden yoksun olduğu için hücum gücü düşüyor"
        }
        if (ctx.awayMissingPlaymaker > 0) {
            val k = ctx.awayMissingPlaymaker.coerceIn(1, 3)
            awayAttack *= (1.0 - 0.09 * k).coerceAtLeast(0.74)
            awayStrength *= (1.0 - 0.06 * k).coerceAtLeast(0.82)
            notes += "$awayTeam $k oyun kurucusundan yoksun"
        }
        if (ctx.awayMissingDefenseGk > 0) {
            val k = ctx.awayMissingDefenseGk.coerceIn(1, 3)
            awayConcede *= (1.0 + 0.17 * k).coerceAtMost(1.52)
            awayStrength *= (1.0 - 0.09 * k).coerceAtLeast(0.75)
            notes += "$awayTeam savunma/kaleci eksiği nedeniyle gol yemeye daha açık"
        }

        val homePosCount = ctx.homeMissingScorer + ctx.homeMissingPlaymaker + ctx.homeMissingDefenseGk
        val awayPosCount = ctx.awayMissingScorer + ctx.awayMissingPlaymaker + ctx.awayMissingDefenseGk
        if (ctx.homeInjuryFlag && homePosCount == 0) {
            homeAttack *= 0.88
            homeConcede *= 1.07
            homeStrength *= 0.90
            notes += "$homeTeam kadro sakatlığı etkisi altında"
        }
        if (ctx.awayInjuryFlag && awayPosCount == 0) {
            awayAttack *= 0.88
            awayConcede *= 1.07
            awayStrength *= 0.90
            notes += "$awayTeam kadro sakatlığı etkisi altında"
        }

        if (ctx.homeRedCard) {
            homeAttack *= 0.72
            homeConcede *= 1.24
            homeStrength *= 0.70
            awayStrength *= 1.18
            notes += "$homeTeam kırmızı kartla 10 kişi kaldı"
        }
        if (ctx.awayRedCard) {
            awayAttack *= 0.72
            awayConcede *= 1.24
            awayStrength *= 0.70
            homeStrength *= 1.18
            notes += "$awayTeam kırmızı kartla 10 kişi kaldı"
        }

        var tempoMult = 1.0
        var cornerMult = 1.0
        var throwInMult = 1.0
        var cardRiskAdd = 0.0
        var foulBoost = 0.0
        var shotAccMult = 1.0

        when (ctx.weather) {
            WeatherType.NORMAL -> Unit
            WeatherType.RAINY_HEAVY -> {
                tempoMult = 0.91
                cornerMult = 1.07
                throwInMult = 1.13
                cardRiskAdd = 8.5
                foulBoost = 3.0
                shotAccMult = 0.94
                notes += "Yoğun yağmur zemini ağırlaştırıyor; pas temposu düşerken taç ve kart riski artıyor"
            }
            WeatherType.WINDY -> {
                tempoMult = 0.93
                cornerMult = 1.10
                throwInMult = 1.14
                cardRiskAdd = 2.5
                foulBoost = 1.0
                shotAccMult = 0.88
                notes += "Şiddetli rüzgar şut isabetini zorlaştırıyor, korner ve taç sayısını artırıyor"
            }
            WeatherType.SNOWY_COLD -> {
                tempoMult = 0.88
                cornerMult = 0.97
                throwInMult = 1.08
                cardRiskAdd = 6.5
                foulBoost = 2.5
                shotAccMult = 0.90
                notes += "Kar ve soğuk zemin oyun hızını düşürüp sert faul riskini büyütüyor"
            }
        }

        return SquadWeatherAdjustment(
            weather = ctx.weather,
            homeAttackMult = (homeAttack * tempoMult).coerceIn(0.45, 1.35),
            awayAttackMult = (awayAttack * tempoMult).coerceIn(0.45, 1.35),
            homeConcedeMult = homeConcede.coerceIn(0.85, 1.65),
            awayConcedeMult = awayConcede.coerceIn(0.85, 1.65),
            homeStrengthMult = homeStrength.coerceIn(0.55, 1.35),
            awayStrengthMult = awayStrength.coerceIn(0.55, 1.35),
            tempoMult = tempoMult,
            cornerMult = cornerMult,
            throwInMult = throwInMult,
            cardRiskAddPct = cardRiskAdd,
            foulBoostCount = foulBoost,
            shotAccuracyMult = shotAccMult,
            plainNotes = notes,
        )
    }
}
