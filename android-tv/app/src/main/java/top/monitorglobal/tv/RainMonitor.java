package top.monitorglobal.tv;
import android.content.*;import android.os.*;import java.net.*;import java.io.*;import java.util.concurrent.*;import java.util.function.BooleanSupplier;import org.json.*;
/** One optional meteorological card, independent I/O and the existing minute pulse. */
final class RainMonitor {
 static final long MANUAL_DELAY=10000;
 private final Callable<JSONObject> reader,weatherReader;private final Context context;private final BooleanSupplier allowed;private final Handler main=new Handler(Looper.getMainLooper());private final RainOverlay overlay;private final WeatherSatelliteSequence satellite;private boolean lastSatellite;private final StormMonitor storm;
 private WeatherBriefingClient briefing;private ExecutorService worker;private boolean busy,weatherBusy,closed,manualWeather,manualRainBusy,alarmBusy;private long nextAlarmRead;private final TvRainAlarm rainAlarm=new TvRainAlarm();private CgeStateMonitor cge;private volatile HttpURLConnection connection;private int lastMode;private boolean lastHourly;private JSONObject data,weatherData;private long nextRead,nextWeatherRead,demoUntil,manualUntil,manualNotBefore;private int manualGeneration;private final Runnable demoEnd=()->{demoUntil=0;};private final Runnable manualStart=this::tick;private Runnable manualFinished=()->{};
 RainMonitor(Context c,BooleanSupplier free){this(c,free,null,null);}
 RainMonitor(Context c,BooleanSupplier free,Callable<JSONObject> read){this(c,free,read,null);}
 RainMonitor(Context c,BooleanSupplier free,Callable<JSONObject> read,Callable<JSONObject> hourly){this(c,free,read,hourly,null);}
 RainMonitor(Context c,BooleanSupplier free,Callable<JSONObject> read,Callable<JSONObject> hourly,WeatherSatelliteSequence sequence){context=c;allowed=free;if(!Prefs.get(c).getString("rainArea","").equals("liberdade-v1")||Prefs.get(c).getInt("rainDeliveryVersion",0)<2)Prefs.get(c).edit().putString("rainArea","liberdade-v1").putInt("rainDeliveryVersion",2).remove("rainLastKey").remove("rainLastNotice").remove("rainLastValidAt").putString("rainStatus","Liberdade: aguardando consulta").apply();reader=read==null?()->read("tv-rain?area=liberdade"):read;weatherReader=hourly==null?()->read("tv-weather"):hourly;lastMode=mode();lastHourly=hourly();overlay=new RainOverlay(c);if(read==null&&hourly==null)briefing=new WeatherBriefingClient(c,()->{if(!closed&&screen())overlay.refreshBriefing();});lastSatellite=satelliteEnabled();satellite=sequence==null?new WeatherSatelliteSequence(c,()->allowed.getAsBoolean()&&screen()):sequence;storm=read==null&&hourly==null&&sequence==null?new StormMonitor(c,()->!closed&&screen()&&allowed.getAsBoolean()):null;cge=read==null&&hourly==null?new CgeStateMonitor(c,()->!closed&&allowed.getAsBoolean(),overlay,satellite):null;}
 private int mode(){return Prefs.get(context).getInt("rainMode",2);}
 java.util.function.Supplier<WeatherSatelliteClient.Frame> forecastFrameSupplier(){
  if(!satelliteEnabled())return null;
  satellite.prepare(true);
  return satellite::currentFrame;
 }
 java.util.function.BooleanSupplier forecastFrameLoading(){return satellite::loading;}
 /** Prepara o frame satelite+IR ANTES do horario da previsao: so
  *  preparar na hora de exibir deixava a lateral DETALHES preta
  *  vazia durante o slot inteiro (foto 2026-12-22 23:46). */
 void prepareForecastFrame(){if(satelliteEnabled())satellite.prepare(true);}
 private boolean satelliteEnabled(){return Prefs.get(context).getBoolean("weatherSatellite",true);}
 private boolean hourly(){return Prefs.get(context).getBoolean("weatherHourly",true);}
 private boolean screen(){PowerManager p=context.getSystemService(PowerManager.class);return p==null||p.isInteractive();}
 void setManualFinished(Runnable callback){manualFinished=callback;}

 /**
  * Voice request: consult the REAL minute forecast, showing the existing rain
  * newsroom strip only if rain is ongoing or forecast within the next hour.
  * Missing/stale input never becomes an artificial warning or dry-weather claim.
  */
 private int manualRainRequest;
 void rainNow(){
  if(closed)return;
  if(manualRainBusy||manualWeather){Prefs.status(context,"Já existe uma consulta meteorológica em andamento.");return;}
  manualRainBusy=true;int request=++manualRainRequest;
  Prefs.status(context,"Consultando aviso de chuva real para a Liberdade…");
  if(worker==null)worker=Executors.newSingleThreadExecutor();
  worker.execute(()->{
   JSONObject latest=null;
   try{latest=reader.call();}catch(Exception ignored){}
   final JSONObject received=latest;
   main.post(()->{
    if(closed||request!=manualRainRequest)return;
    manualRainBusy=false;
    if(manualWeather){manualFinished.run();return;}
    long now=System.currentTimeMillis();
    RainForecast.Summary summary=null;
    try{if(received!=null)summary=RainForecast.summarize(received,now);}catch(JSONException ignored){}
    if(summary==null){
     Prefs.status(context,"Aviso de chuva indisponível: sem previsão por minuto válida para a Liberdade.");
     manualFinished.run();return;
    }
    data=received;
    if(!summary.state.equals("now")&&!summary.state.equals("soon")&&!summary.state.equals("evidence")){
     Prefs.status(context,"Nenhuma chuva estimada para a Liberdade na próxima hora; nenhum aviso foi exibido.");
     manualFinished.run();return;
    }
    if(summary.expiresAt-now<13000||!screen()||!allowed.getAsBoolean()){
     Prefs.status(context,"Aviso de chuva adiado: previsão prestes a vencer ou outra apresentação prioritária.");
     manualFinished.run();return;
    }
    WeatherForecast.Summary weather=null;
    try{if(weatherData!=null)weather=WeatherForecast.summarize(weatherData,now);}catch(JSONException ignored){}
    if(weather!=null&&weather.expiresAt<=now)weather=null;
    if(satelliteEnabled())satellite.prepare();
    if(!overlay.showRain(summary,mode()==2,false,weather,false,rainDelivered(summary,now,true),satelliteEnabled()?satellite::currentFrame:null,satellite::loading)){
     satellite.cancel();
     Prefs.status(context,"Não foi possível exibir o aviso de chuva real na TV.");
     manualFinished.run();return;
    }
    if(satelliteEnabled())overlay.satelliteSource(satellite::currentFrame,satellite::loading);
    Prefs.status(context,"Aviso de chuva real: "+summary.title+" · Liberdade.");
    manualUntil=SystemClock.elapsedRealtime()+RainOverlay.DURATION+800;
    main.postDelayed(()->{
     if(closed)return;
     manualUntil=0;
     manualFinished.run();
    },RainOverlay.DURATION+800);
   });
  });
 }
 void weatherNow(){if(closed)return;main.removeCallbacks(manualStart);manualGeneration++;manualWeather=true;manualUntil=0;manualNotBefore=SystemClock.elapsedRealtime()+MANUAL_DELAY;main.postDelayed(manualStart,MANUAL_DELAY);tick();}
 boolean manualPending(){return manualWeather||manualRainBusy||SystemClock.elapsedRealtime()<manualUntil||satellite.pending();}
 /** Prevent market HUD from stacking on top of an existing weather/satellite card. */
 boolean presentationActive(){return storm!=null&&storm.showing()||overlay.showing()||satellite.pending()||manualWeather||manualRainBusy||SystemClock.elapsedRealtime()<demoUntil;}
 void tick(){
  // A voice-requested rain query takes precedence over routine hourly/rain cards.
  if(closed||CinemaMode.enabled(context)||manualRainBusy)return;int selected=mode();boolean enabled=hourly();if(selected!=lastMode||enabled!=lastHourly||satelliteEnabled()!=lastSatellite){hide();lastMode=selected;lastHourly=enabled;lastSatellite=satelliteEnabled();}
  if(!screen()){hide();return;}
  if(storm!=null)storm.tick();
  if(cge!=null)cge.tick();
  // Pre-carga do mapa satelite+IR de Sao Paulo fora do alerta
  // (foto 2026-12-24: lateral preta no comeco de quase todo
  // alerta). Throttle e gate de frescor vivem na sequencia;
  // aqui so o pulso do monitor com tela ligada e permitido.
  if(satelliteEnabled()&&allowed.getAsBoolean())satellite.preload();
  alarmTick(selected);
  if(SystemClock.elapsedRealtime()<demoUntil)return;
  if(selected==0&&!enabled&&!manualPending()){hideWeather();return;}
  long now=System.currentTimeMillis();RainForecast.Summary rain=null;WeatherForecast.Summary weather=null;
  try{if(data!=null)rain=RainForecast.summarize(data,now);}catch(JSONException ignored){}
  try{if(weatherData!=null&&(enabled||manualWeather))weather=WeatherForecast.summarize(weatherData,now);}catch(JSONException ignored){}
  Prefs.get(context).edit().putString("weatherStatus",weather==null?"Liberdade: previsão horária indisponível ou aguardando consulta":"Liberdade: "+weather.temperature+" · previsão horária: "+weather.condition).apply();
  boolean due=enabled&&WeatherForecast.due(Prefs.get(context).getLong("weatherLastNotice",0),now),wanted=due||manualWeather;
  Prefs.get(context).edit().putString("rainStatus",rain==null?"Liberdade: chuva por minuto indisponível ou vencida":"Liberdade: "+rain.title).apply();
  String previous=Prefs.get(context).getString("rainLastKey","");if(rain!=null){previous=RainNoticePolicy.previousAfterGap(previous,Prefs.get(context).getLong("rainLastValidAt",0),now);Prefs.get(context).edit().putLong("rainLastValidAt",now).apply();}
  boolean rainNotice=selected>0&&RainNoticePolicy.shouldShow(rain,previous,Prefs.get(context).getLong("rainLastNotice",0),now);
  // Do not start a 15-second presentation with source data about to expire.
  if(weather!=null&&weather.expiresAt-now<16000)weather=null;
  RainForecast.Summary displayRain=rain!=null&&rain.expiresAt-now>=13000?rain:null;
  if((enabled||manualWeather)&&weather==null&&!weatherBusy&&SystemClock.elapsedRealtime()>=nextWeatherRead)fetch(true);
  if((selected>0||wanted&&weather!=null)&&!busy&&SystemClock.elapsedRealtime()>=nextRead)fetch(false);
  if(briefing!=null){if(wanted&&weather!=null)briefing.prefetch("hourly",weather,rain);if(rainNotice&&displayRain!=null)briefing.prefetch("rain",weather,displayRain);}
  boolean waiting=manualWeather&&SystemClock.elapsedRealtime()<manualNotBefore;
  if(wanted&&satelliteEnabled()&&allowed.getAsBoolean()&&(manualWeather||!rainNotice||displayRain==null))satellite.prepare(true);
  boolean shown=false;
  Runnable delivered=rainNotice&&displayRain!=null?rainDelivered(displayRain,now,manualWeather):null;
  if(!waiting&&allowed.getAsBoolean()){
   // Chuva automatica: a busca do radar/satelite comeca ANTES do
   // showRain, como no rainNow. O Banner so marca frameExpected
   // (reserva do inset no L) com frame na mao ou loading() ativo
   // no SHOW_EVENT; prepare depois nao reserva e o host descarta
   // o frame tardio. Nao exibiu: cancela a busca, espelhando o
   // rainNow.
   if(rainNotice&&displayRain!=null&&!manualWeather){if(satelliteEnabled())satellite.prepare(false);shown=overlay.showRain(displayRain,selected==2,false,weather,false,delivered,satelliteEnabled()?satellite::currentFrame:null,satellite::loading);if(shown&&satelliteEnabled())overlay.satelliteSource(satellite::currentFrame,satellite::loading);else if(!shown&&satelliteEnabled())satellite.cancel();}
   else if(wanted&&weather!=null&&!busy){shown=overlay.showWeatherCard(displayRain,selected==2,false,weather,satelliteEnabled()?satellite::currentFrame:null,satellite::loading,()->{if(satelliteEnabled())satellite.cancel();},()->{if(due)Prefs.get(context).edit().putLong("weatherLastNotice",now).apply();});if(shown){if(satelliteEnabled()){satellite.prepare(true);overlay.satelliteSource(satellite::currentFrame,satellite::loading);}finishManual(true);}}
   else if(rainNotice&&displayRain!=null&&!(wanted&&weatherBusy)){if(satelliteEnabled())satellite.prepare(false);shown=overlay.showRain(displayRain,selected==2,false,weather,false,delivered,satelliteEnabled()?satellite::currentFrame:null,satellite::loading);if(shown&&satelliteEnabled())overlay.satelliteSource(satellite::currentFrame,satellite::loading);else if(!shown&&satelliteEnabled())satellite.cancel();}
  }
  if(!waiting&&manualWeather&&!weatherBusy&&weatherData!=null&&weather==null&&SystemClock.elapsedRealtime()<nextWeatherRead){Prefs.status(context,"Previsão horária indisponível para a Liberdade. Tente novamente depois.");finishManual(false);}
 }
 private Runnable rainDelivered(RainForecast.Summary rain,long shownAt,boolean manual){String key=rain.key();return ()->{if(!closed)Prefs.get(context).edit().putString("rainLastKey",key).putLong("rainLastNotice",shownAt).putLong(manual?"rainLastManualNotice":"rainLastAutomaticNotice",shownAt).apply();};}
 private void finishManual(boolean displayed){long presentation=RainOverlay.WEATHER_DURATION;if(!manualWeather)return;if(!displayed)satellite.cancel();manualWeather=false;manualNotBefore=0;main.removeCallbacks(manualStart);if(displayed)Prefs.status(context,"Meteorologia exibida · Liberdade.");int generation=manualGeneration;manualUntil=displayed?SystemClock.elapsedRealtime()+presentation+800:0;main.postDelayed(()->{if(!closed&&generation==manualGeneration){manualUntil=0;manualFinished.run();}},displayed?presentation+800:0);}
 private void fetch(boolean hourly){
  if(hourly){weatherBusy=true;nextWeatherRead=SystemClock.elapsedRealtime()+300000;}else{busy=true;nextRead=SystemClock.elapsedRealtime()+600000;}
  if(worker==null)worker=Executors.newSingleThreadExecutor();worker.execute(()->{JSONObject result;try{result=(hourly?weatherReader:reader).call();}catch(Exception ignored){result=new JSONObject();}if(result==null)result=new JSONObject();JSONObject value=result;main.post(()->{if(hourly)weatherBusy=false;else busy=false;if(closed)return;long expiresAt=value.optBoolean("ok")?value.optLong("expiresAt",0):0;JSONObject evidence=value.optJSONObject("evidence");if(!hourly&&evidence!=null){long evidenceExpiry=evidence.optLong("expiresAt",0);if(evidenceExpiry>0)expiresAt=expiresAt>0?Math.min(expiresAt,evidenceExpiry):evidenceExpiry;}long remaining=expiresAt>0?expiresAt-System.currentTimeMillis():300000;if(hourly){weatherData=value;nextWeatherRead=SystemClock.elapsedRealtime()+Math.max(60000,Math.min(3600000,remaining));}else{data=value;nextRead=SystemClock.elapsedRealtime()+Math.max(60000,Math.min(600000,remaining));}tick();});});
 }
 private JSONObject read(String path)throws Exception{
  HttpURLConnection c=(HttpURLConnection)new URL("https://black-sky-9ba0.terrestre.workers.dev/"+path).openConnection();connection=c;c.setConnectTimeout(8000);c.setReadTimeout(18000);c.setInstanceFollowRedirects(false);c.setRequestProperty("Accept","application/json");c.setRequestProperty("User-Agent","MonitorGlobalTV/"+BuildConfig.VERSION_NAME);
  try{if(c.getResponseCode()!=200)throw new IOException("Unavailable");ByteArrayOutputStream bytes=new ByteArrayOutputStream();try(InputStream in=c.getInputStream()){byte[] b=new byte[4096];int n;while((n=in.read(b))!=-1){if(bytes.size()+n>100000)throw new IOException("Response too large");bytes.write(b,0,n);}}return new JSONObject(bytes.toString("UTF-8"));}finally{c.disconnect();if(connection==c)connection=null;}
 }
 private boolean rainAlarmEnabled(){return Prefs.get(context).getBoolean(TvPanelControl.RAIN_ALARM,true);}
 /**
  * Alarme de chuva da Liberdade (eco de radar, modelo do mobile
  * 0.1.115): consulta a cada ~5 min com a tela ligada e o modo de
  * chuva ativo, fora do cinema e de consulta manual. Qualificado
  * + mudanca material (dedupe por episodio do modelo) entra na
  * fila serial pela tarja oficial de chuva em L, com mapa lateral
  * do escopo Sao Paulo (pin da Liberdade) e Camila narrando.
  * Sem eco/falha: so status honesto, nenhum aviso e nenhuma
  * confirmacao de ausencia de chuva.
  */
 private void alarmTick(int selected){
  // Liga/desliga proprio do alarme da Liberdade (switch na TV e painel
  // no celular), padrao ligado; desligado nao consulta nem avisa, e o
  // proximo ligar consulta na hora (nextAlarmRead nao avanca aqui).
  if(!rainAlarmEnabled()||selected==0||manualWeather||manualRainBusy||alarmBusy)return;
  if(SystemClock.elapsedRealtime()<nextAlarmRead)return;
  nextAlarmRead=SystemClock.elapsedRealtime()+5*60000L;
  alarmBusy=true;
  if(worker==null)worker=Executors.newSingleThreadExecutor();
  worker.execute(()->{
   TvRainAlarm.Reading reading=null;
   try{reading=rainAlarm.check(System.currentTimeMillis());}catch(Exception ignored){}
   final TvRainAlarm.Reading received=reading;
   main.post(()->{
    alarmBusy=false;
    if(closed||!rainAlarmEnabled())return;
    long now=System.currentTimeMillis();
    if(received==null){
     Prefs.get(context).edit().putString("rainAlarmStatus",
      "Liberdade: radar indisponível nesta consulta. Isso não confirma ausência de chuva.").apply();
     return;
    }
    Prefs.get(context).edit().putString("rainAlarmStatus",received.status()).apply();
    RainAlarmModel.Result result=received.result;
    android.content.SharedPreferences prefs=Prefs.get(context);
    if(!result.qualifiesForAlarm()){
     int clear=prefs.getInt("rainAlarmClearChecks",0)+1;
     android.content.SharedPreferences.Editor edit=prefs.edit()
      .putInt("rainAlarmClearChecks",clear);
     if(clear>=2||now-prefs.getLong("rainAlarmEpisodeStartedAt",now)>90*60000L){
      edit.remove("rainAlarmEpisodeStartedAt").remove("rainAlarmLastShownAt")
       .remove("rainAlarmLastDistanceKm").remove("rainAlarmLastEtaMinutes")
       .remove("rainAlarmLastIntensityScore").remove("rainAlarmLastRainNow");
     }
     edit.apply();return;
    }
    prefs.edit().putInt("rainAlarmClearChecks",0).apply();
    if(!screen()||!allowed.getAsBoolean()||mode()==0)return;
    double lastDistance=prefs.contains("rainAlarmLastDistanceKm")
     ?prefs.getFloat("rainAlarmLastDistanceKm",Float.NaN):Double.NaN;
    Double lastEta=prefs.contains("rainAlarmLastEtaMinutes")
     ?(double)prefs.getFloat("rainAlarmLastEtaMinutes",0):null;
    boolean show=RainAlarmModel.shouldNotify(result,now,
     prefs.getLong("rainAlarmEpisodeStartedAt",0),
     prefs.getLong("rainAlarmLastShownAt",0),
     lastDistance,lastEta,prefs.getInt("rainAlarmLastIntensityScore",0),
     prefs.getBoolean("rainAlarmLastRainNow",false));
    if(!show)return;
    RainForecast.Summary summary=RainForecast.Summary.alarm(result,received.frameAt,now);
    if(summary==null)return;
    WeatherForecast.Summary weather=null;
    try{if(weatherData!=null)weather=WeatherForecast.summarize(weatherData,now);}catch(JSONException ignored){}
    if(weather!=null&&weather.expiresAt<=now)weather=null;
    if(satelliteEnabled())satellite.prepare(true);
    boolean shown=overlay.showRainAlarm(summary,weather,
     satelliteEnabled()?satellite::currentFrame:null,satellite::loading);
    if(!shown){if(satelliteEnabled())satellite.cancel();return;}
    if(satelliteEnabled())overlay.satelliteSource(satellite::currentFrame,satellite::loading);
    // Enfileirado na fila serial = exibicao garantida na sua vez;
    // o episodio marca aqui para o proximo ciclo nao repetir.
    android.content.SharedPreferences.Editor edit=prefs.edit()
     .putLong("rainAlarmLastShownAt",now)
     .putFloat("rainAlarmLastDistanceKm",(float)result.nearestKm)
     .putInt("rainAlarmLastIntensityScore",result.intensityScore)
     .putBoolean("rainAlarmLastRainNow",result.rainNow);
    if(prefs.getLong("rainAlarmEpisodeStartedAt",0)<=0)
     edit.putLong("rainAlarmEpisodeStartedAt",now);
    if(result.etaMinutes!=null)
     edit.putFloat("rainAlarmLastEtaMinutes",result.etaMinutes.floatValue());
    else edit.remove("rainAlarmLastEtaMinutes");
    edit.apply();
    Prefs.status(context,summary.title+" · intensidade "
     +result.intensityScore+"/10 · área "+result.areaScore+"/10.");
   });
  });
 }
 void demo(){demo(false);}
 void demo(boolean stormPreview){try{long now=System.currentTimeMillis();JSONObject d=new JSONObject().put("version","tv-rain-v1").put("area","liberdade").put("ok",true).put("at",now).put("expiresAt",now+600000).put("loc",new JSONObject().put("lat",RainForecast.LATITUDE).put("lng",RainForecast.LONGITUDE));JSONArray points=new JSONArray();long start=now/60000*60000;for(int i=0;i<90;i++)points.put(new JSONObject().put("start",start+i*60000).put("end",start+(i+1)*60000).put("rate",i<30?(stormPreview?WeatherPreviewOptions.rate(context):8):0).put("type",i<30?"rain":"no_precipitation"));d.put("forecast",points);RainForecast.Summary s=RainForecast.summarize(d,now);if(s!=null){demoUntil=SystemClock.elapsedRealtime()+RainOverlay.DURATION+700;WeatherForecast.Summary example=stormPreview?new WeatherForecast.Summary("22°C · sensação 23°C","Chuva · exemplo fictício","Vento 12 km/h · rajadas 19 km/h","Umidade 81%","SIMULAÇÃO · dados fictícios",now+600000):null;if(stormPreview)s=s.withPresentation(s.level,WeatherPreviewOptions.LEVELS[WeatherPreviewOptions.level(context)]+" · cenário fictício");overlay.showRain(s,true,true,example,stormPreview,null);main.postDelayed(demoEnd,RainOverlay.DURATION+700);}}catch(JSONException ignored){}}
 void pauseForCinema(){
  manualGeneration++;manualWeather=false;manualNotBefore=0;manualUntil=0;main.removeCallbacks(manualStart);
  hide();
 }
 void hide(){if(storm!=null)storm.hide();hideWeather();}
 private void hideWeather(){if(briefing!=null)briefing.pause();satellite.cancel();demoUntil=0;main.removeCallbacks(demoEnd);overlay.hide();}
 void close(){closed=true;rainAlarm.cancel();if(cge!=null)cge.close();if(storm!=null)storm.close();if(briefing!=null)briefing.close();satellite.close();manualWeather=false;manualRainBusy=false;manualUntil=0;manualNotBefore=0;hide();main.removeCallbacksAndMessages(null);if(connection!=null)connection.disconnect();if(worker!=null)worker.shutdownNow();data=null;weatherData=null;}
}
