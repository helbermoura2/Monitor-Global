package top.monitorglobal.tv;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.BooleanSupplier;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Estados de criticidade do CGE São Paulo (ordem do Helber,
 * 2026-12-22): observação, atenção, alerta e alerta máximo de
 * alagamentos/deslizamentos por zona/marginal e subprefeitura, mais
 * atenção para altas temperaturas. A fonte é o Worker
 * /cge-bulletins (texto oficial dos boletins, cache de 120 s; não há
 * API oficial de estados). Consulta a cada ~3 min com a tela ligada
 * e só entra na fila serial em L quando o stateKey muda — o mesmo
 * estado nunca repete. Primeira leitura com estado acima de
 * observação entra uma vez; término (volta à observação) também é
 * mudança e entra. Falha da fonte só deixa status honesto: nenhum
 * estado é afirmado, e ausência de menção nunca vira "sem risco".
 */
final class CgeStateMonitor {
 static final long DURATION=15000L; // tempo de boletim firmado
 private static final long INTERVAL=3*60000L;
 private static final String URL=
  "https://black-sky-9ba0.terrestre.workers.dev/cge-bulletins";
 private final Context context;
 private final BooleanSupplier allowed;
 private final RainOverlay overlay;
 private final WeatherSatelliteSequence satellite;
 private final Handler main=new Handler(Looper.getMainLooper());
 private ExecutorService worker;
 private boolean busy,closed;
 private long nextRead;
 private volatile HttpURLConnection connection;

 CgeStateMonitor(Context context,BooleanSupplier allowed,
     RainOverlay overlay,WeatherSatelliteSequence satellite){
  this.context=context;this.allowed=allowed;
  this.overlay=overlay;this.satellite=satellite;
 }

 private boolean screen(){
  PowerManager p=context.getSystemService(PowerManager.class);
  return p==null||p.isInteractive();
 }
 private boolean enabled(){
  return Prefs.get(context).getBoolean("cgeStates",true);
 }
 private boolean satelliteEnabled(){
  return Prefs.get(context).getBoolean("weatherSatellite",true);
 }

 void tick(){
  if(closed||busy||!enabled()||!screen()||!allowed.getAsBoolean())return;
  if(SystemClock.elapsedRealtime()<nextRead)return;
  nextRead=SystemClock.elapsedRealtime()+INTERVAL;
  busy=true;
  if(worker==null)worker=Executors.newSingleThreadExecutor();
  worker.execute(()->{
   JSONObject received=null;
   try{received=read();}catch(Exception ignored){}
   final JSONObject data=received;
   main.post(()->{
    busy=false;
    if(closed||!enabled())return;
    SharedPreferences prefs=Prefs.get(context);
    if(data==null||!data.optBoolean("ok")){
     prefs.edit().putString("cgeStateStatus",
      "CGE: estados indisponíveis nesta consulta. Isso não confirma ausência de risco.")
      .apply();
     return;
    }
    String key=data.optString("stateKey","");
    JSONArray states=data.optJSONArray("states");
    if(states==null)return;
    String previous=prefs.getString("cgeStateKey",null);
    prefs.edit().putString("cgeStateStatus",statusText(states)).apply();
    if(key.equals(previous))return; // mesmo estado: nunca repete
    boolean anyAbove=false;
    for(int i=0;i<states.length();i++){
     JSONObject s=states.optJSONObject(i);
     if(s!=null&&!"observacao".equals(s.optString("level")))anyAbove=true;
    }
    // Primeira leitura toda em observação só semeia a chave.
    if(previous==null&&!anyAbove){
     prefs.edit().putString("cgeStateKey",key).apply();
     return;
    }
    if(!screen()||!allowed.getAsBoolean())return; // tenta no próximo ciclo
    String title=title(states);
    String detail=detail(states);
    String narration=narration(states);
    String cgeJson=cgeJson(title,states,data.optLong("consultedAt",0));
    if(satelliteEnabled())satellite.prepare(true);
    boolean shown=overlay.showCgeState(title,detail,narration,cgeJson,
     satelliteEnabled()?this::frame:null,satellite::loading);
    if(!shown){if(satelliteEnabled())satellite.cancel();return;}
    if(satelliteEnabled())
     overlay.satelliteSource(this::frame,satellite::loading);
    // Enfileirado na fila serial = exibição garantida na sua vez;
    // a chave marca aqui para o próximo ciclo não repetir.
    prefs.edit().putString("cgeStateKey",key).apply();
    Prefs.status(context,title+" · São Paulo · CGE.");
   });
  });
 }

 /** Frame satelite+IR de Sao Paulo vivo: se a busca preparada
  *  falhou/expirou enquanto o CGE esperava na fila serial, o
  *  supplier re-prepara em vez de entregar null pra sempre --
  *  era assim que o mapa sumia da lateral (sem frame, sem
  *  reserva, frame tardio recusado). Prepare vivo/com frame
  *  valido e reaproveitado pela propria sequencia. */
 private long lastFramePrepare;
 private WeatherSatelliteClient.Frame frame(){
  WeatherSatelliteClient.Frame current=satellite.currentFrame();
  long now=SystemClock.elapsedRealtime();
  // Teto de re-preparo: fonte falhando rapido nao vira martelo
  // de rede durante o slot; 20 s cobre a fila + o poll tardio.
  if(current==null&&!satellite.loading()&&satelliteEnabled()
     &&now-lastFramePrepare>=20000L){
   lastFramePrepare=now;
   satellite.prepare(true);
  }
  return current;
 }
 private JSONObject read()throws Exception{
  HttpURLConnection c=(HttpURLConnection)new URL(URL).openConnection();
  connection=c;
  c.setConnectTimeout(8000);c.setReadTimeout(18000);
  c.setInstanceFollowRedirects(false);
  c.setRequestProperty("Accept","application/json");
  c.setRequestProperty("User-Agent","MonitorGlobalTV/"+BuildConfig.VERSION_NAME);
  try{
   if(c.getResponseCode()!=200)throw new IOException("Unavailable");
   ByteArrayOutputStream bytes=new ByteArrayOutputStream();
   try(InputStream in=c.getInputStream()){
    byte[] b=new byte[8192];int n;
    while((n=in.read(b))!=-1){
     if(bytes.size()+n>200000)throw new IOException("Response too large");
     bytes.write(b,0,n);
    }
   }
   return new JSONObject(bytes.toString(StandardCharsets.UTF_8.name()));
  }finally{
   c.disconnect();
   if(connection==c)connection=null;
  }
 }

 /** Estados estruturados pro fio (cgeJson): o host desenha a
  *  tarja CGE premium do core e os cards da lateral a partir
  *  disto, sem parsear texto agrupado. consultedAt e o horario
  *  real da consulta ao Worker -- nao e validade nem emissao do
  *  boletim, e nenhum dos dois e inventado. */
 static String cgeJson(String title,JSONArray states,long consultedAt){
  try{
   JSONObject out=new JSONObject();
   out.put("title",title);
   out.put("source","CGE \u00b7 Prefeitura de São Paulo");
   if(consultedAt>0)out.put("consultedAt",consultedAt);
   JSONArray clean=new JSONArray();
   for(int i=0;i<states.length()&&clean.length()<40;i++){
    JSONObject s=states.optJSONObject(i);
    if(s==null)continue;
    JSONObject o=new JSONObject();
    o.put("kind",s.optString("kind"));
    o.put("area",s.optString("area"));
    o.put("level",s.optString("level"));
    if(!s.optString("since").isEmpty())
     o.put("since",s.optString("since"));
    clean.put(o);
   }
   out.put("states",clean);
   String json=out.toString();
   return json.length()<=4000?json:"";
  }catch(Exception e){return "";}
 }
 private static String levelLabel(String level){
  switch(level){
   case "emergencia":return "EMERGÊNCIA";
   case "alerta_maximo":return "ALERTA MÁXIMO";
   case "alerta":return "ALERTA";
   case "atencao":return "ATENÇÃO";
   default:return "OBSERVAÇÃO";
  }
 }
 private static String kindLabel(String kind){
  switch(kind){
   case "deslizamento":return "deslizamentos";
   case "temperatura":return "altas temperaturas";
   case "temperatura_baixa":return "baixas temperaturas";
   case "umidade":return "baixa umidade do ar";
   default:return "alagamentos";
  }
 }
 private static int rank(String level){
  switch(level){
   case "emergencia":return 0;
   case "alerta_maximo":return 1;
   case "alerta":return 2;
   case "atencao":return 3;
   default:return 4;
  }
 }
 /** Título da tarja: maior estado vigente, sem inventar severidade. */
 static String title(JSONArray states){
  String best="observacao",kind="alagamento";
  for(int i=0;i<states.length();i++){
   JSONObject s=states.optJSONObject(i);if(s==null)continue;
   if(rank(s.optString("level"))<rank(best)){
    best=s.optString("level");kind=s.optString("kind");
   }
  }
  if("observacao".equals(best))
   return "CGE · São Paulo volta à observação";
  return "CGE · "+levelLabel(best)+" para "+kindLabel(kind)
   +" em São Paulo";
 }
 /** Lateral DETALHES: áreas agrupadas por estado, com desde quando. */
 static String detail(JSONArray states){
  Map<String,List<String>> groups=new LinkedHashMap<>();
  for(String level:new String[]{"emergencia","alerta_maximo","alerta","atencao","observacao"})
   groups.put(level,new ArrayList<>());
  for(int i=0;i<states.length();i++){
   JSONObject s=states.optJSONObject(i);if(s==null)continue;
   String area=s.optString("area"),since=s.optString("since");
   String kind=s.optString("kind");
   String line=area+("temperatura".equals(kind)
     ?" (altas temperaturas)":"temperatura_baixa".equals(kind)
     ?" (baixas temperaturas)":"umidade".equals(kind)
     ?" (baixa umidade do ar)":"")
    +(since.isEmpty()?"":" · desde "+since);
   List<String> group=groups.get(s.optString("level"));
   if(group!=null&&!area.isEmpty())group.add(line);
  }
  StringBuilder out=new StringBuilder();
  for(Map.Entry<String,List<String>> e:groups.entrySet()){
   if(e.getValue().isEmpty())continue;
   if(out.length()>0)out.append('\n');
   out.append(levelLabel(e.getKey())).append(": ")
    .append(String.join(" · ",e.getValue()));
  }
  if(out.length()==0)out.append("Sem estado acima de observação no boletim vigente.");
  out.append("\nFonte: CGE · Prefeitura de São Paulo");
  return out.toString();
 }
 static String statusText(JSONArray states){
  return "CGE São Paulo: "+detail(states).replace('\n',' ');
 }
 /** Frase inteira para a Camila, falando a cidade. */
 static String narration(JSONArray states){
  StringBuilder out=new StringBuilder(title(states).replace("CGE · ",""));
  out.append(". ");
  Map<String,List<String>> byLevel=new LinkedHashMap<>();
  for(int i=0;i<states.length();i++){
   JSONObject s=states.optJSONObject(i);if(s==null)continue;
   if("observacao".equals(s.optString("level")))continue;
   byLevel.computeIfAbsent(s.optString("level"),k->new ArrayList<>())
    .add(s.optString("area"));
  }
  for(Map.Entry<String,List<String>> e:byLevel.entrySet()){
   out.append(levelLabel(e.getKey()).toLowerCase(java.util.Locale.forLanguageTag("pt-BR")))
    .append(" em ").append(String.join(", ",e.getValue())).append(". ");
  }
  out.append("Fonte: CGE da Prefeitura de São Paulo.");
  // Teto da voz neural do servidor (400 caracteres): com muitas areas
  // a frase corta no limite de palavra e avisa que o resto esta na
  // tarja, em vez de a Camila nao falar nada.
  String text=out.toString();
  if(text.length()>380){
   String suffix=" e outras áreas na tarja."
    +" Fonte: CGE da Prefeitura de São Paulo.";
   int limit=400-suffix.length();
   int cut=text.lastIndexOf(' ',limit);
   text=(cut>0?text.substring(0,cut):text.substring(0,limit))+suffix;
  }
  return text;
 }

 void close(){
  closed=true;
  if(connection!=null)connection.disconnect();
  if(worker!=null)worker.shutdownNow();
 }
}
