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
