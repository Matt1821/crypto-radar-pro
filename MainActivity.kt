
package com.cryptoradarpro.app

import android.os.Bundle
import android.os.Handler
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

private val backgroundColor = Color(0xFF080D18)
private val panelColor = Color(0xFF111B2B)
private val cyanColor = Color(0xFF00D9FF)
private val greenColor = Color(0xFF00D084)
private val redColor = Color(0xFFFF5263)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme {
                RadarApp()
            }
        }
    }
}

@Composable
fun RadarApp() {
    val context = LocalContext.current
    val mainHandler = remember { Handler(Looper.getMainLooper()) }

    var symbol by remember { mutableStateOf("BTCUSDT") }
    var price by remember { mutableStateOf(0.0) }
    var direction by remember { mutableStateOf<DirectionReport?>(null) }
    var loading by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf("") }
    var streamConnected by remember { mutableStateOf(false) }
    var refreshKey by remember { mutableIntStateOf(0) }

    var savedTrades by remember {
        mutableStateOf<List<SavedTrade>>(emptyList())
    }

    LaunchedEffect(Unit) {
        try {
            savedTrades = withContext(Dispatchers.IO) {
                TradeManager.load(context)
            }
        } catch (e: Exception) {
            savedTrades = emptyList()
        }
    }

    // Precio en vivo desde Binance.
    DisposableEffect(symbol) {
        streamConnected = false
        price = 0.0

        MarketData.connectPriceStream(
            symbol = symbol,
            onPrice = { newPrice ->
                mainHandler.post {
                    price = newPrice
                }
            },
            onStatus = { connected ->
                mainHandler.post {
                    streamConnected = connected
                }
            }
        )

        onDispose {
            MarketData.disconnectPriceStream()
        }
    }

    // Análisis ETP cada 30 segundos.
    LaunchedEffect(symbol, refreshKey) {
        while (true) {
            loading = true
            errorMessage = ""

            try {
                val report = withContext(Dispatchers.IO) {
                    val candles15 =
                        MarketData.getCandles(symbol, "15m", 220)

                    val candles1h =
                        MarketData.getCandles(symbol, "1h", 220)

                    val candles4h =
                        MarketData.getCandles(symbol, "4h", 220)

                    ETPEngine.analyzeDirection(
                        candles15 = candles15,
                        candles1h = candles1h,
                        candles4h = candles4h
                    )
                }

                direction = report
            } catch (e: Exception) {
                errorMessage = e.message ?: "Error consultando Binance"
                direction = null
            } finally {
                loading = false
            }

            delay(30_000)
        }
    }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = backgroundColor
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text(
                "CRYPTO RADAR PRO",
                color = cyanColor,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold
            )

            Text(
                "RADAR DE MERCADO",
                color = Color.LightGray
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                listOf("BTCUSDT", "WLDUSDT", "DEXEUSDT").forEach { coin ->
                    FilterChip(
                        selected = symbol == coin,
                        onClick = {
                            if (symbol != coin) {
                                symbol = coin
                            }
                        },
                        label = {
                            Text(coin.removeSuffix("USDT"))
                        }
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    "PRECIO BINANCE",
                    color = Color.LightGray
                )

                Text(
                    if (streamConnected) "● EN VIVO" else "● CONECTANDO",
                    color = if (streamConnected) greenColor else redColor,
                    fontWeight = FontWeight.Bold
                )
            }

            if (loading) {
                LinearProgressIndicator(
                    modifier = Modifier.fillMaxWidth()
                )
            }

            if (errorMessage.isNotBlank()) {
                Text(
                    errorMessage,
                    color = redColor
                )
            }

            RadarPanel(title = "PRECIO ACTUAL") {
                Text(
                    if (price > 0.0) "$" + "%.6f".format(price)
                    else "Esperando precio...",
                    color = Color.White,
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold
                )
            }

            RadarPanel(title = "MOTOR ETP") {
                val report = direction
                val signal = report?.direction ?: "ANALIZANDO"

                val signalColor = when (signal) {
                    "LONG" -> greenColor
                    "SHORT" -> redColor
                    else -> cyanColor
                }

                Text(
                    signal,
                    color = signalColor,
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold
                )

                if (report != null) {
                    RadarMetric(
                        "Puntuación 15m",
                        report.score15.toString()
                    )

                    RadarMetric(
                        "Puntuación 1h",
                        report.score1h.toString()
                    )

                    RadarMetric(
                        "Puntuación 4h",
                        report.score4h.toString()
                    )

                    if (report.entry != null) {
                        RadarMetric(
                            "Entrada",
                            "%.6f".format(report.entry)
                        )
                    }

                    if (report.stop != null) {
                        RadarMetric(
                            "Stop Loss",
                            "%.6f".format(report.stop)
                        )
                    }

                    if (report.target != null) {
                        RadarMetric(
                            "Take Profit",
                            "%.6f".format(report.target)
                        )
                    }

                    if (report.atr != null) {
                        RadarMetric(
                            "ATR",
                            "%.6f".format(report.atr)
                        )
                    }

                    Text(
                        text = report.reason,
                        color = Color.LightGray
                    )
                }
            }

            RadarPanel(title = "OPERACIONES GUARDADAS") {
                Text(
                    "Operaciones guardadas: ${savedTrades.size}",
                    color = Color.White
                )
            }

            Button(
                onClick = {
                    refreshKey++
                },
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(
                    containerColor = cyanColor,
                    contentColor = Color.Black
                )
            ) {
                Text("ACTUALIZAR RADAR")
            }

            Text(
                "Precio en vivo · Análisis ETP cada 30 segundos",
                color = Color.Gray,
                style = MaterialTheme.typography.bodySmall
            )

            Text(
                "Análisis informativo. No ejecuta operaciones.",
                color = Color.Gray,
                style = MaterialTheme.typography.bodySmall
            )
        }
    }
}

@Composable
private fun RadarPanel(
    title: String,
    content: @Composable ColumnScope.() -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = panelColor
        )
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                title,
                color = cyanColor,
                fontWeight = FontWeight.Bold
            )

            content()
        }
    }
}

@Composable
private fun RadarMetric(
    label: String,
    value: String
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            label,
            color = Color.LightGray
        )

        Text(
            value,
            color = Color.White,
            fontWeight = FontWeight.Bold
        )
    }
}
