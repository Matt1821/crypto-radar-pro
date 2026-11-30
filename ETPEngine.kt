
package com.cryptoradarpro.app

import kotlin.math.abs

object ETPEngine {

    fun calculateScore(
        candles: List<Candle>
    ): Int {

        if (candles.size < 55) return 0

        val closes = candles.map { it.close }

        val ema20 = Indicators.ema(closes, 20) ?: return 0
        val ema50 = Indicators.ema(closes, 50) ?: return 0
        val rsi = Indicators.rsi(closes) ?: return 0

        val recent = closes.takeLast(3)

        var score = 0

        if (ema20 > ema50) score++
        else if (ema20 < ema50) score--

        if (closes.last() > ema20) score++
        else score--

        if (rsi > 55) score++
        else if (rsi < 45) score--

        if (recent.last() > recent.first()) score++
        else if (recent.last() < recent.first()) score--

        return score
    }

    fun analyzeDirection(
        candles15: List<Candle>,
        candles1h: List<Candle>,
        candles4h: List<Candle>
    ): DirectionReport {

        val s15 = calculateScore(candles15)
        val s1h = calculateScore(candles1h)
        val s4h = calculateScore(candles4h)

        val candles = candles15

        if (candles.size < 30) {
            return DirectionReport(
                "ESPERAR", s15, s1h, s4h,
                null, null, null, null,
                "Datos insuficientes"
            )
        }

        val price = candles.last().close
        val atr = Indicators.calculateAtr(candles) ?: 0.0
        val vwap = Indicators.calculateVwap(candles1h)

        val levels = Structure.findStructuralLevels(
            candles,
            price
        )

        if (atr <= 0.0 || vwap == null) {
            return DirectionReport(
                "ESPERAR", s15, s1h, s4h,
                null, null, null, atr,
                "No hay datos suficientes para calcular el riesgo"
            )
        }

        val support = levels.support
        val resistance = levels.resistance

        val longSignal =
            s15 >= 2 &&
            s1h >= 2 &&
            s4h >= 0 &&
            price > vwap

        val shortSignal =
            s15 <= -2 &&
            s1h <= -2 &&
            s4h <= 0 &&
            price < vwap

        val stopDistance = atr * 1.5
        val targetDistance = atr * 3.0

        if (longSignal) {

            val entry = price
            val stop = entry - stopDistance
            val target = entry + targetDistance

            if (resistance != null &&
                resistance > entry &&
                resistance < target
            ) {
                return DirectionReport(
                    "ESPERAR", s15, s1h, s4h,
                    null, null, null, atr,
                    "Resistencia demasiado cercana"
                )
            }

            return DirectionReport(
                "LONG", s15, s1h, s4h,
                entry, stop, target, atr,
                "Tendencia alcista confirmada y precio sobre VWAP"
            )
        }

        if (shortSignal) {

            val entry = price
            val stop = entry + stopDistance
            val target = entry - targetDistance

            if (support != null &&
                support < entry &&
                support > target
            ) {
                return DirectionReport(
                    "ESPERAR", s15, s1h, s4h,
                    null, null, null, atr,
                    "Soporte demasiado cercano"
                )
            }

            return DirectionReport(
                "SHORT", s15, s1h, s4h,
                entry, stop, target, atr,
                "Tendencia bajista confirmada y precio bajo VWAP"
            )
        }

        return DirectionReport(
            "ESPERAR", s15, s1h, s4h,
            null, null, null, atr,
            "No hay confirmación suficiente entre temporalidades"
        )
    }
}
