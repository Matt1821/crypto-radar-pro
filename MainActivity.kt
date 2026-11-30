

package com.cryptoradarpro.app

import android.os.Bundle
import android.content.Context
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.text.DecimalFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.math.abs

// ==========================================
// CONFIGURACIÓN VISUAL
// ==========================================

private val bg = Color(0xFF090E18)
private val panel = Color(0xFF141D2B)
private val cyan = Color(0xFF35D6E8)
private val muted = Color(0xFF9AA9BC)
private val green = Color(0xFF39D98A)
private val red = Color(0xFFFF647C)

private val http = OkHttpClient.Builder()
    .callTimeout(20, TimeUnit.SECONDS)
    .build()

private fun number(v: Double?): String =
    v?.takeIf { it.isFinite() }?.let {
        DecimalFormat("#,##0.########").format(it)
    } ?: "—"

private fun dateText(time: Long): String =
    SimpleDateFormat(
        "dd/MM/yyyy HH:mm",
        Locale.getDefault()
    ).format(Date(time))

// ==========================================
// CONEXIÓN BINANCE
// ==========================================

private suspend fun json(url: String): JSONObject =
    withContext(Dispatchers.IO) {
        val request = Request.Builder().url(url).build()

        http.newCall(request).execute().use {
            if (!it.isSuccessful) error("HTTP ${it.code}")
            JSONObject(it.body?.string() ?: error("Sin respuesta"))
        }
    }

private suspend fun array(url: String): JSONArray =
    withContext(Dispatchers.IO) {
        val request = Request.Builder().url(url).build()

        http.newCall(request).execute().use {
            if (!it.isSuccessful) error("HTTP ${it.code}")
            JSONArray(it.body?.string() ?: error("Sin respuesta"))
        }
    }

// ==========================================
// INDICADORES MATEMÁTICOS
// ==========================================

private fun ema(
    values: List<Double>,
    period: Int
): List<Double> {
    if (values.size < period) return emptyList()

    val alpha = 2.0 / (period + 1)
    var current = values.take(period).average()

    val result = mutableListOf(current)

    for (i in period until values.size) {
        current = values[i] * alpha + current * (1 - alpha)
        result.add(current)
    }

    return result
}

private fun rsi(values: List<Double>): Double? {
    if (values.size < 15) return null

    var gain = 0.0
    var loss = 0.0

    for (i in 1..14) {
        val d = values[i] - values[i - 1]

        if (d > 0) gain += d
        else loss -= d
    }

    var ag = gain / 14
    var al = loss / 14

    for (i in 15 until values.size) {
        val d = values[i] - values[i - 1]

        ag = (ag * 13 + d.coerceAtLeast(0.0)) / 14
        al = (al * 13 + (-d).coerceAtLeast(0.0)) / 14
    }

    if (al == 0.0 && ag == 0.0) return 50.0
    if (al == 0.0) return 100.0
    if (ag == 0.0) return 0.0

    return 100 - 100 / (1 + ag / al)
}

// ==========================================
// MODELOS DE DATOS
// ==========================================

private data class Report(
    val price: Double,
    val change: Double,
    val high: Double,
    val low: Double,
    val volume: Double,
    val rsi: Double?,
    val macd: Double?,
    val signal: Double?,
    val e20: Double?,
    val e50: Double?,
    val e200: Double?,
    val sma: Double?,
    val relVol: Double?,
    val support: Double,
    val resistance: Double,
    val funding: Double?,
    val oi: Double?,
    val ratio: Double?,
    val mark: Double?,
    val bull: Int,
    val side: Int,
    val bear: Int,
    val bias: String
)

private data class DirectionReport(
    val direction: String,
    val score15: Int,
    val score1h: Int,
    val score4h: Int,
    val entry: Double?,
    val stop: Double?,
    val target: Double?,
    val atr: Double?,
    val reason: String
)

// ==========================================
// REGISTRO PERMANENTE DE OPERACIONES
// ==========================================

private data class SavedTrade(
    val id: String,
    val symbol: String,
    val direction: String,
    val entry: Double,
    val stop: Double,
    val target: Double,
    val score15: Int,
    val score1h: Int,
    val score4h: Int,
    val createdAt: Long,
    val status: String = "ABIERTA",
    val resultPrice: Double? = null,
    val closedAt: Long? = null,
    val lastCheckedAt: Long
)

private const val TRADE_PREFS = "crypto_radar_trades"
private const val TRADE_KEY = "saved_trades"

private fun loadTrades(context: Context): List<SavedTrade> {
    return try {
        val prefs = context.getSharedPreferences(
            TRADE_PREFS,
            Context.MODE_PRIVATE
        )

        val raw = prefs.getString(TRADE_KEY, "[]") ?: "[]"
        val json = JSONArray(raw)
        val result = mutableListOf<SavedTrade>()

        for (i in 0 until json.length()) {
            val item = json.getJSONObject(i)

            val created = item.getLong("createdAt")

            result.add(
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
                    createdAt = created,
                    status = item.optString("status", "ABIERTA"),
                    resultPrice = if (
                        item.isNull("resultPrice")
                    ) null else item.optDouble("resultPrice"),
                    closedAt = if (
                        item.isNull("closedAt")
                    ) null else item.optLong("closedAt"),
                    lastCheckedAt = item.optLong(
                        "lastCheckedAt",
                        ((created / 60000) + 1) * 60000
                    )
                )
            )
        }

        result.sortedByDescending { it.createdAt }

    } catch (_: Exception) {
        emptyList()
    }
}

private fun saveTrades(
    context: Context,
    trades: List<SavedTrade>
) {
    val json = JSONArray()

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
        item.put(
            "resultPrice",
            trade.resultPrice ?: JSONObject.NULL
        )
        item.put(
            "closedAt",
            trade.closedAt ?: JSONObject.NULL
        )
        item.put("lastCheckedAt", trade.lastCheckedAt)

        json.put(item)
    }

    context.getSharedPreferences(
        TRADE_PREFS,
        Context.MODE_PRIVATE
    ).edit()
        .putString(TRADE_KEY, json.toString())
        .apply()
}

// ==========================================
// SEGUIMIENTO DE TP Y SL CON VELAS 1M
// ==========================================

private suspend fun trackTrades(
    trades: List<SavedTrade>
): List<SavedTrade> {

    val updated = trades.toMutableList()
    val now = System.currentTimeMillis()

    for (index in updated.indices) {

        val trade = updated[index]

        if (trade.status != "ABIERTA") continue

        try {

            var cursor = maxOf(
                trade.lastCheckedAt,
                ((trade.createdAt / 60000) + 1) * 60000
            )

            var currentTrade = trade
            var pages = 0
            var finished = false

            while (cursor < now && pages < 30 && !finished) {

                val raw = array(
                    "https://api.binance.com/api/v3/klines" +
                        "?symbol=${trade.symbol}" +
                        "&interval=1m" +
                        "&startTime=$cursor" +
                        "&endTime=$now" +
                        "&limit=1000"
                )

                if (raw.length() == 0) break

                var nextCursor = cursor

                for (i in 0 until raw.length()) {

                    val candle = raw.getJSONArray(i)

                    val high = candle.getString(2).toDouble()
                    val low = candle.getString(3).toDouble()
                    val closeTime = candle.getLong(6)

                    // No evaluar velas que todavía no cerraron.
                    if (closeTime > now) continue

                    val stopHit: Boolean
                    val targetHit: Boolean

                    if (trade.direction == "LONG") {
                        stopHit = low <= trade.stop
                        targetHit = high >= trade.target
                    } else {
                        stopHit = high >= trade.stop
                        targetHit = low <= trade.target
                    }

                    if (stopHit || targetHit) {

                        // Si ambos niveles aparecen en la misma
                        // vela, se registra SL por prudencia.
                        val result = if (stopHit) {
                            "SL"
                        } else {
                            "TP"
                        }

                        val price = if (stopHit) {
                            trade.stop
                        } else {
                            trade.target
                        }

                        currentTrade = currentTrade.copy(
                            status = result,
                            resultPrice = price,
                            closedAt = closeTime,
                            lastCheckedAt = closeTime + 1
                        )

                        finished = true
                        break
                    }

                    nextCursor = closeTime + 1
                }

                if (!finished) {

                    if (nextCursor <= cursor) break

                    currentTrade = currentTrade.copy(
                        lastCheckedAt = nextCursor
                    )

                    cursor = nextCursor
                }

                pages++

                if (raw.length() < 1000) break
            }

            updated[index] = currentTrade

        } catch (_: Exception) {
            // Si Binance falla, conservar la operación abierta.
        }
    }

    return updated
}

// ==========================================
// ANÁLISIS GENERAL DEL MERCADO
// ==========================================

private suspend fun analyze(
    symbol: String,
    tf: String
): Report {

    val base = "https://api.binance.com/api/v3"

    val q = json("$base/ticker/24hr?symbol=$symbol")

    val raw = array(
        "$base/klines?symbol=$symbol&interval=$tf&limit=250"
    )

    val close = mutableListOf<Double>()
    val highs = mutableListOf<Double>()
    val lows = mutableListOf<Double>()
    val volumes = mutableListOf<Double>()

    for (i in 0 until raw.length()) {
        val c = raw.getJSONArray(i)

        close.add(c.getString(4).toDouble())
        highs.add(c.getString(2).toDouble())
        lows.add(c.getString(3).toDouble())
        volumes.add(c.getString(5).toDouble())
    }

    if (close.size < 30) {
        error("No hay suficientes velas")
    }

    val e12 = ema(close, 12)
    val e26 = ema(close, 26)

    val macdSeries =
        if (e12.isNotEmpty() && e26.isNotEmpty()) {
            val offset = e12.size - e26.size
            e26.indices.map {
                e12[it + offset] - e26[it]
            }
        } else emptyList()

    val signalSeries = ema(macdSeries, 9)

    val macd = macdSeries.lastOrNull()
    val signal = signalSeries.lastOrNull()

    val e20 = ema(close, 20).lastOrNull()
    val e50 = ema(close, 50).lastOrNull()
    val e200 = ema(close, 200).lastOrNull()

    val sma = close.takeLast(20).average()

    val avgVol = volumes.dropLast(1)
        .takeLast(20).average()

    val relVol =
        if (avgVol > 0) volumes.last() / avgVol
        else null

    var funding: Double? = null
    var oi: Double? = null
    var ratio: Double? = null
    var mark: Double? = null

    try {
        val f = json(
            "https://fapi.binance.com/fapi/v1/premiumIndex?symbol=$symbol"
        )

        funding = f.optString("lastFundingRate")
            .toDoubleOrNull()?.times(100)

        mark = f.optString("markPrice")
            .toDoubleOrNull()

    } catch (_: Exception) {
    }

    try {
        val o = json(
            "https://fapi.binance.com/fapi/v1/openInterest?symbol=$symbol"
        )

        oi = o.optString("openInterest").toDoubleOrNull()

    } catch (_: Exception) {
    }

    try {
        val a = array(
            "https://fapi.binance.com/futures/data/globalLongShortAccountRatio" +
                "?symbol=$symbol&period=1h&limit=1"
        )

        ratio = a.optJSONObject(0)
            ?.optString("longShortRatio")
            ?.toDoubleOrNull()

    } catch (_: Exception) {
    }

    var score = 0

    val price = close.last()

    if (e20 != null && price > e20) score++
    if (e50 != null && price > e50) score++
    if (e200 != null && price > e200) score++

    if (macd != null && signal != null && macd > signal) {
        score++
    }

    if (rsi(close)?.let { it > 50 && it < 70 } == true) {
        score++
    }

    if (relVol != null && relVol > 1.2) {
        score++
    }

    val bull = (25 + score * 7).coerceAtMost(67)
    val bear = (25 + (6 - score) * 7).coerceAtMost(67)
    val side = 100 - bull - bear

    return Report(
        q.getString("lastPrice").toDouble(),
        q.getString("priceChangePercent").toDouble(),
        q.getString("highPrice").toDouble(),
        q.getString("lowPrice").toDouble(),
        q.getString("quoteVolume").toDouble(),
        rsi(close),
        macd,
        signal,
        e20,
        e50,
        e200,
        sma,
        relVol,
        lows.takeLast(50).minOrNull() ?: price,
        highs.takeLast(50).maxOrNull() ?: price,
        funding,
        oi,
        ratio,
        mark,
        bull,
        side,
        bear,
        when {
            score >= 4 -> "ALCISTA"
            score <= 2 -> "BAJISTA"
            else -> "LATERAL / MIXTA"
        }
    )
}

// ==========================================
// MOTOR DIRECCIONAL MULTITEMPORAL
// ==========================================

private suspend fun timeframeScore(
    symbol: String,
    timeframe: String
): Int = withContext(Dispatchers.IO) {

    val raw = array(
        "https://api.binance.com/api/v3/klines" +
            "?symbol=$symbol&interval=$timeframe&limit=220"
    )

    val closes = mutableListOf<Double>()

    for (i in 0 until raw.length() - 1) {
        val c = raw.getJSONArray(i)
        closes.add(c.getString(4).toDouble())
    }

    if (closes.size < 60) {
        error("Velas insuficientes en $timeframe")
    }

    val price = closes.last()

    val e20 = ema(closes, 20).lastOrNull()
    val e50 = ema(closes, 50).lastOrNull()

    val e12 = ema(closes, 12)
    val e26 = ema(closes, 26)

    val offset = e12.size - e26.size

    val macdSeries = e26.indices.map {
        e12[it + offset] - e26[it]
    }

    val signalSeries = ema(macdSeries, 9)

    val macd = macdSeries.lastOrNull()
    val signal = signalSeries.lastOrNull()

    val rsiValue = rsi(closes)

    var score = 0

    if (e20 != null) {
        if (price > e20) score++
        if (price < e20) score--
    }

    if (e20 != null && e50 != null) {
        if (e20 > e50) score++
        if (e20 < e50) score--
    }

    if (macd != null && signal != null) {
        if (macd > signal) score++
        if (macd < signal) score--
    }

    if (rsiValue != null) {
        if (rsiValue in 50.0..70.0) score++
        if (rsiValue in 30.0..<50.0) score--
    }

    score.coerceIn(-4, 4)
}

// ==========================================
// ATR 14 - TEMPORALIDAD 15 MINUTOS
// ==========================================

private suspend fun calculateAtr15(
    symbol: String
): Double = withContext(Dispatchers.IO) {

    val raw = array(
        "https://api.binance.com/api/v3/klines" +
            "?symbol=$symbol&interval=15m&limit=30"
    )

    val highs = mutableListOf<Double>()
    val lows = mutableListOf<Double>()
    val closes = mutableListOf<Double>()

    for (i in 0 until raw.length() - 1) {
        val c = raw.getJSONArray(i)

        highs.add(c.getString(2).toDouble())
        lows.add(c.getString(3).toDouble())
        closes.add(c.getString(4).toDouble())
    }

    if (closes.size < 16) {
        error("No hay datos suficientes para ATR")
    }

    val ranges = mutableListOf<Double>()

    for (i in 1 until closes.size) {

        val tr = maxOf(
            highs[i] - lows[i],
            abs(highs[i] - closes[i - 1]),
            abs(lows[i] - closes[i - 1])
        )

        ranges.add(tr)
    }

    ranges.takeLast(14).average()
}

// ==========================================
// ECUACIÓN DIRECCIONAL ETP
// ==========================================

private suspend fun analyzeDirection(
    symbol: String,
    currentPrice: Double
): DirectionReport {

    val s15 = timeframeScore(symbol, "15m")
    val s1h = timeframeScore(symbol, "1h")
    val s4h = timeframeScore(symbol, "4h")

    val atr = calculateAtr15(symbol)

    val direction = when {

        s15 >= 2 && s1h >= 2 && s4h >= 0 ->
            "LONG"

        s15 <= -2 && s1h <= -2 && s4h <= 0 ->
            "SHORT"

        else ->
            "ESPERAR"
    }

    return when (direction) {

        "LONG" -> DirectionReport(
            direction,
            s15,
            s1h,
            s4h,
            currentPrice,
            currentPrice - atr * 1.5,
            currentPrice + atr * 3.0,
            atr,
            "15m y 1h alcistas; 4h no contradice la entrada."
        )

        "SHORT" -> DirectionReport(
            direction,
            s15,
            s1h,
            s4h,
            currentPrice,
            currentPrice + atr * 1.5,
            currentPrice - atr * 3.0,
            atr,
            "15m y 1h bajistas; 4h no contradice la entrada."
        )

        else -> DirectionReport(
            direction,
            s15,
            s1h,
            s4h,
            null,
            null,
            null,
            atr,
            "Las temporalidades no coinciden. Esperar."
        )
    }
}

// ==========================================
// ACTIVIDAD PRINCIPAL
// ==========================================

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        setContent {
            RadarApp()
        }
    }
}

// ==========================================
// INTERFAZ CRYPTO RADAR PRO
// ==========================================

@Composable
fun RadarApp() {

    val context = LocalContext.current

    var coin by remember { mutableStateOf("BTCUSDT") }
    var tf by remember { mutableStateOf("1h") }

    var data by remember { mutableStateOf<Report?>(null) }

    var direction by remember {
        mutableStateOf<DirectionReport?>(null)
    }

    var status by remember {
        mutableStateOf("Conectando con Binance…")
    }

    var loading by remember {
        mutableStateOf(false)
    }

    var refresh by remember {
        mutableIntStateOf(0)
    }

    var trades by remember {
        mutableStateOf(loadTrades(context))
    }

    // ======================================
    // ANÁLISIS DEL MERCADO
    // ======================================

    LaunchedEffect(coin, tf, refresh) {

        loading = true
        status = "Calculando indicadores y motor direccional…"

        try {

            val report = analyze(coin, tf)
            data = report

            direction = analyzeDirection(
                coin,
                report.price
            )

            status = "Análisis actualizado desde Binance"

        } catch (e: Exception) {

            direction = null
            status = "Error: ${e.message}"
        }

        loading = false
    }

    // ======================================
    // SEGUIMIENTO AUTOMÁTICO
    // ======================================

    LaunchedEffect(Unit) {

        while (true) {

            try {

                val updated = trackTrades(trades)

                if (updated != trades) {
                    trades = updated
                    saveTrades(context, updated)
                }

            } catch (_: Exception) {
            }

            delay(60_000)
        }
    }

    // ======================================
    // ESTADÍSTICAS
    // ======================================

    val closedTrades = trades.filter {
        it.status == "TP" || it.status == "SL"
    }

    val wins = closedTrades.count {
        it.status == "TP"
    }

    val losses = closedTrades.count {
        it.status == "SL"
    }

    val accuracy = if (closedTrades.isNotEmpty()) {
        wins.toDouble() / closedTrades.size * 100
    } else {
        0.0
    }

    MaterialTheme(
        colorScheme = darkColorScheme(
            background = bg,
            surface = panel,
            primary = cyan
        )
    ) {

        Column(
            Modifier
                .fillMaxSize()
                .background(bg)
                .verticalScroll(rememberScrollState())
                .padding(16.dp)
        ) {

            Text(
                "CRYPTO RADAR PRO",
                color = cyan,
                fontSize = 23.sp,
                fontWeight = FontWeight.Black
            )

            Text(
                "ANÁLISIS DE MERCADO · SOLO LECTURA",
                color = muted,
                fontSize = 10.sp
            )

            Spacer(Modifier.height(18.dp))

            Text("CRIPTOMONEDA", color = muted)

            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {

                listOf(
                    "BTCUSDT",
                    "WLDUSDT",
                    "DEXEUSDT"
                ).forEach {

                    FilterChip(
                        selected = coin == it,
                        onClick = { coin = it },
                        label = {
                            Text(it.removeSuffix("USDT"))
                        }
                    )
                }
            }

            Spacer(Modifier.height(8.dp))

            Text("TEMPORALIDAD DEL ANÁLISIS", color = muted)

            Row(
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {

                listOf(
                    "1m",
                    "15m",
                    "1h",
                    "4h",
                    "1d"
                ).forEach {

                    FilterChip(
                        selected = tf == it,
                        onClick = { tf = it },
                        label = { Text(it) }
                    )
                }
            }

            Spacer(Modifier.height(12.dp))

            data?.let { r ->

                // PRECIO

                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = panel
                    )
                ) {

                    Column(Modifier.padding(15.dp)) {

                        Text("PRECIO SPOT", color = cyan)

                        Text(
                            "$${number(r.price)}",
                            fontSize = 28.sp,
                            fontWeight = FontWeight.Bold
                        )

                        Text(
                            "${number(r.change)}%",
                            color = if (r.change >= 0) green else red
                        )

                        Text(
                            "Máximo 24h: ${number(r.high)}",
                            color = muted
                        )

                        Text(
                            "Mínimo 24h: ${number(r.low)}",
                            color = muted
                        )

                        Text(
                            "Volumen USDT: ${number(r.volume)}",
                            color = muted
                        )
                    }
                }

                Spacer(Modifier.height(12.dp))

                // MOTOR DIRECCIONAL

                Section("MOTOR DIRECCIONAL · ETP")

                direction?.let { d ->

                    val signalColor = when (d.direction) {
                        "LONG" -> green
                        "SHORT" -> red
                        else -> cyan
                    }

                    Card(
                        colors = CardDefaults.cardColors(
                            containerColor = panel
                        )
                    ) {

                        Column(Modifier.padding(15.dp)) {

                            Text("SEÑAL ACTUAL", color = muted)

                            Text(
                                d.direction,
                                color = signalColor,
                                fontSize = 30.sp,
                                fontWeight = FontWeight.Black
                            )

                            Spacer(Modifier.height(8.dp))

                            Text(
                                d.reason,
                                color = Color.White
                            )

                            Spacer(Modifier.height(10.dp))

                            MetricLine(
                                "Puntuación 15m",
                                "${d.score15} / 4"
                            )

                            MetricLine(
                                "Puntuación 1h",
                                "${d.score1h} / 4"
                            )

                            MetricLine(
                                "Puntuación 4h",
                                "${d.score4h} / 4"
                            )

                            HorizontalDivider(
                                color = Color(0xFF29364A)
                            )

                            Spacer(Modifier.height(8.dp))

                            if (d.direction != "ESPERAR") {

                                Text(
                                    "PLAN DE OPERACIÓN SIMULADA",
                                    color = cyan
                                )

                                MetricLine(
                                    "Entrada",
                                    number(d.entry)
                                )

                                MetricLine(
                                    "Stop loss",
                                    number(d.stop)
                                )

                                MetricLine(
                                    "Objetivo",
                                    number(d.target)
                                )

                                MetricLine(
                                    "ATR 15m",
                                    number(d.atr)
                                )

                                Text(
                                    "Relación riesgo/beneficio prevista: 2:1",
                                    color = green,
                                    fontSize = 11.sp
                                )

                                Spacer(Modifier.height(12.dp))

                                Button(
                                    onClick = {

                                        val entry = d.entry
                                        val stop = d.stop
                                        val target = d.target

                                        if (
                                            entry != null &&
                                            stop != null &&
                                            target != null
                                        ) {

                                            val now =
                                                System.currentTimeMillis()

                                            val newTrade = SavedTrade(
                                                id = "${now}_${coin}",
                                                symbol = coin,
                                                direction = d.direction,
                                                entry = entry,
                                                stop = stop,
                                                target = target,
                                                score15 = d.score15,
                                                score1h = d.score1h,
                                                score4h = d.score4h,
                                                createdAt = now,
                                                status = "ABIERTA",
                                                lastCheckedAt =
                                                    ((now / 60000) + 1) * 60000
                                            )

                                            val updated =
                                                listOf(newTrade) + trades

                                            trades = updated
                                            saveTrades(context, updated)
                                        }
                                    },
                                    modifier = Modifier.fillMaxWidth(),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = green,
                                        contentColor = Color.Black
                                    )
                                ) {
                                    Text(
                                        "GUARDAR ENTRADA",
                                        fontWeight = FontWeight.Bold
                                    )
                                }

                                Text(
                                    "La entrada guardada no cambiará aunque se actualice el análisis.",
                                    color = muted,
                                    fontSize = 10.sp
                                )

                            } else {

                                Text(
                                    "Sin entrada. Esperar una nueva coincidencia de señales.",
                                    color = cyan
                                )
                            }
                        }
                    }

                } ?: Text(
                    "Motor direccional todavía sin datos.",
                    color = muted
                )

                // ANÁLISIS TÉCNICO

                Section("ANÁLISIS TÉCNICO")

                MetricLine("Tendencia", r.bias)
                MetricLine("RSI 14", number(r.rsi))
                MetricLine("MACD", number(r.macd))
                MetricLine("Señal MACD", number(r.signal))
                MetricLine("EMA 20", number(r.e20))
                MetricLine("EMA 50", number(r.e50))
                MetricLine("EMA 200", number(r.e200))
                MetricLine("SMA 20", number(r.sma))

                MetricLine(
                    "Volumen relativo",
                    r.relVol?.let {
                        "${number(it)}x"
                    } ?: "—"
                )

                // SOPORTES Y RESISTENCIAS

                Section("SOPORTES Y RESISTENCIAS")

                MetricLine(
                    "Soporte · últimas 50 velas",
                    number(r.support)
                )

                MetricLine(
                    "Resistencia · últimas 50 velas",
                    number(r.resistance)
                )

                // FUTUROS

                Section("FUTUROS BINANCE")

                MetricLine(
                    "Funding",
                    r.funding?.let {
                        "${number(it)}%"
                    } ?: "No disponible"
                )

                MetricLine("Open Interest", number(r.oi))
                MetricLine("Ratio Long/Short", number(r.ratio))
                MetricLine("Mark Price", number(r.mark))

                // ESCENARIOS

                Section("ESCENARIOS ORIENTATIVOS")

                Text(
                    "Estimaciones heurísticas; no son probabilidades estadísticas.",
                    color = muted,
                    fontSize = 10.sp
                )

                MetricLine("Alcista", "${r.bull}%")
                MetricLine("Lateral", "${r.side}%")
                MetricLine("Bajista", "${r.bear}%")

            } ?: Text(
                "Esperando datos…",
                color = Color.White
            )

            // ==================================
            // PANEL DE ESTADÍSTICAS
            // ==================================

            Section("EFECTIVIDAD DEL MOTOR ETP")

            Card(
                colors = CardDefaults.cardColors(
                    containerColor = panel
                )
            ) {

                Column(Modifier.padding(15.dp)) {

                    Text(
                        "ÍNDICE DE EFECTIVIDAD",
                        color = muted,
                        fontSize = 11.sp
                    )

                    Text(
                        if (closedTrades.isEmpty()) {
                            "—"
                        } else {
                            "${number(accuracy)}%"
                        },
                        color = if (accuracy >= 50) green else red,
                        fontSize = 32.sp,
                        fontWeight = FontWeight.Black
                    )

                    Text(
                        "Calculado solamente sobre señales cerradas.",
                        color = muted,
                        fontSize = 10.sp
                    )

                    HorizontalDivider(
                        color = Color(0xFF29364A)
                    )

                    MetricLine(
                        "Señales guardadas",
                        "${trades.size}"
                    )

                    MetricLine(
                        "En seguimiento",
                        "${trades.count { it.status == "ABIERTA" }}"
                    )

                    MetricLine(
                        "TP alcanzados",
                        "$wins"
                    )

                    MetricLine(
                        "SL alcanzados",
                        "$losses"
                    )

                    MetricLine(
                        "LONG cerrados",
                        "${closedTrades.count { it.direction == "LONG" }}"
                    )

                    MetricLine(
                        "SHORT cerrados",
                        "${closedTrades.count { it.direction == "SHORT" }}"
                    )
                }
            }

            // ==================================
            // HISTORIAL
            // ==================================

            Section("HISTORIAL DE ENTRADAS")

            if (trades.isEmpty()) {

                Text(
                    "Todavía no hay entradas guardadas. Cuando aparezca una señal LONG o SHORT, tocá GUARDAR ENTRADA.",
                    color = muted,
                    fontSize = 12.sp
                )

            } else {

                trades.forEach { trade ->

                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 5.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = panel
                        )
                    ) {

                        Column(Modifier.padding(12.dp)) {

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement =
                                    Arrangement.SpaceBetween
                            ) {

                                Text(
                                    "${trade.symbol} · ${trade.direction}",
                                    color = if (
                                        trade.direction == "LONG"
                                    ) green else red,
                                    fontWeight = FontWeight.Bold
                                )

                                Text(
                                    when (trade.status) {
                                        "TP" -> "TP ALCANZADO"
                                        "SL" -> "SL ALCANZADO"
                                        else -> "EN SEGUIMIENTO"
                                    },
                                    color = when (trade.status) {
                                        "TP" -> green
                                        "SL" -> red
                                        else -> cyan
                                    },
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }

                            Text(
                                "Fecha: ${dateText(trade.createdAt)}",
                                color = muted,
                                fontSize = 10.sp
                            )

                            MetricLine(
                                "Entrada",
                                number(trade.entry)
                            )

                            MetricLine(
                                "Take Profit",
                                number(trade.target)
                            )

                            MetricLine(
                                "Stop Loss",
                                number(trade.stop)
                            )

                            MetricLine(
                                "Puntuaciones",
                                "${trade.score15} / ${trade.score1h} / ${trade.score4h}"
                            )

                            if (trade.resultPrice != null) {
                                MetricLine(
                                    "Precio de cierre",
                                    number(trade.resultPrice)
                                )
                            }

                            if (trade.closedAt != null) {
                                Text(
                                    "Cierre: ${dateText(trade.closedAt)}",
                                    color = muted,
                                    fontSize = 10.sp
                                )
                            }
                        }
                    }
                }
            }

            // ==================================
            // ACTUALIZACIÓN
            // ==================================

            Spacer(Modifier.height(12.dp))

            Button(
                onClick = { refresh++ },
                enabled = !loading,
                modifier = Modifier.fillMaxWidth()
            ) {

                Text(
                    if (loading) "ACTUALIZANDO…"
                    else "ACTUALIZAR ANÁLISIS"
                )
            }

            Spacer(Modifier.height(8.dp))

            Text(
                status,
                color = muted,
                fontSize = 11.sp
            )

            Spacer(Modifier.height(12.dp))

            Text(
                "Fuente: Binance. Solo lectura. No ejecuta operaciones. " +
                    "Seguimiento mediante velas de un minuto. " +
                    "El seguimiento automático funciona mientras la app está activa. " +
                    "El historial se conserva localmente.",
                color = muted,
                fontSize = 10.sp
            )
        }
    }
}

// ==========================================
// COMPONENTES VISUALES
// ==========================================

@Composable
private fun Section(title: String) {

    Spacer(Modifier.height(14.dp))

    Text(
        title,
        color = cyan,
        fontWeight = FontWeight.Bold
    )

    HorizontalDivider(
        color = Color(0xFF29364A)
    )
}

@Composable
private fun MetricLine(
    label: String,
    value: String
) {

    Row(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 5.dp),

        horizontalArrangement = Arrangement.SpaceBetween
    ) {

        Text(
            label,
            color = muted,
            fontSize = 12.sp
        )

        Text(
            value,
            color = Color.White,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold
        )
    }
}
