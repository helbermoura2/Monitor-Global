package top.monitorglobal.tv;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.provider.Settings;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/**
 * Painel Argos TV no celular: escopo 'panel' do relay (mesma ponte e
 * mesmo tvToken dos escopos cinema/overlay). A TV publica um snapshot
 * completo das opcoes do mapa (92 itens + 6 chaves de narracao por
 * tipo) e recebe UM comando por vez
 * {id,key,value,expiresAt}; o resultado volta no sync seguinte como
 * applied/appliedOk.
 *
 * Chaves de preferencia sao os nomes reais do SharedPreferences
 * 'monitor-tv'. Areas M5+ sao 'targetArea:<nome>' no snapshot (bool =
 * area ligada; nomes tambem em info:targetAreas) e ligam/desligam por
 * action:targetAreaOn/Off com value=nome da area. Acoes sao
 * 'action:<nome>' com value=true, exceto as com parametro string:
 * action:listenSound (categoria), action:listenPhrase (indice
 * "0".."21"; textos em info:narrationPhrases) e targetAreaOn/Off.
 * Acoes nao vao no snapshot (a allowlist do Worker so aceita
 * preferencia, targetArea:* e info:* no estado); acao sem equivalente
 * programatico seguro nesta TV (codigo de pareamento que precisa ser
 * lido na TV, tela de consulta que abriria sobre o video, microfone
 * local, desvincular destrutivo) responde appliedOk=false, sem fingir.
 * O mesmo vale para chave desconhecida, info:* (somente leitura) e
 * valor fora do tipo/faixa/enum.
 */
final class TvPanelControl {
 static final String REMOTE="panelRemote",SYNC="panelRemoteSync",
  APPLIED="panelRemoteApplied",APPLIED_OK="panelRemoteAppliedOk";
 /** Liga/desliga proprio do alarme de chuva da Liberdade (padrao ligado). */
 static final String RAIN_ALARM="rainAlarmEnabled";
 // TvNarration.PHRASES tem 22 frases fixas; literal para o schema nao
 // carregar a classe de audio (teste unitario puro).
 static final int NARRATION_PHRASES=22;

 enum Type {BOOL,INT,TEXT,ACTION,INFO}

 static final class Option {
  final String key;
  final Type type;
  /** Padrao de fabrica; em ACTION, se e executavel pelo painel. */
  final Object fallback;
  final int min,max;
  /** Valores aceitos (enum), ou null para faixa livre min..max. */
  final Set<Object> allowed;
  /** ACTION com value string validado contra 'allowed', nao bool. */
  final boolean valueAction;
  Option(String key,Type type,Object fallback,int min,int max,
         Set<Object> allowed,boolean valueAction){
   this.key=key;this.type=type;this.fallback=fallback;
   this.min=min;this.max=max;this.allowed=allowed;
   this.valueAction=valueAction;
  }
 }

 private static Option boolOpt(String key,boolean fallback){
  return new Option(key,Type.BOOL,fallback,0,0,null,false);
 }
 private static Option intOpt(String key,int fallback,int min,int max){
  return new Option(key,Type.INT,fallback,min,max,null,false);
 }
 private static Option intEnumOpt(String key,int fallback,int... values){
  Set<Object> allowed=new HashSet<>();
  int min=Integer.MAX_VALUE,max=Integer.MIN_VALUE;
  for(int value:values){allowed.add(value);min=Math.min(min,value);max=Math.max(max,value);}
  return new Option(key,Type.INT,fallback,min,max,allowed,false);
 }
 private static Option textEnumOpt(String key,String fallback,String... values){
  Set<Object> allowed=new HashSet<>();
  Collections.addAll(allowed,values);
  return new Option(key,Type.TEXT,fallback,0,0,allowed,false);
 }
 private static Option actionOpt(String key,boolean supported){
  return new Option(key,Type.ACTION,supported,0,0,null,false);
 }
 private static Option valueActionOpt(String key,String... values){
  Set<Object> allowed=new HashSet<>();
  Collections.addAll(allowed,values);
  return new Option(key,Type.ACTION,true,0,0,allowed,true);
 }
 private static Option infoOpt(String key){
  return new Option(key,Type.INFO,null,0,0,null,false);
 }
 private static void add(Map<String,Option> schema,Option option){
  schema.put(option.key,option);
 }

 // Mesmas categorias de TvSoundPattern (itens 64-73, nesta ordem do mapa).
 private static final String[] SOUND_CUES={
  "CIVIL_SEVERE","CIVIL_EXTREME","EARTHQUAKE","REGIONAL","TSUNAMI",
  "TSUNAMI_END","SUMMARY","RAIN","WEATHER","MARKET"};
 // Mesmos locutores de TvNarration.VOICES (item 77).
 private static final String[] VOICES={"thiago","miro","razo"};

 static final Map<String,Option> SCHEMA=buildSchema();

 private static Map<String,Option> buildSchema(){
  Map<String,Option> schema=new LinkedHashMap<>();
  // Grupo 1 - Geral / Inicio rapido (itens 1-8) + trava do painel.
  add(schema,boolOpt("enabled",false));                       // 1
  add(schema,actionOpt("action:overlayPermissionHelp",false));// 2 tela da TV
  add(schema,boolOpt("cinemaMode",false));                    // 3
  add(schema,boolOpt("cinemaRemote",false));                  // 4
  add(schema,actionOpt("action:pairCinema",false));       // 5 codigo na TV
  add(schema,boolOpt("overlayEnabled",true));                 // 6
  add(schema,boolOpt("overlayRemote",false));                 // 7
  add(schema,actionOpt("action:pairOverlay",false));      // 8 codigo na TV
  add(schema,boolOpt(REMOTE,false));          // trava do painel (nova)
  // Grupo 2 - Defesa Civil (itens 9-18).
  add(schema,actionOpt("action:replayLastCivil",true));       // 9
  add(schema,actionOpt("action:replayLastSevereOfficial",true));     // 10 oficial
  add(schema,actionOpt("action:replayLastExtremeOfficial",true));    // 11 oficial
  add(schema,actionOpt("action:replayLastSeverePhone",true));     // 12 celular
  add(schema,actionOpt("action:replayLastExtremePhone",true));    // 13 celular
  add(schema,infoOpt("info:civilPhoneDiagnostic"));           // 14 leitura
  add(schema,actionOpt("action:pairCivil",false));        // 15 codigo na TV
  add(schema,actionOpt("action:unlinkCivilReceiver",false));          // 16 destrutivo
  add(schema,actionOpt("action:testCivilSevere",true));       // 17
  add(schema,actionOpt("action:testCivilExtreme",true));      // 18
  // Grupo 3 - Aparencia das tarjas (itens 19-24). 'seconds' mantem o
  // padrao 20 e o conjunto da TV; tempos por evento nao mudam aqui.
  add(schema,textEnumOpt("tvEffectsMode","FULL","FULL","SOFT","OFF")); // 19
  add(schema,actionOpt("action:testAllEffects",true));           // 20
  add(schema,actionOpt("action:cancelEffectsTest",true));     // 21
  add(schema,boolOpt("globalM6IntroEnabled",true));           // 22
  // 23: 2 = Compacto (MODEL_APPROVED), 1 = Ampliado (MODEL_BACKUP).
  add(schema,intEnumOpt("brazilBannerModel",2,1,2));
  add(schema,intEnumOpt("seconds",20,15,20,30,60,90,120));    // 24
  // Grupo 4 - Sismologia e tsunami (itens 25-49).
  add(schema,boolOpt("targetAlerts",true));                   // 25
  for(String area:TargetAreaNames.ALL)                        // 26
   add(schema,boolOpt("targetArea:"+area,true));
  add(schema,valueActionOpt("action:targetAreaOn",TargetAreaNames.ALL));
  add(schema,valueActionOpt("action:targetAreaOff",TargetAreaNames.ALL));
  add(schema,infoOpt("info:targetAreas"));                    // 26 nomes
  add(schema,actionOpt("action:replayRegionalM5",true));          // 27
  add(schema,infoOpt("info:lastTargetRegional"));             // 28 leitura
  add(schema,actionOpt("action:testRegionalM5",true));            // 29
  add(schema,actionOpt("action:replayTsunami",true));         // 30
  add(schema,actionOpt("action:replayM6",true));              // 31
  add(schema,actionOpt("action:replayBrazilQuake",true));          // 32
  add(schema,actionOpt("action:biggestToday",true));          // 33
  add(schema,actionOpt("action:replayYesterdaySummary",true));         // 34
  add(schema,boolOpt("dailyAuto",true));                      // 35
  add(schema,actionOpt("action:testMapYelizovo",true));      // 36
  add(schema,actionOpt("action:testM6Intro",true));           // 37
  add(schema,actionOpt("action:testBrazilBanner",true));      // 38
  add(schema,actionOpt("action:testTsunamiRed",true));     // 39
  add(schema,actionOpt("action:testTsunamiOrange",true));    // 40
  add(schema,actionOpt("action:testTsunamiYellow",true));       // 41
  add(schema,actionOpt("action:testTsunamiInfo",true)); // 42
  add(schema,actionOpt("action:testTsunamiAll",true));         // 43
  add(schema,actionOpt("action:testQuakeTsunamiIndication",true));      // 44
  add(schema,actionOpt("action:testRevisionM72M69",true));          // 45
  add(schema,actionOpt("action:testTsunamiWarning",true));           // 46
  add(schema,actionOpt("action:testTsunamiEnd",true));        // 47
  add(schema,actionOpt("action:testTsunamiNoThreat",true));   // 48
  add(schema,actionOpt("action:testTsunamiFullSequence",true));          // 49
  // Grupo 5 - Meteorologia, chuva e satelite (itens 50-58) + alarme.
  add(schema,boolOpt("weatherHourly",true));                  // 50
  add(schema,actionOpt("action:weatherNow",true));            // 51
  add(schema,boolOpt("weatherSatellite",true));               // 52
  add(schema,actionOpt("action:openSatelliteMap",false));     // 53 tela
  add(schema,actionOpt("action:openSupercell",false));        // 54 tela
  add(schema,actionOpt("action:weatherAiNow",false));        // 55 tela
  add(schema,intEnumOpt("rainMode",2,0,1,2));                 // 56
  add(schema,boolOpt(RAIN_ALARM,true));       // alarme Liberdade (novo)
  add(schema,intEnumOpt("previewRainStyle",2,0,1,2));         // 57 estilo
  add(schema,intEnumOpt("previewRainLevel",2,0,1,2,3));       // 57 nivel
  add(schema,actionOpt("action:testRainFullscreen",true));    // 57 teste
  add(schema,actionOpt("action:testRainCard",true));          // 58
  // Grupo 6 - Mercado (itens 59-61).
  add(schema,boolOpt("brentHourly",true));                    // 59
  add(schema,actionOpt("action:testBrentCard",true));             // 60
  add(schema,actionOpt("action:brentNow",true));            // 61
  // Grupo 7 - Sons dos avisos (itens 62-74).
  add(schema,boolOpt("sound",true));                          // 62
  add(schema,intOpt("soundVolume",85,0,100));                 // 63
  add(schema,actionOpt("action:restoreSoundVolume",true));      // 63 restaurar
  for(String cue:SOUND_CUES)                                  // 64-73
   add(schema,boolOpt("soundCue_"+cue,true));
  add(schema,valueActionOpt("action:listenSound",SOUND_CUES)); // 74 ouvir
  // Grupo 8 - Narracao / Central de Audio (itens 75-85).
  add(schema,boolOpt("newsNarration",false));                 // 75
  // 76: sem padrao proprio; segue a narracao ao vivo ate ser mexido.
  add(schema,boolOpt("newsNarrationReplay",false));
  // Narracao por tipo (2026-12-23): seis chaves independentes, padrao
  // ligado; desligar severo/extremo nao silencia os outros tipos.
  // Literais espelhando TvNarration.TYPE_KEYS: o schema nao carrega a
  // classe de audio (teste unitario puro, mesmo motivo das frases).
  for(String typeKey:new String[]{"narrationTypeSevereExtreme",
    "narrationTypeEarthquake","narrationTypeTsunami",
    "narrationTypeTemperature","narrationTypeMarket",
    "narrationTypeRainStorm"})
   add(schema,boolOpt(typeKey,true));
  add(schema,textEnumOpt("newsNarrationVoice","thiago",
   "thiago","miro","razo"));                                  // 77
  for(String voice:VOICES){
   add(schema,intOpt("narrationSpeed_"+voice,90,70,130));     // 78 por locutor
   add(schema,intOpt("narrationVolume_"+voice,85,0,100));     // 79 por locutor
  }
  add(schema,actionOpt("action:restoreNarrationDefaults",true));   // 80
  add(schema,boolOpt("newsNarrationSummary",true));           // 81
  add(schema,boolOpt("narrationSummaryServer",true));         // 82
  add(schema,intOpt("narrationSummarySpeed",90,70,110));      // 83
  String[] phraseIndexes=new String[NARRATION_PHRASES];
  for(int i=0;i<NARRATION_PHRASES;i++)phraseIndexes[i]=String.valueOf(i);
  add(schema,valueActionOpt("action:listenPhrase",phraseIndexes)); // 84
  add(schema,actionOpt("action:stopPhraseTest",true));     // 84 parar
  add(schema,infoOpt("info:narrationPhrases"));               // 84 textos
  add(schema,infoOpt("info:narrationStatus"));                // 85 leitura
  // Grupo 9 - Dispositivos e voz (itens 86-89).
  add(schema,actionOpt("action:alexaCode",false));        // 86 codigo na TV
  add(schema,actionOpt("action:googleHomeCode",false));   // 87 codigo na TV
  add(schema,actionOpt("action:checkGoogleHome",true));   // 88 consulta
  add(schema,infoOpt("info:googleHomeLinkStatus"));           // 88 resultado
  add(schema,infoOpt("info:alexaLinked"));
  add(schema,infoOpt("info:alexaStatus"));
  add(schema,actionOpt("action:testSpeechRecognition",false)); // 89 mic
  // Grupo 10 - Sistema e diagnostico (itens 90-92).
  add(schema,actionOpt("action:checkUpdate",true));   // 90 consulta
  add(schema,infoOpt("info:updateStatus"));                   // 90 resultado
  add(schema,infoOpt("info:frameDiagnostics"));               // 91 leitura
  add(schema,infoOpt("info:systemStatus"));                   // 92 leitura
  add(schema,infoOpt("info:version"));
  add(schema,infoOpt("info:versionCode"));
  add(schema,infoOpt("info:overlayPermission"));
  add(schema,infoOpt("info:civilPhonePaired"));
  add(schema,infoOpt("info:lastCheck"));
  add(schema,infoOpt("info:status"));
  add(schema,infoOpt("info:sourceHealth"));
  add(schema,infoOpt("info:weatherStatus"));
  add(schema,infoOpt("info:rainStatus"));
  add(schema,infoOpt("info:rainAlarmStatus"));
  add(schema,infoOpt("info:satelliteStatus"));
  add(schema,infoOpt("info:brentStatus"));
  add(schema,infoOpt("info:stormStatus"));
  add(schema,infoOpt("info:soundStatus"));
  return Collections.unmodifiableMap(schema);
 }

 /** Acoes que disparam a MESMA acao MonitorService dos botoes da TV. */
 private static final Map<String,String> SERVICE_ACTIONS=buildServiceActions();
 private static Map<String,String> buildServiceActions(){
  Map<String,String> actions=new HashMap<>();
  actions.put("action:replayLastCivil",MonitorService.REPLAY_CIVIL_LAST);
  actions.put("action:replayLastSevereOfficial",MonitorService.REPLAY_CIVIL_SEVERE);
  actions.put("action:replayLastExtremeOfficial",MonitorService.REPLAY_CIVIL_EXTREME);
  actions.put("action:replayLastSeverePhone",MonitorService.REPLAY_PHONE_SEVERE);
  actions.put("action:replayLastExtremePhone",MonitorService.REPLAY_PHONE_EXTREME);
  actions.put("action:testCivilSevere",MonitorService.TEST_CIVIL_SEVERE);
  actions.put("action:testCivilExtreme",MonitorService.TEST_CIVIL_EXTREME);
  actions.put("action:testAllEffects",MonitorService.TEST+"_EFFECTS");
  actions.put("action:cancelEffectsTest",MonitorService.TEST+"_EFFECTS_CANCEL");
  actions.put("action:replayRegionalM5",MonitorService.REPLAY_TARGET);
  actions.put("action:testRegionalM5",MonitorService.TEST+"_TARGET");
  actions.put("action:replayTsunami",MonitorService.REPLAY_TSUNAMI);
  actions.put("action:replayM6",MonitorService.REPLAY_M6);
  actions.put("action:replayBrazilQuake",MonitorService.REPLAY_BRAZIL);
  actions.put("action:biggestToday",MonitorService.SUMMARY_TODAY);
  actions.put("action:replayYesterdaySummary",MonitorService.SUMMARY_REPLAY);
  actions.put("action:testMapYelizovo",MonitorService.TEST+"_SEISMIC_INSET");
  actions.put("action:testM6Intro",MonitorService.TEST+"_M6_INTRO");
  actions.put("action:testBrazilBanner",MonitorService.TEST+"_BRAZIL");
  actions.put("action:testTsunamiRed",MonitorService.TEST+"_LAB_WARNING");
  actions.put("action:testTsunamiOrange",MonitorService.TEST+"_LAB_ADVISORY");
  actions.put("action:testTsunamiYellow",MonitorService.TEST+"_LAB_WATCH");
  actions.put("action:testTsunamiInfo",MonitorService.TEST+"_LAB_INFORMATION");
  actions.put("action:testTsunamiAll",MonitorService.TEST+"_LAB_ALL");
  actions.put("action:testQuakeTsunamiIndication",MonitorService.TEST);
  actions.put("action:testRevisionM72M69",MonitorService.TEST_REVISION);
  actions.put("action:testTsunamiWarning",MonitorService.TEST_TSUNAMI);
  actions.put("action:testTsunamiEnd",MonitorService.TEST_END);
  actions.put("action:testTsunamiNoThreat",MonitorService.TEST_NO_THREAT);
  actions.put("action:testTsunamiFullSequence",MonitorService.TEST_SEQUENCE);
  actions.put("action:weatherNow",MonitorService.WEATHER_NOW);
  actions.put("action:testRainFullscreen",MonitorService.TEST+"_STORM");
  actions.put("action:testRainCard",MonitorService.TEST+"_RAIN");
  actions.put("action:testBrentCard",MonitorService.TEST+"_BRENT");
  actions.put("action:brentNow",MonitorService.CHECK_BRENT);
  return Collections.unmodifiableMap(actions);
 }

 private TvPanelControl(){}

 /** Valor normalizado do comando, ou null se chave/tipo/faixa/enum invalidos. */
 static Object normalize(String key,Object value){
  if(key==null||value==null)return null;
  Option option=SCHEMA.get(key);
  if(option==null)return null;
  switch(option.type){
   case BOOL:
    return value instanceof Boolean?value:null;
   case INT:{
    Integer number=asInt(value);
    if(number==null||number<option.min||number>option.max)return null;
    if(option.allowed!=null&&!option.allowed.contains(number))return null;
    return number;
   }
   case TEXT:
    return value instanceof String&&option.allowed.contains(value)?value:null;
   case ACTION:
    if(option.valueAction)
     return value instanceof String&&option.allowed.contains(value)?value:null;
    return Boolean.TRUE.equals(value)?Boolean.TRUE:null;
   default: // INFO e somente leitura
    return null;
  }
 }
 private static Integer asInt(Object value){
  if(value instanceof Integer||value instanceof Short||value instanceof Byte)
   return ((Number)value).intValue();
  if(value instanceof Long){
   long number=(Long)value;
   return number>=Integer.MIN_VALUE&&number<=Integer.MAX_VALUE?(int)number:null;
  }
  if(value instanceof Double||value instanceof Float){
   double number=((Number)value).doubleValue();
   return Double.isFinite(number)&&number==Math.rint(number)
    &&number>=Integer.MIN_VALUE&&number<=Integer.MAX_VALUE?(int)number:null;
  }
  return null;
 }

 /** Snapshot completo: todas as chaves do schema + info:* somente leitura. */
 static JSONObject snapshot(Context context){
  SharedPreferences prefs=Prefs.get(context);
  JSONObject state=new JSONObject();
  Set<String> disabledAreas=prefs.getStringSet(
   "disabledTargetAreas",Collections.emptySet());
  try{
   for(Option option:SCHEMA.values()){
    switch(option.type){
     case BOOL:state.put(option.key,boolValue(prefs,option,disabledAreas));break;
     case INT:state.put(option.key,intValue(prefs,option));break;
     case TEXT:state.put(option.key,textValue(prefs,option));break;
     case ACTION:break; // acao nao vai no estado; so preferencia/info
     case INFO:break; // preenchido em putInfo
    }
   }
   putInfo(context,prefs,state);
  }catch(JSONException ignored){}
  return state;
 }
 private static boolean boolValue(SharedPreferences prefs,Option option,
                                  Set<String> disabledAreas){
  if(option.key.startsWith("targetArea:"))
   return !disabledAreas.contains(
    option.key.substring("targetArea:".length()));
  if("newsNarrationReplay".equals(option.key))
   return prefs.getBoolean(option.key,prefs.getBoolean("newsNarration",false));
  return prefs.getBoolean(option.key,(Boolean)option.fallback);
 }
 private static int intValue(SharedPreferences prefs,Option option){
  int raw=prefs.getInt(option.key,(Integer)option.fallback);
  if(option.allowed!=null)
   return option.allowed.contains(raw)?raw:(Integer)option.fallback;
  return Math.max(option.min,Math.min(option.max,raw));
 }
 private static String textValue(SharedPreferences prefs,Option option){
  String raw=prefs.getString(option.key,(String)option.fallback);
  return option.allowed.contains(raw)?raw:(String)option.fallback;
 }
 private static String cap(String value){
  if(value==null)return "";
  return value.length()<=600?value:value.substring(0,600);
 }
 private static void putInfo(Context context,SharedPreferences prefs,
                             JSONObject state)throws JSONException{
  state.put("info:version",BuildConfig.VERSION_NAME);
  state.put("info:versionCode",BuildConfig.VERSION_CODE);
  state.put("info:overlayPermission",Settings.canDrawOverlays(context));
  state.put("info:civilPhonePaired",TvCivilPhoneRelay.paired(context));
  state.put("info:lastCheck",prefs.getLong("lastCheck",0));
  state.put("info:status",cap(prefs.getString("status","Aguardando configuração")));
  state.put("info:sourceHealth",
   cap(prefs.getString("sourceHealth","Fontes ainda não verificadas")));
  state.put("info:weatherStatus",cap(prefs.getString("weatherStatus",
   "Liberdade: previsão aguardando consulta")));
  state.put("info:rainStatus",
   cap(prefs.getString("rainStatus","Chuva: aguardando consulta")));
  state.put("info:rainAlarmStatus",prefs.getBoolean(RAIN_ALARM,true)
   ?cap(prefs.getString("rainAlarmStatus",
     "Liberdade: alarme de chuva aguardando consulta"))
   :"Alarme de chuva da Liberdade desligado nesta TV.");
  state.put("info:satelliteStatus",cap(prefs.getString("satelliteStatus",
   "Satélite: aguardando atualização")));
  state.put("info:brentStatus",
   cap(prefs.getString("brentStatus","Aguardando cotação real")));
  state.put("info:stormStatus",cap(prefs.getString("stormStatus",
   "Monitor de tempestades: aguardando consulta")));
  state.put("info:soundStatus",
   cap(prefs.getString("soundStatus","Nenhum teste de som executado.")));
  state.put("info:narrationStatus",cap(prefs.getString("narrationStatus",
   "Nenhum teste de voz executado.")));
  state.put("info:updateStatus",cap(prefs.getString("updateStatus",
   "Aguardando verificação de atualização")));
  state.put("info:alexaLinked",prefs.getBoolean("alexaLinked",false));
  state.put("info:alexaStatus",cap(prefs.getString("alexaStatus","")));
  state.put("info:googleHomeLinkStatus",cap(prefs.getString(
   "googleHomeLinkStatus","Ainda não verificado pelo painel.")));
  state.put("info:lastTargetRegional",
   cap(RegionalReplayDetails.detail(Prefs.lastTarget(context))));
  JSONArray areas=new JSONArray();
  for(String area:TargetAreaNames.ALL)areas.put(area);
  state.put("info:targetAreas",areas.toString());
  JSONArray phrases=new JSONArray();
  for(String phrase:TvNarration.PHRASES)phrases.put(phrase);
  state.put("info:narrationPhrases",phrases.toString());
  state.put("info:frameDiagnostics",
   cap(RuntimeDiagnostics.frameSnapshot().toString()));
  state.put("info:civilPhoneDiagnostic",cap(civilPhoneDiagnostic(context,prefs)));
  state.put("info:systemStatus",cap(systemStatus(context,prefs)));
 }
 private static String civilPhoneDiagnostic(Context context,SharedPreferences prefs){
  long poll=prefs.getLong("civilPhoneLastPollAt",0);
  long shown=prefs.getLong("civilPhoneLastDisplayedAt",0);
  return "Receptor: "+(TvCivilPhoneRelay.paired(context)?"VINCULADO":"NÃO VINCULADO")
   +"\nMonitoramento: "+(prefs.getBoolean("enabled",false)?"ATIVO":"DESATIVADO")
   +"\nÚltima consulta: "+(poll>0?BrDates.dateTime(poll):"NENHUMA")
   +"\nResultado: "+prefs.getString("civilPhoneLastPollStatus","Ainda não consultado")
   +"\nÚltima tarja exibida: "+(shown>0?BrDates.dateTime(shown):"NENHUMA")
   +"\nEstado da exibição: "
   +prefs.getString("civilPhoneLastDisplayStatus","Não há confirmação local");
 }
 private static String systemStatus(Context context,SharedPreferences prefs){
  return (Settings.canDrawOverlays(context)
    ?"✓ Permissão de sobreposição ativa":"! Sobreposição bloqueada · use Autorizar na TV")
   +"\n"+(prefs.getBoolean("enabled",false)
    ?"✓ Monitoramento ativado":"• Monitoramento desativado")
   +"\n"+prefs.getString("status","Aguardando configuração")
   +"\nFONTES: "+prefs.getString("sourceHealth","Fontes ainda não verificadas");
 }

 /**
  * Aplica um comando ja vindo do relay. Retorna false (appliedOk=false)
  * para valor invalido, acao sem equivalente seguro, replay sem registro
  * salvo, Modo Cinema bloqueando a acao ou falha ao disparar o servico.
  */
 static boolean apply(Context context,String key,Object rawValue){
  Object value=normalize(key,rawValue);
  if(value==null)return false;
  Option option=SCHEMA.get(key);
  if(option.type==Type.ACTION)return applyAction(context,key,value);
  SharedPreferences prefs=Prefs.get(context);
  if(key.startsWith("targetArea:"))
   return setTargetArea(context,
    key.substring("targetArea:".length()),(Boolean)value);
  boolean cinemaBefore=CinemaMode.enabled(context);
  SharedPreferences.Editor editor=prefs.edit();
  switch(key){
   case "cinemaRemote":
    editor.putBoolean(key,(Boolean)value).putBoolean(CinemaMode.SYNC,true);break;
   case "overlayRemote":
    editor.putBoolean(key,(Boolean)value).putBoolean(OverlayMode.SYNC,true);break;
   case REMOTE:
    editor.putBoolean(key,(Boolean)value).putBoolean(SYNC,true);break;
   case "targetAlerts":
    editor.putBoolean(key,(Boolean)value).putBoolean("targetsReady",false)
     .putLong("targetSettingsRevision",System.currentTimeMillis());break;
   case "newsNarration":{
    // Mesmo efeito do switch da TV: o replay guarda o estado historico.
    boolean historical=prefs.getBoolean(
     TvNarration.REPLAY_PREF,TvNarration.enabled(context));
    editor.putBoolean(TvNarration.REPLAY_PREF,historical)
     .putBoolean(key,(Boolean)value);
    break;
   }
   default:
    if(option.type==Type.BOOL)editor.putBoolean(key,(Boolean)value);
    else if(option.type==Type.INT)editor.putInt(key,(Integer)value);
    else editor.putString(key,(String)value);
  }
  editor.apply();
  // Efeitos colaterais espelhando os switches/botoes da TV.
  switch(key){
   case "enabled":
    // Ligar: servico retoma o polling. Desligar: o MonitorService para
    // depois de confirmar o comando no sync (pollPanel), para o ack nao
    // se perder com a morte do servico.
    if((Boolean)value)startServiceAction(context,MonitorService.START);
    break;
   case "cinemaMode":
    if(cinemaBefore!=(Boolean)value)
     new CinemaStatusPopup(context).show((Boolean)value);
    break;
   case "sound":
    if(!(Boolean)value)TvSounds.stop();
    break;
   case "soundVolume":
    TvSounds.stopPreview();
    break;
   case "newsNarration":
   case "newsNarrationReplay":
   case "newsNarrationVoice":
    TvNarration.stop();
    break;
   case "weatherHourly":
   case "weatherSatellite":
   case "rainMode":
   case RAIN_ALARM:
   case "brentHourly":
   case "dailyAuto":
    if(prefs.getBoolean("enabled",false))
     startServiceAction(context,MonitorService.START);
    break;
   default:
    if(key.startsWith("narrationType")&&!(Boolean)value)TvNarration.stop();
    else if(key.startsWith("soundCue_")&&!(Boolean)value)TvSounds.stopPreview();
    else if(key.startsWith("narrationSpeed_")
      ||key.startsWith("narrationVolume_")
      ||"narrationSummarySpeed".equals(key))
     TvNarration.refreshControls(context);
  }
  return true;
 }

 private static boolean startServiceAction(Context context,String action){
  try{
   context.startService(new Intent(context,MonitorService.class).setAction(action));
   return true;
  }catch(RuntimeException unavailable){
   return false;
  }
 }

 private static boolean applyAction(Context context,String key,Object value){
  Option option=SCHEMA.get(key);
  if(!Boolean.TRUE.equals(option.fallback))return false; // sem equivalente seguro
  String serviceAction=SERVICE_ACTIONS.get(key);
  if(serviceAction!=null){
   // O MonitorService bloqueia qualquer acao fora do START no Modo
   // Cinema; responder false e o resultado honesto desse bloqueio.
   if(CinemaMode.enabled(context))return false;
   if(!replayAvailable(context,key))return false;
   return startServiceAction(context,serviceAction);
  }
  switch(key){
   case "action:restoreSoundVolume":
    Prefs.get(context).edit().putInt("soundVolume",85).apply();
    TvSounds.stopPreview();
    return true;
   case "action:restoreNarrationDefaults":{
    String voice=TvNarration.voice(context);
    Prefs.get(context).edit().putInt("narrationSpeed_"+voice,100)
     .putInt("narrationVolume_"+voice,85).apply();
    TvNarration.refreshControls(context);
    return true;
   }
   case "action:listenPhrase":{
    if(TvNarration.volume(context,TvNarration.voice(context))==0)return false;
    TvNarration.announce(context,TvPanelControl.class,
     TvNarration.PHRASES[Integer.parseInt((String)value)],true);
    return true;
   }
   case "action:listenSound":{
    TvSoundPattern cue=TvSoundPattern.valueOf((String)value);
    // Mesmo caminho do botao Ouvir; com som/categoria/volume desligados
    // nada toca e o motivo fica em info:soundStatus.
    TvSounds.test(context,cue);
    return TvSounds.enabled(context,cue);
   }
   case "action:targetAreaOn":
    return setTargetArea(context,(String)value,true);
   case "action:targetAreaOff":
    return setTargetArea(context,(String)value,false);
   case "action:stopPhraseTest":
    TvNarration.stop();
    return true;
   case "action:checkGoogleHome":
    checkGoogleHomeLink(context);
    return true;
   case "action:checkUpdate":
    checkOfficialUpdate(context);
    return true;
   default:
    return false;
  }
 }

 /** Liga/desliga uma area M5+, com o mesmo efeito do dialogo da TV. */
 private static boolean setTargetArea(Context context,String area,boolean on){
  SharedPreferences prefs=Prefs.get(context);
  Set<String> disabled=new HashSet<>(prefs.getStringSet(
   "disabledTargetAreas",Collections.emptySet()));
  if(on)disabled.remove(area);else disabled.add(area);
  prefs.edit().putStringSet("disabledTargetAreas",disabled)
   .putBoolean("targetsReady",false)
   .putLong("targetSettingsRevision",System.currentTimeMillis()).apply();
  return true;
 }

 /** Replay sem registro salvo nao dispara: mesmo pre-cheque dos botoes. */
 private static boolean replayAvailable(Context context,String key){
  switch(key){
   case "action:replayLastCivil":
    return CivilLatestReplay.last(context)!=null;
   case "action:replayLastSevereOfficial":
    return CivilReplayStore.last(context,CivilReplayStore.SEVERE)!=null;
   case "action:replayLastExtremeOfficial":
    return CivilReplayStore.last(context,CivilReplayStore.EXTREME)!=null;
   case "action:replayLastSeverePhone":
    return CivilPhoneHistory.last(context,CivilReplayStore.SEVERE)!=null;
   case "action:replayLastExtremePhone":
    return CivilPhoneHistory.last(context,CivilReplayStore.EXTREME)!=null;
   case "action:replayRegionalM5":
    return RegionalReplayDetails.eligible(Prefs.lastTarget(context));
   case "action:replayTsunami":
    return Prefs.lastTsunamiReplay(context)!=null;
   default:
    return true;
  }
 }

 /** Consulta disparada; o resultado aparece em info:googleHomeLinkStatus. */
 private static void checkGoogleHomeLink(Context context){
  Context app=context.getApplicationContext();
  new Thread(()->{
   String message;
   try{
    message=AlexaLinkClient.googleLinkStatusText(app);
   }catch(Exception error){
    message="Não foi possível consultar o estado do vínculo Google Home. "
     +"O Worker pode ainda não ter sido publicado com o diagnóstico. Detalhe: "
     +error.getClass().getSimpleName();
   }
   Prefs.get(app).edit().putString("googleHomeLinkStatus",message).apply();
  },"argos-panel-google-home").start();
 }

 /**
  * So a verificacao do canal oficial; baixar/instalar continua exigindo
  * a confirmacao na TV (OfficialUpdater). Resultado em info:updateStatus.
  */
 private static void checkOfficialUpdate(Context context){
  Context app=context.getApplicationContext();
  new Thread(()->{
   String message;
   try{
    JSONObject config=OfficialConfig.read();
    OfficialConfig.applyTheme(app,config);
    OfficialConfig.Release release=OfficialConfig.release(config);
    if(!release.enabled)
     message="Canal oficial ainda sem atualização publicada.";
    else if(TrustPolicy.newer(BuildConfig.VERSION_CODE,release.code))
     message="Atualização oficial "+release.version+" disponível. "
      +"Abra Verificar atualização oficial na TV para baixar e confirmar a instalação.";
    else
     message="Instalada: "+BuildConfig.VERSION_NAME
      +" · Publicada no canal oficial: "+release.version
      +" · nenhum APK mais recente neste canal.";
   }catch(Exception error){
    message="Não foi possível consultar o canal oficial pelo painel. "
     +"Confira a conexão da TV.";
   }
   Prefs.get(app).edit().putString("updateStatus",message).apply();
  },"argos-panel-update-check").start();
 }
}
