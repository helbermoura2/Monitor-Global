package top.monitorglobal.tv;
import android.content.Context;
import android.os.*;
import android.provider.Settings;
import java.util.concurrent.*;
import java.util.function.BooleanSupplier;

/** Storm Tracker cards for the Liberdade reference point in São Paulo. */
final class StormMonitor implements AutoCloseable {
 static final long INTERVAL=5*60000L,COOLDOWN=60*60000L,GLOBAL_GAP=5*60000L,DURATION=15000;
 static final double LIBERDADE_LAT=-23.555,LIBERDADE_LON=-46.635;
 private static final double LOCAL_RADIUS_KM=2;
 static boolean inLiberdade(double lat,double lon){
  return StormTrack.distance(LIBERDADE_LAT,LIBERDADE_LON,lat,lon)<=LOCAL_RADIUS_KM;
 }
 private final Context c;private final BooleanSupplier allowed;private final Handler main=new Handler(Looper.getMainLooper());private final Banner banner;
 private ExecutorService worker;private NationalStormClient client;private RainViewerTvRadar localRadar,trackingRadar;private WeatherSatelliteClient.Frame frame;private boolean closed,started,busy;private int generation;private final Runnable pulse=()->tick();
 StormMonitor(Context c,BooleanSupplier allowed){this.c=c;this.allowed=allowed;banner=new Banner(c);}
 private boolean enabled(){PowerManager p=c.getSystemService(PowerManager.class);return !CinemaMode.enabled(c)&&Prefs.get(c).getBoolean("enabled",false)&&Prefs.get(c).getBoolean("weatherSatellite",true)&&(p==null||p.isInteractive());}
 boolean showing(){return banner.gateOwnsActiveOrPending();}
 void tick(){
  if(closed)return;started=true;main.removeCallbacks(pulse);main.postDelayed(pulse,60000);
  if(!enabled()){hide();return;}
  if(busy||!allowed.getAsBoolean())return;
  long now=System.currentTimeMillis(),last=Prefs.get(c).getLong("stormScanAt",0);
  if(last<=now&&now-last<INTERVAL)return;
  Prefs.get(c).edit().putLong("stormScanAt",now).apply();
  String cursor=Prefs.get(c).getString("stormCursor","");java.util.Map<String,Long> cooldowns=new java.util.HashMap<>();
  for(java.util.Map.Entry<String,?> entry:Prefs.get(c).getAll().entrySet())if(entry.getKey().startsWith("stormNoticeAt:")&&entry.getValue() instanceof Long){long at=(Long)entry.getValue();if(at>0&&at<=now&&now-at<COOLDOWN)cooldowns.put(entry.getKey().substring("stormNoticeAt:".length()),at);}
  busy=true;int ticket=++generation;
  NationalStormClient operation=new NationalStormClient(c);client=operation;
  RainViewerTvRadar radar=new RainViewerTvRadar(c);trackingRadar=radar;
  int rainViewerCursor=Prefs.get(c).getInt("stormRainViewerCursor",0);
  if(worker==null)worker=Executors.newSingleThreadExecutor();
  worker.execute(()->{
   NationalStormClient.Scan result=null;
   RainViewerStormTrack.Result fallback=null;
   java.util.List<NationalStormClient.Observation> detections=java.util.Collections.emptyList();
   try{
    try{result=operation.scan(now,cursor,cooldowns);}catch(Exception|OutOfMemoryError ignored){}
    if(result==null||result.frame==null)try{
     fallback=RainViewerStormTrack.scan(c,radar,rainViewerCursor,cooldowns);
    }catch(Exception|OutOfMemoryError ignored){}
    try{detections=operation.observations(System.currentTimeMillis());}catch(Exception|OutOfMemoryError ignored){}
   }finally{operation.close();radar.close();}
   RainViewerStormTrack.Result secondary=fallback;
   if(secondary!=null){
    String prior=result==null?"Modelo nacional indisponível":result.status;
    result=new NationalStormClient.Scan(result==null?cursor:result.cursor,
     prior+" · RainViewer · "+secondary.compared+" área(s) local(is) comparada(s)"+
      (secondary.frame==null?" · sem núcleo rastreável nesta rodada":" · núcleo observado"),
     secondary.frame,secondary.key,result==null?null:result.forecast);
   }
   NationalStormClient.Scan ready=result;
   java.util.List<NationalStormClient.Observation> observed=detections;
   main.post(()->{
    if(client==operation){client=null;busy=false;}
    if(trackingRadar==radar)trackingRadar=null;
    if(closed||ticket!=generation){if(ready!=null&&ready.frame!=null)ready.frame.close();return;}
    if(secondary!=null)Prefs.get(c).edit().putInt("stormRainViewerCursor",secondary.cursor).apply();
    if(ready==null){Prefs.get(c).edit().putString("stormStatus","Liberdade · catálogo de radar indisponível").apply();showObservation(observed,null);return;}
    Prefs.get(c).edit().putString("stormCursor",ready.cursor).putString("stormStatus",ready.status).apply();
    if(ready.frame==null){showObservation(observed,ready.forecast);return;}
    long current=System.currentTimeMillis(),delivered=Prefs.get(c).getLong("stormNoticeAt",0);String id=ready.radarKey+"|"+ready.frame.at;String radarKey="stormNoticeAt:"+ready.radarKey;long radarDelivered=Prefs.get(c).getLong(radarKey,0);
    if(!enabled()||!allowed.getAsBoolean()||!ready.frame.storm.fresh(current)||id.equals(Prefs.get(c).getString("stormNoticeKey",""))||!canNotify(current,delivered,radarDelivered)){
     ready.frame.close();showObservation(observed,ready.forecast);return;
    }
    frame=ready.frame;
    NationalStormClient.Potential potential=ready.forecast==null?null:ready.forecast.nearbyPotential(frame.storm.lat,frame.storm.lon,current);
    WeatherSatelliteClient.Frame shownFrame=frame;
    if(!banner.showStormObservation(frame,potential,DURATION,
     ()->finishFrame(shownFrame),
     ()->Prefs.get(c).edit().putString("stormNoticeKey",id)
       .putLong("stormNoticeAt",System.currentTimeMillis())
       .putLong(radarKey,System.currentTimeMillis()).apply()))
     {finishFrame(shownFrame);return;}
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
   // Every observed phenomenon may banner (hail, thunder, lightning).
   // Previously only METAR hail was selected, so lightning/thunder
   // observations were fetched and silently discarded.
   long previous=prefs.getLong("stormObservationAt:"+point.state.uf,0);
   if(!inLiberdade(point.lat,point.lon)||!point.fresh(now+DURATION)||
    point.end<=prefs.getLong("stormObservationAtSource:"+point.state.uf,0)||!canNotify(now,last,previous))continue;
   int rank=observationRank(point),bestRank=selected==null?-1:observationRank(selected);
   if(selected==null||rank>bestRank||rank==bestRank&&(previous<oldest||previous==oldest&&point.end>selected.end)){selected=point;oldest=previous;}
  }
  if(selected==null){
   if(!showHailForecast(forecast,prefs,now)&&!showPotential(forecast,prefs,now)){
    String base=prefs.getString("stormStatus","");
    prefs.edit().putString("stormStatus",base+" · observações frescas: "+detections.size()+
     " · sem banner nesta rodada (cooldown, frescor ou sem fenômeno)").apply();
   }
   return;
  }
  InfraredPlan.Scope scope=localScope(selected.state.uf,selected.lon,selected.lat);
  NationalStormClient.Potential potential=forecast==null?null:
   forecast.nearbyPotential(selected.lat,selected.lon,now);
  loadObservationMap(selected,scope,potential);
 }
 private static int observationRank(NationalStormClient.Observation point){
  switch(point.kind){case HAIL:return 3;case THUNDER:return 2;case VICINITY_THUNDER:return 1;default:return 0;}
 }
 private boolean showHailForecast(NationalStormClient.Forecast forecast,android.content.SharedPreferences prefs,long now){
  if(forecast==null)return false;
  BrazilGeoStates states=BrazilGeoStates.load(c);
  if(states==null)return false;
  NationalStormClient.Risk selected=null;
  BrazilGeoStates.State region=null;
  for(NationalStormClient.Risk risk:forecast.risks){
   if(!inLiberdade(risk.lat,risk.lon)||!risk.hailInNextHour(now))continue;
   BrazilGeoStates.State state=states.fromCoordinates(risk.lon,risk.lat);
   if(state==null||!canNotify(now,0,prefs.getLong("stormHailForecastAt:"+state.uf,0)))continue;
   if(selected==null||NationalStormClient.stronger(risk,selected)){selected=risk;region=state;}
  }
  if(selected==null)return false;
  NationalStormClient.Risk risk=selected;
  BrazilGeoStates.State state=region;
  InfraredPlan.Scope scope=localScope(state.uf,risk.lon,risk.lat);
  loadLocalRadar(scope,(radar,current)->{
   if(!risk.hailInNextHour(current+DURATION)){if(radar!=null)radar.close();return;}
   frame=radar;
   WeatherSatelliteClient.Frame shownFrame=frame;
   if(!banner.showHailForecast(risk,state,scope,frame,DURATION,
     ()->finishFrame(shownFrame),
     ()->prefs.edit().putLong("stormHailForecastAt:"+state.uf,System.currentTimeMillis())
      .putLong("stormNoticeAt",System.currentTimeMillis()).apply()))
     {finishFrame(shownFrame);return;}
  });
  return true;
 }
 private boolean showPotential(NationalStormClient.Forecast forecast,android.content.SharedPreferences prefs,long now){
  if(forecast==null)return false;
  BrazilGeoStates states=BrazilGeoStates.load(c);
  if(states==null)return false;
  NationalStormClient.Potential selected=null;
  BrazilGeoStates.State region=null;
  long oldest=Long.MAX_VALUE;
  for(NationalStormClient.Potential point:forecast.potential){
   if(!inLiberdade(point.lat,point.lon)||!point.nearTerm(now))continue;
   BrazilGeoStates.State state=states.fromCoordinates(point.lon,point.lat);
   if(state==null)continue;
   long previous=prefs.getLong("stormPotentialAt:"+state.uf,0);
   if(!canNotify(now,0,previous))continue;
   if(selected==null||previous<oldest||previous==oldest&&point.at<selected.at){
    selected=point;region=state;oldest=previous;
   }
  }
  if(selected==null)return false;
  NationalStormClient.Potential point=selected;
  BrazilGeoStates.State state=region;
  InfraredPlan.Scope scope=localScope(state.uf,point.lon,point.lat);
  loadLocalRadar(scope,(radar,current)->{
   if(!point.nearTerm(current+DURATION)){if(radar!=null)radar.close();return;}
   frame=radar;
   WeatherSatelliteClient.Frame shownFrame=frame;
   if(!banner.showPotentialForecast(point,state,scope,frame,DURATION,
     ()->finishFrame(shownFrame),
     ()->prefs.edit().putLong("stormPotentialAt:"+state.uf,System.currentTimeMillis())
      .putLong("stormNoticeAt",System.currentTimeMillis()).apply()))
     {finishFrame(shownFrame);return;}
  });
  return true;
 }
 private static InfraredPlan.Scope localScope(String uf,double lon,double lat){
  return new InfraredPlan.Scope(uf,lon-.65,lat-.65,lon+.65,lat+.65);
 }
 private void loadObservationMap(NationalStormClient.Observation point,InfraredPlan.Scope scope,NationalStormClient.Potential potential){
  loadLocalRadar(scope,(radar,now)->{
   if(!point.fresh(now+DURATION)){if(radar!=null)radar.close();return;}
   frame=radar;
   if(frame!=null&&Math.abs(frame.at-point.end)>15*60000L){frame.close();frame=null;}
   WeatherSatelliteClient.Frame shownFrame=frame;
   if(!banner.showWeatherObservation(point,scope,frame,potential,DURATION,
     ()->finishFrame(shownFrame),
     ()->Prefs.get(c).edit().putLong("stormObservationAt:"+point.state.uf,System.currentTimeMillis())
      .putLong("stormObservationAtSource:"+point.state.uf,point.end)
      .putLong("stormNoticeAt",System.currentTimeMillis()).apply()))
     {finishFrame(shownFrame);return;}
  });
 }
 private void loadLocalRadar(InfraredPlan.Scope scope,java.util.function.BiConsumer<WeatherSatelliteClient.Frame,Long> show){
  RainViewerTvRadar operation=new RainViewerTvRadar(c);localRadar=operation;busy=true;
  int ticket=generation;
  worker.execute(()->{
   WeatherSatelliteClient.Frame result=null;
   WeatherSatelliteClient.Frame satellite=null;
   try(WeatherSatelliteClient geography=new WeatherSatelliteClient(c)){
    // Mapa novo em tudo: eco local sobre satelite+relevo,
    // nunca fundo escuro/cinza por construcao.
    satellite=geography.latestOrImageryBase(scope,
     System.currentTimeMillis(),6000);
    result=operation.local(geography,scope,8000,satellite,
     java.util.Collections.emptyList());
   }catch(Exception|OutOfMemoryError unavailable){}
   finally{if(satellite!=null)satellite.close();operation.close();}
   WeatherSatelliteClient.Frame ready=result;
   main.post(()->{
    if(localRadar==operation){localRadar=null;busy=false;}
    long now=System.currentTimeMillis();
    if(closed||ticket!=generation||!enabled()||!allowed.getAsBoolean()){
     if(ready!=null)ready.close();return;
    }
    WeatherSatelliteClient.Frame radar=ready;
    if(radar!=null&&(!radar.validAt(now+DURATION)||now-radar.at>30*60000L)){radar.close();radar=null;}
    show.accept(radar,now);
   });
  });
 }
 static boolean canNotify(long now,long lastAny,long lastRadar){return (lastAny<=0||lastAny>now||now-lastAny>=GLOBAL_GAP)&&(lastRadar<=0||lastRadar>now||now-lastRadar>=COOLDOWN);}
 private void finishFrame(WeatherSatelliteClient.Frame shownFrame){
  if(frame==shownFrame)frame=null;
  if(shownFrame!=null)shownFrame.close();
 }
 void hide(){
  // Cancelamento explicito do dono: banner.hide retira so o
  // storm proprio (ativo/pendente); frame fecha aqui.
  generation++;if(client!=null){client.close();client=null;}if(localRadar!=null){localRadar.close();localRadar=null;}if(trackingRadar!=null){trackingRadar.close();trackingRadar=null;}busy=false;banner.hide();if(frame!=null){frame.close();frame=null;}
 }
 public void close(){closed=true;main.removeCallbacksAndMessages(null);hide();if(worker!=null)worker.shutdownNow();}
}
