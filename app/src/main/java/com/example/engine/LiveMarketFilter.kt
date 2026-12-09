package com.example.engine

object LiveMarketFilter {

    fun filter(
        homeTeam: String,
        awayTeam: String,
        stats: LiveStatsSnapshot,
        picks: List<PredictionPick>,
    ): FilterOutput {
        val totalGoals = stats.homeGoals + stats.awayGoals
        val hidden = mutableListOf<String>()

        if (totalGoals >= 2) hidden += "1.5 Gol"
        if (totalGoals >= 3) hidden += "2.5 Gol"
        if (totalGoals >= 4) hidden += "3.5 Gol"
        if (stats.homeGoals >= 1 && stats.awayGoals >= 1) {
            hidden += "KG Var/Yok"
            hidden += "$homeTeam Gol Atar"
            hidden += "$awayTeam Gol Atar"
        } else {
            if (stats.homeGoals >= 1) hidden += "$homeTeam Gol Atar"
            if (stats.awayGoals >= 1) hidden += "$awayTeam Gol Atar"
        }
        if (stats.homeGoals >= 3) hidden += "$homeTeam 3+ Gol"
        if (stats.awayGoals >= 3) hidden += "$awayTeam 3+ Gol"
        if (stats.period == MatchPeriod.HALF_TIME || stats.period == MatchPeriod.SECOND_HALF) {
            hidden += "1. Yarı Seçenekleri"
        }

        val active = picks.filter { pick ->
            isPickActive(stats, pick.id, pick.pickLabel)
        }

        val safeActive = active.ifEmpty {
            picks.filterNot { it.id.startsWith("goal_") || it.pickLabel.startsWith("1. Yarıda") }
        }.ifEmpty {
            picks
        }

        return FilterOutput(activePicks = safeActive, hiddenMarkets = hidden)
    }

    fun isPickActive(
        stats: LiveStatsSnapshot,
        pickId: String,
        pickLabel: String,
    ): Boolean {
        if (stats.period != MatchPeriod.FIRST_HALF &&
            (pickId == "ht_1st_next_goal" || pickLabel.startsWith("1. Yarıda"))
        ) {
            return false
        }
        val totalGoals = stats.homeGoals + stats.awayGoals
        return when (pickId) {
            "goal_ou15" -> totalGoals < 2
            "goal_ou25" -> totalGoals < 3
            "goal_ou35" -> totalGoals < 4
            "goal_btts" -> stats.homeGoals == 0 || stats.awayGoals == 0
            "goal_home_scores" -> stats.homeGoals == 0
            "goal_away_scores" -> stats.awayGoals == 0
            "goal_home_3plus" -> stats.homeGoals < 3
            "goal_away_3plus" -> stats.awayGoals < 3
            else -> true
        }
    }
}
