

package com.cryptoradarpro.app

import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okhttp3.Response
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

data class SpotPair(val symbol: String, val baseAsset: String, val quoteAsset: String) {
    val displayName: String get() = baseAsset + "/" + quoteAsset
}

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
    private var reconnectThread: java.util.concurrent.ScheduledExecutorService? = null
    @Volatile private var streamGeneration = 0
    @Volatile private var cachedSpotPairs: List<SpotPair>? = null

    fun getSpotPairs(): List<SpotPair> {
        cachedSpotPairs?.let { return it }
        val data = JSONObject(request(BASE_URL + "/api/v3/exchangeInfo"))
        val items = data.getJSONArray("symbols")
        val pairs = mutableListOf<SpotPair>()
        for (i in 0 until items.length()) {
            val item = items.getJSONObject(i)
            if (item.optString("status") != "TRADING") continue
            if (!item.optBoolean("isSpotTradingAllowed", true)) continue
            pairs.add(SpotPair(item.getString("symbol"), item.getString("baseAsset"), item.getString("quoteAsset")))
        }
        return pairs.sortedWith(compareBy<SpotPair> { it.baseAsset }.thenBy { it.quoteAsset }).also { cachedSpotPairs = it }
    }

    fun connectPriceStream(symbol: String, onPrice: (Double) -> Unit, onStatus: (Boolean) -> Unit, onError: (String) -> Unit = {}) {
        disconnectPriceStream()
        val generation = streamGeneration
        reconnectThread = java.util.concurrent.Executors.newScheduledThreadPool(2)
        // Respaldo REST: mantiene el precio visible aunque el WebSocket no entregue operaciones.
        reconnectThread?.scheduleAtFixedRate({
            if (generation == streamGeneration) {
                try {
                    val ticker = JSONObject(request("$BASE_URL/api/v3/ticker/price?symbol=$symbol"))
                    val latestPrice = ticker.optString("price").toDoubleOrNull()
                    if (latestPrice != null && latestPrice > 0.0 && generation == streamGeneration) {
                        onPrice(latestPrice)
                    }
                } catch (e: Exception) {
                    onError("REST $symbol: ${e.message ?: "falló la consulta"}")
                }
            }
        }, 0, 5, TimeUnit.SECONDS)
        connectPriceStreamInternal(symbol, generation, onPrice, onStatus, onError)
    }

    private fun connectPriceStreamInternal(symbol: String, generation: Int, onPrice: (Double) -> Unit, onStatus: (Boolean) -> Unit, onError: (String) -> Unit) {
        if (generation != streamGeneration) return
        val url = "wss://stream.binance.com:443/ws/" + symbol.lowercase() + "@ticker"
        val request = Request.Builder().url(url).build()
        priceSocket = webSocketClient.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) { if (generation == streamGeneration) onStatus(true) }
            override fun onMessage(webSocket: WebSocket, text: String) {
                if (generation != streamGeneration) return
                try {
                    val ticker = JSONObject(text)
                    val latestPrice = ticker.optString("c").toDoubleOrNull()
                    if (latestPrice != null && latestPrice > 0.0) onPrice(latestPrice)
                } catch (_: Exception) { }
            }
            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                if (generation != streamGeneration) return
                onStatus(false)
                onError("WebSocket $symbol: ${t.message ?: "conexión fallida"}")
                scheduleReconnect(symbol, generation, onPrice, onStatus, onError)
            }
            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                if (generation != streamGeneration) return
                onStatus(false)
                onError("WebSocket $symbol: conexión cerrada ($code)")
                scheduleReconnect(symbol, generation, onPrice, onStatus, onError)
            }
        })
    }

    private fun scheduleReconnect(symbol: String, generation: Int, onPrice: (Double) -> Unit, onStatus: (Boolean) -> Unit, onError: (String) -> Unit) {
        try { reconnectThread?.schedule({ connectPriceStreamInternal(symbol, generation, onPrice, onStatus, onError) }, 3, TimeUnit.SECONDS) } catch (_: Exception) { }
    }

    fun disconnectPriceStream() {
        streamGeneration++
        reconnectThread?.shutdownNow()
        reconnectThread = null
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
}
