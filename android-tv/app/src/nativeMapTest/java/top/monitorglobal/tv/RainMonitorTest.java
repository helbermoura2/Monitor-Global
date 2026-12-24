package top.monitorglobal.tv;
import android.content.*;import android.os.*;import org.json.*;import org.junit.*;import org.junit.runner.RunWith;import org.robolectric.*;import org.robolectric.annotation.*;import java.util.concurrent.*;import java.util.concurrent.atomic.*;import static org.junit.Assert.*;
@RunWith(RobolectricTestRunner.class) @Config(sdk=35,qualifiers="w1280dp-h720dp-land-hdpi") @GraphicsMode(GraphicsMode.Mode.NATIVE)
public class RainMonitorTest {
 private Object value(Object target,String name)throws Exception{java.lang.reflect.Field f=target.getClass().getDeclaredField(name);f.setAccessible(true);return f.get(target);}
 private void set(Object target,String name,Object v)throws Exception{java.lang.reflect.Field f=target.getClass().getDeclaredField(name);f.setAccessible(true);f.set(target,v);}
 private JSONObject sample()throws Exception{long now=System.currentTimeMillis(),start=now/60000*60000;JSONArray p=new JSONArray();for(int i=0;i<120;i++)p.put(new JSONObject().put("start",start+i*60000).put("end",start+(i+1)*60000).put("rate",8).put("type","rain"));return new JSONObject().put("version","tv-rain-v1").put("area","liberdade").put("ok",true).put("at",now).put("expiresAt",now+600000).put("loc",new JSONObject().put("lat",RainForecast.LATITUDE).put("lng",RainForecast.LONGITUDE)).put("forecast",p);}
 @Test public void slowWeatherIoNeverBlocksMainAndHigherPriorityContentPreventsTheOverlay()throws Exception{
  Context c=RuntimeEnvironment.getApplication();Prefs.get(c).edit().clear().putBoolean("weatherHourly",false).putInt("rainMode",2).commit();org.robolectric.shadows.ShadowSettings.setCanDrawOverlays(true);Shadows.shadowOf((PowerManager)c.getSystemService(Context.POWER_SERVICE)).setIsInteractive(true);
  CountDownLatch entered=new CountDownLatch(1),release=new CountDownLatch(1);AtomicBoolean allowed=new AtomicBoolean(false);JSONObject data=sample();RainMonitor monitor=new RainMonitor(c,allowed::get,()->{entered.countDown();release.await(5,TimeUnit.SECONDS);return data;});
  try{monitor.tick();assertTrue(entered.await(2,TimeUnit.SECONDS));AtomicBoolean mainWorks=new AtomicBoolean();new Handler(Looper.getMainLooper()).post(()->mainWorks.set(true));Shadows.shadowOf(Looper.getMainLooper()).idle();assertTrue(mainWorks.get());assertNull(value(value(monitor,"overlay"),"current"));release.countDown();long deadline=System.nanoTime()+TimeUnit.SECONDS.toNanos(5);while((Boolean)value(monitor,"busy")&&System.nanoTime()<deadline){Thread.sleep(5);Shadows.shadowOf(Looper.getMainLooper()).idle();}assertFalse((Boolean)value(monitor,"busy"));assertNull(value(value(monitor,"overlay"),"current"));assertEquals("",Prefs.get(c).getString("rainLastKey",""));allowed.set(true);monitor.tick();assertNotNull(value(value(monitor,"overlay"),"current"));assertEquals("",Prefs.get(c).getString("rainLastKey",""));Shadows.shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofSeconds(13));assertEquals("now:forte",Prefs.get(c).getString("rainLastKey",""));monitor.hide();assertNull(value(value(monitor,"overlay"),"current"));monitor.tick();assertNull(value(value(monitor,"overlay"),"current"));}finally{release.countDown();monitor.close();}ExecutorService executor=(ExecutorService)value(monitor,"worker");assertTrue(executor.awaitTermination(5,TimeUnit.SECONDS));assertNull(value(value(monitor,"overlay"),"current"));
 }
 @Test public void disabledWeatherDoesNotStartARequestOrWorker()throws Exception{Context c=RuntimeEnvironment.getApplication();Prefs.get(c).edit().clear().putBoolean("weatherHourly",false).putInt("rainMode",0).commit();AtomicInteger calls=new AtomicInteger();RainMonitor monitor=new RainMonitor(c,()->true,()->{calls.incrementAndGet();return sample();});try{monitor.tick();assertEquals(0,calls.get());assertNull(value(monitor,"worker"));}finally{monitor.close();}}

 @Test public void rainNoticeDoesNotGetConsumedBySimultaneousHourlyWeather()throws Exception{
  Context c=RuntimeEnvironment.getApplication();Prefs.get(c).edit().clear().putBoolean("weatherHourly",true).putBoolean("weatherSatellite",false).putInt("rainMode",1).commit();
  org.robolectric.shadows.ShadowSettings.setCanDrawOverlays(true);Shadows.shadowOf((PowerManager)c.getSystemService(Context.POWER_SERVICE)).setIsInteractive(true);
  long now=System.currentTimeMillis(),start=now/3600000*3600000;
  JSONObject weather=new JSONObject().put("version","tv-weather-v1").put("area","liberdade").put("ok",true).put("loc",new JSONObject().put("lat",RainForecast.LATITUDE).put("lng",RainForecast.LONGITUDE)).put("at",now).put("generatedAt",now).put("expiresAt",Math.min(now+3600000,start+3600000)).put("current",new JSONObject().put("start",start).put("temperature",22).put("feels",23).put("condition","Cloudy"));
  RainMonitor monitor=new RainMonitor(c,()->true,this::sample,()->weather);
  try{
   monitor.tick();for(int n=0;n<1000&&((Boolean)value(monitor,"busy")||(Boolean)value(monitor,"weatherBusy"));n++){Thread.sleep(5);Shadows.shadowOf(Looper.getMainLooper()).idle();}
   android.view.ViewGroup host=(android.view.ViewGroup)value(value(monitor,"overlay"),"current");assertNotNull(host);
   assertEquals(TvBroadcastInfoView.RAIN,((Integer)value(host.getChildAt(0),"kind")).intValue());
   assertEquals(0,Prefs.get(c).getLong("weatherLastNotice",0));assertEquals("",Prefs.get(c).getString("rainLastKey",""));
   Shadows.shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(RainOverlay.DURATION+1000));
   assertEquals("now:forte",Prefs.get(c).getString("rainLastKey",""));
  }finally{monitor.close();}
 }

 @Test public void automaticRainStartsRadarSearchBeforeShowEventSoFrameIsExpected()throws Exception{
  Context c=RuntimeEnvironment.getApplication();Prefs.get(c).edit().clear().putBoolean("weatherHourly",false).putBoolean("weatherSatellite",true).putInt("rainMode",2).commit();
  org.robolectric.shadows.ShadowSettings.setCanDrawOverlays(true);Shadows.shadowOf((PowerManager)c.getSystemService(Context.POWER_SERVICE)).setIsInteractive(true);
  AtomicInteger searches=new AtomicInteger();CountDownLatch release=new CountDownLatch(1);
  WeatherSatelliteSequence sequence=new WeatherSatelliteSequence(c,()->true,()->{
   int search=searches.incrementAndGet();
   return new WeatherSatelliteSequence.Loader(){
    public WeatherSatelliteClient.Frame load()throws Exception{
     // Primeira busca morre sem frame; a segunda fica em andamento.
     if(search>1)release.await(5,TimeUnit.SECONDS);
     return null;
    }
    // close() nao libera o latch: o cancel do restart fecharia o
    // primeiro loader e a segunda busca terminaria na hora,
    // derrubando loading() antes da assertiva. So o finally libera.
    public void close(){}
   };
  });
  // Host Mosaico falso assistindo: captura o SHOW_EVENT real.
  java.util.concurrent.atomic.AtomicReference<Bundle> showEvent=new java.util.concurrent.atomic.AtomicReference<>();
  MosaicoSinkClient sink=MosaicoSinkClient.get(c);
  RainMonitor monitor=new RainMonitor(c,()->true,this::sample,()->new JSONObject(),sequence);
  try{
   // Uptime > 0 para o canal falso contar como vivo (heartbeat).
   org.robolectric.shadows.ShadowSystemClock.advanceBy(java.time.Duration.ofSeconds(60));
   // Prepare morto/falho ainda pendente: sem loading, sem frame.
   sequence.prepare(false);
   for(int n=0;n<1000&&(sequence.loading()||!(Boolean)value(sequence,"failed"));n++){Thread.sleep(5);Shadows.shadowOf(Looper.getMainLooper()).idle();}
   assertEquals(1,searches.get());assertTrue(sequence.pending());assertFalse(sequence.loading());assertNull(sequence.currentFrame());
   set(sink,"remote",new Messenger(new Handler(Looper.getMainLooper(),message->{
    if(message.what==MosaicoProtocol.SHOW_EVENT)showEvent.set(new Bundle(message.getData()));
    return true;
   })));
   set(sink,"bound",true);set(sink,"helloAck",true);set(sink,"watching",true);
   set(sink,"capabilities",MosaicoProtocol.CAP_L|MosaicoProtocol.CAP_RADAR_FRAME);
   set(sink,"lastHeartbeatAckUptime",SystemClock.uptimeMillis());
   monitor.tick();
   // SHOW_EVENT sai para o host falso; o Pending do sink guarda
   // os details saneados que foram no Bundle.
   java.util.Map<?,?> pending=(java.util.Map<?,?>)value(sink,"pending");
   for(int n=0;n<1000&&showEvent.get()==null&&pending.isEmpty();n++){Thread.sleep(5);Shadows.shadowOf(Looper.getMainLooper()).idle();}
   Shadows.shadowOf(Looper.getMainLooper()).idle();
   assertFalse("chuva automatica deve sair no SHOW_EVENT",pending.isEmpty());
   Object entry=pending.values().iterator().next();
   MosaicoEventDetails sent=(MosaicoEventDetails)value(entry,"details");
   assertNotNull(sent);
   if(showEvent.get()!=null)assertEquals("rain",showEvent.get().getString("category"));
   // Busca reiniciada ANTES do SHOW_EVENT: loading ativo no envio
   // marca frameExpected e o host reserva o inset do L para o
   // frame tardio. Prepare depois (ou morto reaproveitado)
   // sairia frameExpected=false e o mapa nao entraria.
   assertEquals(2,searches.get());assertTrue(sequence.loading());
   assertTrue("frameExpected reserva o inset do L",sent.frameExpected);
   if(showEvent.get()!=null)
    assertTrue(showEvent.get().getBoolean("frameExpected"));
  }finally{
   release.countDown();monitor.close();
   // Restaura o singleton sem host: nada vaza para outros testes.
   ((Handler)value(sink,"main")).removeCallbacksAndMessages(null);
   ((java.util.Map<?,?>)value(sink,"pending")).clear();
   set(sink,"remote",null);set(sink,"bound",false);set(sink,"helloAck",false);set(sink,"watching",false);set(sink,"capabilities",0);set(sink,"lastHeartbeatAckUptime",0L);
   set(sink,"nextBindUptime",SystemClock.uptimeMillis()+60000L);set(sink,"shutdown",false);
  }
 }

 @Test public void lastGoodFrameSurvivesCancelAndPreloadGateHolds()throws Exception{
  // Foto 2026-12-24 19:17: lateral preta "Aguardando frame" no
  // comeco do alerta. O frame bom fica retido entre eventos
  // (last-good por escopo) e ja sai no SHOW_EVENT seguinte; a
  // busca nova substitui quando chega, sem preto no meio.
  Context c=RuntimeEnvironment.getApplication();
  long now=System.currentTimeMillis();
  InfraredPlan.Scope scope=WeatherSatelliteSequence.HOURLY_SCOPE;
  WeatherSatelliteClient.Frame first=new WeatherSatelliteClient.Frame(
   android.graphics.Bitmap.createBitmap(64,64,android.graphics.Bitmap.Config.ARGB_8888),
   null,now-5*60000L,scope,java.util.Collections.singletonList(now-5*60000L));
  WeatherSatelliteClient.Frame second=new WeatherSatelliteClient.Frame(
   android.graphics.Bitmap.createBitmap(64,64,android.graphics.Bitmap.Config.ARGB_8888),
   null,now-60000L,scope,java.util.Collections.singletonList(now-60000L));
  java.util.ArrayDeque<WeatherSatelliteClient.Frame> frames=new java.util.ArrayDeque<>();
  frames.add(first);frames.add(second);
  WeatherSatelliteSequence sequence=new WeatherSatelliteSequence(c,()->true,()->
   new WeatherSatelliteSequence.Loader(){
    public WeatherSatelliteClient.Frame load(){return frames.poll();}
    public void close(){}
   });
  try{
   sequence.prepare(true);
   for(int n=0;n<1000&&sequence.currentFrame()==null;n++){Thread.sleep(5);Shadows.shadowOf(Looper.getMainLooper()).idle();}
   assertSame(first,sequence.currentFrame());
   // Fim do evento (cancel): o frame bom NAO fecha nem some.
   sequence.cancel();
   assertSame("last-good retido entre eventos",first,sequence.currentFrame());
   assertFalse(first.image.isRecycled());
   // Proximo alerta: prepare novo com o last-good ja na mao.
   sequence.prepare(true);
   assertSame(first,sequence.currentFrame());
   for(int n=0;n<1000&&sequence.currentFrame()!=second;n++){Thread.sleep(5);Shadows.shadowOf(Looper.getMainLooper()).idle();}
   assertSame("frame novo substitui o last-good",second,sequence.currentFrame());
   sequence.cancel();
   assertSame(second,sequence.currentFrame());
  }finally{sequence.close();}
  assertTrue("close libera o cache",second.image.isRecycled());
  // Gate da pre-carga: sem frame ou frame velho busca; fresco nao.
  assertTrue(WeatherSatelliteSequence.preloadDue(0,now));
  assertTrue(WeatherSatelliteSequence.preloadDue(now-11*60000L,now));
  assertFalse(WeatherSatelliteSequence.preloadDue(now-60000L,now));
 }
}
