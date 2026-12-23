package top.monitorglobal.tv;
import org.junit.Test;
import static org.junit.Assert.*;
/**
 * Schema do painel Argos TV no celular: chave valida/invalida, tipo,
 * faixa e enum. A aplicacao em si (Prefs/servico) fica fora do teste
 * unitario puro; aqui vale o contrato que o comando do relay precisa
 * passar antes de tocar qualquer preferencia.
 */
public class TvPanelControlTest {
 @Test public void validKeysNormalize() {
  assertEquals(Boolean.TRUE,TvPanelControl.normalize("cinemaMode",true));
  assertEquals(Boolean.FALSE,TvPanelControl.normalize("overlayEnabled",false));
  assertEquals(20,TvPanelControl.normalize("seconds",20));
  assertEquals(85,TvPanelControl.normalize("soundVolume",85));
  assertEquals("FULL",TvPanelControl.normalize("tvEffectsMode","FULL"));
  assertEquals("thiago",TvPanelControl.normalize("newsNarrationVoice","thiago"));
  assertEquals(Boolean.TRUE,TvPanelControl.normalize(
   "targetArea:"+TargetAreaNames.ALL[0],true));
  assertEquals(Boolean.TRUE,TvPanelControl.normalize(
   "targetArea:"+TargetAreaNames.ALL[59],true));
  assertEquals(Boolean.TRUE,TvPanelControl.normalize("action:testCivilSevere",true));
  assertEquals("0",TvPanelControl.normalize("action:listenPhrase","0"));
  assertEquals("21",TvPanelControl.normalize("action:listenPhrase","21"));
  assertEquals("RAIN",TvPanelControl.normalize("action:listenSound","RAIN"));
  assertEquals(TargetAreaNames.ALL[0],TvPanelControl.normalize(
   "action:targetAreaOff",TargetAreaNames.ALL[0]));
 }
 @Test public void unknownAndReadOnlyKeysAreRejected() {
  assertNull(TvPanelControl.normalize("naoExiste",true));
  assertNull(TvPanelControl.normalize("targetArea:Área Inventada",true));
  assertNull(TvPanelControl.normalize("action:targetAreaOn","Área Inventada"));
  assertNull(TvPanelControl.normalize("info:version","1.0.246"));
  assertNull(TvPanelControl.normalize("info:systemStatus","ok"));
  assertNull(TvPanelControl.normalize(null,true));
  assertNull(TvPanelControl.normalize("cinemaMode",null));
  // Estado interno e tema remoto nunca entram no painel.
  assertNull(TvPanelControl.normalize("seen","[]"));
  assertNull(TvPanelControl.normalize("themeVersion",3));
  assertNull(TvPanelControl.normalize("civilPhoneTvToken","x"));
 }
 @Test public void wrongTypesAreRejected() {
  assertNull(TvPanelControl.normalize("cinemaMode","true"));
  assertNull(TvPanelControl.normalize("cinemaMode",1));
  assertNull(TvPanelControl.normalize("soundVolume",true));
  assertNull(TvPanelControl.normalize("soundVolume","85"));
  assertNull(TvPanelControl.normalize("soundVolume",85.5));
  assertEquals(85,TvPanelControl.normalize("soundVolume",85.0));
  assertNull(TvPanelControl.normalize("tvEffectsMode",true));
  assertNull(TvPanelControl.normalize("action:testCivilSevere",false));
  assertNull(TvPanelControl.normalize("action:listenPhrase",true));
  assertNull(TvPanelControl.normalize("action:listenPhrase",0));
  assertNull(TvPanelControl.normalize("action:listenSound",true));
  assertNull(TvPanelControl.normalize("action:listenSound","FOO"));
 }
 @Test public void rangesAreEnforced() {
  assertNull(TvPanelControl.normalize("soundVolume",-1));
  assertNull(TvPanelControl.normalize("soundVolume",101));
  assertEquals(0,TvPanelControl.normalize("soundVolume",0));
  assertEquals(100,TvPanelControl.normalize("soundVolume",100));
  assertNull(TvPanelControl.normalize("narrationSpeed_thiago",69));
  assertNull(TvPanelControl.normalize("narrationSpeed_thiago",131));
  assertEquals(70,TvPanelControl.normalize("narrationSpeed_miro",70));
  assertEquals(130,TvPanelControl.normalize("narrationSpeed_razo",130));
  assertNull(TvPanelControl.normalize("narrationVolume_thiago",101));
  assertNull(TvPanelControl.normalize("narrationSummarySpeed",111));
  assertEquals(110,TvPanelControl.normalize("narrationSummarySpeed",110));
  assertNull(TvPanelControl.normalize("action:listenPhrase","22"));
  assertNull(TvPanelControl.normalize("action:listenPhrase","-1"));
 }
 @Test public void enumsAreEnforced() {
  // Duracao: so o conjunto da TV, padrao 20; tempos por evento intactos.
  for(int seconds:new int[]{15,20,30,60,90,120})
   assertEquals(seconds,TvPanelControl.normalize("seconds",seconds));
  assertNull(TvPanelControl.normalize("seconds",25));
  assertNull(TvPanelControl.normalize("seconds",0));
  assertEquals(2,TvPanelControl.normalize("brazilBannerModel",2));
  assertEquals(1,TvPanelControl.normalize("brazilBannerModel",1));
  assertNull(TvPanelControl.normalize("brazilBannerModel",3));
  assertNull(TvPanelControl.normalize("rainMode",3));
  assertNull(TvPanelControl.normalize("previewRainStyle",3));
  assertNull(TvPanelControl.normalize("previewRainLevel",4));
  assertEquals("SOFT",TvPanelControl.normalize("tvEffectsMode","SOFT"));
  assertNull(TvPanelControl.normalize("tvEffectsMode","full"));
  // Camila e a voz do resumo dinamico, nao um locutor das frases fixas.
  assertNull(TvPanelControl.normalize("newsNarrationVoice","camila"));
 }
 @Test public void factoryDefaultsMatchTheMap() {
  assertEquals(false,TvPanelControl.SCHEMA.get("enabled").fallback);
  assertEquals(false,TvPanelControl.SCHEMA.get("cinemaMode").fallback);
  assertEquals(true,TvPanelControl.SCHEMA.get("overlayEnabled").fallback);
  assertEquals(false,TvPanelControl.SCHEMA.get("panelRemote").fallback);
  assertEquals(true,TvPanelControl.SCHEMA.get("rainAlarmEnabled").fallback);
  assertEquals(20,TvPanelControl.SCHEMA.get("seconds").fallback);
  assertEquals(2,TvPanelControl.SCHEMA.get("rainMode").fallback);
  assertEquals(85,TvPanelControl.SCHEMA.get("soundVolume").fallback);
  assertEquals(false,TvPanelControl.SCHEMA.get("newsNarration").fallback);
  // Narracao por tipo: seis chaves, padrao ligado, so bool.
  for(String typeKey:new String[]{"narrationTypeSevereExtreme",
    "narrationTypeEarthquake","narrationTypeTsunami",
    "narrationTypeTemperature","narrationTypeMarket",
    "narrationTypeRainStorm"}){
   assertEquals(true,TvPanelControl.SCHEMA.get(typeKey).fallback);
   assertEquals(Boolean.FALSE,TvPanelControl.normalize(typeKey,false));
   assertNull(TvPanelControl.normalize(typeKey,"false"));
   assertNull(TvPanelControl.normalize(typeKey,0));
  }
  assertEquals(true,TvPanelControl.SCHEMA.get("newsNarrationSummary").fallback);
  assertEquals(90,TvPanelControl.SCHEMA.get("narrationSummarySpeed").fallback);
 }
 @Test public void schemaCoversTheWholeMap() {
  int targetAreas=0,soundCues=0,actions=0,unsupported=0;
  for(TvPanelControl.Option option:TvPanelControl.SCHEMA.values()){
   if(option.key.startsWith("targetArea:"))targetAreas++;
   if(option.key.startsWith("soundCue_"))soundCues++;
   if(option.type==TvPanelControl.Type.ACTION){
    actions++;
    if(!Boolean.TRUE.equals(option.fallback))unsupported++;
   }
  }
  assertEquals(60,targetAreas);
  assertEquals(10,soundCues);
  assertTrue(TvPanelControl.SCHEMA.containsKey("action:listenSound"));
  assertTrue(TvPanelControl.SCHEMA.containsKey("action:targetAreaOn"));
  assertTrue(TvPanelControl.SCHEMA.containsKey("action:targetAreaOff"));
  // Acoes sem equivalente programatico seguro ficam marcadas no
  // snapshot (false) em vez de fingir execucao.
  assertTrue(actions>unsupported);
  assertEquals(false,
   TvPanelControl.SCHEMA.get("action:unlinkCivilReceiver").fallback);
  assertEquals(false,
   TvPanelControl.SCHEMA.get("action:openSatelliteMap").fallback);
  assertEquals(true,
   TvPanelControl.SCHEMA.get("action:testTsunamiFullSequence").fallback);
  for(String key:new String[]{
    "targetAlerts","dailyAuto","weatherHourly","weatherSatellite",
    "brentHourly","sound","newsNarrationReplay","narrationSummaryServer",
    "globalM6IntroEnabled","cinemaRemote","overlayRemote",
    "narrationSpeed_thiago","narrationVolume_razo",
    "info:civilPhoneDiagnostic","info:lastTargetRegional",
    "info:narrationStatus","info:googleHomeLinkStatus",
    "info:frameDiagnostics","info:systemStatus"})
   assertTrue(key,TvPanelControl.SCHEMA.containsKey(key));
 }
}
