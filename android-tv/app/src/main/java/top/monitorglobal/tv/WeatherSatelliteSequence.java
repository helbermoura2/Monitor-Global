package top.monitorglobal.tv;
import android.content.*;import android.graphics.*;import android.graphics.drawable.GradientDrawable;import android.os.*;import android.provider.Settings;import android.view.*;import android.widget.*;import java.util.concurrent.*;import java.util.function.BooleanSupplier;
/** Prefetch during the weather countdown; always give bounded feedback after weather. */
final class WeatherSatelliteSequence implements AutoCloseable {
 static final long AFTER_WEATHER=13000,DURATION=15000,WAIT_FOR_IMAGE=20000,ERROR_DURATION=8000,TOTAL=AFTER_WEATHER+WAIT_FOR_IMAGE+DURATION+500,PREPARE_TTL=60000;
 static final InfraredPlan.Scope RADAR_REGION=new InfraredPlan.Scope("SP/RJ",-50,-27,-40,-18);
 static final InfraredPlan.Scope HOURLY_CAPPI=new InfraredPlan.Scope("SÃO PAULO",
  RainForecast.LONGITUDE-.65,RainForecast.LATITUDE-.65,RainForecast.LONGITUDE+.65,RainForecast.LATITUDE+.65);
 interface Loader {WeatherSatelliteClient.Frame load()throws Exception;void close();default void onFrame(java.util.function.Consumer<WeatherSatelliteClient.Frame> receiver){}}
 private final Context context;private final BooleanSupplier allowed;private final Banner banner;private final Handler main=new Handler(Looper.getMainLooper());private final Handler delivery=new Handler(Looper.getMainLooper());private final java.util.function.Function<Boolean,Loader> factory;private ExecutorService worker;private Loader reader;private WeatherSatelliteClient.Frame frame;private WeatherSatelliteCard card;private FrameLayout current;private int generation;private boolean hourlyCappi,closed,pending,armed,failed,rendered,flipExpected,waitingShown;private long showAt;
 static final long RADAR_BUDGET=14000,FALLBACK_BUDGET=12000,PARALLEL_BUDGET=30000;
 WeatherSatelliteSequence(Context c,BooleanSupplier allowed){this(c,allowed,hourly->{
  if(hourly){
   RadarMapClient radar=new RadarMapClient();
   WeatherSatelliteClient geography=new WeatherSatelliteClient(c);
   return new Loader(){
    public WeatherSatelliteClient.Frame load()throws Exception{
     return radar.hourly(geography,HOURLY_CAPPI,System.currentTimeMillis(),RADAR_BUDGET);
    }
    public void close(){radar.close();geography.close();}
   };
  }
  WeatherSatelliteClient client=new WeatherSatelliteClient(c);WeatherSatelliteClient geography=new WeatherSatelliteClient(c),fallbackGeography=new WeatherSatelliteClient(c);RadarMapClient radar=new RadarMapClient();RainViewerTvRadar fallback=new RainViewerTvRadar(c);return new Loader(){
  private volatile boolean stopped;
  private java.util.function.Consumer<WeatherSatelliteClient.Frame> receiver;
  public void onFrame(java.util.function.Consumer<WeatherSatelliteClient.Frame> receiver){this.receiver=receiver;}
  public WeatherSatelliteClient.Frame load()throws Exception{
   final Object gate=new Object();final boolean[] accepting={true};
   final WeatherSatelliteClient.Frame[] results=new WeatherSatelliteClient.Frame[3];
   final CountDownLatch complete=new CountDownLatch(3);
   ExecutorService tasks=Executors.newFixedThreadPool(3);
   java.util.function.BiConsumer<Integer,WeatherSatelliteClient.Frame> finish=(index,result)->{
    synchronized(gate){if(accepting[0]&&!stopped){if(result!=null&&receiver!=null)receiver.accept(result);else results[index]=result;}else if(result!=null)result.close();}
    complete.countDown();
   };
   try{
    tasks.execute(()->{WeatherSatelliteClient.Frame primary=null;
     try{long now=System.currentTimeMillis();RadarMapClient.Frame observed=radar.latestWithin(now,RADAR_BUDGET);
      if(!stopped&&observed.at<=now&&now-observed.at<=60*60000L){
       Bitmap image=RadarMapRender.render(c,geography,RADAR_REGION,observed);
       if(stopped)image.recycle();else primary=WeatherSatelliteClient.Frame.radar(image,observed,RADAR_REGION);
      }
     }catch(Exception|OutOfMemoryError error){if(!stopped)android.util.Log.w("ArgosRadar","Radar automático indisponível",error);}
     finally{radar.close();geography.close();finish.accept(0,primary);}
    });
    tasks.execute(()->{WeatherSatelliteClient.Frame alternate=null;
     try{if(!stopped)alternate=fallback.latest(fallbackGeography,RADAR_REGION,FALLBACK_BUDGET);}
     catch(Exception|OutOfMemoryError error){if(!stopped)android.util.Log.w("ArgosRadar","Radar alternativo RainViewer indisponível",error);}
     finally{fallback.close();fallbackGeography.close();finish.accept(2,alternate);}
    });
    tasks.execute(()->{WeatherSatelliteClient.Frame satellite=null;
     try{if(!stopped){satellite=client.latest(RADAR_REGION,System.currentTimeMillis());
     }}catch(Exception|OutOfMemoryError error){if(!stopped)android.util.Log.w("ArgosRadar","Infravermelho indisponível",error);}
     finally{client.close();finish.accept(1,satellite);}
    });
    complete.await(PARALLEL_BUDGET,TimeUnit.MILLISECONDS);
    synchronized(gate){
     accepting[0]=false;
     if(stopped)return null;
     WeatherSatelliteClient.Frame primary=results[0],satellite=results[1],alternative=results[2];results[0]=null;results[1]=null;results[2]=null;
     if(primary==null)primary=alternative;else if(alternative!=null)alternative.close();
     if(primary==null)return satellite;
     primary.alternate=satellite;return primary;
    }
   }finally{
    synchronized(gate){accepting[0]=false;for(WeatherSatelliteClient.Frame result:results)if(result!=null)result.close();}
    tasks.shutdownNow();radar.close();fallback.close();geography.close();fallbackGeography.close();client.close();
   }
  }
  public void close(){stopped=true;radar.close();fallback.close();geography.close();fallbackGeography.close();client.close();}
 };});}
 WeatherSatelliteSequence(Context c,BooleanSupplier allowed,java.util.function.Supplier<Loader> factory){this(c,allowed,hourly->factory.get());}
 private WeatherSatelliteSequence(Context c,BooleanSupplier allowed,java.util.function.Function<Boolean,Loader> factory){context=c;this.allowed=allowed;this.factory=factory;banner=new Banner(c);banner.setGateStartedListener(()->current=(FrameLayout)banner.activeView());}
 void prepare(){prepare(false);}
 void prepare(boolean hourly){
  if(closed)return;
  // Prepare morto/falho nao bloqueia a proxima busca: sem
  // loading() e sem frame valido, reaproveitar o pending faria o
  // SHOW_EVENT sair frameExpected=false (sem reserva do inset no
  // L) e o frame tardio seria descartado pelo host. So
  // reaproveita prepare vivo (buscando), com frame valido na mao
  // ou apresentacao ja armada; o resto reinicia do zero.
  if(pending&&hourlyCappi==hourly&&(armed||loading()||hasValidFrame(frame,System.currentTimeMillis())))return;
  if(pending)cancel();
  hourlyCappi=hourly;
  pending=true;failed=false;flipExpected=false;waitingShown=false;int token=++generation;Prefs.get(context).edit().putString("satelliteStatus",hourly?"CAPPI 3 km: consultando radar de São Paulo":"Mapa: consultando radar e satélite do Sudeste").apply();
  main.postDelayed(()->{if(token==generation&&pending&&!armed)cancel();},PREPARE_TTL);
  try{reader=factory.apply(hourly);}catch(RuntimeException e){reader=null;failed=true;return;}Loader operation=reader;operation.onFrame(value->delivery.post(()->acceptFrame(token,value)));if(worker==null)worker=Executors.newSingleThreadExecutor();
  worker.execute(()->{WeatherSatelliteClient.Frame result=null;try{result=operation.load();}catch(Exception|OutOfMemoryError ignored){}WeatherSatelliteClient.Frame ready=result;delivery.post(()->{
   if(closed||token!=generation||failed){if(ready!=null)ready.close();return;}
   if(reader==operation){operation.close();reader=null;}
   if(ready!=null)acceptFrame(token,ready);
   if(frame==null){failed=true;Prefs.get(context).edit().putString("satelliteStatus",hourly?"CAPPI 3 km: sem imagem recente para São Paulo":"Radar e infravermelho: sem imagem recente disponível nesta consulta").apply();}
   else if(!frame.isRadar())Prefs.get(context).edit().putString("satelliteStatus","Radares indisponíveis · infravermelho disponível · "+InfraredPlan.timing(frame.at,System.currentTimeMillis())).apply();
   if(armed&&SystemClock.uptimeMillis()>=showAt)show(token);
  });});
 }
 private void acceptFrame(int token,WeatherSatelliteClient.Frame incoming){
  if(incoming==null)return;
  if(closed||token!=generation||failed||!incoming.validAt(System.currentTimeMillis())){incoming.close();return;}
  if(frame==null)frame=incoming;
  else if(incoming.isRadar()&&!frame.isRadar()){incoming.alternate=frame;frame=incoming;}
  else if(preferPrimary(frame,incoming)&&!rendered){WeatherSatelliteClient.Frame old=frame;incoming.alternate=old.alternate;old.alternate=null;frame=incoming;old.close();}
  else if(frame.isRadar()&&!incoming.isRadar()&&frame.alternate==null)frame.alternate=incoming;
  else{incoming.close();return;}
  Prefs.get(context).edit().putString("satelliteStatus",InfraredPlan.timing(frame.at,System.currentTimeMillis())).apply();
  if(armed&&SystemClock.uptimeMillis()>=showAt&&!waitForRadar(frame,reader!=null,failed,System.currentTimeMillis()))show(token);
 }
 boolean loading(){return pending&&!failed&&reader!=null;}
 void start(){if(closed||armed)return;prepare();if(!pending)return;armed=true;int token=generation;showAt=SystemClock.uptimeMillis()+AFTER_WEATHER;main.postDelayed(()->show(token),AFTER_WEATHER);
  main.postDelayed(()->{if(token==generation&&pending&&!rendered&&!failed){failed=true;closeReader();Prefs.get(context).edit().putString("satelliteStatus","Satélite: a fonte demorou a responder nesta apresentação").apply();show(token);}},AFTER_WEATHER+WAIT_FOR_IMAGE);
 }
 private boolean canShow(){PowerManager power=context.getSystemService(PowerManager.class);return allowed.getAsBoolean()&&(power==null||power.isInteractive());}
 private void show(int token){
  if(closed||token!=generation||!armed||rendered)return;
  if(!canShow()){cancel();return;}
  if(frame!=null&&!hasValidFrame(frame,System.currentTimeMillis())){frame.close();frame=null;if(reader==null)failed=true;}
  try{
   if(frame!=null&&!waitForRadar(frame,reader!=null,failed,System.currentTimeMillis())){
    if(!banner.showSatellite(frame,"",DURATION,()->{if(token==generation)cancel();})){cancel();return;}
    rendered=true;
   }else if(failed){
    if(!banner.showSatellite(null,"Imagem indisponível nesta consulta. O boletim do tempo continua funcionando.",
      ERROR_DURATION,()->{if(token==generation)cancel();})){cancel();return;}
    rendered=true;
   }else{
    // The first satellite result is not final while a radar request is in flight.
    if(waitingShown)return;
    waitingShown=true;
    if(!banner.showSatellite(null,"Consultando radar e satélite do Sudeste…",
      WAIT_FOR_IMAGE+2000,null)){cancel();return;}
   }
   current=(FrameLayout)banner.activeView();
  }catch(RuntimeException error){
   Prefs.get(context).edit().putString("satelliteStatus","Satélite: exibição da tarja indisponível").apply();
   cancel();
  }
 }
 static boolean preferPrimary(WeatherSatelliteClient.Frame current,WeatherSatelliteClient.Frame incoming){return current!=null&&incoming!=null&&current.isRainViewer()&&incoming.source==WeatherSatelliteClient.Source.RADAR&&incoming.at>=current.at-10*60000L;}
 static boolean waitForRadar(WeatherSatelliteClient.Frame root,boolean reading,boolean expired,long now){
  return reading&&!expired&&(root==null||!root.isRadar()||!root.validAt(now));
 }
 static WeatherSatelliteClient.Frame displayFrame(WeatherSatelliteClient.Frame root,long elapsed,long now){
  if(root==null)return null;
  WeatherSatelliteClient.Frame satellite=root.isRadar()?root.alternate:root;
  boolean radarValid=root.isRadar()&&root.validAt(now),satValid=satellite!=null&&satellite.validAt(now);
  if(radarValid&&(!satValid||elapsed<5000))return root;
  if(!satValid)return radarValid?root:null;
     // In the short broadcast, display only the latest infrared observation.
  return satellite;
 }
 private void closeReader(){if(reader!=null){reader.close();reader=null;}}
 static boolean hasValidFrame(WeatherSatelliteClient.Frame root,long now){return root!=null&&(root.validAt(now)||root.alternate!=null&&root.alternate.validAt(now));}
 WeatherSatelliteClient.Frame currentFrame(){return hasValidFrame(frame,System.currentTimeMillis())?frame:null;}
 boolean pending(){return pending;}
 /** Called at weather-card exit: only a genuine, current image can trigger the flip. */
 boolean readyForFlip(){boolean ready=armed&&!failed&&hasValidFrame(frame,System.currentTimeMillis());
  if(ready)flipExpected=true;return ready;}
 private void exit(int token){if(token==generation)cancel();}
 void cancel(){
  generation++;pending=false;armed=false;failed=false;rendered=false;flipExpected=false;waitingShown=false;
  main.removeCallbacksAndMessages(null);
  banner.hide();current=null;
  if(card!=null){card.clear();card=null;}
  if(frame!=null){frame.close();frame=null;}
  closeReader();
 }
 public void close(){closed=true;cancel();if(worker!=null)worker.shutdownNow();}
}
