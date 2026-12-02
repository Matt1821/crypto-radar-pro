

package com.cryptoradarpro.app

import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okhttp3.Response
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

object MarketData {

    private val client = OkHttpClient.Builder()
        .callTimeout(20, TimeUnit.SECONDS)
        .build()

    private val webSocketClient = OkHttpClient.Builder()
        .pingInterval(20, TimeUnit.SECONDS)
        .build()

    private const val BASE_URL = "https://api.binance.com"
    private const val FUTURES_URL = "https://fapi.binance.com"

    private var priceSocket: WebSocket? = null

    fun connectPriceStream(
        symbol: String,
        onPrice: (Double) -> Unit,
        onStatus: (Boolean) -> Unit
    ) {
        disconnectPriceStream()

        val streamSymbol = symbol.lowercase()
        val url =
            "wss://stream.binance.com:9443/ws/${streamSymbol}@trade"

        val request = Request.Builder()
            .url(url)
            .build()

        priceSocket = webSocketClient.newWebSocket(
            request,
            object : WebSocketListener() {

                override fun onOpen(
                    webSocket: WebSocket,
                    response: Response
                ) {
                    onStatus(true)
                }

                override fun onMessage(
                    webSocket: WebSocket,
                    text: String
                ) {
                    try {
                        val data = JSONObject(text)
                        val currentPrice =
                            data.getString("p").toDouble()

                        onPrice(currentPrice)
                    } catch (_: Exception) {
                    }
                }

                override fun onFailure(
                    webSocket: WebSocket,
                    t: Throwable,
                    response: Response?
                ) {
                    onStatus(false)
                }

                override fun onClosed(
                    webSocket: WebSocket,
                    code: Int,
                    reason: String
                ) {
                    onStatus(false)
                }
            }
        )
    }

    fun disconnectPriceStream() {
        priceSocket?.close(1000, "Cambio de moneda")
        priceSocket = null
    }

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

    fun getFuturesCandles(symbol: String, interval: String, limit: Int = 220): List<Candle> {
        val raw = JSONArray(request("$FUTURES_URL/fapi/v1/klines?symbol=$symbol&interval=$interval&limit=$limit"))
        val result = mutableListOf<Candle>()
        val now = System.currentTimeMillis()
        for (i in 0 until raw.length()) {
            val item = raw.getJSONArray(i); val closeTime = item.getLong(6)
            if (closeTime < now) result.add(Candle(item.getLong(0), item.getString(1).toDouble(),
                item.getString(2).toDouble(), item.getString(3).toDouble(), item.getString(4).toDouble(),
                item.getString(5).toDouble(), closeTime))
        }
        return result
    }
    fun getOpenInterestHistory(symbol: String): JSONArray =
        JSONArray(request("$FUTURES_URL/futures/data/openInterestHist?symbol=$symbol&period=1h&limit=6"))
    fun getTopTraderRatio(symbol: String): JSONArray =
        JSONArray(request("$FUTURES_URL/futures/data/topLongShortAccountRatio?symbol=$symbol&period=1h&limit=2"))
    fun getTakerRatio(symbol: String): JSONArray =
        JSONArray(request("$FUTURES_URL/futures/data/takerlongshortRatio?symbol=$symbol&period=1h&limit=2"))

}
