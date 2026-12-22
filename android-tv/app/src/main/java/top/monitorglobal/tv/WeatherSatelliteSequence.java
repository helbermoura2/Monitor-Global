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
 /** Pins de referencia da regiao SP/RJ e do hourly. */
 static java.util.List<StormLocation> regionPins(){
  return java.util.Arrays.asList(
   StormLocation.pin("São Paulo",-46.63,-23.55),
   StormLocation.pin("Rio de Janeiro",-43.20,-22.90),
   StormLocation.pin("Belo Horizonte",-43.94,-19.92));
 }
 static java.util.List<StormLocation> hourlyPins(){
  // Escopo hourly centrado na Liberdade: o pin e do bairro, no
  // ponto de referencia real da chuva/alarme, nao da cidade toda.
  return java.util.Collections.singletonList(
   StormLocation.pin("Liberdade",RainForecast.LONGITUDE,RainForecast.LATITUDE));
 }
 WeatherSatelliteSequence(Context c,BooleanSupplier allowed){this(c,allowed,hourly->{
  if(hourly){
   // Hourly: satelite GOES + pin de Sao Paulo e o mapa padrao;
   // eco CAPPI real entra translucido por cima. Sem eco, so
   // satelite com pin -- nunca o CAPPI cinza vazio.
   RadarMapClient radar=new RadarMapClient();
   WeatherSatelliteClient geography=new WeatherSatelliteClient(c);
   WeatherSatelliteClient satelliteClient=new WeatherSatelliteClient(c);
   return new Loader(){
    public WeatherSatelliteClient.Frame load()throws Exception{
     WeatherSatelliteClient.Frame satellite=null;
     try{satellite=satelliteClient.latest(HOURLY_CAPPI,
      System.currentTimeMillis(),7000);}
     catch(Exception|OutOfMemoryError unavailable){satellite=null;}
     try{
      WeatherSatelliteClient.Frame frame=radar.hourly(geography,HOURLY_CAPPI,
       System.currentTimeMillis(),RADAR_BUDGET,satellite,hourlyPins());
      if(frame!=null&&frame!=satellite&&satellite!=null)satellite.close();
      return frame;
     }catch(Exception|OutOfMemoryError failure){
      if(satellite!=null)return satellite.withPins(hourlyPins());
      throw failure;
     }
    }
    public void close(){radar.close();geography.close();satelliteClient.close();}
   };
  }
  // Nao-hourly: CAPPI e satelite em paralelo, compostos num mapa
  // so (eco translucido sobre o GOES + pins). RainViewer composto
  // so entra se o CAPPI nao trouxer eco. Nada de alternar
  // radar cinza / satelite na exibicao.
  WeatherSatelliteClient client=new WeatherSatelliteClient(c);
  WeatherSatelliteClient geography=new WeatherSatelliteClient(c);
  RadarMapClient radar=new RadarMapClient();
  RainViewerTvRadar fallback=new RainViewerTvRadar(c);
  return new Loader(){
  private volatile boolean stopped;
  private java.util.function.Consumer<WeatherSatelliteClient.Frame> receiver;
  public void onFrame(java.util.function.Consumer<WeatherSatelliteClient.Frame> receiver){this.receiver=receiver;}
  public WeatherSatelliteClient.Frame load()throws Exception{
   final WeatherSatelliteClient.Frame[] satelliteBox=new WeatherSatelliteClient.Frame[1];
   final RadarMapClient.Frame[] observedBox=new RadarMapClient.Frame[1];
   final boolean[] done=new boolean[2];
   final boolean[] finished={false};
   ExecutorService tasks=Executors.newFixedThreadPool(2);
   try{
    tasks.execute(()->{
     try{long now=System.currentTimeMillis();
      RadarMapClient.Frame observed=radar.latestWithin(now,RADAR_BUDGET);
      if(!stopped&&observed.at<=now&&now-observed.at<=60*60000L)
       synchronized(done){if(!finished[0])observedBox[0]=observed;}
     }catch(Exception|OutOfMemoryError error){
      if(!stopped)android.util.Log.w("ArgosRadar","Radar automático indisponível",error);
     }finally{synchronized(done){done[0]=true;done.notifyAll();}}
    });
    tasks.execute(()->{
     try{if(!stopped){
      WeatherSatelliteClient.Frame fetched=client.latest(RADAR_REGION,
       System.currentTimeMillis(),12000);
      synchronized(done){
       if(!finished[0]&&!stopped)satelliteBox[0]=fetched;
       else if(fetched!=null)fetched.close();
      }
     }
     }catch(Exception|OutOfMemoryError error){
      if(!stopped)android.util.Log.w("ArgosRadar","Infravermelho indisponível",error);
     }finally{synchronized(done){done[1]=true;done.notifyAll();}}
    });
    long deadline=SystemClock.elapsedRealtime()+PARALLEL_BUDGET;
    synchronized(done){
     while(!(done[0]&&done[1])&&!stopped){
      long left=deadline-SystemClock.elapsedRealtime();
      if(left<=0)break;
      try{done.wait(Math.min(left,500));}
      catch(InterruptedException interrupted){
       Thread.currentThread().interrupt();break;
      }
     }
    }
    WeatherSatelliteClient.Frame satellite;
    synchronized(done){satellite=satelliteBox[0];satelliteBox[0]=null;}
    RadarMapClient.Frame observed=observedBox[0];
    try{
     return compose(satellite,observed,deadline);
    }catch(Exception|OutOfMemoryError failure){
     if(satellite!=null)satellite.close();
     throw failure;
    }
   }finally{
    synchronized(done){
     finished[0]=true;
     if(satelliteBox[0]!=null){satelliteBox[0].close();satelliteBox[0]=null;}
    }
    tasks.shutdownNow();radar.close();fallback.close();
    geography.close();client.close();
   }
  }
  private WeatherSatelliteClient.Frame compose(
      WeatherSatelliteClient.Frame satellite,RadarMapClient.Frame observed,
      long deadline)throws Exception{
    if(stopped){if(satellite!=null)satellite.close();return null;}
    java.util.List<StormLocation> pins=regionPins();
    // Eco CAPPI real: composto sobre o satelite (ou fundo escuro
    // premium se o GOES falhou), com pins.
    if(observed!=null&&observed.hasEcho(RADAR_REGION)){
     Bitmap image=RadarMapRender.render(geography,RADAR_REGION,observed::sample,
      satellite==null?null:satellite.image,pins);
     WeatherSatelliteClient.Frame frame=
      WeatherSatelliteClient.Frame.radar(image,observed,RADAR_REGION,satellite);
     if(satellite!=null)satellite.close();
     return deliver(frame);
    }
    // Sem eco CAPPI: RainViewer composto se houver eco; senao
    // satelite puro com pins.
    long left=deadline-SystemClock.elapsedRealtime();
    if(left>1000&&!stopped){
     try{
      WeatherSatelliteClient.Frame alternative=fallback.latest(
       geography,RADAR_REGION,Math.min(FALLBACK_BUDGET,left),satellite,pins);
      if(alternative!=null){
       if(satellite!=null)satellite.close();
       return deliver(alternative);
      }
     }catch(Exception|OutOfMemoryError error){
      if(!stopped)android.util.Log.w("ArgosRadar","Radar alternativo RainViewer indisponível",error);
     }
    }
    if(satellite!=null)return deliver(satellite.withPins(pins));
    // Sem satelite e sem eco: scan CAPPI fresco sobre fundo
    // escuro com pins ainda e observacao honesta.
    if(observed!=null){
     Bitmap image=RadarMapRender.render(geography,RADAR_REGION,observed::sample,
      null,pins);
     return deliver(WeatherSatelliteClient.Frame.radar(
      image,observed,RADAR_REGION,null));
    }
    return null;
  }
  private WeatherSatelliteClient.Frame deliver(WeatherSatelliteClient.Frame frame){
   if(frame==null)return null;
   if(stopped){frame.close();return null;}
   // Entrega imediata a apresentacao; load() nao devolve de novo.
   if(receiver!=null){receiver.accept(frame);return null;}
   return frame;
  }
  public void close(){stopped=true;radar.close();fallback.close();geography.close();client.close();}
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
  pending=true;failed=false;flipExpected=false;waitingShown=false;int token=++generation;Prefs.get(context).edit().putString("satelliteStatus",hourly?"Satélite + radar: consultando São Paulo":"Mapa: consultando satélite e radar do Sudeste").apply();
  main.postDelayed(()->{if(token==generation&&pending&&!armed)cancel();},PREPARE_TTL);
  try{reader=factory.apply(hourly);}catch(RuntimeException e){reader=null;failed=true;return;}Loader operation=reader;operation.onFrame(value->delivery.post(()->acceptFrame(token,value)));if(worker==null)worker=Executors.newSingleThreadExecutor();
  worker.execute(()->{WeatherSatelliteClient.Frame result=null;try{result=operation.load();}catch(Exception|OutOfMemoryError ignored){}WeatherSatelliteClient.Frame ready=result;delivery.post(()->{
   if(closed||token!=generation||failed){if(ready!=null)ready.close();return;}
   if(reader==operation){operation.close();reader=null;}
   if(ready!=null)acceptFrame(token,ready);
   if(frame==null){failed=true;Prefs.get(context).edit().putString("satelliteStatus",hourly?"Satélite e radar: sem imagem recente para São Paulo":"Satélite e radar: sem imagem recente disponível nesta consulta").apply();}
   else if(!frame.isRadar())Prefs.get(context).edit().putString("satelliteStatus","Sem eco de radar · satélite disponível · "+InfraredPlan.timing(frame.at,System.currentTimeMillis())).apply();
   if(armed&&SystemClock.uptimeMillis()>=showAt)show(token);
  });});
 }
 private void acceptFrame(int token,WeatherSatelliteClient.Frame incoming){
  if(incoming==null)return;
  if(closed||token!=generation||failed||!incoming.validAt(System.currentTimeMillis())){incoming.close();return;}
  if(frame==null)frame=incoming;
  else if(incoming.isRadar()&&!frame.isRadar()){incoming.alternate=frame;frame=incoming;}
  else if(preferPrimary(frame,incoming)&&!rendered){WeatherSatelliteClient.Frame old=frame;incoming.alternate=old.alternate;old.alternate=null;frame=incoming;old.close();}
  else if(frame.isRadar()&&!frame.satelliteBase&&!incoming.isRadar()&&frame.alternate==null)frame.alternate=incoming;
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
  // Composto satelite+radar ja e o mapa inteiro: sem alternancia.
  if(root.satelliteBase&&root.validAt(now))return root;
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
