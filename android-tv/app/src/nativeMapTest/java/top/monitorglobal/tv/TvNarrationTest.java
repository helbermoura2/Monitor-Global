package top.monitorglobal.tv;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;
@RunWith(RobolectricTestRunner.class) @Config(sdk=35)
public class TvNarrationTest {
 private Alert event(String kind,String state){return new Alert("real",kind,"v","Test","",""+state,1,1,true);}
 @Test public void historicalAndLiveUseSameAudioAndSimulationsAreSilent(){
  Alert a=event("earthquake","earthquake");a.magnitude=6.5;
  assertEquals("global",TvNarration.clip(TvNarration.seismic(a,false,false,false)));
  assertEquals("global",TvNarration.clip(TvNarration.seismic(a,false,true,false)));
  assertEquals("regional",TvNarration.clip(TvNarration.seismic(a,false,true,true)));
  a.countryCode="BR";assertEquals("brasil",TvNarration.clip(TvNarration.seismic(a,false,true,false)));
  assertEquals("",TvNarration.seismic(a,true,false,false));
  assertEquals("",TvNarration.category("Chuva.",true,true));
 }
 @Test public void tsunamiStatusMapsToDistinctAudio(){
  Alert a=event("earthquake","earthquake");a.magnitude=6.5;a.companion=event("tsunami","warning");
  assertEquals("tsunami_warning",TvNarration.clip(TvNarration.seismic(a,false,false,false)));
  assertEquals("tsunami_threat",TvNarration.clip(TvNarration.seismic(event("tsunami","threat"),false,false,false)));
  a.companion=event("tsunami","noThreat");
  assertEquals("global",TvNarration.clip(TvNarration.seismic(a,false,true,false)));
  assertEquals("tsunami_no_threat",TvNarration.clip(TvNarration.seismic(a.companion,false,false,false)));
 }
 @Test public void allThreeVoicesHaveExactly22ApprovedCategories()throws Exception{
  android.content.Context c=org.robolectric.RuntimeEnvironment.getApplication();
  assertEquals(22,TvNarration.PHRASES.length);
  java.util.Set<String> ids=new java.util.HashSet<>();
  for(String phrase:TvNarration.PHRASES){
   String id=TvNarration.clip(phrase);assertFalse(id.isEmpty());assertTrue(ids.add(id));
   assertEquals(id,TvNarration.clip(TvNarration.category(phrase,false,true)));
   for(String voice:TvNarration.VOICES){
    try(android.content.res.AssetFileDescriptor file=c.getAssets().openFd("narration/"+voice+"/"+id+".mp3")){
     assertTrue("Missing or invalid audio "+voice+"/"+id,file.getLength()>1000&&file.getLength()<=180000);
    }
   }
  }
  assertEquals("",TvNarration.clip("Radar meteorológico."));
  assertEquals("",TvNarration.clip("Consulta por voz."));
 }
 @Test public void dynamicSummaryFragmentsAndPriority(){
  android.content.Context c=org.robolectric.RuntimeEnvironment.getApplication();
  Alert a=event("earthquake","earthquake");a.magnitude=6.5;a.countryCode="CL";
  assertEquals(java.util.Arrays.asList("frag_mag_n6","frag_virgula_n5","frag_pais_cl"),
   TvNarration.seismicSummary(c,a,false,TvNarration.seismic(a,false,false,false)));
  a.depth=35;
  assertEquals(java.util.Arrays.asList("frag_mag_n6","frag_virgula_n5","frag_pais_cl","frag_profundidade","frag_num_35","frag_quilometros"),
   TvNarration.seismicSummary(c,a,false,"Breaking News. Argos Orbis."));
  a.depth=Double.NaN;a.countryCode="ZZ";
  assertEquals(2,TvNarration.seismicSummary(c,a,false,"Breaking News. Argos Orbis.").size());
  assertTrue(TvNarration.seismicSummary(c,a,true,"Breaking News. Argos Orbis.").isEmpty());
  assertTrue(TvNarration.seismicSummary(c,a,false,"").isEmpty());
  assertTrue(TvNarration.priority("tsunami_warning")>TvNarration.priority("brasil"));
  assertTrue(TvNarration.priority("brasil")>TvNarration.priority("storm"));
  assertTrue(TvNarration.priority("storm")>TvNarration.priority("market"));
  assertEquals("storm",TvNarration.clip("Storm Tracker."));
  assertEquals("hail",TvNarration.clip("Possibilidade de granizo."));
 }
 @Test public void defaultVoiceAndIndependentSettings(){
  android.content.Context c=org.robolectric.RuntimeEnvironment.getApplication();
  Prefs.get(c).edit().clear().apply();
  assertEquals("thiago",TvNarration.voice(c));
  Prefs.get(c).edit().putInt("narrationSpeed_thiago",70).putInt("narrationVolume_razo",25).putBoolean("sound",false).putBoolean(TvNarration.PREF,true).putBoolean(TvNarration.REPLAY_PREF,false).apply();
  assertEquals(70,TvNarration.speedPercent(c,"thiago"));assertEquals(90,TvNarration.speedPercent(c,"razo"));assertEquals(25,TvNarration.volume(c,"razo"));assertEquals(85,TvNarration.volume(c,"thiago"));
  assertTrue(TvNarration.allowed(c,"Chuva.",false));assertFalse(TvNarration.allowed(c,"replay:Chuva.",false));
 }

 @Test public void narrationByTypeSevereOffKeepsOtherTypes(){
  android.content.Context c=org.robolectric.RuntimeEnvironment.getApplication();
  // Toda frase fixa tem um tipo; nenhuma fica orfa fora das 6 chaves.
  java.util.Set<String> types=new java.util.HashSet<>();
  for(String phrase:TvNarration.PHRASES){
   String type=TvNarration.typeKey(phrase);
   assertNotNull(phrase,type);types.add(type);
   assertEquals(type,TvNarration.typeKey("replay:"+phrase));
  }
  assertEquals(6,types.size());
  assertEquals(TvNarration.TYPE_SEVERE_EXTREME,
   TvNarration.typeKey("Estado de criticidade."));
  Prefs.get(c).edit().clear()
   .putBoolean(TvNarration.PREF,true)
   .putBoolean(TvNarration.REPLAY_PREF,true).apply();
  // Padrao: os seis tipos ligados.
  for(String phrase:TvNarration.PHRASES)
   assertTrue(phrase,TvNarration.allowed(c,phrase,false));
  // Desligar severo/extremo nao silencia sismo, tsunami, temperatura,
  // cotacoes nem chuva/tempestades -- ao vivo nem em replay.
  Prefs.get(c).edit()
   .putBoolean(TvNarration.TYPE_SEVERE_EXTREME,false).apply();
  assertFalse(TvNarration.allowed(c,"Defesa Civil. Alerta severo.",false));
  assertFalse(TvNarration.allowed(c,"Defesa Civil. Alerta extremo.",false));
  assertFalse(TvNarration.allowed(c,"replay:Defesa Civil. Alerta severo.",false));
  assertFalse(TvNarration.allowed(c,"Estado de criticidade.",false));
  for(String phrase:new String[]{"Breaking News. Argos Orbis.",
    "Sismo no Brasil.","Resumo diário.",
    "Atenção. Tsunami. Alerta vermelho.","Temperatura.",
    "Previsão do tempo.","Cotações.","Chuva.","Storm Tracker.",
    "Possibilidade de granizo."}){
   assertTrue(phrase,TvNarration.allowed(c,phrase,false));
   assertTrue(phrase,TvNarration.allowed(c,"replay:"+phrase,false));
  }
  // Cada tipo desliga so o seu: sismo fora, tsunami continua.
  Prefs.get(c).edit()
   .putBoolean(TvNarration.TYPE_EARTHQUAKE,false).apply();
  assertFalse(TvNarration.allowed(c,"Sismo regional.",false));
  assertFalse(TvNarration.allowed(c,"Resumo diário.",false));
  assertTrue(TvNarration.allowed(c,
   "Atenção. Tsunami. Boletim informativo.",false));
  // Teste explicito de frase toca mesmo com o tipo desligado.
  assertTrue(TvNarration.allowed(c,"Defesa Civil. Alerta severo.",true));
 }
 @Test public void civilSummaryPhenomenonAndState(){
  DefesaCivilSp.Notice n=new DefesaCivilSp.Notice("1","Defesa Civil Estadual De São Paulo",
   "Defesa Civil:Chuva forte se espalhando pela regiao de Sao Bernardo do Campo. Tem raios, vento e condicao para granizo. Abrigue-se.",
   "Severe",1,2);
  // Complete summary: every phenomenon mentioned, place and guidance.
  assertEquals(java.util.Arrays.asList("frag_civil_chuva_intensa","frag_civil_raios","frag_e","frag_civil_granizo","frag_uf_sp","frag_orient_abrigo"),
   TvNarration.civilSummary(n,false,TvNarration.civil(n,false,false)));
  // Validity spoken in Brasilia time when the notice carries an expiry.
  long sent=java.time.Instant.parse("2026-12-10T01:00:00Z").toEpochMilli();
  long expires=java.time.Instant.parse("2026-12-11T02:00:00Z").toEpochMilli(); // 23h BRT
  DefesaCivilSp.Notice timed=new DefesaCivilSp.Notice("4","Defesa Civil Estadual De São Paulo",
   "Raios e chuva forte. Evite areas alagadas.","Severe",sent,expires);
  assertEquals(java.util.Arrays.asList("frag_civil_raios","frag_e","frag_civil_chuva_intensa","frag_uf_sp","frag_valido_ate","frag_num_23","frag_horas","frag_orient_alagamento"),
   TvNarration.civilSummary(timed,false,TvNarration.civil(timed,false,false)));
  DefesaCivilSp.Notice heat=new DefesaCivilSp.Notice("2","Defesa Civil","Onda de calor em todo o estado.","Extreme",1,2,"Bahia");
  assertEquals(java.util.Arrays.asList("frag_civil_onda_de_calor","frag_uf_ba"),
   TvNarration.civilSummary(heat,false,TvNarration.civil(heat,false,false)));
  // CAP area lists municipalities: city spoken, state is the offline reserve.
  DefesaCivilSp.Notice city=new DefesaCivilSp.Notice("5","Defesa Civil de São Paulo (SP)",
   "Chuva forte e raios.","Severe",1,2,"Sedes na área CAP: Pedreira/SP, Morungaba/SP");
  assertEquals(java.util.Arrays.asList("frag_civil_chuva_intensa","frag_e","frag_civil_raios","place:Pedreira e região, São Paulo|frag_uf_sp"),
   TvNarration.civilSummary(city,false,TvNarration.civil(city,false,false)));
  DefesaCivilSp.Notice unknown=new DefesaCivilSp.Notice("3","Defesa Civil","Aviso generico.","Severe",1,2);
  assertTrue(TvNarration.civilSummary(unknown,false,TvNarration.civil(unknown,false,false)).isEmpty());
  assertTrue(TvNarration.civilSummary(n,true,TvNarration.civil(n,false,false)).isEmpty());
  assertTrue(TvNarration.civilSummary(n,false,"").isEmpty());
 }

 @Test public void dynamicSummaryEveryBannerPoint()throws Exception{
  // Tsunami summarizes the associated quake.
  Alert quake=event("earthquake","earthquake");quake.magnitude=7.1;quake.countryCode="CL";
  Alert tsunami=event("tsunami","threat");tsunami.companion=quake;
  assertEquals(java.util.Arrays.asList("frag_mag_n7","frag_virgula_n1","frag_pais_cl"),
   TvNarration.seismicSummary(org.robolectric.RuntimeEnvironment.getApplication(),tsunami,false,"Atenção. Tsunami. Ameaça internacional."));
  // Weather / rain / forecast.
  WeatherForecast.Summary weather=new WeatherForecast.Summary("21°C","Chuva","Vento","Umidade","",Long.MAX_VALUE,false,"21°C","24°C","80%","10 km/h","20 km/h","Rain");
  assertEquals(java.util.Arrays.asList("place:Liberdade, em São Paulo|frag_uf_sp","frag_num_21","frag_graus","frag_cond_chuva","frag_sensacao","frag_num_24","frag_graus","frag_umidade","frag_n80","frag_por_cento","frag_vento","frag_n10","frag_km_hora"),
   TvNarration.weatherSummary(weather,false,"Temperatura."));
  assertTrue(TvNarration.weatherSummary(weather,true,"Temperatura.").isEmpty());
  RainForecast.Summary rain=new RainForecast.Summary("soon","fraca","Chuva prevista em ~15 min",0,1,"",1,Long.MAX_VALUE,false,15,-1,-1,1.0,"Duração estimada: ~20 min");
  assertEquals(java.util.Arrays.asList("frag_chuva_prevista","frag_em","frag_n15","frag_minutos","place:na Liberdade, em São Paulo|frag_uf_sp"),
   TvNarration.rainSummary(rain,false,"Chuva."));
  RainForecast.Summary timedRain=new RainForecast.Summary("soon","fraca","Chuva prevista em ~15 min",0,1,"",1,Long.MAX_VALUE,false,15,-1,20,1.0,"Duração estimada: ~20 min");
  assertEquals(java.util.Arrays.asList("frag_chuva_prevista","frag_em","frag_n15","frag_minutos","frag_duracao_estimada","frag_n20","frag_minutos","place:na Liberdade, em São Paulo|frag_uf_sp"),
   TvNarration.rainSummary(timedRain,false,"Chuva."));
  assertEquals(java.util.Arrays.asList("frag_amanha","place:Liberdade, em São Paulo|frag_uf_sp","frag_minima","frag_n19","frag_maxima","frag_n30","frag_graus","frag_cond_chuva","frag_chance_chuva","frag_n80","frag_por_cento"),
   TvNarration.forecastSummary("Amanhã · Liberdade · 11/12","Mín. 19 °C · máx. 30 °C. Maior chance de chuva às 15h (80%).","Previsão do tempo."));
  // Market: Brent AND dollar, banner order, values only (no percent).
  DollarQuote dollar=new DollarQuote(5.42,0.02,0.37,1,"Yahoo Finance");
  BrentQuote brent=new BrentQuote(82.35,83.0,-0.65,-0.78,1,"Yahoo Finance");
  assertEquals(java.util.Arrays.asList("frag_brent","frag_n80","frag_e","frag_n2","frag_virgula","frag_num_35",
    "frag_dolar","frag_n5","frag_virgula","frag_num_42"),
   TvNarration.marketSummary(brent,dollar,false,"Cotações."));
  assertEquals("Brent oitenta e dois vírgula trinta e cinco, Dólar cinco vírgula quarenta e dois.",
   TvNarration.summaryText(TvNarration.marketSummary(brent,dollar,false,"Cotações.")));
  assertEquals(java.util.Arrays.asList("frag_dolar","frag_n5","frag_virgula","frag_num_42"),
   TvNarration.marketSummary(null,dollar,false,"Cotações."));
  assertTrue(TvNarration.marketSummary(null,dollar,true,"Cotações.").isEmpty());
  // Daily summary totals.
  DailySeismicTotals totals=new DailySeismicTotals("2026-12-09",123,2,10,40,71,false);
  assertEquals(java.util.Arrays.asList("frag_n100","frag_e","frag_num_23","frag_sismos_dia","frag_n2","frag_magnitude_seis_mais","frag_n10","frag_magnitude_cinco","frag_n40","frag_magnitude_quatro"),
   TvNarration.dailySummary(java.util.Collections.emptyList(),totals,"Resumo diário."));
  // Storm observation phenomenon + state.
  BrazilGeoStates.State sp=new BrazilGeoStates.State("SP","São Paulo");
  NationalStormClient.Observation obs=new NationalStormClient.Observation(-46.6,-23.5,1,2,10,sp,NationalStormClient.Phenomenon.LIGHTNING,"");
  java.util.List<String> obsSummary=TvNarration.observationSummary(
   org.robolectric.RuntimeEnvironment.getApplication(),obs,"Storm Tracker.");
  assertEquals("frag_raios_detectados",obsSummary.get(0));
  assertTrue(obsSummary.get(1).startsWith("place:perto de "));
  assertTrue(obsSummary.get(1).endsWith("|frag_uf_sp"));
  assertEquals("frag_uf_sp",TvNarration.doraFragment(obsSummary.get(1)));
 }

 @Test public void stormProjectionHeadingSpeedEtaAndTrend(){
  StormTrack.Cell a=new StormTrack.Cell();a.lat=-23.0;a.lon=-47.0;a.peak=52;a.area=100;
  StormTrack.Cell b=new StormTrack.Cell();b.lat=-22.955;b.lon=-46.952;b.peak=58;b.area=110;
  long now=System.currentTimeMillis();
  StormTrack track=new StormTrack(a,b,now-10*60000L,now);
  assertEquals(42,track.speed,1.0);
  assertEquals("NE",track.direction());
  java.util.List<StormProjection.City> cities=java.util.Arrays.asList(
   new StormProjection.City("Campinas","SP",-46.787,-22.80),
   new StormProjection.City("Atrás","SP",-47.20,-23.20),
   new StormProjection.City("Fora do corredor","SP",-46.20,-22.955));
  StormProjection projection=StormProjection.of(track,cities);
  assertTrue(projection.confident);
  assertEquals("nordeste",projection.cardinalPt());
  assertEquals(1,projection.trend);
  assertTrue(projection.hasCity());
  assertEquals("Campinas",projection.cityName);
  assertEquals(35,projection.etaMinutes);
  assertTrue(projection.bannerText().contains("rumo nordeste a 42 km/h"));
  assertTrue(projection.bannerText().contains("aproximação de Campinas em ~35 min"));
  // Narration fragments follow the same projection.
  track.projection=projection;
  java.util.List<String> summary=TvNarration.stormTrackSummary(
   org.robolectric.RuntimeEnvironment.getApplication(),track,"Storm Tracker.");
  assertTrue(summary.contains("frag_rumo_nordeste"));
  assertTrue(summary.contains("frag_km_hora"));
  assertTrue(summary.contains("frag_intensificando"));
  assertTrue(summary.contains("frag_aproximacao_estimada"));
  assertTrue(summary.contains("frag_num_42"));
  assertTrue(summary.contains("frag_num_35"));
  // City spoken for the neural voice; offline reserve is the state/empty.
  assertTrue(summary.stream().anyMatch(f->f.startsWith("place:perto de ")));
  assertTrue(summary.contains("place:de Campinas|"));
  assertEquals("",TvNarration.doraFragment("place:de Campinas|"));
  String sentence=TvNarration.summaryText(summary);
  assertTrue(sentence.contains("perto de "));
  assertTrue(sentence.contains("aproximação estimada em trinta e cinco minutos de Campinas."));
  // Nearly stationary cell: no projection, occurrence summary only.
  StormTrack.Cell c=new StormTrack.Cell();c.lat=-23.0;c.lon=-47.0;c.peak=55;c.area=100;
  StormTrack.Cell d=new StormTrack.Cell();d.lat=-22.999;d.lon=-46.999;d.peak=55;d.area=100;
  StormTrack still=new StormTrack(c,d,now-10*60000L,now);
  StormProjection none=StormProjection.of(still,cities);
  assertFalse(none.confident);
  assertFalse(none.hasCity());
  assertEquals("quase estacionário",none.bannerText());
  // Weakening trend.
  StormTrack.Cell e=new StormTrack.Cell();e.lat=-23.0;e.lon=-47.0;e.peak=60;e.area=200;
  StormTrack.Cell f=new StormTrack.Cell();f.lat=-22.955;f.lon=-46.952;f.peak=52;f.area=110;
  assertEquals(-1,StormProjection.of(new StormTrack(e,f,now-10*60000L,now),null).trend);
 }
}
