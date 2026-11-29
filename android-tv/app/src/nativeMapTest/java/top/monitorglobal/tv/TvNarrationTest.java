package top.monitorglobal.tv;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;
@RunWith(RobolectricTestRunner.class) @Config(sdk=35)
public class TvNarrationTest {
 private Alert event(String kind,String state){return new Alert("real",kind,"v","Test","",""+state,1,1,true);}
 @Test public void liveCategoriesAndSilentHistoricalEvents(){
  Alert a=event("earthquake","earthquake");
  assertEquals("Breaking News. Alerta sísmico.",TvNarration.seismic(a,false,false,false));
  assertEquals("Sismo regional.",TvNarration.seismic(a,false,false,true));
  a.countryCode="BR";assertEquals("Sismo no Brasil.",TvNarration.seismic(a,false,false,false));
  assertEquals("",TvNarration.seismic(a,true,false,false));assertEquals("",TvNarration.seismic(a,false,true,false));
  assertEquals("",TvNarration.category("Chuva.",true,false));
 }
 @Test public void tsunamiHasPrecedenceAndNoThreatRemainsSilent(){
  Alert a=event("earthquake","earthquake");a.companion=event("tsunami","warning");
  assertEquals("Boletim de tsunami.",TvNarration.seismic(a,false,false,false));
  a.companion=event("tsunami","noThreat");assertEquals("",TvNarration.seismic(a,false,false,false));
 }
 @Test public void allSpokenCategoriesHaveBundledAudio() throws Exception {
  String[] phrases={"Breaking News. Alerta sísmico.","Sismo no Brasil.","Sismo regional.","Boletim de tsunami.","Atualização do boletim de tsunami.","Informação de tsunami.","Temperatura. Boletim do tempo.","Chuva.","Cotação. Brent e dólar.","Resumo sísmico diário.","Teste de narração. Breaking News. Argos Orbis."};
  android.content.Context context=org.robolectric.RuntimeEnvironment.getApplication();
  java.util.Set<String> unique=new java.util.HashSet<>();
  for(String phrase:phrases){
   String name=TvNarration.clip(phrase);
   assertFalse(name.isEmpty());assertTrue(unique.add(name));
   try(android.content.res.AssetFileDescriptor file=context.getAssets().openFd("narration/"+name+".wav")){
    assertTrue("Missing or empty audio "+name,file.getLength()>44);
   }
  }
  assertEquals("",TvNarration.clip("texto não cadastrado"));
 }
}
