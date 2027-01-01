package top.monitorglobal.tv;
import android.content.*;import android.graphics.*;import android.graphics.drawable.GradientDrawable;import android.os.*;import android.provider.Settings;import android.view.*;import android.widget.*;import java.util.concurrent.*;import java.util.function.BooleanSupplier;
/** Prefetch during the weather countdown; always give bounded feedback after weather. */
final class WeatherSatelliteSequence implements AutoCloseable {
 static final long AFTER_WEATHER=13000,DURATION=15000,WAIT_FOR_IMAGE=20000,ERROR_DURATION=8000,TOTAL=AFTER_WEATHER+WAIT_FOR_IMAGE+DURATION+500,PREPARE_TTL=60000;
 static final InfraredPlan.Scope RADAR_REGION=new InfraredPlan.Scope("SP/RJ",-50,-27,-40,-18);
 static final InfraredPlan.Scope HOURLY_SCOPE=new InfraredPlan.Scope("SÃO PAULO",
  RainForecast.LONGITUDE-.65,RainForecast.LATITUDE-.65,RainForecast.LONGITUDE+.65,RainForecast.LATITUDE+.65);
 interface Loader {WeatherSatelliteClient.Frame load()throws Exception;void close();default void onFrame(java.util.function.Consumer<WeatherSatelliteClient.Frame> receiver){}}
 private final Context context;private final BooleanSupplier allowed;private final Banner banner;private final Handler main=new Handler(Looper.getMainLooper());private final Handler delivery=new Handler(Looper.getMainLooper());private final java.util.function.Function<Boolean,Loader> factory;private ExecutorService worker;private Loader reader;private WeatherSatelliteClient.Frame frame;private WeatherSatelliteCard card;private FrameLayout current;private int generation;private boolean hourlyScope,closed,pending,armed,failed,rendered,flipExpected,waitingShown;private long showAt;
 // Last-good por escopo (foto Helber 2026-12-24 19:17: quase todo
 // alerta comecava com a lateral preta "Aguardando frame" e o mapa
 // so aparecia depois). Causa: prepare comecava na deteccao do
 // evento, o SHOW_EVENT saia na hora sem frame e o cancel entre
 // eventos fechava o frame bom -- cache vazio a cada alerta. O
 // frame valido agora fica retido por escopo (hourly Sao Paulo x
 // regiao) e currentFrame o entrega ja no SHOW_EVENT, com a meta
 // honesta dele (fonte/escopo/horario); o poll tardio substitui
 // pelo frame novo quando a busca termina. Gate de frescor
 // (validAt) intacto: cache vencido nunca e exibido.
 static final long PRELOAD_REFRESH_MS=10*60000L;
 private WeatherSatelliteClient.Frame lastGoodHourly,lastGoodRegion;
 private long lastPreloadAt;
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
  // Satelite (imagem + infravermelho GOES) e a base; eco real
  // RainViewer entra translucido por cima. Sem eco, satelite com
  // pin -- nunca caixa cinza vazia. Radar antigo fora do sistema
  // (2026-12-22, ordem do Helber).
  WeatherSatelliteClient geography=new WeatherSatelliteClient(c);
  WeatherSatelliteClient satelliteClient=new WeatherSatelliteClient(c);
  RainViewerTvRadar radar=new RainViewerTvRadar(c);
  return new Loader(){
   private volatile boolean stopped;
   private java.util.function.Consumer<WeatherSatelliteClient.Frame> receiver;
   public void onFrame(java.util.function.Consumer<WeatherSatelliteClient.Frame> receiver){this.receiver=receiver;}
   public WeatherSatelliteClient.Frame load()throws Exception{
    InfraredPlan.Scope scope=hourly?HOURLY_SCOPE:RADAR_REGION;
    java.util.List<StormLocation> pins=hourly?hourlyPins():regionPins();
    WeatherSatelliteClient.Frame satellite=null;
    try{satellite=satelliteClient.latestOrImageryBase(scope,
     System.currentTimeMillis(),hourly?7000:12000);}
    catch(Exception|OutOfMemoryError unavailable){satellite=null;}
    if(stopped){if(satellite!=null)satellite.close();return null;}
    try{
     WeatherSatelliteClient.Frame frame=hourly?radar.regional(geography,scope,
      RADAR_BUDGET,satellite,pins):radar.latest(geography,scope,
      hourly?RADAR_BUDGET:FALLBACK_BUDGET,satellite,pins);
     if(frame!=null){
      if(satellite!=null&&frame!=satellite)satellite.close();
      return deliver(frame);
     }
    }catch(Exception|OutOfMemoryError failure){
     if(!stopped)android.util.Log.w("ArgosRadar","RainViewer indisponível",failure);
    }
    if(satellite!=null&&!satellite.imageryOnly)
     return deliver(satellite.withPins(pins));
    if(satellite!=null)satellite.close();
    return null;
   }
   private WeatherSatelliteClient.Frame deliver(WeatherSatelliteClient.Frame frame){
    if(frame==null)return null;
    if(stopped){frame.close();return null;}
    if(receiver!=null){receiver.accept(frame);return null;}
    return frame;
   }
   public void close(){stopped=true;radar.close();geography.close();satelliteClient.close();}
  };
 });}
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
  if(pending&&hourlyScope==hourly&&(armed||loading()||hasValidFrame(frame,System.currentTimeMillis())))return;
  if(pending)cancel();
  hourlyScope=hourly;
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
  retainLastGood();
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
 WeatherSatelliteClient.Frame currentFrame(){return cachedFrame(hourlyScope,System.currentTimeMillis());}
 /** Frame exibivel do escopo: o da busca atual ou o last-good
  *  retido entre eventos, sempre dentro do gate validAt. */
 private WeatherSatelliteClient.Frame cachedFrame(boolean hourly,long now){
  if(hourlyScope==hourly&&hasValidFrame(frame,now))return frame;
  WeatherSatelliteClient.Frame cached=hourly?lastGoodHourly:lastGoodRegion;
  return hasValidFrame(cached,now)?cached:null;
 }
 /** Guarda o frame atual como last-good do escopo dele. */
 private void retainLastGood(){
  if(frame==null||!hasValidFrame(frame,System.currentTimeMillis()))return;
  if(hourlyScope){if(lastGoodHourly!=null&&lastGoodHourly!=frame)lastGoodHourly.close();lastGoodHourly=frame;}
  else{if(lastGoodRegion!=null&&lastGoodRegion!=frame)lastGoodRegion.close();lastGoodRegion=frame;}
 }
 /** Pre-carga periodica do frame de Sao Paulo fora do alerta:
  *  sem ela, o primeiro alerta apos um periodo sem mapa nasce
  *  com a lateral preta esperando a rede. Tentativa no maximo a
  *  cada PRELOAD_REFRESH_MS (fonte falhando nao vira martelo) e
  *  so busca se o cache esta ausente/velho; nunca bloqueia fila,
  *  ack nem narracao -- e so o prepare de sempre, antecipado. */
 void preload(){
  long now=System.currentTimeMillis();
  if(closed||pending)return; // pre-carga nunca rouba escopo de prepare vivo/falho do evento
  WeatherSatelliteClient.Frame cached=cachedFrame(true,now);
  if(cached!=null&&!preloadDue(cached.at,now))return;
  if(now-lastPreloadAt<PRELOAD_REFRESH_MS)return;
  lastPreloadAt=now;
  prepare(true);
 }
 static boolean preloadDue(long frameAt,long now){return frameAt<=0||now-frameAt>=PRELOAD_REFRESH_MS;}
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
  // Cancel entre eventos NAO fecha o frame bom: ele vira o
  // last-good do escopo e o proximo alerta ja nasce com mapa.
  // Frame vencido fecha aqui e nunca volta pelo cache.
  if(frame!=null){
   if(hasValidFrame(frame,System.currentTimeMillis()))retainLastGood();
   else if(frame!=lastGoodHourly&&frame!=lastGoodRegion)frame.close();
   frame=null;
  }
  closeReader();
 }
 public void close(){closed=true;cancel();if(lastGoodHourly!=null){lastGoodHourly.close();lastGoodHourly=null;}if(lastGoodRegion!=null){lastGoodRegion.close();lastGoodRegion=null;}if(worker!=null)worker.shutdownNow();}
}
