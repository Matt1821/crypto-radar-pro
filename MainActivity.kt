
package com.cryptoradarpro.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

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

    val context = androidx.compose.ui.platform.LocalContext.current

    var symbol by remember { mutableStateOf("BTCUSDT") }
    var price by remember { mutableDoubleStateOf(0.0) }
    var direction by remember {
        mutableStateOf<DirectionReport?>(null)
    }

    var loading by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf("") }
    var refreshKey by remember { mutableIntStateOf(0) }
    var savedTrades by remember {
        mutableStateOf<List<SavedTrade>>(emptyList())
    }

    // Recuperar el historial existente sin borrar operaciones.

    LaunchedEffect(Unit) {
        savedTrades = withContext(Dispatchers.IO) {
            TradeManager.load(context)
        }
    }

    // Consultar Binance y ejecutar el motor ETP.

    LaunchedEffect(symbol, refreshKey) {

        loading = true
        errorMessage = ""

        try {
            val result = withContext(Dispatchers.IO) {

                val ticker = MarketData.getTicker(symbol)

                val currentPrice =
                    ticker.getString("lastPrice").toDouble()

                val candles15 =
                    MarketData.getCandles(symbol, "15m", 220)

                val candles1h =
                    MarketData.getCandles(symbol, "1h", 220)

                val candles4h =
                    MarketData.getCandles(symbol, "4h", 220)

                val report = ETPEngine.analyzeDirection(
                    candles15 = candles15,
                    candles1h = candles1h,
                    candles4h = candles4h
                )

                Pair(currentPrice, report)
            }

            price = result.first
            direction = result.second

        } catch (e: Exception) {
            errorMessage = e.message ?: "Error consultando Binance"
            direction = null
        } finally {
            loading = false
        }
    }

    Column(
        modifier = Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {

        Text(
            text = "CRYPTO RADAR PRO",
            color = Color(0xFF00D9FF),
            style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.padding(12.dp)
        )

        // Selector de criptomonedas.

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp),
            horizontalArrangement = Arrangement.SpaceEvenly
        ) {

            listOf(
                "BTCUSDT",
                "WLDUSDT",
                "DEXEUSDT"
            ).forEach { coin ->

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

        if (loading) {
            LinearProgressIndicator(
                modifier = Modifier.fillMaxWidth()
            )
        }

        if (errorMessage.isNotBlank()) {
            Text(
                text = errorMessage,
                color = Color.Red,
                modifier = Modifier.padding(8.dp)
            )
        }

        Text(
            text = "Operaciones históricas: ${savedTrades.size}",
            color = Color.Gray,
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.padding(4.dp)
        )

        Box(
            modifier = Modifier.weight(1f)
        ) {
            RadarScreen(
                symbol = symbol,
                price = price,
                direction = direction,
                onRefresh = {
                    refreshKey++
                }
            )
        }
    }
}
