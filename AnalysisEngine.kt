package com.cryptoradarpro.app
import kotlin.math.max

data class IntegralAnalysis(
 val symbol:String,val updatedAt:Long,val spot:Double,val futuresMark:Double?,val change24h:Double,val quoteVolume24h:Double,
 val rsi15m:Double?,val rsi1h:Double?,val rsi4h:Double?,val macd1h:Double?,val ema20:Double?,val ema50:Double?,val ema200:Double?,
 val atr4h:Double?,val support:Double?,val resistance:Double?,val funding:Double?,val openInterest:Double?,val openInterestChangePct:Double?,
 val globalLongShort:Double?,val topTraderLongShort:Double?,val takerBuySell:Double?,val bullPct:Int,val neutralPct:Int,val bearPct:Int,
 val bias:String,val reasons:List<String>,val unavailable:List<String>
)
object IntegralAnalysisEngine {
 fun analyze(input:String):IntegralAnalysis {
  val symbol=input.trim().uppercase()
  require(symbol.matches(Regex("[A-Z0-9]{5,25}"))){"Par inválido. Ejemplo: BTCUSDT"}
  val c15=MarketData.getCandles(symbol,"15m",220);val c1h=MarketData.getCandles(symbol,"1h",220)
  val c4h=MarketData.getCandles(symbol,"4h",220);val c1d=MarketData.getCandles(symbol,"1d",220)
  require(c15.size>=30&&c1h.size>=30&&c4h.size>=30&&c1d.size>=30){"No hay suficientes velas Spot para todas las temporalidades."}
  val ticker=MarketData.getTicker(symbol);val spot=ticker.getString("lastPrice").toDouble()
  val change=ticker.optString("priceChangePercent").toDoubleOrNull()?:0.0
  val volume=ticker.optString("quoteVolume").toDoubleOrNull()?:0.0
  val missing=mutableListOf<String>();var mark:Double?=null;var funding:Double?=null;var oi:Double?=null
  var oiChange:Double?=null;var globalLs:Double?=null;var topLs:Double?=null;var taker:Double?=null
  try {
   val premium=MarketData.getFunding(symbol);mark=premium.optString("markPrice").toDoubleOrNull()
   funding=premium.optString("lastFundingRate").toDoubleOrNull()
   oi=MarketData.getOpenInterest(symbol).optString("openInterest").toDoubleOrNull()
   val hist=MarketData.getOpenInterestHistory(symbol)
   if(hist.length()>=2){val old=hist.getJSONObject(hist.length()-2).optString("sumOpenInterest").toDoubleOrNull()
    val latest=hist.getJSONObject(hist.length()-1).optString("sumOpenInterest").toDoubleOrNull()
    if(old!=null&&latest!=null&&old>0)oiChange=(latest/old-1)*100}
   val g=MarketData.getLongShortRatio(symbol);if(g.length()>0)globalLs=g.getJSONObject(g.length()-1).optString("longShortRatio").toDoubleOrNull()
   val t=MarketData.getTopTraderRatio(symbol);if(t.length()>0)topLs=t.getJSONObject(t.length()-1).optString("longShortRatio").toDoubleOrNull()
   val tk=MarketData.getTakerRatio(symbol);if(tk.length()>0)taker=tk.getJSONObject(tk.length()-1).optString("buySellRatio").toDoubleOrNull()
  }catch(_:Exception){missing.add("Métricas Futures no disponibles para este par o endpoint.")}
  val p15=c15.map{it.close};val p1=c1h.map{it.close};val p4=c4h.map{it.close};val pd=c1d.map{it.close}
  val r15=Indicators.rsi(p15);val r1=Indicators.rsi(p1);val r4=Indicators.rsi(p4)
  val e20=Indicators.ema(p1,20);val e50=Indicators.ema(p1,50);val e200=Indicators.ema(p1,200)
  val macd=(Indicators.ema(p1,12)?:0.0)-(Indicators.ema(p1,26)?:0.0)
  val atr=Indicators.calculateAtr(c4h);val levels=Structure.findStructuralLevels(c4h,spot)
  fun score(p:List<Double>,r:Double?,f:Double?,s:Double?):Int {
   var n=if(p.last()>p[p.lastIndex-1])1 else -1
   if(f!=null&&s!=null)n+=if(f>s)2 else -2
   if(r!=null)n+=when{r>=55->1;r<=45->-1;else->0}
   return n
  }
  var total=score(p15,r15,Indicators.ema(p15,20),Indicators.ema(p15,50))+score(p1,r1,e20,e50)+
   score(p4,r4,Indicators.ema(p4,20),Indicators.ema(p4,50))+score(pd,Indicators.rsi(pd),Indicators.ema(pd,20),Indicators.ema(pd,50))
  if(funding!=null){if(funding>0.0005)total--;if(funding< -0.0005)total++}
  if(oiChange!=null&&taker!=null&&oiChange>0){if(taker>1.05)total++;if(taker<0.95)total--}
  val b0=(35+total*3).coerceIn(10,80);val s0=(35-total*3).coerceIn(10,80);val n0=max(10,100-b0-s0)
  val sum=b0+s0+n0;val bull=b0*100/sum;val bear=s0*100/sum;val neutral=100-bull-bear
  val why=mutableListOf("Análisis Spot en 15m, 1h, 4h y 1D.")
  if(e20!=null&&e50!=null)why.add(if(e20>e50)"EMA20 sobre EMA50 en 1h." else "EMA20 debajo de EMA50 en 1h.")
  if(r1!=null)why.add("RSI 1h: "+"%.1f".format(r1)+".")
  if(funding!=null)why.add("Funding: "+"%.5f".format(funding)+".")
  if(oiChange!=null)why.add("Cambio OI del período: "+"%.2f".format(oiChange)+"%.")
  val bias=when{bull>=50->"ALCISTA";bear>=50->"BAJISTA";else->"LATERAL / SIN VENTAJA CLARA"}
  return IntegralAnalysis(symbol,System.currentTimeMillis(),spot,mark,change,volume,r15,r1,r4,macd,e20,e50,e200,atr,
   levels.support,levels.resistance,funding,oi,oiChange,globalLs,topLs,taker,bull,neutral,bear,bias,why,missing)
 }
}
