package top.monitorglobal.tv;
import android.content.Context;
import android.os.*;
import android.provider.Settings;
import java.util.concurrent.*;
import java.util.function.BooleanSupplier;

/** National rotation of observed radar and satellite lightning cards. */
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
  worker.execute(()->{
   NationalStormClient.Scan result=null;
   java.util.List<NationalStormClient.Observation> detections=java.util.Collections.emptyList();
   try{
    try{result=operation.scan(now,cursor,cooldowns);}catch(Exception|OutOfMemoryError ignored){}
    try{detections=operation.observations(System.currentTimeMillis());}catch(Exception|OutOfMemoryError ignored){}
   }finally{operation.close();}
   NationalStormClient.Scan ready=result;
   java.util.List<NationalStormClient.Observation> observed=detections;
   main.post(()->{
    if(client==operation){client=null;busy=false;}
    if(closed||ticket!=generation){if(ready!=null&&ready.frame!=null)ready.frame.close();return;}
    if(ready==null){Prefs.get(c).edit().putString("stormStatus","Catálogo de radar indisponível").apply();showObservation(observed,null);return;}
    Prefs.get(c).edit().putString("stormCursor",ready.cursor).putString("stormStatus",ready.status).apply();
    if(ready.frame==null){showObservation(observed,ready.forecast);return;}
    long current=System.currentTimeMillis(),delivered=Prefs.get(c).getLong("stormNoticeAt",0);String id=ready.radarKey+"|"+ready.frame.at;String radarKey="stormNoticeAt:"+ready.radarKey;long radarDelivered=Prefs.get(c).getLong(radarKey,0);
    if(!enabled()||!allowed.getAsBoolean()||!ready.frame.storm.fresh(current)||id.equals(Prefs.get(c).getString("stormNoticeKey",""))||!canNotify(current,delivered,radarDelivered)){
     ready.frame.close();showObservation(observed,ready.forecast);return;
    }
    frame=ready.frame;
    NationalStormClient.Potential potential=ready.forecast.nearbyPotential(frame.storm.lat,frame.storm.lon,current);
    if(!banner.showStormObservation(frame,potential,DURATION,this::hide)){hide();return;}
    Prefs.get(c).edit().putString("stormNoticeKey",id).putLong("stormNoticeAt",current).putLong(radarKey,current).apply();
    // The banner also dismisses normally; this bounds ownership even if drawing never starts.
    main.postDelayed(()->{if(frame==ready.frame)hide();},DURATION+3000);
   });
  });
 }
 private void showObservation(java.util.List<NationalStormClient.Observation> detections,NationalStormClient.Forecast forecast){
  long now=System.currentTimeMillis();
  if(!enabled()||!allowed.getAsBoolean())return;
  android.content.SharedPreferences prefs=Prefs.get(c);
  long last=prefs.getLong("stormNoticeAt",0);
  if(!canNotify(now,last,0))return;
  NationalStormClient.Observation selected=null;
  long oldest=Long.MAX_VALUE;
  for(NationalStormClient.Observation point:detections){
   long previous=prefs.getLong("stormObservationAt:"+point.state.uf,0);
   if(!point.fresh(now+DURATION)||
    point.end<=prefs.getLong("stormObservationAtSource:"+point.state.uf,0)||!canNotify(now,last,previous))continue;
   boolean hail=point.kind==NationalStormClient.Phenomenon.HAIL;
   boolean selectedHail=selected!=null&&selected.kind==NationalStormClient.Phenomenon.HAIL;
   if(selected==null||hail&&!selectedHail||hail==selectedHail&&(previous<oldest||
    previous==oldest&&(point.end>selected.end||point.end==selected.end&&point.count>selected.count))){selected=point;oldest=previous;}
  }
  if(selected==null)return;
  InfraredPlan.Scope scope=new InfraredPlan.Scope(selected.state.uf,selected.lon-.65,selected.lat-.65,selected.lon+.65,selected.lat+.65);
  NationalStormClient.Potential potential=forecast==null||selected.kind==NationalStormClient.Phenomenon.VICINITY_THUNDER?null:
   forecast.nearbyPotential(selected.lat,selected.lon,now);
  loadObservationMap(selected,scope,potential);
 }
 private void loadObservationMap(NationalStormClient.Observation point,InfraredPlan.Scope scope,NationalStormClient.Potential potential){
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
    if(closed||ticket!=generation||!enabled()||!allowed.getAsBoolean()||!point.fresh(now+DURATION)){
     if(ready!=null)ready.close();return;
    }
    frame=ready;
    if(frame!=null&&(!frame.validAt(now+DURATION)||Math.abs(frame.at-point.end)>15*60000L)){frame.close();frame=null;}
    if(!banner.showWeatherObservation(point,scope,frame,potential,DURATION,this::hide)){hide();return;}
    Prefs.get(c).edit().putLong("stormObservationAt:"+point.state.uf,now)
     .putLong("stormObservationAtSource:"+point.state.uf,point.end).putLong("stormNoticeAt",now).apply();
    main.postDelayed(()->{if(ticket==generation)hide();},DURATION+3000);
   });
  });
 }
 static boolean canNotify(long now,long lastAny,long lastRadar){return (lastAny<=0||lastAny>now||now-lastAny>=GLOBAL_GAP)&&(lastRadar<=0||lastRadar>now||now-lastRadar>=COOLDOWN);}
 void hide(){generation++;if(client!=null){client.close();client=null;}if(localRadar!=null){localRadar.close();localRadar=null;}busy=false;banner.hide();if(frame!=null){frame.close();frame=null;}}
 public void close(){closed=true;main.removeCallbacksAndMessages(null);hide();if(worker!=null)worker.shutdownNow();}
}
