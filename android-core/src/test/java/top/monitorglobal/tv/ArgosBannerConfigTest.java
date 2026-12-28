package top.monitorglobal.tv;

import static org.junit.Assert.*;
import org.junit.Test;

/** Host-injected strip configuration: defaults mirror the Argos TV defaults
 * and nothing is read from host preferences inside the core. */
public class ArgosBannerConfigTest {
 @Test public void defaultsAreStripOnlyFullEffectsOriginalAccent(){
  ArgosBannerConfig config=ArgosBannerConfig.defaults();
  assertEquals(ArgosBannerConfig.EffectsMode.FULL,config.effectsMode());
  assertEquals(0xff38bdf8,config.accentColor());
  assertFalse(config.mapBelow());
  assertEquals(0,config.mapSpace());
  assertNull(config.mapHostFactory());
  assertEquals(925f,config.mapRightEdge(),0f);
  assertEquals(0f,config.mapLeftEdge(),0f);
  assertEquals("",config.footerTickerDetails());
  assertEquals(925f,config.stripRightEdge(),0f);
  assertEquals(ArgosBannerConfig.DEFAULT_STRIP_RIGHT_EDGE,config.stripRightEdge(),0f);
  assertEquals(ArgosBannerConfig.DEFAULT_MAP_RIGHT_EDGE,config.mapRightEdge(),0f);
  assertTrue(config.globalM6IntroEnabled());
  assertFalse(config.cinemaModeEnabled());
  assertFalse(config.brazilAlert());
  assertNull(config.frameListener());
  assertFalse(config.forecastSideColumn());
 }
 @Test public void builderCarriesEveryHostDecision(){
  ArgosBannerConfig.MapHostFactory factory=(context,invalidate)->null;
  ArgosBannerConfig config=new ArgosBannerConfig.Builder()
   .effectsMode(ArgosBannerConfig.EffectsMode.SOFT)
   .accentColor(0xff112233).mapBelow(true).mapSpace(180)
   .mapHostFactory(factory).globalM6IntroEnabled(false)
   .cinemaModeEnabled(true).brazilAlert(true).build();
  assertEquals(ArgosBannerConfig.EffectsMode.SOFT,config.effectsMode());
  assertEquals(0xff112233,config.accentColor());
  assertTrue(config.mapBelow());
  assertEquals(180,config.mapSpace());
  assertSame(factory,config.mapHostFactory());
  assertFalse(config.globalM6IntroEnabled());
  assertTrue(config.cinemaModeEnabled());
  assertTrue(config.brazilAlert());
 }
 @Test public void defaultMapHostFactorySuppliesOfficialMap(){
  // Fase 3: a fabrica padrao existe sem instanciar o mapa (so cria no host).
  assertNotNull(ArgosBannerConfig.defaultMapHostFactory());
 }
 @Test public void mapRightEdgeCarriesColumnAnchorAndSanitizesAbsence(){
  assertEquals(211f,new ArgosBannerConfig.Builder().mapRightEdge(211f).build().mapRightEdge(),0f);
  // Ausencia/invalido volta para a ancora do overlay, nunca zero.
  assertEquals(925f,new ArgosBannerConfig.Builder().mapRightEdge(0f).build().mapRightEdge(),0f);
  assertEquals(925f,new ArgosBannerConfig.Builder().mapRightEdge(-40f).build().mapRightEdge(),0f);
  assertEquals(925f,new ArgosBannerConfig.Builder().mapRightEdge(Float.NaN).build().mapRightEdge(),0f);
  assertEquals(925f-160f,BannerMapPlacement.leftEdge(925f,160f),0f);
  assertEquals(211f-160f,BannerMapPlacement.leftEdge(211f,160f),0f);
 }
 @Test public void stripRightEdgeStretchesToColumnAndClamps(){
  // Foto 2026-12-19: coluna/inset terminam em 948, tarja em 925 --
  // o host passa a mesma borda e o bloco direito translada +23.
  ArgosBannerConfig config=new ArgosBannerConfig.Builder()
   .stripRightEdge(948f).build();
  assertEquals(948f,config.stripRightEdge(),0f);
  StripGeometry g=config.stripGeometry();
  assertEquals(948f,g.right,0f);
  assertEquals(23f,g.dx,0f);
  assertEquals(827f,g.rightTabLeft,0f);
  assertEquals(813f,g.brandPlateLeft,0f);
  assertEquals(852f,g.contentRight,0f);
  assertEquals(850f,g.brandDividerX,0f);
  assertEquals(853f,g.logoX,0f);
  assertEquals(901f,g.logoCenterX,0f);
  assertEquals(835f,g.accentRight,0f);
  // toBuilder preserva a borda derivada.
  assertEquals(948f,config.toBuilder().build().stripRightEdge(),0f);
  // Default = geometria historica exata (Argos TV inalterado).
  StripGeometry d=ArgosBannerConfig.defaults().stripGeometry();
  assertEquals(925f,d.right,0f);assertEquals(0f,d.dx,0f);
  assertEquals(804f,d.rightTabLeft,0f);
  assertEquals(790f,d.brandPlateLeft,0f);
  assertEquals(829f,d.contentRight,0f);
  assertEquals(830f,d.logoX,0f);
  assertEquals(878f,d.logoCenterX,0f);
  // Clamp [925,960]; ausencia/invalido volta ao default.
  assertEquals(925f,new ArgosBannerConfig.Builder().stripRightEdge(900f).build().stripRightEdge(),0f);
  assertEquals(960f,new ArgosBannerConfig.Builder().stripRightEdge(1200f).build().stripRightEdge(),0f);
  assertEquals(925f,new ArgosBannerConfig.Builder().stripRightEdge(0f).build().stripRightEdge(),0f);
  assertEquals(925f,new ArgosBannerConfig.Builder().stripRightEdge(Float.NaN).build().stripRightEdge(),0f);
 }
 @Test public void mapLeftEdgeStretchesColumnFrameAndSanitizes(){
  // Coluna do L (Helber 2026-12-19): esquerda 739, borda
  // vermelha 948, mapSpace 356 => quadro 209x352.
  ArgosBannerConfig config=new ArgosBannerConfig.Builder()
   .mapLeftEdge(739f).mapRightEdge(948f).mapSpace(356).build();
  assertEquals(739f,config.mapLeftEdge(),0f);
  assertEquals(209f,BannerMapPlacement.frameWidth(
   config.mapLeftEdge(),config.mapRightEdge()),0f);
  assertEquals(352f,BannerMapPlacement.frameHeight(
   config.mapLeftEdge(),config.mapRightEdge(),config.mapSpace()),0f);
  // Ordem no builder nao importa; toBuilder preserva.
  assertEquals(739f,new ArgosBannerConfig.Builder()
   .mapRightEdge(948f).mapLeftEdge(739f).build().mapLeftEdge(),0f);
  assertEquals(739f,config.toBuilder().build().mapLeftEdge(),0f);
  // Sem esquerda valida: quadro historico 200x250 exato.
  assertEquals(200f,BannerMapPlacement.frameWidth(0f,925f),0f);
  assertEquals(250f,BannerMapPlacement.frameHeight(0f,925f,356),0f);
  // Sanitize: finito, >0 e < mapRightEdge, senao 0.
  assertEquals(0f,new ArgosBannerConfig.Builder().mapLeftEdge(0f).build().mapLeftEdge(),0f);
  assertEquals(0f,new ArgosBannerConfig.Builder().mapLeftEdge(-40f).build().mapLeftEdge(),0f);
  assertEquals(0f,new ArgosBannerConfig.Builder().mapLeftEdge(Float.NaN).build().mapLeftEdge(),0f);
  assertEquals(0f,new ArgosBannerConfig.Builder()
   .mapLeftEdge(Float.POSITIVE_INFINITY).build().mapLeftEdge(),0f);
  assertEquals(0f,new ArgosBannerConfig.Builder()
   .mapLeftEdge(948f).mapRightEdge(948f).build().mapLeftEdge(),0f);
  assertEquals(0f,new ArgosBannerConfig.Builder()
   .mapLeftEdge(1000f).mapRightEdge(948f).build().mapLeftEdge(),0f);
  assertEquals(0f,BannerMapPlacement.sanitizeLeftEdge(925f,925f),0f);
 }
 @Test public void columnMapImageAreaAndGeographyKeepAspect(){
  // Area de imagem da coluna: largura-4 x altura-70; historica
  // full-bleed 200x180 (overlay pixel-igual).
  assertEquals(205f,MapInset.imageBoxWidth(209f,352f),0f);
  assertEquals(282f,MapInset.imageBoxHeight(352f),0f);
  assertEquals(200f,MapInset.imageBoxWidth(200f,250f),0f);
  assertEquals(180f,MapInset.imageBoxHeight(250f),0f);
  // Geografia sem distorcao: o frame geografico assume o aspecto
  // da area nova (205/282), centro preservado.
  MapFrame stretched=MapInset.portraitFrame(
   new MapFrame(-50,-40,-20,-10),209f,352f);
  assertEquals(205d/282d,
   (stretched.east-stretched.west)/(stretched.north-stretched.south),1e-9);
  assertEquals(-45d,(stretched.west+stretched.east)/2,1e-9);
  assertEquals(-15d,(stretched.south+stretched.north)/2,1e-9);
  MapFrame historical=MapInset.portraitFrame(new MapFrame(-50,-40,-20,-10));
  assertEquals(200d/180d,
   (historical.east-historical.west)/(historical.north-historical.south),1e-9);
 }
 @Test public void columnExportIsSharpAtRealSideSize(){assertEquals(615,SatelliteImage.exportWidth(MapInset.imageBoxWidth(209f,352f)));assertEquals(846,SatelliteImage.exportHeight(MapInset.imageBoxHeight(352f)));assertEquals(3,SatelliteImage.EXPORT_SUPERSAMPLE);} @Test public void footerTickerDetailsAppendToExistingTicker(){
  ArgosBannerConfig config=new ArgosBannerConfig.Builder()
   .footerTickerDetails("Validade ate 18h · Municipios: A, B").build();
  assertEquals("Validade ate 18h · Municipios: A, B",
   config.footerTickerDetails());
  assertEquals(config.footerTickerDetails(),
   config.toBuilder().build().footerTickerDetails());
  assertEquals("",new ArgosBannerConfig.Builder()
   .footerTickerDetails(null).build().footerTickerDetails());
  // Apensado com separador; vazio = ticker identico ao atual.
  assertEquals("TICKER DA ROTA • Validade ate 18h",
   ArgosBannerConfig.appendTickerDetails("TICKER DA ROTA","Validade ate 18h"));
  assertEquals("TICKER DA ROTA",
   ArgosBannerConfig.appendTickerDetails("TICKER DA ROTA",""));
  assertEquals("TICKER DA ROTA",
   ArgosBannerConfig.appendTickerDetails("TICKER DA ROTA",null));
  assertEquals("Validade ate 18h",
   ArgosBannerConfig.appendTickerDetails("","Validade ate 18h"));
 }
 @Test public void negativeMapSpaceClampsToStripOnly(){
  assertEquals(0,new ArgosBannerConfig.Builder().mapSpace(-40).build().mapSpace());
 }
 @Test public void categoryHeadlinesKeepSevereAndExtremeApart(){
  assertEquals("ALERTA SEVERO",ArgosTarja.headline(ArgosTarja.Category.CIVIL_SEVERE));
  assertEquals("ALERTA EXTREMO",ArgosTarja.headline(ArgosTarja.Category.CIVIL_EXTREME));
  assertEquals(TvEffectsController.EffectsCategory.CIVIL,
   ArgosTarja.effectsCategory(ArgosTarja.Category.CIVIL_EXTREME));
  assertEquals(TvEffectsController.EffectsCategory.GLOBAL_M6,
   ArgosTarja.effectsCategory(ArgosTarja.Category.BREAKING_NEWS));
 }
 @Test public void forecastSideColumnIsExplicitHostFact(){
  // Foto beta181 2026-12-28: lateral HORA A HORA aberta e a
  // central repetindo as celulas, porque o L era inferido da
  // geometria (geo.dx) e previsao sem inset nunca a mudava.
  // Fato explicito do host, preservado no toBuilder.
  ArgosBannerConfig config=new ArgosBannerConfig.Builder()
   .forecastSideColumn(true).build();
  assertTrue(config.forecastSideColumn());
  assertTrue(config.toBuilder().build().forecastSideColumn());
  assertFalse(config.toBuilder().forecastSideColumn(false)
   .build().forecastSideColumn());
 }
}
