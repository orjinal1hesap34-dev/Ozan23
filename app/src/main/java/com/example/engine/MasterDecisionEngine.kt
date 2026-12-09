package com.example.engine

import com.example.data.local.MatchRadarEntity

/**
 * Facade over modular analysis engines ([SquadAndWeatherEngine], [FusionLambda],
 * [MatchResultRobot], [GoalRobot], [HalfTimeNextGoalEngine], [CornerRobot],
 * [ThrowInRobot], [CardRobot], [LiveMarketFilter], and [FusionAnalyzer]).
 */
object MasterDecisionEngine {

    fun analyze(match: MatchRadarEntity): MasterDecisionReport {
        val period = MatchPeriod.fromCode(match.matchPeriod, match.minute)
        val odds = OddsSnapshot(
            homeTeam = match.homeTeam,
            awayTeam = match.awayTeam,
            openingHomeOdd = match.openingHomeOdd,
            openingDrawOdd = match.openingDrawOdd,
            openingAwayOdd = match.openingAwayOdd,
            previousHomeOdd = match.previousHomeOdd,
            previousDrawOdd = match.previousDrawOdd,
            previousAwayOdd = match.previousAwayOdd,
            currentHomeOdd = match.currentHomeOdd,
            currentDrawOdd = match.currentDrawOdd,
            currentAwayOdd = match.currentAwayOdd,
            over25Odd = match.currentOver25Odd,
            under25Odd = match.currentUnder25Odd,
            bttsYesOdd = match.bttsYesOdd,
            bttsNoOdd = match.bttsNoOdd,
            cornerLine = match.cornerLine,
            cornerOverOdd = match.cornerOverOdd,
            throwInLine = match.throwInLine,
            throwInOverOdd = match.throwInOverOdd,
            redCardYesOdd = match.redCardYesOdd,
            oddsDropVelocityPct = match.oddsDropVelocityPct,
            oddsTrendTeam = match.oddsTrendTeam,
            hasOddsData = match.hasOddsData,
        )
        val stats = LiveStatsSnapshot(
            period = period,
            minute = match.minute,
            homeGoals = match.homeScore,
            awayGoals = match.awayScore,
            homeShots = match.homeShots,
            awayShots = match.awayShots,
            homeShotsOnTarget = match.homeShotsOnTarget,
            awayShotsOnTarget = match.awayShotsOnTarget,
            homeDangerousAttacks = match.homeDangerousAttacks,
            awayDangerousAttacks = match.awayDangerousAttacks,
            homeCorners = match.liveHomeCorners,
            awayCorners = match.liveAwayCorners,
            homeFouls = match.homeFouls,
            awayFouls = match.awayFouls,
            homeYellowCards = match.homeYellowCards,
            awayYellowCards = match.awayYellowCards,
            homeRedCards = match.homeRedCards,
            awayRedCards = match.awayRedCards,
            homePossessionPct = match.homePossessionPct,
            awayPossessionPct = match.awayPossessionPct,
            homeXg = match.homeXg,
            awayXg = match.awayXg,
            recentShotsDelta = match.recentShotsDelta,
            homeAttackMomentum = match.homeShotAttackMomentum,
            awayAttackMomentum = match.awayShotAttackMomentum,
            hasStatsData = match.hasStatsData,
        )
        val history = HistoryFormSnapshot(
            homeAvgGoalsScored = match.homeAvgGoalsScored,
            homeAvgGoalsConceded = match.homeAvgGoalsConceded,
            awayAvgGoalsScored = match.awayAvgGoalsScored,
            awayAvgGoalsConceded = match.awayAvgGoalsConceded,
            h2hAvgTotalGoals = match.h2hAvgTotalGoals,
            h2hBttsRatePct = match.h2hBttsRatePct,
            homeAvgCorners = match.homeAvgCorners,
            awayAvgCorners = match.awayAvgCorners,
            h2hAvgCorners = match.h2hAvgCorners,
            homeFormPoints = match.homeFormPoints,
            awayFormPoints = match.awayFormPoints,
            homeRecentMatchesCount = match.homeRecentMatchesCount,
            awayRecentMatchesCount = match.awayRecentMatchesCount,
            homeFormText = match.homeFormText,
            awayFormText = match.awayFormText,
            h2hMatchesCount = match.h2hMatchesCount,
            h2hHomeWins = match.h2hHomeWins,
            h2hDraws = match.h2hDraws,
            h2hAwayWins = match.h2hAwayWins,
            hasHistoryData = match.hasHistoryData,
        )
        val squadWeather = SquadAndWeatherContext(
            homeMissingScorer = match.homeMissingAttacker,
            homeMissingPlaymaker = match.homeMissingPlaymaker,
            homeMissingDefenseGk = match.homeMissingDefenseGk,
            awayMissingScorer = match.awayMissingAttacker,
            awayMissingPlaymaker = match.awayMissingPlaymaker,
            awayMissingDefenseGk = match.awayMissingDefenseGk,
            homeRedCard = match.homeMissingOrRedCard || match.homeRedCards > 0,
            awayRedCard = match.awayMissingOrRedCard || match.awayRedCards > 0,
            homeInjuryFlag = match.homeInjuryImpact,
            awayInjuryFlag = match.awayInjuryImpact,
            homePressure = match.homePressureAttack,
            awayPressure = match.awayPressureAttack,
            weather = WeatherType.fromCode(match.weatherCondition),
        )
        return FusionAnalyzer.analyze(odds = odds, stats = stats, history = history, squadWeather = squadWeather)
    }

    fun analyze(
        odds: OddsSnapshot,
        stats: LiveStatsSnapshot,
        history: HistoryFormSnapshot,
        squadWeather: SquadAndWeatherContext,
    ): MasterDecisionReport = FusionAnalyzer.analyze(
        odds = odds,
        stats = stats,
        history = history,
        squadWeather = squadWeather,
    )
}
