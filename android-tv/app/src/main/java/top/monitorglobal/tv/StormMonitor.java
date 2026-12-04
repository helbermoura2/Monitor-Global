package top.monitorglobal.tv;
import android.content.Context;
import android.os.*;
import android.provider.Settings;
import java.util.concurrent.*;
import java.util.function.BooleanSupplier;

/** National rotation of observed radar and silent model forecast cards. */
final class StormMonitor implements AutoCloseable {
 static final long INTERVAL=5*60000L,COOLDOWN=60*60000L,GLOBAL_GAP=5*60000L,DURATION=15000;
 private final Context c;private final BooleanSupplier allowed;private final Handler main=new Handler(Looper.getMainLooper());private final Banner banner;
 private ExecutorService worker;private NationalStormClient client;private RainViewerTvRadar localRadar;private WeatherSatelliteClient.Frame frame;private boolean closed,started,busy;private int generation;private final Runnable pulse=()->tick();
 StormMonitor(Context c,BooleanSupplier allowed){this.c=c;this.allowed=allowed;banner=new Banner(c);}
 private boolean enabled(){PowerManager p=c.getSystemService(PowerManager.class);return !CinemaMode.enabled(c)&&Prefs.get(c).getBoolean("enabled",false)&&Prefs.get(c).getBoolean("weatherSatellite",true)&&(p==null||p.isInteractive())&&Settings.canDrawOverlays(c);}
 boolean showing(){return banner.activeView()!=null;}
 void tick(){
  if(closed)return;started=true;main.removeCallbacks(pulse);main.postDelayed(pulse,60000);
  if(!enabled()){hide();return;}if(busy||showing()||!allowed.getAsBoolean())return;
  long now=System.currentTimeMillis(),last=Prefs.get(c).getLong("stormScanAt",0);
  if(last<=now&&now-last<INTERVAL)return;
  Prefs.get(c).edit().putLong("stormScanAt",now).apply();
  String cursor=Prefs.get(c).getString("stormCursor","");java.util.Map<String,Long> cooldowns=new java.util.HashMap<>();
  for(java.util.Map.Entry<String,?> entry:Prefs.get(c).getAll().entrySet())if(entry.getKey().startsWith("stormNoticeAt:")&&entry.getValue() instanceof Long){long at=(Long)entry.getValue();if(at>0&&at<=now&&now-at<COOLDOWN)cooldowns.put(entry.getKey().substring("stormNoticeAt:".length()),at);}
  busy=true;int ticket=++generation;
  NationalStormClient operation=new NationalStormClient(c);client=operation;
  if(worker==null)worker=Executors.newSingleThreadExecutor();
  worker.execute(()->{NationalStormClient.Scan result=null;try{result=operation.scan(now,cursor,cooldowns);}catch(Exception|OutOfMemoryError ignored){}finally{operation.close();}
   NationalStormClient.Scan ready=result;main.post(()->{
    if(client==operation){client=null;busy=false;}
    if(closed||ticket!=generation){if(ready!=null&&ready.frame!=null)ready.frame.close();return;}
    if(ready==null){Prefs.get(c).edit().putString("stormStatus","Catálogo nacional indisponível · sem conclusão sobre tempestades").apply();return;}
    Prefs.get(c).edit().putString("stormCursor",ready.cursor).putString("stormStatus",ready.status).apply();
    if(ready.frame==null){showForecast(ready.forecast);return;}
    long current=System.currentTimeMillis(),delivered=Prefs.get(c).getLong("stormNoticeAt",0);String id=ready.radarKey+"|"+ready.frame.at;String radarKey="stormNoticeAt:"+ready.radarKey;long radarDelivered=Prefs.get(c).getLong(radarKey,0);
    if(!enabled()||!allowed.getAsBoolean()||!ready.frame.storm.fresh(current)||id.equals(Prefs.get(c).getString("stormNoticeKey",""))||!canNotify(current,delivered,radarDelivered)){
     ready.frame.close();showForecast(ready.forecast);return;
    }
    frame=ready.frame;
    if(!banner.showSatellite(frame,"",DURATION,this::hide)){hide();return;}
    Prefs.get(c).edit().putString("stormNoticeKey",id).putLong("stormNoticeAt",current).putLong(radarKey,current).apply();
    // The banner also dismisses normally; this bounds ownership even if drawing never starts.
    main.postDelayed(()->{if(frame==ready.frame)hide();},DURATION+3000);
   });
  });
 }
 private void showForecast(NationalStormClient.Forecast forecast){
  long now=System.currentTimeMillis();
  if(forecast==null||forecast.at<=0||now-forecast.at>4*3600000L||forecast.risks.isEmpty()||!enabled()||!allowed.getAsBoolean())return;
  BrazilGeoStates states=BrazilGeoStates.load(c);
  if(states==null)return;
  android.content.SharedPreferences prefs=Prefs.get(c);
  long last=Math.max(prefs.getLong("stormForecastAt",0),prefs.getLong("stormNoticeAt",0));
  NationalStormClient.Risk selected=null;
  BrazilGeoStates.State region=null;
  String key="";
  for(NationalStormClient.Risk risk:forecast.risks){
   if(risk.at+3600000L<=now+DURATION)continue;
   BrazilGeoStates.State state=states.fromCoordinates(risk.lon,risk.lat);
   if(state==null)continue;
   String candidate="stormForecastAt:"+state.uf+":"+(risk.hail?"hail":"thunder");
   if(!canNotify(now,last,prefs.getLong(candidate,0)))continue;
   if(selected==null||NationalStormClient.stronger(risk,selected)){
    selected=risk;region=state;key=candidate;
   }
  }
  if(selected==null)return;
  String title=(selected.hail?"POSSIBILIDADE DE GRANIZO":"POSSIBILIDADE DE TROVOADA")+" · "+region.uf;
  String detail="Previsão para "+BrDates.dateTime(selected.at)+" · "+selected.models+
   "\nPonto amostrado em "+region.name+" · previsão do modelo";
  InfraredPlan.Scope scope=new InfraredPlan.Scope(region.uf,selected.lon-.65,selected.lat-.65,selected.lon+.65,selected.lat+.65);
  loadForecastMap(title,detail,scope,key,selected.at+3600000L);
 }
 private void loadForecastMap(String title,String detail,InfraredPlan.Scope scope,String key,long expires){
  RainViewerTvRadar operation=new RainViewerTvRadar(c);localRadar=operation;busy=true;
  int ticket=generation;
  worker.execute(()->{
   WeatherSatelliteClient.Frame result=null;
   try(WeatherSatelliteClient geography=new WeatherSatelliteClient(c)){
    result=operation.local(geography,scope,8000);
   }catch(Exception|OutOfMemoryError unavailable){}finally{operation.close();}
   WeatherSatelliteClient.Frame ready=result;
   main.post(()->{
    if(localRadar==operation){localRadar=null;busy=false;}
    long now=System.currentTimeMillis();
    if(closed||ticket!=generation||!enabled()||!allowed.getAsBoolean()||now+DURATION>=expires){
     if(ready!=null)ready.close();return;
    }
    frame=ready;
    if(frame!=null&&!frame.validAt(now+DURATION)){frame.close();frame=null;}
    if(!banner.showStormForecast(title,detail,scope,frame,DURATION,this::hide)){hide();return;}
    Prefs.get(c).edit().putLong(key,now).putLong("stormForecastAt",now).apply();
    main.postDelayed(()->{if(ticket==generation)hide();},DURATION+3000);
   });
  });
 }
 static boolean canNotify(long now,long lastAny,long lastRadar){return (lastAny<=0||lastAny>now||now-lastAny>=GLOBAL_GAP)&&(lastRadar<=0||lastRadar>now||now-lastRadar>=COOLDOWN);}
 void hide(){generation++;if(client!=null){client.close();client=null;}if(localRadar!=null){localRadar.close();localRadar=null;}busy=false;banner.hide();if(frame!=null){frame.close();frame=null;}}
 public void close(){closed=true;main.removeCallbacksAndMessages(null);hide();if(worker!=null)worker.shutdownNow();}
}
