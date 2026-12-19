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
  assertEquals(925f,config.stripRightEdge(),0f);
  assertEquals(ArgosBannerConfig.DEFAULT_STRIP_RIGHT_EDGE,config.stripRightEdge(),0f);
  assertEquals(ArgosBannerConfig.DEFAULT_MAP_RIGHT_EDGE,config.mapRightEdge(),0f);
  assertTrue(config.globalM6IntroEnabled());
  assertFalse(config.cinemaModeEnabled());
  assertFalse(config.brazilAlert());
  assertNull(config.frameListener());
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
}
