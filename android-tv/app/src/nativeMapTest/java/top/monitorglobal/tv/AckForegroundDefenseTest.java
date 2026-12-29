package top.monitorglobal.tv;
import android.content.*;import android.os.*;import org.junit.*;import org.junit.runner.RunWith;import org.robolectric.*;import org.robolectric.annotation.*;import java.util.*;import java.util.concurrent.atomic.*;import static org.junit.Assert.*;
/** Defesa 1.0.269 do defeito "Nuvio na frente, ouve alerta,
 *  nenhuma tarja": ACK_RECEIVED e aceito, nao exibido. Heartbeat
 *  watching=0 com aceito sem ACK_SHOWING cai para o fallback
 *  overlay (toggle/critico como hoje), ACK_SHOWING tardio pos-
 *  fallback e ignorado, critico real toca o som uma vez ja na
 *  tentativa e nao critico sem exibicao confirmada nao toca nada. */
@RunWith(RobolectricTestRunner.class) @Config(sdk=35,qualifiers="w1280dp-h720dp-land-hdpi") @GraphicsMode(GraphicsMode.Mode.NATIVE)
public class AckForegroundDefenseTest {
 private Object value(Object target,String name)throws Exception{java.lang.reflect.Field f=target.getClass().getDeclaredField(name);f.setAccessible(true);return f.get(target);}
 private void set(Object target,String name,Object v)throws Exception{java.lang.reflect.Field f=target.getClass().getDeclaredField(name);f.setAccessible(true);f.set(target,v);}
 private DefesaCivilSp.Notice notice(String severity,long sent,long expires){
  return new DefesaCivilSp.Notice("cell-1","Defesa Civil",
   "Chuva intensa com risco de alagamento.",severity,sent,expires,
   "Sedes na área CAP: Pedreira/SP");
 }
 private Alert regional(){
  Alert a=new Alert("regional-269","earthquake","v",
   "M5,4 · costa leste de Honshu, Japão","Profundidade: 10 km · GEOFON",
   "earthquake",System.currentTimeMillis(),
   System.currentTimeMillis()-120000,false);
  a.compact=true;a.magnitude=5.4;a.depth=10;a.countryCode="JP";
  a.source="GEOFON";a.targetArea="Tóquio · Japão";
  a.originLatitude=35.8;a.originLongitude=141.8;
  return a;
 }
 private MosaicoSinkClient fakeHost(Context c,List<Integer> hostMessages)throws Exception{
  org.robolectric.shadows.ShadowSystemClock.advanceBy(java.time.Duration.ofSeconds(60));
  MosaicoSinkClient sink=MosaicoSinkClient.get(c);
  set(sink,"remote",new Messenger(new Handler(Looper.getMainLooper(),message->{
   hostMessages.add(message.what);return true;
  })));
  set(sink,"bound",true);set(sink,"helloAck",true);set(sink,"watching",true);
  set(sink,"capabilities",MosaicoProtocol.CAP_L|MosaicoProtocol.CAP_OFFICIAL_TARJA);
  set(sink,"lastHeartbeatAckUptime",SystemClock.uptimeMillis());
  set(sink,"shutdown",false);
  return sink;
 }
 private void restoreSink(MosaicoSinkClient sink)throws Exception{
  ((Handler)value(sink,"main")).removeCallbacksAndMessages(null);
  ((java.util.Map<?,?>)value(sink,"pending")).clear();
  set(sink,"remote",null);set(sink,"bound",false);set(sink,"helloAck",false);
  set(sink,"watching",false);set(sink,"capabilities",0);
  set(sink,"lastHeartbeatAckUptime",0L);
  set(sink,"nextBindUptime",SystemClock.uptimeMillis()+60000L);
  set(sink,"shutdown",false);
 }
 private String pendingEventId(MosaicoSinkClient sink)throws Exception{
  java.util.Map<?,?> pending=(java.util.Map<?,?>)value(sink,"pending");
  assertFalse("SHOW_EVENT saiu para o host",pending.isEmpty());
  Object entry=pending.values().iterator().next();
  return ((MosaicoProtocol.Event)value(entry,"event")).eventId;
 }
 /** Entrega um ack do host direto no onMessage do cliente. */
 private void deliver(MosaicoSinkClient sink,int what,int arg1,String eventId)throws Exception{
  Message message=Message.obtain(null,what,arg1,0);
  if(eventId!=null){
   Bundle data=new Bundle();data.putString("eventId",eventId);
   message.setData(data);
  }
  java.lang.reflect.Method onMessage=
   sink.getClass().getDeclaredMethod("onMessage",Message.class);
  onMessage.setAccessible(true);onMessage.invoke(sink,message);
  message.recycle();
 }
 private void setup(Context c,boolean overlayEnabled){
  Prefs.get(c).edit().clear().putBoolean("overlayEnabled",overlayEnabled).commit();
  org.robolectric.shadows.ShadowSettings.setCanDrawOverlays(true);
  Shadows.shadowOf((PowerManager)c.getSystemService(Context.POWER_SERVICE))
   .setIsInteractive(true);
 }
 @After public void stopSounds(){
  TvSounds.stop();Shadows.shadowOf(Looper.getMainLooper()).idle();
 }

 @Test public void criticalSoundsOnceAtAttemptAndWatchingLostFallsBack()throws Exception{
  Context c=RuntimeEnvironment.getApplication();
  // Toggle desligado: critico mesmo assim cai para o overlay.
  setup(c,false);
  List<Integer> host=new ArrayList<>();
  MosaicoSinkClient sink=fakeHost(c,host);
  Banner banner=new Banner(c);
  int soundsBefore=TvSounds.playRequests();
  try{
   long now=System.currentTimeMillis();
   AtomicInteger displayed=new AtomicInteger();
   assertTrue(banner.showCivilAlert(notice("Severe",now-60000,now+3600000),
    null,20000,null,displayed::incrementAndGet));
   String eventId=pendingEventId(sink);
   // Som imediato uma vez ja na tentativa, antes de qualquer ack;
   // narracao/exibido so na exibicao real.
   assertEquals("critico toca na tentativa",1,
    TvSounds.playRequests()-soundsBefore);
   assertEquals(0,displayed.get());
   assertNull(value(banner,"current"));
   deliver(sink,MosaicoProtocol.ACK_RECEIVED,0,eventId);
   assertEquals("aceito nao e exibido",0,displayed.get());
   assertNull(value(banner,"current"));
   // Outro app na frente: heartbeat watching=0 derruba para o
   // fallback overlay em vez de esperar o SHOWING para sempre.
   deliver(sink,MosaicoProtocol.HEARTBEAT_ACK,0,null);
   assertNotNull("fallback overlay sobre o app da frente",
    value(banner,"current"));
   assertEquals("exibido pelo overlay, nao pelo Mosaico",1,displayed.get());
   assertEquals("sem som duplicado na confirmacao",1,
    TvSounds.playRequests()-soundsBefore);
   // ACK_SHOWING tardio pos-fallback: ignorado, sem duplicar
   // tarja/som/exibido, e o host recebe HIDE_EVENT.
   deliver(sink,MosaicoProtocol.ACK_SHOWING,0,eventId);
   Shadows.shadowOf(Looper.getMainLooper()).idle();
   assertEquals(1,displayed.get());
   assertEquals(1,TvSounds.playRequests()-soundsBefore);
   assertTrue("host esconde a copia dele",
    host.contains(MosaicoProtocol.HIDE_EVENT));
   // Heartbeat 0 repetido nao refaz o fallback.
   deliver(sink,MosaicoProtocol.HEARTBEAT_ACK,0,null);
   assertEquals(1,displayed.get());
  }finally{banner.forceHide();restoreSink(sink);}
 }

 @Test public void nonCriticalSilentUntilWatchingLostConfirmsOverlay()throws Exception{
  Context c=RuntimeEnvironment.getApplication();
  setup(c,true);
  List<Integer> host=new ArrayList<>();
  MosaicoSinkClient sink=fakeHost(c,host);
  Banner banner=new Banner(c);
  int soundsBefore=TvSounds.playRequests();
  try{
   assertTrue(banner.showRegional(regional(),false,false));
   String eventId=pendingEventId(sink);
   // Sem ack: nao critico nao toca nada nem desenha overlay.
   assertEquals(0,TvSounds.playRequests()-soundsBefore);
   assertNull(value(banner,"current"));
   deliver(sink,MosaicoProtocol.ACK_RECEIVED,0,eventId);
   assertEquals("aceito sem showing continua silencio",0,
    TvSounds.playRequests()-soundsBefore);
   assertNull(value(banner,"current"));
   deliver(sink,MosaicoProtocol.HEARTBEAT_ACK,0,null);
   assertNotNull("fallback overlay confirma a exibicao",
    value(banner,"current"));
   assertEquals("som so na exibicao confirmada",1,
    TvSounds.playRequests()-soundsBefore);
   deliver(sink,MosaicoProtocol.ACK_SHOWING,0,eventId);
   Shadows.shadowOf(Looper.getMainLooper()).idle();
   assertEquals("showing tardio ignorado",1,
    TvSounds.playRequests()-soundsBefore);
   assertTrue(host.contains(MosaicoProtocol.HIDE_EVENT));
  }finally{banner.forceHide();restoreSink(sink);}
 }

 @Test public void receivedAfterWatchingAlreadyZeroAlsoFallsBack()throws Exception{
  Context c=RuntimeEnvironment.getApplication();
  setup(c,true);
  List<Integer> host=new ArrayList<>();
  MosaicoSinkClient sink=fakeHost(c,host);
  Banner banner=new Banner(c);
  int soundsBefore=TvSounds.playRequests();
  try{
   assertTrue(banner.showRegional(regional(),false,false));
   String eventId=pendingEventId(sink);
   // Corrida: watching=0 chega antes do ACK_RECEIVED.
   deliver(sink,MosaicoProtocol.HEARTBEAT_ACK,0,null);
   assertNull("ainda nao aceito: timeout de 1500ms segue valendo",
    value(banner,"current"));
   deliver(sink,MosaicoProtocol.ACK_RECEIVED,0,eventId);
   assertNotNull("aceito fora da frente cai para o overlay",
    value(banner,"current"));
   assertEquals(1,TvSounds.playRequests()-soundsBefore);
  }finally{banner.forceHide();restoreSink(sink);}
 }

 @Test public void alreadyShowingIsNotKnockedDownByWatchingZero()throws Exception{
  Context c=RuntimeEnvironment.getApplication();
  setup(c,true);
  List<Integer> host=new ArrayList<>();
  MosaicoSinkClient sink=fakeHost(c,host);
  Banner banner=new Banner(c);
  int soundsBefore=TvSounds.playRequests();
  try{
   assertTrue(banner.showRegional(regional(),false,false));
   String eventId=pendingEventId(sink);
   deliver(sink,MosaicoProtocol.ACK_RECEIVED,0,eventId);
   deliver(sink,MosaicoProtocol.ACK_SHOWING,0,eventId);
   assertEquals("exibicao confirmada toca uma vez",1,
    TvSounds.playRequests()-soundsBefore);
   assertNull("tarja esta no L, sem overlay",value(banner,"current"));
   deliver(sink,MosaicoProtocol.HEARTBEAT_ACK,0,null);
   assertNull("quem ja exibe nao e derrubado",value(banner,"current"));
   assertEquals(1,TvSounds.playRequests()-soundsBefore);
  }finally{banner.forceHide();restoreSink(sink);}
 }

 @Test public void toggleOffNonCriticalWithoutMosaicoSuppressesVisualAndSound()throws Exception{
  Context c=RuntimeEnvironment.getApplication();
  setup(c,false);
  MosaicoSinkClient sink=MosaicoSinkClient.get(c);
  restoreSink(sink); // sem Mosaico: canal morto
  Banner banner=new Banner(c);
  int soundsBefore=TvSounds.playRequests();
  try{
   // Nao critico com som proprio (regional): suprime os dois.
   assertTrue(banner.showRegional(regional(),false,false));
   assertNull(value(banner,"current"));
   assertEquals(0,TvSounds.playRequests()-soundsBefore);
   // Civil nao critico: nao marca exibido, produtor tenta de novo.
   long now=System.currentTimeMillis();
   AtomicInteger displayed=new AtomicInteger();
   assertTrue(banner.showCivilAlert(notice("Moderate",now-60000,now+3600000),
    null,20000,null,displayed::incrementAndGet));
   assertNull(value(banner,"current"));
   assertEquals("suprimido nao marca exibido",0,displayed.get());
   assertEquals(0,TvSounds.playRequests()-soundsBefore);
  }finally{banner.forceHide();restoreSink(sink);}
 }
}
