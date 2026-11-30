
package com.cryptoradarpro.app

import kotlin.math.abs

object Indicators {

    fun ema(values: List<Double>, period: Int): Double? {
        if (values.size < period || period <= 0) return null

        val multiplier = 2.0 / (period + 1)
        var result = values.take(period).average()

        for (i in period until values.size) {
            result = (values[i] * multiplier) +
                    (result * (1 - multiplier))
        }

        return result
    }

    fun rsi(values: List<Double>, period: Int = 14): Double? {
        if (values.size <= period) return null

        var gains = 0.0
        var losses = 0.0

        for (i in 1..period) {
            val change = values[i] - values[i - 1]

            if (change > 0) gains += change
            else losses += abs(change)
        }

        var avgGain = gains / period
        var avgLoss = losses / period

        for (i in period + 1 until values.size) {
            val change = values[i] - values[i - 1]

            val gain = if (change > 0) change else 0.0
            val loss = if (change < 0) abs(change) else 0.0

            avgGain = (avgGain * (period - 1) + gain) / period
            avgLoss = (avgLoss * (period - 1) + loss) / period
        }

        if (avgLoss == 0.0) return 100.0

        val rs = avgGain / avgLoss
        return 100.0 - (100.0 / (1.0 + rs))
    }

    fun sma(values: List<Double>, period: Int): Double? {
        if (period <= 0 || values.size < period) return null
        return values.takeLast(period).average()
    }

    fun calculateVwap(candles: List<Candle>): Double? {
        if (candles.isEmpty()) return null

        val recent = candles.takeLast(24)

        val totalVolume = recent.sumOf { it.volume }
        if (totalVolume <= 0.0) return null

        val weightedPrice = recent.sumOf {
            ((it.high + it.low + it.close) / 3.0) * it.volume
        }

        return weightedPrice / totalVolume
    }

    fun calculateAtr(
        candles: List<Candle>,
        period: Int = 14
    ): Double? {
        if (period <= 0 || candles.size <= period) return null

        val ranges = mutableListOf<Double>()

        for (i in 1 until candles.size) {
            val current = candles[i]
            val previous = candles[i - 1]

            val tr = maxOf(
                current.high - current.low,
                kotlin.math.abs(current.high - previous.close),
                kotlin.math.abs(current.low - previous.close)
            )

            ranges.add(tr)
        }

        return ranges.takeLast(period).average()
    }
}
