package top.monitorglobal.tv;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.job.JobInfo;
import android.app.job.JobParameters;
import android.app.job.JobScheduler;
import android.app.job.JobService;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Handler;
import android.os.Looper;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import top.monitorglobal.mobile.R;

/**
 * Local rain alarm based on the same free RainViewer observed frames used by
 * Radar AI.  It reads only the tiles intersecting a 60 km search radius,
 * never sends the exact GPS point to the provider and never tracks location
 * in the background: GPS, when the user opted in, is the system's last known
 * fix; otherwise the manually chosen municipality is used.
 */
public final class PhoneRainAlarmJob extends JobService {
 static final String CATEGORY="rain-alarm";
 static final String ROUTE="rain-alarm";
 private static final String CHANNEL="rain-alarm";
 private static final int PERIODIC_JOB=271121,IMMEDIATE_JOB=271122,NOTIFICATION_ID=271123;
 private static final long PERIOD_MS=15*60000L,MAX_FRAME_AGE_MS=35*60000L;
 private static final int ZOOM=7,TILE=256,SAMPLE_STEP=2;
 private static final String METADATA_URL="https://api.rainviewer.com/public/weather-maps.json";
 private static final String TILE_ORIGIN="https://tilecache.rainviewer.com";
 // RainViewer Universal Blue (scheme 2), same published colour order already
 // used by phone-storm-signals.js.  Index is dBZ + 32; duplicates keep the
 // first (lowest) dBZ, exactly as the packaged Radar AI code does.
 private static final String[] COLORS={"","","","","","","","","","","","","","","","","","","","","","","","","","","","","","","","","","","","","","","","","","","","","","","","","","","88ddee","6cd1eb","51c5e8","36bae5","1baee2","00a3e0","009ad5","0091ca","0088bf","007fb4","0077aa","0070a3","00699c","006295","005b8e","005588","005180","004e78","004a70","004768","ffee00","ffe000","ffd200","ffc500","ffb700","ffaa00","ff9f00","ff9500","ff8b00","ff8100","ff4400","f23600","e62800","d91b00","cd0d00","c10000","a80000","8f0000","760000","5d0000","ffaaff","ff9fff","ff95ff","ff8bff","ff81ff","ff77ff","ff6cff","ff62ff","ff58ff","ff4eff","ffffff","ffffff","ffffff","ffffff","ffffff","ffffff","ffffff","ffffff","ffffff","ffffff","00ff00","00ff00","00ff00","00ff00","00ff00","00ff00","00ff00","00ff00","00ff00","00ff00","00ff00","00ff00","00ff00","00ff00","00ff00","00ff00","00ff00","00ff00","00ff00","00ff00","00ff00"};
 private static final Map<Integer,Integer> COLOR_DBZ=colorDbz();
 private ExecutorService executor;
 private volatile Checker activeChecker;

 private static Map<Integer,Integer> colorDbz(){
  Map<Integer,Integer> out=new HashMap<>();
  for(int i=0;i<COLORS.length;i++){
   if(COLORS[i].isEmpty())continue;
   int rgb=Integer.parseInt(COLORS[i],16);
   if(!out.containsKey(rgb))out.put(rgb,i-32);
  }
  return out;
 }

 static boolean enabled(Context context){
  return PhonePush.enabled(context)&&PhonePush.categoryEnabled(context,CATEGORY)&&PhonePush.allowed(context);
 }

 static void sync(Context context){
  JobScheduler scheduler=context.getSystemService(JobScheduler.class);
  if(scheduler==null)return;
  if(!enabled(context)){
   scheduler.cancel(PERIODIC_JOB);scheduler.cancel(IMMEDIATE_JOB);return;
  }
  if(scheduler.getPendingJob(PERIODIC_JOB)==null){
   scheduler.schedule(new JobInfo.Builder(PERIODIC_JOB,new ComponentName(context,PhoneRainAlarmJob.class))
    .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
    .setPeriodic(PERIOD_MS,5*60000L).setPersisted(false).build());
  }
  long checkedAt=state(context).optLong("checkedAt",0);
  if(System.currentTimeMillis()-checkedAt>10*60000L)scheduleImmediate(context);
 }

 static void scheduleImmediate(Context context){
  if(!enabled(context))return;
  JobScheduler scheduler=context.getSystemService(JobScheduler.class);
  if(scheduler==null||scheduler.getPendingJob(IMMEDIATE_JOB)!=null)return;
  scheduler.schedule(new JobInfo.Builder(IMMEDIATE_JOB,new ComponentName(context,PhoneRainAlarmJob.class))
   .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).setMinimumLatency(500).setPersisted(false).build());
 }

 interface Callback{void done(boolean ok);}

 /** Foreground refresh from the Clima card; shares the exact alarm analysis. */
 static void checkNow(Context context,Callback callback){
  Context app=context.getApplicationContext();
  ExecutorService work=Executors.newSingleThreadExecutor();
  work.execute(()->{
   boolean ok=false;
   try{ok=new Checker(app).run(true);}catch(Exception ignored){saveFailure(app);}
   final boolean result=ok;
   new Handler(Looper.getMainLooper()).post(()->{if(callback!=null)callback.done(result);});
   work.shutdown();
  });
 }

 @Override public boolean onStartJob(JobParameters params){
  if(!enabled(this))return false;
  ExecutorService work=Executors.newSingleThreadExecutor();
  executor=work;
  work.execute(()->{
   Checker checker=new Checker(this);activeChecker=checker;
   try{checker.run(false);}catch(Exception ignored){saveFailure(this);}
   if(!Thread.currentThread().isInterrupted())jobFinished(params,false);
   work.shutdown();
  });
  return true;
 }

 @Override public boolean onStopJob(JobParameters params){
  Checker checker=activeChecker;
  if(checker!=null)checker.cancel();
  if(executor!=null)executor.shutdownNow();
  return enabled(this);
 }

 static void clearState(Context context){PhonePush.prefs(context).edit().remove("rainAlarmState").apply();sync(context);}

 static JSONObject state(Context context){
  try{
   String raw=PhonePush.prefs(context).getString("rainAlarmState","");
   return raw==null||raw.isEmpty()?new JSONObject():new JSONObject(raw);
  }catch(JSONException ignored){return new JSONObject();}
 }

 private static void saveState(Context context,JSONObject state){
  PhonePush.prefs(context).edit().putString("rainAlarmState",state.toString()).apply();
 }

 private static void saveFailure(Context context){
  JSONObject old=state(context);
  try{
   old.put("checkedAt",System.currentTimeMillis());
   old.put("status","unavailable");
   old.put("message","Radar indisponível nesta consulta. Isso não confirma ausência de chuva.");
   saveState(context,old);
  }catch(JSONException ignored){}
 }

 private static final class Frame{
  final long timeMs;final String path;
  Frame(long timeMs,String path){this.timeMs=timeMs;this.path=path;}
 }

 private static final class Checker{
  private final Context context;
  private volatile HttpURLConnection connection;
  void cancel(){HttpURLConnection current=connection;if(current!=null)current.disconnect();}
  Checker(Context context){this.context=context;}

  boolean run(boolean foreground)throws Exception{
   long now=System.currentTimeMillis();
   PhoneLocalWeather.City manual=PhoneLocalWeather.restore(
    PhoneGpsLocation.prefs(context).getString("homeCity",""));
   PhoneLocalWeather.City place=PhoneGpsLocation.effectiveCity(context,manual);
   boolean gps=PhoneGpsLocation.isGps(place,manual);
   List<Frame> frames=frames(now);
   if(frames.isEmpty())throw new IOException("Sem quadro de radar recente");
   Frame latest=frames.get(frames.size()-1);
   Frame older=null;
   for(int i=frames.size()-2;i>=0;i--){
    long interval=latest.timeMs-frames.get(i).timeMs;
    if(interval>=15*60000L&&interval<=40*60000L){older=frames.get(i);break;}
   }
   GridBuild current=grid(latest,place);
   PhoneRainAlarmModel.Grid olderGrid=null;
   double intervalMinutes=0;
   boolean partial=current.partial;
   if(older!=null){
    try{
     GridBuild previous=grid(older,place);
     olderGrid=previous.grid;partial=partial||previous.partial;
     intervalMinutes=(latest.timeMs-older.timeMs)/60000.0;
    }catch(Exception ignored){
     // Distance/intensity/area remain real; motion is simply unavailable.
     partial=true;
    }
   }
   PhoneRainAlarmModel.Result result=PhoneRainAlarmModel.analyze(
    current.grid,olderGrid,intervalMinutes,partial);
   JSONObject saved=saveResult(place,gps,latest,result,now);
   if(enabled(context))maybeNotify(place,result,now,saved,latest.timeMs);
   return true;
  }

  private JSONObject saveResult(PhoneLocalWeather.City place,boolean gps,Frame latest,
                                PhoneRainAlarmModel.Result result,long now)throws JSONException{
   JSONObject old=state(context);
   JSONObject out=new JSONObject();
   out.put("checkedAt",now);
   out.put("frameAt",latest.timeMs);
   out.put("place",place.title());
   out.put("gps",gps);
   out.put("status",result.echoFound?"echo":"no-echo");
   out.put("partial",result.partial);
   out.put("echoFound",result.echoFound);
   out.put("rainNow",result.rainNow);
   out.put("areaFraction",result.areaFraction);
   out.put("areaScore",result.areaScore);
   out.put("intensityScore",result.intensityScore);
   out.put("peakRateMmH",result.peakRateMmH);
   out.put("peakDbz",result.peakDbz);
   if(result.echoFound){
    out.put("nearestKm",result.nearestKm);
    out.put("nearestDirection",PhoneRainAlarmModel.bearingTo(result.nearestXKm,result.nearestYKm));
   }
   if(result.motion!=null){
    out.put("speedKmh",result.motion.speedKmh);
    out.put("movementDirection",PhoneRainAlarmModel.cardinal(result.motion.headingDeg));
    out.put("motionConfidence",result.motion.confidence);
   }
   if(result.etaMinutes!=null)out.put("etaMinutes",result.etaMinutes);
   out.put("message",summary(place,result,latest.timeMs,now));
   // Preserve the notification episode across analyses.
   for(String key:new String[]{"episodeStartedAt","lastNotifiedAt","lastDistanceKm",
       "lastEtaMinutes","lastIntensityScore","lastRainNow","clearChecks"}){
    if(old.has(key))out.put(key,old.get(key));
   }
   if(!result.qualifiesForAlarm()){
    int clear=old.optInt("clearChecks",0)+1;
    out.put("clearChecks",clear);
    if(clear>=2||now-old.optLong("episodeStartedAt",now)>90*60000L){
     out.remove("episodeStartedAt");out.remove("lastNotifiedAt");
     out.remove("lastDistanceKm");out.remove("lastEtaMinutes");
     out.remove("lastIntensityScore");out.remove("lastRainNow");
    }
   }else out.put("clearChecks",0);
   saveState(context,out);
   return out;
  }

  private void maybeNotify(PhoneLocalWeather.City place,PhoneRainAlarmModel.Result result,
                           long now,JSONObject saved,long frameAt)throws JSONException{
   long episode=saved.optLong("episodeStartedAt",0);
   long lastNotified=saved.optLong("lastNotifiedAt",0);
   double lastDistance=saved.has("lastDistanceKm")?saved.optDouble("lastDistanceKm",Double.NaN):Double.NaN;
   Double lastEta=saved.has("lastEtaMinutes")?saved.optDouble("lastEtaMinutes"):null;
   boolean notify=PhoneRainAlarmModel.shouldNotify(result,now,episode,lastNotified,
    lastDistance,lastEta,saved.optInt("lastIntensityScore",0),saved.optBoolean("lastRainNow",false));
   if(!notify)return;
   if(post(place,result,now,frameAt)){
    if(episode<=0)saved.put("episodeStartedAt",now);
    saved.put("lastNotifiedAt",now);
    saved.put("lastDistanceKm",result.nearestKm);
    if(result.etaMinutes!=null)saved.put("lastEtaMinutes",result.etaMinutes);
    else saved.remove("lastEtaMinutes");
    saved.put("lastIntensityScore",result.intensityScore);
    saved.put("lastRainNow",result.rainNow);
    saveState(context,saved);
   }
  }

  @android.annotation.SuppressLint("MissingPermission")
  private boolean post(PhoneLocalWeather.City place,PhoneRainAlarmModel.Result result,long now,long frameAt){
   if(!enabled(context))return false;
   NotificationManager manager=context.getSystemService(NotificationManager.class);
   if(manager==null)return false;
   NotificationChannel channel=new NotificationChannel(CHANNEL,"Alarme de chuva · Argos",
    NotificationManager.IMPORTANCE_DEFAULT);
   channel.setDescription("Eco de chuva próximo, distância, intensidade, área, deslocamento e chegada estimada");
   manager.createNotificationChannel(channel);
   String title=result.rainNow?"Chuva sobre "+place.title():
    "Chuva "+PhoneRainAlarmModel.distanceText(result.nearestKm)+" · "+place.title();
   String body=notificationBody(result,now);
   Intent open=new Intent(context,PhoneActivity.class)
    .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP|Intent.FLAG_ACTIVITY_SINGLE_TOP)
    .putExtra(PhonePush.ROUTE,ROUTE);
   PendingIntent tap=PendingIntent.getActivity(context,NOTIFICATION_ID,open,
    PendingIntent.FLAG_IMMUTABLE|PendingIntent.FLAG_UPDATE_CURRENT);
   try{
    manager.notify(CHANNEL,NOTIFICATION_ID,new Notification.Builder(context,CHANNEL)
     .setSmallIcon(R.drawable.ic_notification)
     .setContentTitle(title).setContentText(body)
     .setStyle(new Notification.BigTextStyle().bigText(body))
     .setContentIntent(tap).setAutoCancel(true).setOnlyAlertOnce(true)
     .setCategory(Notification.CATEGORY_STATUS).setWhen(now).build());
    // Mesmo aviso no Mosaico Mobile em L, com os fatos rainAlarm*
    // reais do eco (igual ao alarme da TV); sem Mosaico instalado
    // o cliente falha em silêncio e a notificação já saiu.
    MosaicoMobileSinkClient.sendRainAlarm(context,place.title(),result,body,now,frameAt);
    return true;
   }catch(SecurityException ignored){return false;}
  }

  private static double asinh(double value){return Math.log(value+Math.sqrt(value*value+1));}

  private List<Frame> frames(long now)throws Exception{
   JSONObject data=new JSONObject(new String(get(METADATA_URL,30000),StandardCharsets.UTF_8));
   if(!TILE_ORIGIN.equals(data.optString("host")))throw new IOException("Origem do radar inesperada");
   JSONArray past=data.optJSONObject("radar")==null?null:data.getJSONObject("radar").optJSONArray("past");
   if(past==null||past.length()>40)throw new IOException("Quadros do radar inválidos");
   List<Frame> out=new ArrayList<>();
   for(int i=0;i<past.length();i++){
    JSONObject row=past.optJSONObject(i);
    if(row==null)continue;
    long seconds=row.optLong("time",0);
    String path=row.optString("path","");
    long at=seconds*1000L;
    if(seconds<=0||at>now+60000L||now-at>MAX_FRAME_AGE_MS)continue;
    if(!path.matches("/v2/radar/[A-Za-z0-9_-]{1,64}"))continue;
    out.add(new Frame(at,path));
   }
   out.sort(Comparator.comparingLong(frame->frame.timeMs));
   return out;
  }

  private static final class GridBuild{
   final PhoneRainAlarmModel.Grid grid;final boolean partial;
   GridBuild(PhoneRainAlarmModel.Grid grid,boolean partial){this.grid=grid;this.partial=partial;}
  }

  private GridBuild grid(Frame frame,PhoneLocalWeather.City place)throws Exception{
   double scale=TILE*Math.pow(2,ZOOM);
   double centerX=(place.lon+180)/360.0*scale;
   double centerY=(1-asinh(Math.tan(Math.toRadians(place.lat)))/Math.PI)/2*scale;
   double kmPerPixel=40075.016686*Math.cos(Math.toRadians(place.lat))/scale;
   int radiusPixels=(int)Math.ceil(PhoneRainAlarmModel.MOTION_RADIUS_KM/kmPerPixel);
   int minX=(int)Math.floor(centerX-radiusPixels),maxX=(int)Math.ceil(centerX+radiusPixels);
   int minY=(int)Math.floor(centerY-radiusPixels),maxY=(int)Math.ceil(centerY+radiusPixels);
   int tileMinX=Math.floorDiv(minX,TILE),tileMaxX=Math.floorDiv(maxX,TILE);
   int tileMinY=Math.floorDiv(minY,TILE),tileMaxY=Math.floorDiv(maxY,TILE);
   Map<String,Bitmap> tiles=new HashMap<>();
   boolean partial=false;
   try{
    for(int ty=tileMinY;ty<=tileMaxY;ty++)for(int tx=tileMinX;tx<=tileMaxX;tx++){
     String url=TILE_ORIGIN+frame.path+"/"+TILE+"/"+ZOOM+"/"+tx+"/"+ty+"/2/1_1.png";
     try{
      byte[] bytes=get(url,600000);
      Bitmap bitmap=BitmapFactory.decodeByteArray(bytes,0,bytes.length);
      if(bitmap==null||bitmap.getWidth()!=TILE||bitmap.getHeight()!=TILE)throw new IOException("Tile inválido");
      tiles.put(tx+"/"+ty,bitmap);
     }catch(Exception error){
      partial=true;
      // The tile containing the place is indispensable; an outer tile can
      // only make the result explicitly partial.
      if(tx==Math.floorDiv((int)centerX,TILE)&&ty==Math.floorDiv((int)centerY,TILE))throw error;
     }
    }
    int width=(maxX-minX)/SAMPLE_STEP+1,height=(maxY-minY)/SAMPLE_STEP+1;
    int[] dbz=new int[width*height];
    java.util.Arrays.fill(dbz,PhoneRainAlarmModel.MISSING);
    for(int row=0;row<height;row++)for(int col=0;col<width;col++){
     int gx=minX+col*SAMPLE_STEP,gy=minY+row*SAMPLE_STEP;
     int best=PhoneRainAlarmModel.MISSING,support=0;
     for(int dy=0;dy<SAMPLE_STEP;dy++)for(int dx=0;dx<SAMPLE_STEP;dx++){
      Integer value=pixelDbz(tiles,gx+dx,gy+dy);
      if(value==null)continue;
      best=Math.max(best,value);
      if(value>=PhoneRainAlarmModel.WET_DBZ)support++;
     }
     // One isolated coloured pixel is not an alarm.  A stronger echo may
     // stand alone; a weak one needs support inside its sampled cell.
     if(best>=25||(best>=PhoneRainAlarmModel.WET_DBZ&&support>=2))dbz[row*width+col]=best;
    }
    double originX=(minX-centerX)*kmPerPixel;
    double originY=(centerY-minY)*kmPerPixel;
    return new GridBuild(new PhoneRainAlarmModel.Grid(
     width,height,SAMPLE_STEP*kmPerPixel,originX,originY,dbz),partial);
   }finally{
    for(Bitmap bitmap:tiles.values())bitmap.recycle();
   }
  }

  private Integer pixelDbz(Map<String,Bitmap> tiles,int gx,int gy){
   Bitmap bitmap=tiles.get(Math.floorDiv(gx,TILE)+"/"+Math.floorDiv(gy,TILE));
   if(bitmap==null)return null;
   int pixel=bitmap.getPixel(Math.floorMod(gx,TILE),Math.floorMod(gy,TILE));
   if(((pixel>>>24)&0xff)<245)return null;
   return COLOR_DBZ.get(pixel&0xffffff);
  }

  private byte[] get(String url,int limit)throws IOException{
   HttpURLConnection request=(HttpURLConnection)new URL(url).openConnection();
   connection=request;
   request.setConnectTimeout(8000);request.setReadTimeout(12000);
   request.setInstanceFollowRedirects(false);
   request.setRequestProperty("Accept",url.endsWith(".png")?"image/png":"application/json");
   request.setRequestProperty("User-Agent","ArgosOrbisMobile");
   try{
    if(Thread.currentThread().isInterrupted())throw new IOException("Cancelado");
    if(request.getResponseCode()!=200)throw new IOException("Fonte indisponível");
    long declared=request.getContentLengthLong();
    if(declared>limit)throw new IOException("Resposta acima do limite");
    ByteArrayOutputStream out=new ByteArrayOutputStream();
    try(InputStream input=request.getInputStream()){
     byte[] chunk=new byte[8192];int read;
     while((read=input.read(chunk))!=-1){
      if(Thread.currentThread().isInterrupted())throw new IOException("Cancelado");
      if(out.size()+read>limit)throw new IOException("Resposta acima do limite");
      out.write(chunk,0,read);
     }
    }
    return out.toByteArray();
   }finally{
    request.disconnect();
    if(connection==request)connection=null;
   }
  }
 }

 static String summary(PhoneLocalWeather.City place,PhoneRainAlarmModel.Result result,
                       long frameAt,long now){
  String frame=new SimpleDateFormat("HH:mm",Locale.forLanguageTag("pt-BR")).format(new Date(frameAt));
  if(!result.echoFound){
   return "Nenhum eco de chuva detectado num raio de 60 km de "+place.title()+
    " no quadro das "+frame+". Áreas sem eco podem estar sem cobertura; isso não confirma ausência de chuva.";
  }
  StringBuilder text=new StringBuilder();
  text.append(result.rainNow?"Chuva sobre ": "Eco mais próximo ")
      .append(result.rainNow?place.title():PhoneRainAlarmModel.distanceText(result.nearestKm)+
       " de "+place.title()+", a "+PhoneRainAlarmModel.bearingTo(result.nearestXKm,result.nearestYKm));
  text.append(" · intensidade ").append(result.intensityScore).append("/10 (")
      .append(PhoneRainAlarmModel.intensityLabel(result.intensityScore)).append(", pico aprox. ")
      .append(PhoneRainAlarmModel.number(result.peakRateMmH)).append(" mm/h)");
  text.append(" · área ").append(result.areaScore).append("/10 no raio de 50 km");
  if(result.motion!=null){
   text.append(" · deslocamento para ")
       .append(PhoneRainAlarmModel.cardinal(result.motion.headingDeg))
       .append(" a cerca de ").append(Math.round(result.motion.speedKmh/5.0)*5).append(" km/h");
  }else text.append(" · deslocamento não confiável nesta consulta");
  text.append(" · ").append(PhoneRainAlarmModel.etaText(result.etaMinutes,now));
  text.append(". Quadro RainViewer das ").append(frame).append(".");
  if(result.partial)text.append(" Cobertura parcial nesta consulta.");
  return text.toString();
 }

 private static String notificationBody(PhoneRainAlarmModel.Result result,long now){
  StringBuilder body=new StringBuilder();
  body.append("Intensidade ").append(result.intensityScore).append("/10 · área ")
      .append(result.areaScore).append("/10");
  if(result.motion!=null){
   body.append("\nDeslocamento para ")
       .append(PhoneRainAlarmModel.cardinal(result.motion.headingDeg))
       .append(" a cerca de ").append(Math.round(result.motion.speedKmh/5.0)*5).append(" km/h");
  }
  body.append("\n").append(PhoneRainAlarmModel.etaText(result.etaMinutes,now));
  body.append("\nEstimativa do radar; a célula pode mudar, enfraquecer ou dissipar.");
  return body.toString();
 }
}
