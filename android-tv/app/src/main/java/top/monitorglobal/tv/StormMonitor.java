package top.monitorglobal.tv;
import android.content.Context;
import android.os.*;
import android.provider.Settings;
import java.util.concurrent.*;
import java.util.function.BooleanSupplier;

/** Bounded national rotation; no competing overlays, no forecast-triggered warning. */
final class StormMonitor implements AutoCloseable {
 static final long INTERVAL=5*60000L,COOLDOWN=60*60000L,GLOBAL_GAP=5*60000L,DURATION=15000;
 private final Context c;private final BooleanSupplier allowed;private final Handler main=new Handler(Looper.getMainLooper());private final Banner banner;
 private ExecutorService worker;private NationalStormClient client;private WeatherSatelliteClient.Frame frame;private boolean closed,started,busy;private int generation;private final Runnable pulse=()->tick();
 StormMonitor(Context c,BooleanSupplier allowed){this.c=c;this.allowed=allowed;banner=new Banner(c);}
 private boolean enabled(){PowerManager p=c.getSystemService(PowerManager.class);return Prefs.get(c).getBoolean("enabled",false)&&Prefs.get(c).getBoolean("weatherSatellite",true)&&(p==null||p.isInteractive())&&Settings.canDrawOverlays(c);}
 boolean showing(){return frame!=null;}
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
    if(ready.frame==null)return;
    long current=System.currentTimeMillis(),delivered=Prefs.get(c).getLong("stormNoticeAt",0);String id=ready.radarKey+"|"+ready.frame.at;String radarKey="stormNoticeAt:"+ready.radarKey;long radarDelivered=Prefs.get(c).getLong(radarKey,0);
    if(!enabled()||!allowed.getAsBoolean()||!ready.frame.storm.fresh(current)||id.equals(Prefs.get(c).getString("stormNoticeKey",""))||!canNotify(current,delivered,radarDelivered)){ready.frame.close();return;}
    frame=ready.frame;
    if(!banner.showSatellite(frame,"",DURATION,this::hide)){hide();return;}
    Prefs.get(c).edit().putString("stormNoticeKey",id).putLong("stormNoticeAt",current).putLong(radarKey,current).apply();
    // The banner also dismisses normally; this bounds ownership even if drawing never starts.
    main.postDelayed(()->{if(frame==ready.frame)hide();},DURATION+3000);
   });
  });
 }
 static boolean canNotify(long now,long lastAny,long lastRadar){return (lastAny<=0||lastAny>now||now-lastAny>=GLOBAL_GAP)&&(lastRadar<=0||lastRadar>now||now-lastRadar>=COOLDOWN);}
 void hide(){generation++;if(client!=null){client.close();client=null;busy=false;}banner.hide();if(frame!=null){frame.close();frame=null;}}
 public void close(){closed=true;main.removeCallbacksAndMessages(null);hide();if(worker!=null)worker.shutdownNow();}
}
