package top.monitorglobal.tv;

import static org.junit.Assert.*;
import org.junit.Test;

/** Tarjas vivas: gramatica FULL/SOFT/OFF, contagem ate o valor real,
 *  stagger (critico sem), grafico so com serie real. Matematica pura. */
public class TarjaVivaTest {
 private static final TvEffectsController.EffectsMode FULL=
  TvEffectsController.EffectsMode.FULL;
 private static final TvEffectsController.EffectsMode SOFT=
  TvEffectsController.EffectsMode.SOFT;
 private static final TvEffectsController.EffectsMode OFF=
  TvEffectsController.EffectsMode.OFF;

 @Test public void fullLoopsSoftOnceOffRests(){
  assertTrue(TarjaViva.loopPhase(100,0,2000,FULL)>=0);
  assertTrue(TarjaViva.loopPhase(100+5*2000,0,2000,FULL)>=0);
  assertTrue(TarjaViva.loopPhase(100,0,2000,SOFT)>=0);
  assertEquals(-1f,TarjaViva.loopPhase(2100,0,2000,SOFT),0f);
  assertEquals(-1f,TarjaViva.loopPhase(100,0,2000,OFF),0f);
  // Nada se move antes de assentar (critico nasce legivel).
  assertEquals(-1f,TarjaViva.loopPhase(100,900,2000,FULL),0f);
 }

 @Test public void shineTravelsAndExtremeIsFaster(){
  float early=TarjaViva.shineCenter(200,11,812,FULL,false);
  float late=TarjaViva.shineCenter(3000,11,812,FULL,false);
  assertTrue(late>early);
  // Extremo completa a travessia antes do severo/normal.
  float extreme=TarjaViva.shineCenter(1500,11,812,FULL,true);
  float severe=TarjaViva.shineCenter(1500,11,812,FULL,false);
  assertTrue(extreme>severe);
  // SOFT: uma passagem e repousa; OFF: nunca.
  assertFalse(Float.isNaN(TarjaViva.shineCenter(400,11,812,SOFT,false)));
  assertTrue(Float.isNaN(TarjaViva.shineCenter(4000,11,812,SOFT,false)));
  assertTrue(Float.isNaN(TarjaViva.shineCenter(400,11,812,OFF,false)));
  assertTrue(TarjaViva.SHINE_CYCLE_MS>=1200);
  assertTrue(TarjaViva.SHINE_EXTREME_CYCLE_MS>=1200);
 }

 @Test public void countUpStopsExactlyOnRealValue(){
  assertEquals(0.0,TarjaViva.countUp(31,0,0,FULL),0.0);
  double mid=TarjaViva.countUp(31,450,0,FULL);
  assertTrue(mid>0&&mid<31);
  assertEquals(31.0,TarjaViva.countUp(31,TarjaViva.COUNT_MS,0,FULL),0.0);
  assertEquals(31.0,TarjaViva.countUp(31,60000,0,SOFT),0.0);
  assertEquals(31.0,TarjaViva.countUp(31,0,0,OFF),0.0);
  // Negativo conta em direcao ao real, sem passar dele.
  double neg=TarjaViva.countUp(-1.53,450,0,FULL);
  assertTrue(neg<0&&neg>-1.53);
  assertEquals(-1.53,TarjaViva.countUp(-1.53,5000,0,FULL),0.0);
 }

 @Test public void countTextPreservesRealFormatting(){
  // Pronto ou OFF: texto real exato, intocado.
  assertEquals("31°C",TarjaViva.countText("31°C",5000,0,FULL));
  assertEquals("31°C",TarjaViva.countText("31°C",100,0,OFF));
  assertEquals("US$ 87,34",TarjaViva.countText("US$ 87,34",5000,0,FULL));
  assertEquals("INDISPONÍVEL",
   TarjaViva.countText("INDISPONÍVEL",100,0,FULL));
  // Contando: prefixo/sufixo/casas preservados, sinal explicito fica.
  String temp=TarjaViva.countText("31°C",450,0,FULL);
  assertTrue(temp.endsWith("°C")&&!temp.equals("31°C"));
  String pct=TarjaViva.countText("▲ +3,24%",450,0,FULL);
  assertTrue(pct.startsWith("▲ +")&&pct.endsWith("%"));
  String fx=TarjaViva.countText("R$ 5,6733",450,0,FULL);
  assertTrue(fx.matches("R\\$ [0-9],[0-9]{4}"));
  String dur=TarjaViva.countText("~35 min",450,0,FULL);
  assertTrue(dur.startsWith("~")&&dur.endsWith(" min"));
  String mag=TarjaViva.countText("M5,6",5000,0,FULL);
  assertEquals("M5,6",mag);
 }

 @Test public void staggerNeverHidesCritical(){
  assertEquals(1f,TarjaViva.letterProgress(0,0,FULL,true),0f);
  assertEquals(1f,TarjaViva.letterProgress(10,0,FULL,true),0f);
  assertEquals(1f,TarjaViva.letterProgress(10,0,OFF,false),0f);
  assertTrue(TarjaViva.letterProgress(0,200,FULL,false)>0);
  assertTrue(TarjaViva.letterProgress(10,200,FULL,false)
   <TarjaViva.letterProgress(0,200,FULL,false));
  assertEquals(1f,TarjaViva.letterProgress(20,
   TarjaViva.staggerDoneMs(21),FULL,false),0f);
 }

 @Test public void chartOnlyWithRealSeries(){
  assertEquals(0,TarjaViva.chartPoints(null,0,0,100,50).length);
  assertEquals(0,TarjaViva.chartPoints(new double[]{5.7},0,0,100,50).length);
  assertEquals(0,TarjaViva.chartPoints(
   new double[]{Double.NaN,Double.NaN},0,0,100,50).length);
  float[] points=TarjaViva.chartPoints(
   new double[]{5.76,5.70,5.6733},0,0,100,50);
  assertEquals(6,points.length);
  assertEquals(0f,points[0],0f);
  assertEquals(100f,points[4],0f);
  // Serie caindo: ultimo ponto mais baixo na tela (y maior).
  assertTrue(points[5]>points[1]);
  // Serie plana: linha no meio, sem inventar variacao.
  float[] flat=TarjaViva.chartPoints(new double[]{5.7,5.7,5.7},0,0,100,50);
  assertEquals(25f,flat[1],0f);
  assertEquals(25f,flat[5],0f);
  assertEquals(1f,TarjaViva.chartProgress(0,0,OFF),0f);
  assertTrue(TarjaViva.chartProgress(100,0,FULL)<1f);
  assertEquals(1f,TarjaViva.chartProgress(5000,0,FULL),0f);
 }

 @Test public void liveDotAndClockAndPillFollowRealSign(){
  assertTrue(TarjaViva.liveLabel("AO VIVO"));
  assertFalse(TarjaViva.liveLabel("REPLAY"));
  assertFalse(TarjaViva.liveLabel("TESTE FICTÍCIO"));
  assertTrue(TarjaViva.livePulse(500,FULL)>0);
  assertEquals(0f,TarjaViva.livePulse(500,OFF),0f);
  assertEquals(0f,TarjaViva.livePulse(5000,SOFT),0f);
  assertEquals(1f,TarjaViva.colonAlpha(500,OFF),0f);
  float colon=TarjaViva.colonAlpha(500,FULL);
  assertTrue(colon>=.35f&&colon<=1f);
  assertEquals(.5f,TarjaViva.secondsFraction(30000),.001f);
  assertTrue(TarjaViva.pillBob(700,FULL,1)>0);
  assertTrue(TarjaViva.pillBob(700,FULL,-1)<0);
  assertEquals(0f,TarjaViva.pillBob(700,FULL,0),0f);
  assertEquals(0f,TarjaViva.pillBob(700,OFF,1),0f);
 }

 @Test public void marketDataCleansSeriesHonestly(){
  ArgosTarja.MarketData data=new ArgosTarja.MarketData(
   "R$ 5,6733","-1,53%",new double[]{5.76,5.70,5.6733},
   "US$ 87,34","+3,24%",new double[]{84.6,87.34},123L,"Yahoo Finance");
  assertEquals(3,data.dollarSeries.length);
  assertEquals(2,data.brentSeries.length);
  assertEquals(1,data.brentDirection());
  ArgosTarja.MarketData empty=new ArgosTarja.MarketData(
   "","",null,"","",new double[]{87.34},0,"");
  assertEquals(0,empty.dollarSeries.length);
  assertEquals(0,empty.brentSeries.length);
  assertEquals(0,empty.brentDirection());
 }

 @Test public void shineEnvelopeHasNoPopAndOpeningGeometryMatchesBody(){
  // Envelope senoidal: zero nas pontas do ciclo, pico no meio --
  // o brilho nao nasce aceso nem some de repente (entrada extremo
  // lascada, 2026-12-17), em nenhum dos dois ciclos.
  assertEquals(0f,TarjaViva.shineAlpha(0,FULL,true,0),.001f);
  assertEquals(0f,TarjaViva.shineAlpha(
   TarjaViva.SHINE_EXTREME_CYCLE_MS-1,FULL,true,0),.01f);
  assertTrue(TarjaViva.shineAlpha(
   TarjaViva.SHINE_EXTREME_CYCLE_MS/2,FULL,true,0)>.95f);
  assertEquals(0f,TarjaViva.shineAlpha(0,FULL,false,0),.001f);
  assertTrue(TarjaViva.shineAlpha(
   TarjaViva.SHINE_CYCLE_MS/2,FULL,false,0)>.95f);
  assertEquals(0f,TarjaViva.shineAlpha(1500,OFF,true,0),0f);
  // Centro nasce fora da faixa visivel e pousa fora dela.
  assertTrue(TarjaViva.shineCenter(0,11,812,FULL,true)<11);
  assertTrue(TarjaViva.shineCenter(
   TarjaViva.SHINE_EXTREME_CYCLE_MS-1,11,812,FULL,true)>812);
  // Abertura: brilho segurado ate o titulo assentar (1060ms) e
  // fade-in depois, sem competir com sweep/titulo.
  assertEquals(0f,TarjaViva.shineAlpha(700,FULL,true,
   TarjaViva.OPENING_SHINE_SETTLE_MS),0f);
  assertEquals(0f,TarjaViva.shineAlpha(1060,FULL,true,
   TarjaViva.OPENING_SHINE_SETTLE_MS),.001f);
  assertTrue(TarjaViva.shineAlpha(1500,FULL,true,
   TarjaViva.OPENING_SHINE_SETTLE_MS)>0);
  // Geometria unica abertura=corpo: sem fatia na barra vermelha
  // (barra civil termina em y=90) nem salto na costura.
  assertEquals(11f,TarjaViva.ACCENT_LEFT,0f);
  assertEquals(812f,TarjaViva.ACCENT_RIGHT,0f);
  assertEquals(92.0f,TarjaViva.ACCENT_Y,0f);
  assertTrue(TarjaViva.ACCENT_Y>90f);
  // Acento + espessura nunca invade o rodape (y=94), nem no
  // extremo; a validade da Defesa Civil usa esta mesma caixa.
  assertTrue(TarjaViva.ACCENT_Y
   +TarjaViva.accentThickness(true)<94f);
  assertTrue(TarjaViva.ACCENT_Y
   +TarjaViva.accentThickness(false)<94f);
  assertTrue(TarjaViva.accentThickness(true)
   >TarjaViva.accentThickness(false));
 }
}
