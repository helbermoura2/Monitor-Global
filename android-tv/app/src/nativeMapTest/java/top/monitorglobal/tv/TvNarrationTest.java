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
  assertEquals(java.util.Arrays.asList("frag_magnitude","frag_n6","frag_virgula","frag_n5","frag_pais_cl"),
   TvNarration.seismicSummary(c,a,false,TvNarration.seismic(a,false,false,false)));
  a.countryCode="ZZ";
  assertEquals(4,TvNarration.seismicSummary(c,a,false,"Breaking News. Argos Orbis.").size());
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

 @Test public void civilSummaryPhenomenonAndState(){
  DefesaCivilSp.Notice n=new DefesaCivilSp.Notice("1","Defesa Civil Estadual De São Paulo",
   "Defesa Civil:Chuva forte se espalhando pela regiao de Sao Bernardo do Campo. Tem raios, vento e condicao para granizo. Abrigue-se.",
   "Severe",1,2);
  assertEquals(java.util.Arrays.asList("frag_civil_chuva_intensa","frag_uf_sp"),
   TvNarration.civilSummary(n,false,TvNarration.civil(n,false,false)));
  DefesaCivilSp.Notice heat=new DefesaCivilSp.Notice("2","Defesa Civil","Onda de calor em todo o estado.","Extreme",1,2,"Bahia");
  assertEquals(java.util.Arrays.asList("frag_civil_onda_de_calor","frag_uf_ba"),
   TvNarration.civilSummary(heat,false,TvNarration.civil(heat,false,false)));
  DefesaCivilSp.Notice unknown=new DefesaCivilSp.Notice("3","Defesa Civil","Aviso generico.","Severe",1,2);
  assertTrue(TvNarration.civilSummary(unknown,false,TvNarration.civil(unknown,false,false)).isEmpty());
  assertTrue(TvNarration.civilSummary(n,true,TvNarration.civil(n,false,false)).isEmpty());
  assertTrue(TvNarration.civilSummary(n,false,"").isEmpty());
 }
}
