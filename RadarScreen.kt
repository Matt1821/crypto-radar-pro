
package com.cryptoradarpro.app

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

private val RadarBackground = Color(0xFF080D18)
private val RadarPanel = Color(0xFF111B2B)
private val RadarCyan = Color(0xFF00D9FF)
private val RadarGreen = Color(0xFF00D084)
private val RadarRed = Color(0xFFFF5263)

@Composable
fun RadarScreen(
    symbol: String,
    price: Double,
    direction: DirectionReport?,
    onRefresh: () -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxSize(),
        color = RadarBackground
    ) {
        Column(
            modifier = Modifier
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {

            Text(
                "CRYPTO RADAR PRO",
                color = RadarCyan,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold
            )

            Text(
                symbol,
                color = Color.White,
                style = MaterialTheme.typography.titleLarge
            )

            RadarCard("PRECIO ACTUAL") {
                Text(
                    "$" + "%.6f".format(price),
                    color = Color.White,
                    style = MaterialTheme.typography.headlineMedium
                )
            }

            RadarCard("MOTOR ETP") {

                val signal = direction?.direction ?: "ANALIZANDO"

                val signalColor = when (signal) {
                    "LONG" -> RadarGreen
                    "SHORT" -> RadarRed
                    else -> RadarCyan
                }

                Text(
                    signal,
                    color = signalColor,
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold
                )

                direction?.let {
                    RadarMetric("Puntuación 15m", it.score15.toString())
                    RadarMetric("Puntuación 1h", it.score1h.toString())
                    RadarMetric("Puntuación 4h", it.score4h.toString())

                    it.entry?.let {
                        RadarMetric("Entrada", "%.6f".format(it))
                    }

                    it.stop?.let {
                        RadarMetric("Stop Loss", "%.6f".format(it))
                    }

                    it.target?.let {
                        RadarMetric("Take Profit", "%.6f".format(it))
                    }

                    it.atr?.let {
                        RadarMetric("ATR", "%.6f".format(it))
                    }

                    Text(
                        it.reason,
                        color = Color.LightGray
                    )
                }
            }

            Button(
                onClick = onRefresh,
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(
                    containerColor = RadarCyan,
                    contentColor = Color.Black
                )
            ) {
                Text("ACTUALIZAR RADAR")
            }

            Text(
                "Análisis informativo. No ejecuta operaciones.",
                color = Color.Gray,
                style = MaterialTheme.typography.bodySmall
            )
        }
    }
}

@Composable
private fun RadarCard(
    title: String,
    content: @Composable ColumnScope.() -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = RadarPanel
        )
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(9.dp)
        ) {
            Text(
                title,
                color = RadarCyan,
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
        Text(label, color = Color.LightGray)
        Text(
            value,
            color = Color.White,
            fontWeight = FontWeight.Bold
        )
    }
}
