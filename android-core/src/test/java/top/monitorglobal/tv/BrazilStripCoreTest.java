package top.monitorglobal.tv;

import static org.junit.Assert.*;
import org.junit.Test;

/** Brazil national strip promoted to the core: the pure content rules
 * (routing, headline, place, event time) and the injected backup-model
 * config keep the exact overlay behavior. Pixel regression stays in the
 * Argos TV nativeMapTest (BrazilNationalBannerViewTest). */
public class BrazilStripCoreTest {
 private Alert alert(String title){
  Alert a=new Alert("br-fixture","earthquake","1",title,
   "Profundidade: 10 km · USP","earthquake",1763300000000L,1763300000000L,true);
  a.countryCode="BR";a.catalog="USP";a.source="RSBR / USP";
  a.originLatitude=-11.181;a.originLongitude=-40.516;
  a.magnitude=3.8;a.depth=10;return a;
 }
 @Test public void routingOnlyBrazilEarthquakeNeverCompactOrTsunami(){
  assertTrue(BrazilNationalBannerView.isBrazilAlert(alert("M3,8 · Jacobina, Bahia, Brasil")));
  Alert usp=alert("M3,8 · Jacobina");usp.countryCode="";usp.catalog="USP";
  assertTrue(BrazilNationalBannerView.isBrazilAlert(usp));
  Alert title=alert("M3,8 · Jacobina, Brasil");title.countryCode="";title.catalog="GEOFON_GLOBAL";
  assertTrue(BrazilNationalBannerView.isBrazilAlert(title));
  Alert world=alert("M6,2 · Japão");world.countryCode="JP";world.catalog="GEOFON_GLOBAL";
  assertFalse(BrazilNationalBannerView.isBrazilAlert(world));
  Alert compact=alert("M3,8 · Jacobina, Bahia, Brasil");compact.compact=true;
  assertFalse(BrazilNationalBannerView.isBrazilAlert(compact));
  Alert tsunami=new Alert("ts","tsunami","v","Tsunami","","warning",1,1,true);
  tsunami.countryCode="BR";
  assertFalse(BrazilNationalBannerView.isBrazilAlert(tsunami));
  assertFalse(BrazilNationalBannerView.isBrazilAlert(null));
 }
 @Test public void headlineKeepsStatePrepositionsAndGenericFallback(){
  assertEquals("TREMOR REGISTRADO NO BRASIL",BrazilNationalBannerView.headline(null));
  assertEquals("TREMOR REGISTRADO NA BAHIA",
   BrazilNationalBannerView.headline(new BrazilGeoStates.State("BA","Bahia")));
  assertEquals("TREMOR REGISTRADO NO PARANÁ",
   BrazilNationalBannerView.headline(new BrazilGeoStates.State("PR","Paraná")));
  assertEquals("TREMOR REGISTRADO EM GOIÁS",
   BrazilNationalBannerView.headline(new BrazilGeoStates.State("GO","Goiás")));
 }
 @Test public void placeDropsMagnitudeAndRepeatedStateKeepsUf(){
  BrazilGeoStates.State ba=new BrazilGeoStates.State("BA","Bahia");
  assertEquals("Jacobina (BA)",
   BrazilNationalBannerView.place(alert("M3,8 · Jacobina, Bahia, Brasil"),ba));
  assertEquals("Jacobina (BA)",
   BrazilNationalBannerView.place(alert("M3,8 · Jacobina (BA), Brasil"),ba));
  assertEquals("Brasil",BrazilNationalBannerView.place(alert(""),null));
  assertEquals("Localização · BA",BrazilNationalBannerView.place(alert(""),ba));
 }
 @Test public void eventTimeIsBrasiliaWallClock(){
  // 1763300000000 = 2025-11-16T02:53:20Z = 10h33 BRT of the previous day.
  assertEquals("10h33 BRT",BrazilNationalBannerView.eventTime(1763300000000L));
 }
 @Test public void backupModelIsInjectedDefaultApproved(){
  assertFalse(ArgosBannerConfig.defaults().brazilBackupModel());
  assertTrue(new ArgosBannerConfig.Builder().brazilBackupModel(true)
   .build().brazilBackupModel());
  assertFalse(new ArgosBannerConfig.Builder().brazilBackupModel(false)
   .build().brazilBackupModel());
 }
}
