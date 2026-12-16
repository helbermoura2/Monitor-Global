package top.monitorglobal.tv;
import android.content.*;import android.os.*;import org.junit.*;import org.junit.runner.RunWith;import org.robolectric.*;import org.robolectric.annotation.*;import java.util.concurrent.atomic.*;import static org.junit.Assert.*;
/** Requisito duro: cell broadcast/CAP Severo e Extremo aparecem na
 *  tela sem falhas -- criticos, L com fallback overlay sem
 *  confirmacao, nunca suprimidos/perdidos, replay historico tambem
 *  no L, shown so com exibicao confirmada. */
@RunWith(RobolectricTestRunner.class) @Config(sdk=35,qualifiers="w1280dp-h720dp-land-hdpi") @GraphicsMode(GraphicsMode.Mode.NATIVE)
public class CivilCriticalTest {
 private Object value(Object target,String name)throws Exception{java.lang.reflect.Field f=target.getClass().getDeclaredField(name);f.setAccessible(true);return f.get(target);}
 private void set(Object target,String name,Object v)throws Exception{java.lang.reflect.Field f=target.getClass().getDeclaredField(name);f.setAccessible(true);f.set(target,v);}
 private DefesaCivilSp.Notice notice(String severity,long sent,long expires){
  return new DefesaCivilSp.Notice("cell-1","Defesa Civil",
   "Chuva intensa com risco de alagamento.",severity,sent,expires,
   "Sedes na área CAP: Pedreira/SP");
 }
 private MosaicoSinkClient fakeHost(Context c,AtomicReference<Bundle> capture)throws Exception{
  org.robolectric.shadows.ShadowSystemClock.advanceBy(java.time.Duration.ofSeconds(60));
  MosaicoSinkClient sink=MosaicoSinkClient.get(c);
  set(sink,"remote",new Messenger(new Handler(Looper.getMainLooper(),message->{
   if(message.what==MosaicoProtocol.SHOW_EVENT)capture.set(new Bundle(message.getData()));
   return true;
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
 private Object pendingEntry(MosaicoSinkClient sink)throws Exception{
  java.util.Map<?,?> pending=(java.util.Map<?,?>)value(sink,"pending");
  assertFalse("SHOW_EVENT saiu para o host",pending.isEmpty());
  return pending.values().iterator().next();
 }
 @Test public void severeCellBroadcastGoesToLWithoutOverlayPermissionAndConfirmsShown()throws Exception{
  Context c=RuntimeEnvironment.getApplication();
  // Tarjas desligadas pelo celular e SEM permissao de overlay:
  // mesmo assim o Severo vai ao L (critico, nunca suprimido).
  Prefs.get(c).edit().clear().putBoolean("overlayEnabled",false).commit();
  org.robolectric.shadows.ShadowSettings.setCanDrawOverlays(false);
  Shadows.shadowOf((PowerManager)c.getSystemService(Context.POWER_SERVICE)).setIsInteractive(true);
  AtomicReference<Bundle> capture=new AtomicReference<>();
  MosaicoSinkClient sink=fakeHost(c,capture);
  Banner banner=new Banner(c);
  try{
   long now=System.currentTimeMillis();
   // Validade ja vencida sem nunca ter exibido: nao se perde.
   DefesaCivilSp.Notice notice=notice("Severe",now-3600000,now-1800000);
   AtomicInteger displayed=new AtomicInteger();
   assertTrue(banner.showCivilPhone(notice,20000,null,false,"Pixel do Helber",
    displayed::incrementAndGet));
   Object entry=pendingEntry(sink);
   MosaicoProtocol.Event event=(MosaicoProtocol.Event)value(entry,"event");
   assertTrue("Severo cell e critico",event.critical);
   assertEquals("civil_phone",event.category);
   assertEquals("L",event.displayMode);
   assertTrue("expiracao do evento futura",event.expiresAtEpochMs>now+19000);
   MosaicoEventDetails details=(MosaicoEventDetails)value(entry,"details");
   assertEquals("data real preservada",now-3600000,details.issuedAtEpochMs);
   assertEquals("validade real preservada",now-1800000,details.civilExpiresEpochMs);
   assertEquals("Pixel do Helber",details.civilSender);
   Shadows.shadowOf(Looper.getMainLooper()).idle();
   assertNotNull(capture.get());
   assertEquals("Pixel do Helber",capture.get().getString("civilSender"));
   assertEquals("shown nao marca sem ACK",0,displayed.get());
   // ACK_SHOWING do Mosaico confirma a exibicao.
   Object callback=value(entry,"callback");
   java.lang.reflect.Method onShowing=callback.getClass().getDeclaredMethod("onShowing");
   onShowing.setAccessible(true);onShowing.invoke(callback);
   assertEquals(1,displayed.get());
  }finally{banner.hideMosaico();restoreSink(sink);}
 }
 @Test public void severeFallsBackToOverlayWhenLDoesNotConfirm()throws Exception{
  Context c=RuntimeEnvironment.getApplication();
  Prefs.get(c).edit().clear().putBoolean("overlayEnabled",false).commit();
  org.robolectric.shadows.ShadowSettings.setCanDrawOverlays(true);
  Shadows.shadowOf((PowerManager)c.getSystemService(Context.POWER_SERVICE)).setIsInteractive(true);
  MosaicoSinkClient sink=MosaicoSinkClient.get(c);
  restoreSink(sink); // sem host: canal morto, fallback imediato
  Banner banner=new Banner(c);
  try{
   long now=System.currentTimeMillis();
   AtomicInteger displayed=new AtomicInteger();
   assertTrue(banner.showCivilAlert(notice("Severe",now-60000,now+3600000),
    null,20000,null,displayed::incrementAndGet));
   assertNotNull("critico cai para o overlay mesmo com tarjas desligadas",
    value(banner,"current"));
   assertEquals("exibicao confirmada pelo overlay",1,displayed.get());
  }finally{banner.hide();restoreSink(sink);}
 }
 @Test public void replayWithExpiredNoticeStillGoesToLAndDemoIsNotCritical()throws Exception{
  Context c=RuntimeEnvironment.getApplication();
  Prefs.get(c).edit().clear().putBoolean("overlayEnabled",false).commit();
  org.robolectric.shadows.ShadowSettings.setCanDrawOverlays(false);
  Shadows.shadowOf((PowerManager)c.getSystemService(Context.POWER_SERVICE)).setIsInteractive(true);
  AtomicReference<Bundle> capture=new AtomicReference<>();
  MosaicoSinkClient sink=fakeHost(c,capture);
  Banner banner=new Banner(c);
  try{
   long now=System.currentTimeMillis();
   DefesaCivilSp.Notice recorded=notice("Extreme",now-86400000,now-82800000);
   assertTrue(banner.showCivilReplay(recorded,20000,null));
   Object entry=pendingEntry(sink);
   MosaicoProtocol.Event event=(MosaicoProtocol.Event)value(entry,"event");
   assertEquals("civil_replay",event.category);
   assertEquals("L",event.displayMode);
   assertTrue(event.critical);
   assertTrue("replay nao e rejeitado por expires vencido",
    event.expiresAtEpochMs>now+19000);
   MosaicoEventDetails details=(MosaicoEventDetails)value(entry,"details");
   assertTrue(details.replay);
   assertEquals(now-86400000,details.issuedAtEpochMs);
   assertEquals(now-82800000,details.civilExpiresEpochMs);
   banner.hideMosaico();
   ((java.util.Map<?,?>)value(sink,"pending")).clear();
   // Simulacao nao e critica (nao fura o toggle das tarjas).
   assertTrue(banner.showCivilAlert(notice("Severe",now,now+20000),20000,null,true));
   MosaicoProtocol.Event demo=(MosaicoProtocol.Event)value(pendingEntry(sink),"event");
   assertFalse(demo.critical);
  }finally{banner.hideMosaico();restoreSink(sink);}
 }
}
