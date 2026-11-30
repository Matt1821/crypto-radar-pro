import kotlin.math.abs
package com.cryptoradarpro.app

import android.os.Bundle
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.text.DecimalFormat
import java.util.concurrent.TimeUnit

private val bg = Color(0xFF090E18)
private val panel = Color(0xFF141D2B)
private val cyan = Color(0xFF35D6E8)
private val muted = Color(0xFF9AA9BC)
private val green = Color(0xFF39D98A)
private val red = Color(0xFFFF647C)

private val http = OkHttpClient.Builder()
    .callTimeout(15, TimeUnit.SECONDS).build()

private fun number(v: Double?) =
    v?.takeIf { it.isFinite() }?.let {
        DecimalFormat("#,##0.########").format(it)
    } ?: "—"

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

private fun ema(values: List<Double>, period: Int): List<Double> {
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
        if (d > 0) gain += d else loss -= d
    }
    var ag = gain / 14
    var al = loss / 14
    for (i in 15 until values.size) {
        val d = values[i] - values[i - 1]
        ag = (ag * 13 + d.coerceAtLeast(0.0)) / 14
        al = (al * 13 + (-d).coerceAtLeast(0.0)) / 14
    }
    if (al == 0.0) return 100.0
    return 100 - 100 / (1 + ag / al)
}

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

private suspend fun analyze(symbol: String, tf: String): Report {
    val base = "https://api.binance.com/api/v3"
    val q = json("$base/ticker/24hr?symbol=$symbol")
    val raw = array("$base/klines?symbol=$symbol&interval=$tf&limit=250")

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

    if (close.size < 30) error("No hay suficientes velas")

    val e12 = ema(close, 12)
    val e26 = ema(close, 26)
    val macdSeries = if (e12.isNotEmpty() && e26.isNotEmpty()) {
        val offset = e12.size - e26.size
        e26.indices.map { e12[it + offset] - e26[it] }
    } else emptyList()

    val signalSeries = ema(macdSeries, 9)
    val macd = macdSeries.lastOrNull()
    val signal = signalSeries.lastOrNull()
    val e20 = ema(close, 20).lastOrNull()
    val e50 = ema(close, 50).lastOrNull()
    val e200 = ema(close, 200).lastOrNull()
    val sma = close.takeLast(20).average()
    val avgVol = volumes.dropLast(1).takeLast(20).average()
    val relVol = if (avgVol > 0) volumes.last() / avgVol else null

    var funding: Double? = null
    var oi: Double? = null
    var ratio: Double? = null
    var mark: Double? = null

    try {
        val f = json("https://fapi.binance.com/fapi/v1/premiumIndex?symbol=$symbol")
        funding = f.optString("lastFundingRate").toDoubleOrNull()?.times(100)
        mark = f.optString("markPrice").toDoubleOrNull()
    } catch (_: Exception) {}

    try {
        val o = json("https://fapi.binance.com/fapi/v1/openInterest?symbol=$symbol")
        oi = o.optString("openInterest").toDoubleOrNull()
    } catch (_: Exception) {}

    try {
        val a = array("https://fapi.binance.com/futures/data/globalLongShortAccountRatio?symbol=$symbol&period=1h&limit=1")
        ratio = a.optJSONObject(0)?.optString("longShortRatio")?.toDoubleOrNull()
    } catch (_: Exception) {}

    var score = 0
    val price = close.last()
    if (e20 != null && price > e20) score++
    if (e50 != null && price > e50) score++
    if (e200 != null && price > e200) score++
    if (macd != null && signal != null && macd > signal) score++
    if (rsi(close)?.let { it > 50 && it < 70 } == true) score++
    if (relVol != null && relVol > 1.2) score++

    val bull = (25 + score * 7).coerceAtMost(67)
    val bear = (25 + (6 - score) * 7).coerceAtMost(67)
    val side = 100 - bull - bear

    return Report(
        q.getString("lastPrice").toDouble(),
        q.getString("priceChangePercent").toDouble(),
        q.getString("highPrice").toDouble(),
        q.getString("lowPrice").toDouble(),
        q.getString("quoteVolume").toDouble(),
        rsi(close), macd, signal, e20, e50, e200, sma, relVol,
        lows.takeLast(50).minOrNull() ?: price,
        highs.takeLast(50).maxOrNull() ?: price,
        funding, oi, ratio, mark,
        bull, side, bear,
        when {
            score >= 4 -> "ALCISTA"
            score <= 2 -> "BAJISTA"
            else -> "LATERAL / MIXTA"
        }
    )
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { RadarApp() }
    }
}

@Composable
fun RadarApp() {
    var coin by remember { mutableStateOf("BTCUSDT") }
    var tf by remember { mutableStateOf("1h") }
    var data by remember { mutableStateOf<Report?>(null) }
    var status by remember { mutableStateOf("Conectando con Binance…") }
    var loading by remember { mutableStateOf(false) }
    var refresh by remember { mutableIntStateOf(0) }

    LaunchedEffect(coin, tf, refresh) {
        loading = true
        status = "Calculando indicadores…"
        try {
            data = analyze(coin, tf)
            status = "Datos actualizados desde Binance"
        } catch (e: Exception) {
            status = "Error: ${e.message}"
        }
        loading = false
    }

    MaterialTheme(colorScheme = darkColorScheme(
        background = bg, surface = panel, primary = cyan
    )) {
        Column(
            Modifier.fillMaxSize().background(bg)
                .verticalScroll(rememberScrollState()).padding(16.dp)
        ) {
            Text("CRYPTO RADAR PRO", color = cyan,
                fontSize = 23.sp, fontWeight = FontWeight.Black)
            Text("ANÁLISIS DE MERCADO · SOLO LECTURA",
                color = muted, fontSize = 10.sp)

            Spacer(Modifier.height(18.dp))
            Text("CRIPTOMONEDA", color = muted)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("BTCUSDT", "WLDUSDT", "DEXEUSDT").forEach {
                    FilterChip(coin == it, { coin = it },
                        label = { Text(it.removeSuffix("USDT")) })
                }
            }

            Text("TEMPORALIDAD", color = muted)
            Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                listOf("1m", "15m", "1h", "4h", "1d").forEach {
                    FilterChip(tf == it, { tf = it }, label = { Text(it) })
                }
            }

            Spacer(Modifier.height(12.dp))

            data?.let { r ->
                Card(colors = CardDefaults.cardColors(containerColor = panel)) {
                    Column(Modifier.padding(15.dp)) {
                        Text("PRECIO SPOT", color = cyan)
                        Text("$${number(r.price)}", fontSize = 28.sp,
                            fontWeight = FontWeight.Bold)
                        Text("${number(r.change)}%",
                            color = if (r.change >= 0) green else red)
                        Text("Máximo 24h: ${number(r.high)}", color = muted)
                        Text("Mínimo 24h: ${number(r.low)}", color = muted)
                        Text("Volumen USDT: ${number(r.volume)}", color = muted)
                    }
                }

                Spacer(Modifier.height(10.dp))
                Section("ANÁLISIS TÉCNICO")
                MetricLine("Tendencia", r.bias)
                MetricLine("RSI 14", number(r.rsi))
                MetricLine("MACD", number(r.macd))
                MetricLine("Señal MACD", number(r.signal))
                MetricLine("EMA 20", number(r.e20))
                MetricLine("EMA 50", number(r.e50))
                MetricLine("EMA 200", number(r.e200))
                MetricLine("SMA 20", number(r.sma))
                MetricLine("Volumen relativo", r.relVol?.let { "${number(it)}x" } ?: "—")

                Section("SOPORTES Y RESISTENCIAS")
                MetricLine("Soporte · últimas 50 velas", number(r.support))

package com.cryptoradarpro.app

import android.os.Bundle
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.text.DecimalFormat
import java.util.concurrent.TimeUnit
import kotlin.math.abs

private val bg = Color(0xFF090E18)
private val panel = Color(0xFF141D2B)
private val cyan = Color(0xFF35D6E8)
private val muted = Color(0xFF9AA9BC)
private val green = Color(0xFF39D98A)
private val red = Color(0xFFFF647C)

private val http = OkHttpClient.Builder()
    .callTimeout(15, TimeUnit.SECONDS)
    .build()

private fun number(v: Double?) =
    v?.takeIf { it.isFinite() }?.let {
        DecimalFormat("#,##0.########").format(it)
    } ?: "—"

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

private fun ema(values: List<Double>, period: Int): List<Double> {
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
        if (d > 0) gain += d else loss -= d
    }

    var ag = gain / 14
    var al = loss / 14

    for (i in 15 until values.size) {
        val d = values[i] - values[i - 1]
        ag = (ag * 13 + d.coerceAtLeast(0.0)) / 14
        al = (al * 13 + (-d).coerceAtLeast(0.0)) / 14
    }

    if (al == 0.0) return 100.0
    return 100 - 100 / (1 + ag / al)
}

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

private suspend fun analyze(symbol: String, tf: String): Report {
    val base = "https://api.binance.com/api/v3"
    val q = json("$base/ticker/24hr?symbol=$symbol")
    val raw = array("$base/klines?symbol=$symbol&interval=$tf&limit=250")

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

    if (close.size < 30) error("No hay suficientes velas")

    val e12 = ema(close, 12)
    val e26 = ema(close, 26)

    val macdSeries = if (e12.isNotEmpty() && e26.isNotEmpty()) {
        val offset = e12.size - e26.size
        e26.indices.map { e12[it + offset] - e26[it] }
    } else emptyList()

    val signalSeries = ema(macdSeries, 9)
    val macd = macdSeries.lastOrNull()
    val signal = signalSeries.lastOrNull()
    val e20 = ema(close, 20).lastOrNull()
    val e50 = ema(close, 50).lastOrNull()
    val e200 = ema(close, 200).lastOrNull()
    val sma = close.takeLast(20).average()

    val avgVol = volumes.dropLast(1).takeLast(20).average()
    val relVol = if (avgVol > 0) volumes.last() / avgVol else null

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
        mark = f.optString("markPrice").toDoubleOrNull()
    } catch (_: Exception) {}

    try {
        val o = json(
            "https://fapi.binance.com/fapi/v1/openInterest?symbol=$symbol"
        )
        oi = o.optString("openInterest").toDoubleOrNull()
    } catch (_: Exception) {}

    try {
        val a = array(
            "https://fapi.binance.com/futures/data/globalLongShortAccountRatio" +
                "?symbol=$symbol&period=1h&limit=1"
        )
        ratio = a.optJSONObject(0)
            ?.optString("longShortRatio")?.toDoubleOrNull()
    } catch (_: Exception) {}

    var score = 0
    val price = close.last()

    if (e20 != null && price > e20) score++
    if (e50 != null && price > e50) score++
    if (e200 != null && price > e200) score++
    if (macd != null && signal != null && macd > signal) score++
    if (rsi(close)?.let { it > 50 && it < 70 } == true) score++
    if (relVol != null && relVol > 1.2) score++

    val bull = (25 + score * 7).coerceAtMost(67)
    val bear = (25 + (6 - score) * 7).coerceAtMost(67)
    val side = 100 - bull - bear

    return Report(
        q.getString("lastPrice").toDouble(),
        q.getString("priceChangePercent").toDouble(),
        q.getString("highPrice").toDouble(),
        q.getString("lowPrice").toDouble(),
        q.getString("quoteVolume").toDouble(),
        rsi(close), macd, signal, e20, e50, e200, sma, relVol,
        lows.takeLast(50).minOrNull() ?: price,
        highs.takeLast(50).maxOrNull() ?: price,
        funding, oi, ratio, mark,
        bull, side, bear,
        when {
            score >= 4 -> "ALCISTA"
            score <= 2 -> "BAJISTA"
            else -> "LATERAL / MIXTA"
        }
    )
}

// Calcula una puntuación direccional con velas cerradas.
private suspend fun timeframeScore(
    symbol: String,
    timeframe: String
): Int = withContext(Dispatchers.IO) {
    val raw = array(
        "https://api.binance.com/api/v3/klines" +
            "?symbol=$symbol&interval=$timeframe&limit=220"
    )

    val closes = mutableListOf<Double>()
    val highs = mutableListOf<Double>()
    val lows = mutableListOf<Double>()

    // Se descarta la última vela porque puede estar formándose.
    for (i in 0 until raw.length() - 1) {
        val c = raw.getJSONArray(i)
        closes.add(c.getString(4).toDouble())
        highs.add(c.getString(2).toDouble())
        lows.add(c.getString(3).toDouble())
    }

    if (closes.size < 60) error("Velas insuficientes en $timeframe")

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

// ATR de 14 períodos calculado sobre velas cerradas de 15 minutos.
private suspend fun calculateAtr15(symbol: String): Double =
    withContext(Dispatchers.IO) {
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

        if (closes.size < 16) error("No hay datos suficientes para ATR")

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


private suspend fun analyzeDirection(
    symbol: String,
    currentPrice: Double
): DirectionReport {
    val s15 = timeframeScore(symbol, "15m")
    val s1h = timeframeScore(symbol, "1h")
    val s4h = timeframeScore(symbol, "4h")

    val atr = calculateAtr15(symbol)

    val direction = when {
        s15 >= 2 && s1h >= 2 && s4h >= 0 -> "LONG"
        s15 <= -2 && s1h <= -2 && s4h <= 0 -> "SHORT"
        else -> "ESPERAR"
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


class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { RadarApp() }
    }
}

@Composable
fun RadarApp() {
    var coin by remember { mutableStateOf("BTCUSDT") }
    var tf by remember { mutableStateOf("1h") }
    var data by remember { mutableStateOf<Report?>(null) }
    var direction by remember { mutableStateOf<DirectionReport?>(null) }
    var status by remember { mutableStateOf("Conectando con Binance…") }
    var loading by remember { mutableStateOf(false) }
    var refresh by remember { mutableIntStateOf(0) }

    LaunchedEffect(coin, tf, refresh) {
        loading = true
        status = "Calculando indicadores y motor direccional…"

        try {
            val report = analyze(coin, tf)
            data = report

            direction = analyzeDirection(coin, report.price)
            status = "Análisis actualizado desde Binance"
        } catch (e: Exception) {
            direction = null
            status = "Error: ${e.message}"
        }

        loading = false
    }

    MaterialTheme(
        colorScheme = darkColorScheme(
            background = bg,
            surface = panel,
            primary = cyan
        )
    ) {
        Column(
            Modifier.fillMaxSize()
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

            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("BTCUSDT", "WLDUSDT", "DEXEUSDT").forEach {
                    FilterChip(
                        selected = coin == it,
                        onClick = { coin = it },
                        label = { Text(it.removeSuffix("USDT")) }
                    )
                }
            }

            Text("TEMPORALIDAD DEL ANÁLISIS", color = muted)

            Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                listOf("1m", "15m", "1h", "4h", "1d").forEach {
                    FilterChip(
                        selected = tf == it,
                        onClick = { tf = it },
                        label = { Text(it) }
                    )
                }
            }

            Spacer(Modifier.height(12.dp))

            data?.let { r ->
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
                        Text("Máximo 24h: ${number(r.high)}", color = muted)
                        Text("Mínimo 24h: ${number(r.low)}", color = muted)
                        Text("Volumen USDT: ${number(r.volume)}", color = muted)
                    }
                }

                Spacer(Modifier.height(12.dp))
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
                            Text(d.reason, color = Color.White)

                            Spacer(Modifier.height(10.dp))
                            MetricLine("Puntuación 15m", "${d.score15} / 4")
                            MetricLine("Puntuación 1h", "${d.score1h} / 4")
                            MetricLine("Puntuación 4h", "${d.score4h} / 4")

                            HorizontalDivider(color = Color(0xFF29364A))
                            Spacer(Modifier.height(8.dp))

                            if (d.direction != "ESPERAR") {
                                Text("PLAN DE OPERACIÓN ORIENTATIVO", color = cyan)
                                MetricLine("Entrada", number(d.entry))
                                MetricLine("Stop loss", number(d.stop))
                                MetricLine("Objetivo", number(d.target))
                                MetricLine("ATR 15m", number(d.atr))
                                Text(
                                    "Relación riesgo/beneficio prevista: 2:1",
                                    color = green,
                                    fontSize = 11.sp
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
                    r.relVol?.let { "${number(it)}x" } ?: "—"
                )

                Section("SOPORTES Y RESISTENCIAS")
                MetricLine("Soporte · últimas 50 velas", number(r.support))
                MetricLine("Resistencia · últimas 50 velas", number(r.resistance))

                Section("FUTUROS BINANCE")
                MetricLine(
                    "Funding",
                    r.funding?.let { "${number(it)}%" } ?: "No disponible"
                )
                MetricLine("Open Interest", number(r.oi))
                MetricLine("Ratio Long/Short", number(r.ratio))
                MetricLine("Mark Price", number(r.mark))

                Section("ESCENARIOS ORIENTATIVOS")
                Text(
                    "Estimaciones heurísticas; no son probabilidades estadísticas.",
                    color = muted,
                    fontSize = 10.sp
                )
                MetricLine("Alcista", "${r.bull}%")
                MetricLine("Lateral", "${r.side}%")
                MetricLine("Bajista", "${r.bear}%")
            } ?: Text("Esperando datos…", color = Color.White)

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

            Text(status, color = muted, fontSize = 11.sp)

            Spacer(Modifier.height(12.dp))
            Text(
                "Fuente: Binance. Solo lectura. No ejecuta operaciones. " +
                    "Motor direccional experimental. " +
                    "CoinGlass, mapa de liquidaciones y alertas aún no integrados.",
                color = muted,
                fontSize = 10.sp
            )
        }
    }
}

@Composable
private fun Section(title: String) {
    Spacer(Modifier.height(14.dp))
    Text(title, color = cyan, fontWeight = FontWeight.Bold)
    HorizontalDivider(color = Color(0xFF29364A))
}

@Composable
private fun MetricLine(label: String, value: String) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 5.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, color = muted, fontSize = 12.sp)
        Text(
            value,
            color = Color.White,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold
        )
    }
}
