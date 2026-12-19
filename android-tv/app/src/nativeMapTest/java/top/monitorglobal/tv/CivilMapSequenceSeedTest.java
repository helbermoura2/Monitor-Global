package top.monitorglobal.tv;

import android.graphics.Bitmap;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import static org.junit.Assert.*;

/**
 * Regressao 2026-12-19 (foto 13:06, civil severo MG no L): o inset
 * ficou estatico ("CAPPI SEM IMAGEM NA AREA") porque
 * showCivilAlertNow nunca disparava a sequencia tardia -- so chuva
 * e temperatura chamavam startMapSequence. A correcao e de classe:
 * toda rota com frame real passa a seed ao redirect, que dispara
 * apos exibicao confirmada. Aqui: a seed nasce do frame radar real
 * do civil, captura scope/echoExpected e sobrevive ao cleanup
 * (radar::close) sem tocar bitmap fechado; sem frame (demo/replay/
 * phone) nao ha seed.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk=35,qualifiers="w1280dp-h720dp-land-hdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class CivilMapSequenceSeedTest {
 @Test public void civilRadarFrameSeedsSequenceAndSurvivesClose(){
  InfraredPlan.Scope scope=new InfraredPlan.Scope(
   "MG",-51,-23,-39,-14);
  WeatherSatelliteClient.Frame radar=
   WeatherSatelliteClient.Frame.rainViewer(
    Bitmap.createBitmap(64,48,Bitmap.Config.ARGB_8888),
    System.currentTimeMillis()-600000L,scope);
  MapSequencePlan.Seed seed=Banner.mapSequenceSeed(radar);
  assertNotNull("civil com frame real tem que disparar sequencia",
   seed);
  assertSame(scope,seed.scope);
  assertTrue("frame radar espera eco na sequencia",
   seed.echoExpected);
  assertTrue(MapSequencePlan.seedStarts("civil-1",seed,null));
  // Cleanup do civil fecha o frame no fim/dispensa; a seed ja
  // capturada continua valida para a producao tardia.
  radar.close();
  assertTrue(radar.image.isRecycled());
  assertSame(scope,seed.scope);
  assertTrue(seed.echoExpected);
 }

 @Test public void noFrameNoSeedDemoReplayPhone(){
  assertNull(Banner.mapSequenceSeed(null));
  assertFalse(MapSequencePlan.seedStarts("civil-demo",null,null));
 }
}
