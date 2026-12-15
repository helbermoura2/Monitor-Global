package top.monitorglobal.tv;

import static org.junit.Assert.*;
import org.junit.Test;

/** Civil/rain/storm content promoted to the core: the same facts the
 *  Argos overlay strip draws, derived from pure data in the core so
 *  Mosaico shows the ready tarja instead of a host redraw. */
public class ArgosInfoContentTest {
 @Test public void weatherMapDefaultsOnAndBuilderCarriesIt(){
  assertTrue(ArgosBannerConfig.defaults().weatherMapEnabled());
  assertFalse(new ArgosBannerConfig.Builder()
   .weatherMapEnabled(false).build().weatherMapEnabled());
 }

 @Test public void rainFactsComeFromTheSummaryNotTheHost(){
  long now=System.currentTimeMillis();
  RainForecast.Summary rain=new RainForecast.Summary("now","forte",
   "Chuva forte estimada",9.0,12.5,"Término em ~40 min",now,now+3600000,
   true,0,40,40,9.0,"Duração estimada: ~40 min");
  RainBannerContent facts=new RainBannerContent(rain);
  assertEquals("CHUVA",facts.topic);
  assertEquals("FORTE AGORA",facts.headline);
  assertEquals("12,5 mm",facts.amount);
  assertEquals("9,0 mm/h",facts.rate);
  assertEquals("~40 min",facts.duration);
  assertTrue(facts.accessible.contains("Chuva forte estimada"));
 }

 @Test public void civilProvenanceNeverInventsValidity(){
  long now=System.currentTimeMillis();
  DefesaCivilSp.Notice notice=new DefesaCivilSp.Notice("id",
   "Defesa Civil de São Paulo (SP)","Tempestade com rajadas. Ligue 199.",
   "Severe",now-60000,0,"Sedes na área CAP: Campinas/SP");
  String described=CivilSourceContext.describe(notice,now,false,false,false);
  assertTrue(described.contains("CAP OFICIAL"));
  assertTrue(described.contains("VALIDADE NÃO INFORMADA"));
  String phone=CivilSourceContext.describe(notice,now,true,false,false);
  assertTrue(phone.contains("ORIGEM CELULAR"));
  assertFalse(phone.contains("CAP OFICIAL"));
 }

 @Test public void stormDataKeepsAbsentValuesAbsent(){
  ArgosTarja.StormData forecast=ArgosTarja.StormData.forecast(
   "POSSIBILIDADE DE GRANIZO",-23.55,-46.63,"modelos",123L,false);
  assertEquals(ArgosTarja.StormData.Mode.FORECAST,forecast.mode);
  assertFalse(forecast.radarPresent);
  assertTrue(Double.isNaN(forecast.peakDbz));
  ArgosTarja.CivilData civil=new ArgosTarja.CivilData(
   "Defesa Civil","Mensagem","Extreme","",0,0);
  assertEquals(0,civil.sentEpochMs);
  assertEquals(0,civil.expiresEpochMs);
 }
}
