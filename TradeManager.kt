
package com.cryptoradarpro.app

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

object TradeManager {

    private const val PREFS = "crypto_radar_trades"
    private const val KEY = "saved_trades"

    fun load(context: Context): MutableList<SavedTrade> {
        val prefs = context.getSharedPreferences(
            PREFS,
            Context.MODE_PRIVATE
        )

        val raw = prefs.getString(KEY, "[]") ?: "[]"
        val array = JSONArray(raw)
        val trades = mutableListOf<SavedTrade>()

        for (i in 0 until array.length()) {
            val item = array.getJSONObject(i)

            trades.add(
                SavedTrade(
                    id = item.getString("id"),
                    symbol = item.getString("symbol"),
                    direction = item.getString("direction"),
                    entry = item.getDouble("entry"),
                    stop = item.getDouble("stop"),
                    target = item.getDouble("target"),
                    score15 = item.getInt("score15"),
                    score1h = item.getInt("score1h"),
                    score4h = item.getInt("score4h"),
                    createdAt = item.getLong("createdAt"),
                    status = item.optString("status", "ABIERTA"),
                    resultPrice = if (item.isNull("resultPrice")) null
                        else item.optDouble("resultPrice"),
                    closedAt = if (item.isNull("closedAt")) null
                        else item.optLong("closedAt"),
                    lastCheckedAt = item.optLong(
                        "lastCheckedAt",
                        item.getLong("createdAt")
                    )
                )
            )
        }

        return trades
    }

    fun save(
        context: Context,
        trades: List<SavedTrade>
    ) {
        val array = JSONArray()

        trades.forEach { trade ->
            val item = JSONObject()

            item.put("id", trade.id)
            item.put("symbol", trade.symbol)
            item.put("direction", trade.direction)
            item.put("entry", trade.entry)
            item.put("stop", trade.stop)
            item.put("target", trade.target)
            item.put("score15", trade.score15)
            item.put("score1h", trade.score1h)
            item.put("score4h", trade.score4h)
            item.put("createdAt", trade.createdAt)
            item.put("status", trade.status)
            item.put("resultPrice", trade.resultPrice ?: JSONObject.NULL)
            item.put("closedAt", trade.closedAt ?: JSONObject.NULL)
            item.put("lastCheckedAt", trade.lastCheckedAt)

            array.put(item)
        }

        context.getSharedPreferences(
            PREFS,
            Context.MODE_PRIVATE
        ).edit()
            .putString(KEY, array.toString())
            .apply()
    }

    fun create(
        symbol: String,
        report: DirectionReport
    ): SavedTrade? {

        if (report.direction != "LONG" &&
            report.direction != "SHORT"
        ) return null

        val entry = report.entry ?: return null
        val stop = report.stop ?: return null
        val target = report.target ?: return null

        val now = System.currentTimeMillis()

        return SavedTrade(
            id = UUID.randomUUID().toString(),
            symbol = symbol,
            direction = report.direction,
            entry = entry,
            stop = stop,
            target = target,
            score15 = report.score15,
            score1h = report.score1h,
            score4h = report.score4h,
            createdAt = now,
            lastCheckedAt = now
        )
    }

    fun updateStatus(
        trade: SavedTrade,
        price: Double
    ): SavedTrade {

        if (trade.status != "ABIERTA") return trade

        val stopped = if (trade.direction == "LONG") {
            price <= trade.stop
        } else {
            price >= trade.stop
        }

        val targetReached = if (trade.direction == "LONG") {
            price >= trade.target
        } else {
            price <= trade.target
        }

        val status = when {
            stopped -> "SL"
            targetReached -> "TP"
            else -> "ABIERTA"
        }

        return trade.copy(
            status = status,
            resultPrice = if (status == "ABIERTA") null else price,
            closedAt = if (status == "ABIERTA") null
                else System.currentTimeMillis(),
            lastCheckedAt = System.currentTimeMillis()
        )
    }
}
