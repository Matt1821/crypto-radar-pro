
package com.cryptoradarpro.app

import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

object MarketData {

    private val client = OkHttpClient.Builder()
        .callTimeout(20, TimeUnit.SECONDS)
        .build()

    private const val BASE_URL =
        "https://api.binance.com"

    private const val FUTURES_URL =
        "https://fapi.binance.com"

    // Consulta JSON de Binance.

    private fun request(url: String): String {
        val req = Request.Builder()
            .url(url)
            .get()
            .build()

        client.newCall(req).execute().use { response ->
            if (!response.isSuccessful) {
                error("Error Binance: HTTP ${response.code}")
            }

            return response.body?.string()
                ?: error("Respuesta vacía de Binance")
        }
    }

    fun getCandles(
        symbol: String,
        interval: String,
        limit: Int = 250
    ): List<Candle> {

        val url =
            "$BASE_URL/api/v3/klines" +
            "?symbol=$symbol" +
            "&interval=$interval" +
            "&limit=$limit"

        val raw = JSONArray(request(url))
        val candles = mutableListOf<Candle>()
        val now = System.currentTimeMillis()

        for (i in 0 until raw.length()) {

            val item = raw.getJSONArray(i)
            val closeTime = item.getLong(6)

            // Solo incorporamos velas completamente cerradas.
            if (closeTime >= now) continue

            candles.add(
                Candle(
                    openTime = item.getLong(0),
                    open = item.getString(1).toDouble(),
                    high = item.getString(2).toDouble(),
                    low = item.getString(3).toDouble(),
                    close = item.getString(4).toDouble(),
                    volume = item.getString(5).toDouble(),
                    closeTime = closeTime
                )
            )
        }

        return candles
    }

    fun getTicker(symbol: String): JSONObject {

        val url =
            "$BASE_URL/api/v3/ticker/24hr?symbol=$symbol"

        return JSONObject(request(url))
    }

    fun getFunding(symbol: String): JSONObject {

        val url =
            "$FUTURES_URL/fapi/v1/premiumIndex?symbol=$symbol"

        return JSONObject(request(url))
    }

    fun getOpenInterest(symbol: String): JSONObject {

        val url =
            "$FUTURES_URL/fapi/v1/openInterest?symbol=$symbol"

        return JSONObject(request(url))
    }

    fun getLongShortRatio(symbol: String): JSONArray {

        val url =
            "$FUTURES_URL/futures/data/globalLongShortAccountRatio" +
            "?symbol=$symbol&period=1h&limit=2"

        return JSONArray(request(url))
    }
}
