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

 @Test public void rainDataCarriesWeatherAndBriefingForTheWholeTicker(){
  ArgosTarja.RainData rain=new ArgosTarja.RainData("now","forte",
   "Chuva forte estimada","Término em ~40 min","Duração estimada: ~40 min",
   9.0,12.5,9.0,1700000000000L,1700003600000L,0,40,40,true);
  // Sem withWeather: ausencia honesta, como antes.
  assertNull(rain.weather);
  assertEquals("",rain.briefing);
  ArgosTarja.WeatherData weather=new ArgosTarja.WeatherData(
   "24°C","Ensolarado","Umidade 60%","Vento 10 km/h","agora",
   "24°","25°","60%","10 km/h","18 km/h","NE","Clear",
   1700003600000L,1700000000000L,1700000000000L,false,null);
  ArgosTarja.RainData whole=rain.withWeather(weather,
   "A chuva deve persistir na próxima hora.");
  assertEquals("24°",whole.weather.temperatureValue);
  assertEquals("25°",whole.weather.feelsValue);
  assertEquals("A chuva deve persistir na próxima hora.",whole.briefing);
  // O original nao muda; briefing null vira ausencia.
  assertNull(rain.weather);
  assertEquals("",rain.withWeather(null,null).briefing);
 }

 @Test public void mapFrameMotionOnlyWithRealOrderedFrames(){
  ArgosTarja.MapFrameData frame=new ArgosTarja.MapFrameData(null,
   1700000000000L,"NASA","SUDESTE",-58,-35,-32,-5,"",false);
  assertNull(ArgosTarja.toMapFrame(frame).motionText);
  ArgosMapFrame withMotion=ArgosTarja.toMapFrame(frame.withMotion(
   "Nuvens deslocando-se para leste · 20 km/h",
   1700000000000L,1699999400000L));
  assertEquals("Nuvens deslocando-se para leste · 20 km/h",
   withMotion.motionText);
  assertEquals(1700000000000L,withMotion.motionNewerAt);
  assertEquals(1699999400000L,withMotion.motionOlderAt);
  // Quadros desordenados/ausentes: segmento some, frame fica.
  assertNull(ArgosTarja.toMapFrame(frame.withMotion("x",
   1699999400000L,1700000000000L)).motionText);
  assertNull(ArgosTarja.toMapFrame(
   frame.withMotion("",1700000000000L,1699999400000L)).motionText);
 }

 @Test public void marketDataCarriesSessionContext(){
  ArgosTarja.MarketData data=new ArgosTarja.MarketData(
   "R$ 5,2300","+0,10%",new double[]{5.2,5.23},
   "US$ 82,40","-0,20%",new double[]{82.6,82.4},
   1700000000000L,"Yahoo Finance");
  assertEquals("",data.context);
  assertEquals("Sessão regular NYMEX/CME",
   data.withContext("Sessão regular NYMEX/CME").context);
  assertEquals("",data.withContext(null).context);
 }

 @Test public void forecastCellsAreLargeAndNeverSqueezed(){
  // Foto 2026-12-27 11:31: 8 horas espremidas na central.
  // Celula de 8 horas na largura util real (contentRight 829)
  // fica larga, com temperatura/chance/icone grandes.
  float cell=TvBroadcastInfoView.forecastCellWidth(8,829f);
  assertTrue("celula larga: "+cell,cell>=80f);
  assertTrue(TvBroadcastInfoView.FORECAST_TEMP_SIZE>=18f);
  assertTrue(TvBroadcastInfoView.FORECAST_CHANCE_SIZE>=15f);
  assertTrue(TvBroadcastInfoView.FORECAST_ICON_SIZE>=18f);
  // Menos horas, celulas ainda maiores; nunca estoura a tarja.
  assertTrue(TvBroadcastInfoView.forecastCellWidth(4,829f)>cell);
  assertTrue(TvBroadcastInfoView.FORECAST_CELLS_LEFT
   +8*cell<=829f);
 }
}
