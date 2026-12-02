
package com.cryptoradarpro.app

import android.os.Bundle
import android.os.Handler
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.clickable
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
import java.util.Locale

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

private fun formatPrice(value: Double): String {
    return String.format(Locale.US, "%.6f", value)
}

@Composable
fun RadarApp() {
    val context = LocalContext.current
    val mainHandler = remember { Handler(Looper.getMainLooper()) }

    var symbol by remember { mutableStateOf("BTCUSDT") }
    var pairSearch by remember { mutableStateOf("BTC/USDT") }
    var pairMenuExpanded by remember { mutableStateOf(false) }
    var spotPairs by remember { mutableStateOf<List<SpotPair>>(emptyList()) }
    var pairCatalogLoading by remember { mutableStateOf(true) }
    var pairCatalogError by remember { mutableStateOf("") }
    var price by remember { mutableStateOf(0.0) }
    var direction by remember { mutableStateOf<DirectionReport?>(null) }
    var loading by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf("") }
    var streamConnected by remember { mutableStateOf(false) }
    var priceError by remember { mutableStateOf("") }
    var refreshKey by remember { mutableIntStateOf(0) }
    var savedMessage by remember { mutableStateOf("") }

    var savedTrades by remember {
        mutableStateOf<List<SavedTrade>>(emptyList())
    }

    // Descargar una sola vez el catálogo Spot de Binance.
    LaunchedEffect(Unit) {
        pairCatalogLoading = true
        try {
            spotPairs = withContext(Dispatchers.IO) {
                MarketData.getSpotPairs()
            }
            pairCatalogError = ""
        } catch (e: Exception) {
            pairCatalogError = e.message ?: "No se pudo cargar Binance"
        } finally {
            pairCatalogLoading = false
        }
    }

    val matchingPairs = remember(spotPairs, pairSearch) {
        val query = pairSearch.uppercase(Locale.ROOT)
            .replace("/", "")
            .replace(" ", "")
            .trim()
        if (query.isBlank()) emptyList()
        else spotPairs.filter { pair ->
            pair.symbol.contains(query) ||
                pair.baseAsset.contains(query) ||
                pair.quoteAsset.contains(query)
        }.take(30)
    }

    // Cargar exclusivamente las operaciones guardadas por el usuario.
    LaunchedEffect(Unit) {
        try {
            savedTrades = withContext(Dispatchers.IO) {
                TradeManager.load(context)
            }
        } catch (e: Exception) {
            savedTrades = emptyList()
        }
    }

    // Precio en vivo de Binance.
    DisposableEffect(symbol) {
        streamConnected = false
        priceError = ""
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
            },
            onError = { message ->
                mainHandler.post { priceError = message }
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
                errorMessage =
                    e.message ?: "Error consultando Binance"
                direction = null
            } finally {
                loading = false
            }

            delay(30_000)
        }
    }

    // Seguimiento de las operaciones guardadas.
    // Solo controla las operaciones del símbolo seleccionado.
    LaunchedEffect(price, symbol) {
        if (price > 0.0 && savedTrades.isNotEmpty()) {
            val updated = savedTrades.map { trade ->
                if (trade.symbol == symbol) {
                    TradeManager.updateStatus(trade, price)
                } else {
                    trade
                }
            }

            if (updated != savedTrades) {
                savedTrades = updated

                withContext(Dispatchers.IO) {
                    TradeManager.save(context, updated)
                }
            }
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

            Text(
                "BUSCADOR DE PARES SPOT",
                color = cyanColor,
                fontWeight = FontWeight.Bold
            )

            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                OutlinedTextField(
                    value = pairSearch,
                    onValueChange = { pairSearch = it },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    label = { Text("Buscar moneda o par de Binance") },
                    placeholder = { Text("Ej.: WLD/BTC o DEXE/USDT") },
                    supportingText = {
                        Text("Se buscan todos los pares Spot activos, no solo USDT")
                    }
                )

                if (pairSearch.isNotBlank() && !pairCatalogLoading) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 280.dp)
                            .verticalScroll(rememberScrollState())
                    ) {
                        matchingPairs.forEach { pair ->
                            TextButton(
                                onClick = {
                                    symbol = pair.symbol
                                    pairSearch = pair.displayName
                                    direction = null
                                    savedMessage = ""
                                },
                                modifier = Modifier.fillMaxWidth(),
                                contentPadding = PaddingValues(
                                    horizontal = 12.dp,
                                    vertical = 10.dp
                                )
                            ) {
                                Column(
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        pair.displayName,
                                        color = Color.White,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        pair.symbol,
                                        color = Color.LightGray,
                                        style = MaterialTheme.typography.bodySmall
                                    )
                                }
                            }
                            Divider(color = Color.DarkGray)
                        }

                        if (matchingPairs.isEmpty()) {
                            Text(
                                "Sin resultados en Binance",
                                color = Color.Gray,
                                modifier = Modifier.padding(12.dp)
                            )
                        }
                    }
                }
            }

            if (pairCatalogLoading) {
                Text("Cargando catálogo de Binance…", color = Color.Gray)
            } else if (pairCatalogError.isNotBlank()) {
                Text(pairCatalogError, color = redColor)
            } else {
                Text(
                    "${spotPairs.size} pares Spot activos disponibles · Seleccionado: $symbol",
                    color = Color.Gray,
                    style = MaterialTheme.typography.bodySmall
                )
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
                    if (streamConnected) "● EN VIVO"
                    else "● CONECTANDO",
                    color = if (streamConnected) greenColor else redColor,
                    fontWeight = FontWeight.Bold
                )
            }

            if (loading) {
                LinearProgressIndicator(
                    modifier = Modifier.fillMaxWidth()
                )
            }

            if (priceError.isNotBlank()) {
                Text(priceError, color = redColor, style = MaterialTheme.typography.bodySmall)
            }

            if (errorMessage.isNotBlank()) {
                Text(
                    errorMessage,
                    color = redColor
                )
            }

            RadarPanel(title = "PRECIO ACTUAL") {
                Text(
                    if (price > 0.0) "$" + formatPrice(price)
                    else "Esperando precio...",
                    color = Color.White,
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold
                )
            }

            // MOTOR ETP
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

                    if (report.atr != null) {
                        RadarMetric(
                            "ATR",
                            formatPrice(report.atr)
                        )
                    }

                    Text(
                        text = report.reason,
                        color = Color.LightGray
                    )
                }
            }

            // NUEVO BLOQUE: ORDEN RECOMENDADA
            RadarPanel(title = "ORDEN RECOMENDADA") {
                val report = direction

                if (
                    report != null &&
                    (report.direction == "LONG" ||
                     report.direction == "SHORT") &&
                    report.entry != null &&
                    report.stop != null &&
                    report.target != null
                ) {
                    val isLong = report.direction == "LONG"

                    Text(
                        if (isLong) "COMPRA · LONG" else "VENTA · SHORT",
                        color = if (isLong) greenColor else redColor,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )

                    RadarMetric(
                        "Activo",
                        symbol
                    )

                    RadarMetric(
                        "Entrada",
                        formatPrice(report.entry)
                    )

                    RadarMetric(
                        "Stop Loss",
                        formatPrice(report.stop)
                    )

                    RadarMetric(
                        "Take Profit",
                        formatPrice(report.target)
                    )

                    Text(
                        "La señal está confirmada por el motor ETP. Revisá los niveles antes de guardar.",
                        color = Color.LightGray
                    )

                    Button(
                        onClick = {
                            val newTrade =
                                TradeManager.create(symbol, report)

                            if (newTrade != null) {
                                val updated =
                                    (savedTrades + newTrade)

                                savedTrades = updated

                                TradeManager.save(
                                    context,
                                    updated
                                )

                                savedMessage =
                                    "Orden ${report.direction} guardada correctamente"
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = greenColor,
                            contentColor = Color.Black
                        )
                    ) {
                        Text(
                            "GUARDAR ORDEN",
                            fontWeight = FontWeight.Bold
                        )
                    }
                } else {
                    Text(
                        "SIN ORDEN CONFIRMADA",
                        color = cyanColor,
                        fontWeight = FontWeight.Bold
                    )

                    Text(
                        report?.reason
                            ?: "Esperando el próximo análisis del mercado.",
                        color = Color.LightGray
                    )

                    Text(
                        "Cuando el ETP confirme LONG o SHORT aparecerán aquí la entrada, el Stop Loss y el Take Profit.",
                        color = Color.Gray
                    )
                }

                if (savedMessage.isNotBlank()) {
                    Text(
                        savedMessage,
                        color = greenColor,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            // HISTORIAL DE OPERACIONES
            RadarPanel(title = "OPERACIONES GUARDADAS") {
                Text(
                    "Total guardadas: ${savedTrades.size}",
                    color = Color.White
                )

                val openCount =
                    savedTrades.count { it.status == "ABIERTA" }

                val closedCount =
                    savedTrades.count { it.status != "ABIERTA" }

                RadarMetric("Abiertas", openCount.toString())
                RadarMetric("Cerradas", closedCount.toString())

                savedTrades.take(20).forEach { trade ->
                    Divider(color = Color.DarkGray)

                    Text(
                        "${trade.symbol} · ${trade.direction}",
                        color = if (trade.direction == "LONG")
                            greenColor else redColor,
                        fontWeight = FontWeight.Bold
                    )

                    RadarMetric(
                        "Entrada",
                        formatPrice(trade.entry)
                    )

                    RadarMetric(
                        "Stop Loss",
                        formatPrice(trade.stop)
                    )

                    RadarMetric(
                        "Take Profit",
                        formatPrice(trade.target)
                    )

                    val statusColor =
                        if (trade.status == "ABIERTA")
                            cyanColor else
                            if (trade.status == "TP")
                                greenColor else redColor

                    Text(
                        "Estado: ${trade.status}",
                        color = statusColor,
                        fontWeight = FontWeight.Bold
                    )

                    if (trade.resultPrice != null) {
                        val pnl = if (trade.direction == "LONG") {
                            (trade.resultPrice - trade.entry) /
                                trade.entry * 100.0
                        } else {
                            (trade.entry - trade.resultPrice) /
                                trade.entry * 100.0
                        }

                        RadarMetric(
                            "Resultado",
                            String.format(
                                Locale.US,
                                "%.2f%%",
                                pnl
                            )
                        )
                    }
                }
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
                "Las órdenes son simuladas para seguimiento. No se ejecutan operaciones reales.",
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

