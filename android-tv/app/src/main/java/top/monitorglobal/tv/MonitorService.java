package top.monitorglobal.tv;
import android.app.*;import android.content.*;import android.content.pm.ServiceInfo;import android.os.*;import android.media.*;import java.util.*;import java.util.concurrent.*;
public final class MonitorService extends Service {
 static final String START="top.monitorglobal.tv.START",STOP="top.monitorglobal.tv.STOP",TEST="top.monitorglobal.tv.TEST",TEST_REVISION=TEST+"_REVISION",TEST_TSUNAMI=TEST+"_TSUNAMI",TEST_END=TEST+"_END",TEST_NO_THREAT=TEST+"_NO_THREAT",TEST_SEQUENCE=TEST+"_SEQUENCE",SUMMARY_REPLAY="top.monitorglobal.tv.SUMMARY_REPLAY",SUMMARY="top.monitorglobal.tv.SUMMARY",SUMMARY_TODAY="top.monitorglobal.tv.SUMMARY_TODAY",REPLAY="top.monitorglobal.tv.REPLAY",REPLAY_M6="top.monitorglobal.tv.REPLAY_M6",REPLAY_BRAZIL="top.monitorglobal.tv.REPLAY_BRAZIL",REPLAY_TARGET="top.monitorglobal.tv.REPLAY_TARGET";
 static final String WEATHER_NOW="top.monitorglobal.tv.WEATHER_NOW",CHECK_BRENT="top.monitorglobal.tv.CHECK_BRENT",VOICE_BRAZIL="top.monitorglobal.tv.VOICE_BRAZIL",VOICE_RAIN="top.monitorglobal.tv.VOICE_RAIN";
 static final String TEST_CIVIL_SEVERE=TEST+"_CIVIL_SEVERE",TEST_CIVIL_EXTREME=TEST+"_CIVIL_EXTREME";
 static final String REPLAY_CIVIL_SEVERE="top.monitorglobal.tv.REPLAY_CIVIL_SEVERE",REPLAY_CIVIL_EXTREME="top.monitorglobal.tv.REPLAY_CIVIL_EXTREME";
 static final String REPLAY_PHONE_SEVERE="top.monitorglobal.tv.REPLAY_PHONE_SEVERE",REPLAY_PHONE_EXTREME="top.monitorglobal.tv.REPLAY_PHONE_EXTREME";
 static final String REPLAY_TSUNAMI="top.monitorglobal.tv.REPLAY_TSUNAMI";
 static final String REPLAY_CIVIL_LAST="top.monitorglobal.tv.REPLAY_CIVIL_LAST";
 private final List<Runnable> demoTasks=new ArrayList<>();private int localGeneration;private boolean effectsDemoActive,civilDemoActive,civilReplayPending,civilReplayActive;
 private long nextConfigCheck;private volatile boolean destroyed;private ScheduledExecutorService executor,alexaExecutor,civilPhoneExecutor;private boolean alexaPolling;private ExecutorService historyExecutor;private boolean historyBusy;private final Handler main=new Handler(Looper.getMainLooper());private Banner banner;private final ArrayDeque<Alert> queue=new ArrayDeque<>();private AlertTracker tracker;private FeedClient feed;private boolean draining,polling;private int historyRequest;private Alert activeReal;private Runnable nextReal;private long activeUntil;
 private RainMonitor rain;private BrentMonitor brent;private CompactNotice compact;private boolean targetsEnabled,compactBusy,targetBannerActive;private long targetSettingsRevision;private Runnable targetEnd;private final TargetNoticeQueue targetQueue=new TargetNoticeQueue();
 private DailySummarySchedule daily;private FeedClient.Snapshot pendingDaily;private boolean dailyRunning,dailyBusy;private long dailyRetryAt;private Runnable dailyEnd;
 private CinemaStatusPopup cinemaPopup;
 private final SharedPreferences.OnSharedPreferenceChangeListener cinemaChanges=(prefs,key)->{
  if(CinemaMode.PREF.equals(key))applyCinemaMode();
 };
 private void applyCinemaMode(){
  if(destroyed)return;
  if(CinemaMode.enabled(this)){
   cancelDemos();interruptDaily();pendingDaily=null;++historyRequest;
   targetQueue.clear();stopTarget();rain.pauseForCinema();brent.hide();
   queue.removeIf(a->!CinemaMode.allowsEarthquake(a));
   boolean hidden=banner.applyCinemaMode();
   if(hidden||!banner.presenting())TvSounds.stop();
   if(draining&&!CinemaMode.allowsEarthquake(activeReal)){
    if(nextReal!=null)main.removeCallbacks(nextReal);
    nextReal=null;activeReal=null;draining=false;activeUntil=0;
   }else if(hidden&&!draining)activeUntil=0;
   drain();
  }else if(Prefs.get(this).getBoolean("enabled",false)){
   checkDaily();rain.tick();brent.tick();
  }
 }
 private final BroadcastReceiver screenChanges=new BroadcastReceiver(){public void onReceive(Context c,Intent intent){RuntimeDiagnostics.resetFrameClock();if(Intent.ACTION_SCREEN_OFF.equals(intent.getAction())){cinemaPopup.hide();TvSounds.stop();/* fila serial pausa com a tela desligada: nenhum perdido */}else{tryTarget();checkDaily();rain.tick();brent.tick();}}};
 private final Runnable dailyTick=new Runnable(){public void run(){if(destroyed)return;checkDaily();rain.tick();brent.tick();long now=System.currentTimeMillis();main.postDelayed(this,Math.min(Math.min(DailySummarySchedule.delay(now),WeatherForecast.delay(now)),BrentQuote.delay(now,Prefs.get(MonitorService.this).getLong("brentLastSlot",0))));}};
 @Override public void onCreate(){super.onCreate();cinemaPopup=new CinemaStatusPopup(this);RuntimeDiagnostics.start(this);banner=new Banner(this);MosaicoSinkClient.get(this).start();compact=new CompactNotice(this);targetSettingsRevision=Prefs.get(this).getLong("targetSettingsRevision",0);targetsEnabled=Prefs.get(this).getBoolean("targetAlerts",true);tracker=Prefs.tracker(this);feed=new FeedClient();daily=new DailySummarySchedule(Prefs.get(this).getString("dailyDeliveredDay",""));brent=new BrentMonitor(this,()->!destroyed&&!CinemaMode.enabled(this));rain=new RainMonitor(this,()->!destroyed&&!CinemaMode.enabled(this));rain.setManualFinished(this::stopIfIdle);Prefs.get(this).registerOnSharedPreferenceChangeListener(cinemaChanges);IntentFilter filter=new IntentFilter(Intent.ACTION_SCREEN_OFF);filter.addAction(Intent.ACTION_SCREEN_ON);filter.addAction(Intent.ACTION_TIME_CHANGED);filter.addAction(Intent.ACTION_TIMEZONE_CHANGED);if(Build.VERSION.SDK_INT>=33)registerReceiver(screenChanges,filter,Context.RECEIVER_NOT_EXPORTED);else registerReceiver(screenChanges,filter);NotificationManager n=getSystemService(NotificationManager.class);NotificationChannel service=new NotificationChannel("monitoring","Monitoramento contínuo",NotificationManager.IMPORTANCE_LOW);service.setSound(null,null);n.createNotificationChannel(service);NotificationChannel alerts=new NotificationChannel("alerts","Terremotos e tsunami",NotificationManager.IMPORTANCE_HIGH);alerts.setSound(null,null);n.createNotificationChannel(alerts);}
 @Override public int onStartCommand(Intent intent,int flags,int startId){String action=intent==null?START:intent.getAction();if(STOP.equals(action)){Prefs.get(this).edit().putBoolean("enabled",false).apply();stopSelf();return START_NOT_STICKY;}
  Notification notification=new Notification.Builder(this,"monitoring").setSmallIcon(top.monitorglobal.tv.R.drawable.ic_monitor).setContentTitle("Argos Orbis TV").setContentText("Acompanhando M6+, sismos no Brasil e tsunami").setContentIntent(open()).setOngoing(true).addAction(new Notification.Action.Builder(null,"Parar",PendingIntent.getService(this,2,new Intent(this,MonitorService.class).setAction(STOP),PendingIntent.FLAG_IMMUTABLE)).build()).build();
  try{if(Build.VERSION.SDK_INT>=34)startForeground(1,notification,ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);else startForeground(1,notification);}catch(RuntimeException e){Prefs.status(this,"O sistema impediu o monitoramento. Abra o aplicativo para iniciar.");stopSelf();return START_NOT_STICKY;}
  if(CinemaMode.enabled(this)&&!START.equals(action)&&action!=null){
   Prefs.status(this,"Modo Cinema ativo. Desative-o em Início rápido para abrir outras tarjas.");
   if(Prefs.get(this).getBoolean("enabled",false)){ensurePolling();return START_STICKY;}
   stopIfIdle();return START_NOT_STICKY;
  }
  if(REPLAY_CIVIL_LAST.equals(action)||REPLAY_CIVIL_SEVERE.equals(action)||
     REPLAY_CIVIL_EXTREME.equals(action)||REPLAY_PHONE_SEVERE.equals(action)||
     REPLAY_PHONE_EXTREME.equals(action)){
   // The "last received" button searches both distinct stores, unlike
   // source-specific buttons that deliberately cannot cross CAP/phone origins.
   boolean combined=REPLAY_CIVIL_LAST.equals(action);
   CivilLatestReplay.Record newest=combined?CivilLatestReplay.last(this):null;
   boolean phone=combined?(newest!=null&&newest.phone):
    REPLAY_PHONE_SEVERE.equals(action)||REPLAY_PHONE_EXTREME.equals(action);
   boolean extreme=combined?(newest!=null&&"Extreme".equals(newest.notice.severity)):
    REPLAY_CIVIL_EXTREME.equals(action)||REPLAY_PHONE_EXTREME.equals(action);
   String level=extreme?CivilReplayStore.EXTREME:CivilReplayStore.SEVERE;
   DefesaCivilSp.Notice recorded=combined?(newest==null?null:newest.notice):
    phone?CivilPhoneHistory.last(this,level):CivilReplayStore.last(this,level);
   if(recorded==null){
    Prefs.status(this,combined
     ?"Nenhum alerta real CAP ou celular salvo nesta TV nos últimos sete dias. A atualização não recupera alertas que a TV nunca recebeu."
     :"Nenhum aviso "+(extreme?"EXTREMO":"SEVERO")
      +(phone?" capturado no celular e recebido pela TV":" oficial recebido nesta TV")
      +" nos últimos sete dias. Alertas antigos não são recuperados automaticamente.");
    stopIfIdle();return Prefs.get(this).getBoolean("enabled",false)?START_STICKY:START_NOT_STICKY;
   }
   // Replay tambem vai ao L e espera a vez na fila serial.
   if(destroyed){
    stopIfIdle();return Prefs.get(this).getBoolean("enabled",false)?START_STICKY:START_NOT_STICKY;
   }
   civilReplayPending=true;
   Runnable play=new Runnable(){public void run(){
    demoTasks.remove(this);civilReplayPending=false;
    if(destroyed){stopIfIdle();return;}
    // Replay CAP segue o teto da Defesa Civil (17s); replay do
    // celular e cell broadcast, tempo proprio de 20s.
    long duration=phone?20_000L:BannerTimeline.CIVIL_MAX_MS;
    Runnable end=()->{civilReplayActive=false;activeUntil=0;tryTarget();tryDaily();drain();stopIfIdle();};
    if(phone?banner.showCivilPhoneReplay(recorded,duration,end):banner.showCivilReplay(recorded,duration,end)){
     civilReplayActive=true;activeUntil=SystemClock.uptimeMillis()+duration+1000;
     Prefs.status(MonitorService.this,"REPLAY HISTÓRICO · "+(phone?"CELULAR · NÃO VERIFICADO VIA CAP · ":"")+recorded.level()+" · "+BrDates.dateTime(recorded.sent)+" · não é aviso atual · "+(duration/1000)+" segundos · sem som.");
    }else{Prefs.status(MonitorService.this,"Replay da Defesa Civil indisponível no Mosaico e sem sobreposição autorizada.");stopIfIdle();}
   }};
   demoTasks.add(play);main.postDelayed(play,10_000L);
   Prefs.status(this,"REPLAY HISTÓRICO "+(extreme?"EXTREMO":"SEVERO")
    +(phone?" · capturado no celular, não CAP":" · oficial CAP")
    +" em 10 segundos · volte ao vídeo. Registro: "+BrDates.dateTime(recorded.sent)+".");
   if(Prefs.get(this).getBoolean("enabled",false))ensurePolling();
   return Prefs.get(this).getBoolean("enabled",false)?START_STICKY:START_NOT_STICKY;
  }
  if(TEST_CIVIL_SEVERE.equals(action)||TEST_CIVIL_EXTREME.equals(action)){
   if(!android.provider.Settings.canDrawOverlays(this)){
    Prefs.status(this,"Teste da Defesa Civil indisponível: autorize a sobreposição em Início rápido.");
    stopIfIdle();return Prefs.get(this).getBoolean("enabled",false)?START_STICKY:START_NOT_STICKY;
   }
   if(destroyed){
    stopIfIdle();return Prefs.get(this).getBoolean("enabled",false)?START_STICKY:START_NOT_STICKY;
   }
   cancelDemos();
   final boolean extreme=TEST_CIVIL_EXTREME.equals(action);
   Runnable play=new Runnable(){public void run(){
    demoTasks.remove(this);
    if(destroyed){stopIfIdle();return;}
    long now=System.currentTimeMillis(),duration=BannerTimeline.CIVIL_MAX_MS;
    DefesaCivilSp.Notice example=new DefesaCivilSp.Notice("SIMULACAO-CIVIL-SP",
     "ARGOS ORBIS · DADOS FICTÍCIOS",
     extreme?"EXEMPLO FICTÍCIO: alerta extremo ilustrativo. NÃO EXISTE EMERGÊNCIA REAL NESTE TESTE.":
             "EXEMPLO FICTÍCIO: aviso de chuva intensa ilustrativo. NÃO EXISTE ALERTA REAL NESTE TESTE.",
     extreme?"Extreme":"Severe",now,now+duration);
    Runnable finished=()->{civilDemoActive=false;activeUntil=0;tryTarget();tryDaily();drain();stopIfIdle();};
    if(banner.showCivilAlert(example,duration,finished,true)){
     civilDemoActive=true;activeUntil=SystemClock.uptimeMillis()+duration+1000;
     Prefs.status(MonitorService.this,"Tarja fictícia da Defesa Civil em exibição por "+(duration/1000)+" segundos. Não é aviso oficial.");
    }else{Prefs.status(MonitorService.this,"Não foi possível mostrar a tarja. Confira a permissão de sobreposição.");stopIfIdle();}
   }};
   demoTasks.add(play);main.postDelayed(play,10_000);
   Prefs.status(this,"Simulação "+(extreme?"EXTREMA":"SEVERA")+" em 10 segundos · volte ao vídeo da TV. Sem som ou notificação.");
   if(Prefs.get(this).getBoolean("enabled",false))ensurePolling();
   return Prefs.get(this).getBoolean("enabled",false)?START_STICKY:START_NOT_STICKY;
  }
  if((TEST+"_EFFECTS_CANCEL").equals(action)){cancelDemos();Prefs.status(this,"Simulações canceladas.");stopIfIdle();return Prefs.get(this).getBoolean("enabled",false)?START_STICKY:START_NOT_STICKY;}
  if((TEST+"_EFFECTS").equals(action)){
   cancelDemos();effectsDemoActive=true;
   long delay=10000;
   for(TvEffectsController.EffectsCategory category:TvEffectsController.EffectsCategory.values()){
    Runnable task=new Runnable(){public void run(){demoTasks.remove(this);if(!destroyed&&effectsDemoActive)banner.showEffectsDemo(category);}};
    demoTasks.add(task);main.postDelayed(task,delay);delay+=1000;
   }
   for(int fixture=0;fixture<TvEffectsDemo.ICON_FIXTURES;fixture++){
    final int iconFixture=fixture;
    Runnable task=new Runnable(){public void run(){demoTasks.remove(this);if(!destroyed&&effectsDemoActive)banner.showIconFixtureDemo(iconFixture);}};
    demoTasks.add(task);main.postDelayed(task,delay);delay+=1000;
   }
   Runnable end=new Runnable(){public void run(){demoTasks.remove(this);effectsDemoActive=false;activeUntil=0;stopIfIdle();tryTarget();tryDaily();}};
   demoTasks.add(end);main.postDelayed(end,delay);Prefs.status(this,"Simulações silenciosas em sequência (inclui tempestade, granizo e extremo fictícios); canceláveis, com prioridade dos alertas reais.");
   if(Prefs.get(this).getBoolean("enabled",false))ensurePolling();return Prefs.get(this).getBoolean("enabled",false)?START_STICKY:START_NOT_STICKY;
  }
  if(REPLAY_TSUNAMI.equals(action)){Alert saved=Prefs.lastTsunamiReplay(this);if(saved==null){Prefs.status(this,"Replay tsunami indisponível: sem registro salvo.");stopIfIdle();}else scheduleLocal(List.of(saved),false,true);return START_NOT_STICKY;}
  if(REPLAY_TARGET.equals(action)){
   if(Prefs.get(this).getBoolean("enabled",false))ensurePolling();
   Alert saved=Prefs.lastTarget(this);
   if(saved==null){Prefs.status(this,"Ainda não há aviso regional M5,0–5,9 real salvo para replay.");stopIfIdle();}
   else{
    // Same delay as the test buttons: time to return to the TV picture.
    Runnable play=new Runnable(){public void run(){demoTasks.remove(this);
     if(!destroyed){
      showTargetCard(saved,false,true);
      Prefs.status(MonitorService.this,"REPLAY · último aviso regional salvo · 15 segundos · sem novo som.");
     }
    }};
    // Voice requests are already made while watching TV; keep the 10s delay
    // only for the in-app button, which gives the viewer time to switch back.
    boolean voiceRequest=intent!=null&&intent.getBooleanExtra("alexaRequest",false);
    demoTasks.add(play);main.postDelayed(play,voiceRequest?0:10000);
    Prefs.status(this,voiceRequest?"Replay regional real solicitado por voz.":"Replay do último aviso regional M5,0–5,9 em 10 segundos, sem novo som. Você pode voltar à TV.");
   }
   return Prefs.get(this).getBoolean("enabled",false)?START_STICKY:START_NOT_STICKY;
  }
  if(CHECK_BRENT.equals(action)){
   // Brent voice is rendered directly by BrentOverlay/Banner, including
   // loading, real prices and source failures. NO "Consulta por voz" card.
   brent.setFeedback(message->Prefs.status(this,"Consulta do Brent · "+message));
   if(intent.getBooleanExtra("alexaRequest",false)){
    // An explicit voice request may replace routine weather information, but
    // must never preempt seismic/tsunami notices or regional replay.
    brent.checkNow();
    return Prefs.get(this).getBoolean("enabled",false)?START_STICKY:START_NOT_STICKY;
   }
   if(!Prefs.get(this).getBoolean("enabled",false)){
    Prefs.get(this).edit().putString("brentStatus","Ative o monitoramento para verificar o Brent real.").apply();
    stopIfIdle();return START_NOT_STICKY;
   }
   ensurePolling();
   Prefs.get(this).edit().putString("brentStatus","Consulta REAL em 10 segundos · volte ao vídeo da TV.").apply();
   Runnable task=new Runnable(){public void run(){demoTasks.remove(this);if(!destroyed)brent.checkNow();}};
   demoTasks.add(task);main.postDelayed(task,10000);
   return START_STICKY;
  }
  if(REPLAY_BRAZIL.equals(action)){
   if(Prefs.get(this).getBoolean("enabled",false))ensurePolling();
   fetchLatestBrazil(true);
   return Prefs.get(this).getBoolean("enabled",false)?START_STICKY:START_NOT_STICKY;
  }
  if(VOICE_BRAZIL.equals(action)){
   if(Prefs.get(this).getBoolean("enabled",false))ensurePolling();
   fetchLatestBrazil(false);return Prefs.get(this).getBoolean("enabled",false)?START_STICKY:START_NOT_STICKY;
  }
  if(VOICE_RAIN.equals(action)){
   if(Prefs.get(this).getBoolean("enabled",false))ensurePolling();
   // Only real, valid rain nowcast. No fake alert if dry or the source is missing.
   rain.rainNow();
   return Prefs.get(this).getBoolean("enabled",false)?START_STICKY:START_NOT_STICKY;
  }
  if(WEATHER_NOW.equals(action)){if(Prefs.get(this).getBoolean("enabled",false))ensurePolling();rain.weatherNow();Prefs.status(this,"Meteorologia em 10 segundos. Você pode voltar ao conteúdo da TV.");return Prefs.get(this).getBoolean("enabled",false)?START_STICKY:START_NOT_STICKY;}
  if(SUMMARY_REPLAY.equals(action)){
   if(Prefs.get(this).getBoolean("enabled",false))ensurePolling();
   FeedClient.Snapshot saved=Prefs.lastCompletedSummary(this);
   if(SummaryRecord.completedFor(saved,System.currentTimeMillis())){++historyRequest;scheduleSummary(saved,true);}
   else fetchHistory(true,true,true);
   return Prefs.get(this).getBoolean("enabled",false)?START_STICKY:START_NOT_STICKY;
  }
  if(REPLAY.equals(action)||REPLAY_M6.equals(action)||SUMMARY.equals(action)||SUMMARY_TODAY.equals(action)){
   if(Prefs.get(this).getBoolean("enabled",false))ensurePolling();
   fetchHistory(!(REPLAY.equals(action)||REPLAY_M6.equals(action)),!SUMMARY_TODAY.equals(action),true);return Prefs.get(this).getBoolean("enabled",false)?START_STICKY:START_NOT_STICKY;
  }
  if((TEST+"_BRENT").equals(action)){
   cancelDemos();Prefs.status(this,"Prévia fictícia Brent em 10 segundos · não é cotação real.");
   Runnable task=new Runnable(){public void run(){demoTasks.remove(this);if(!destroyed){
    brent.demo();activeUntil=SystemClock.uptimeMillis()+BrentQuote.DISPLAY+800;
    Runnable finish=new Runnable(){public void run(){demoTasks.remove(this);activeUntil=0;tryTarget();tryDaily();stopIfIdle();}};
    demoTasks.add(finish);main.postDelayed(finish,BrentQuote.DISPLAY+800);
   }}};
   demoTasks.add(task);main.postDelayed(task,10000);
   if(Prefs.get(this).getBoolean("enabled",false))ensurePolling();
   return Prefs.get(this).getBoolean("enabled",false)?START_STICKY:START_NOT_STICKY;
  }
  if((TEST+"_RAIN").equals(action)||(TEST+"_STORM").equals(action)){boolean stormPreview=(TEST+"_STORM").equals(action);cancelDemos();Prefs.status(this,stormPreview?"Prévia fictícia de chuva e relâmpagos em 10 segundos.":"Teste fictício de chuva em 10 segundos.");Runnable task=new Runnable(){public void run(){demoTasks.remove(this);if(!destroyed){rain.demo(stormPreview);Runnable finish=new Runnable(){public void run(){demoTasks.remove(this);if(!draining){activeUntil=0;tryTarget();tryDaily();stopIfIdle();}}};demoTasks.add(finish);main.postDelayed(finish,RainOverlay.DURATION+800);}}};demoTasks.add(task);main.postDelayed(task,10000);if(Prefs.get(this).getBoolean("enabled",false))ensurePolling();return Prefs.get(this).getBoolean("enabled",false)?START_STICKY:START_NOT_STICKY;}
  if((TEST+"_SEISMIC_INSET").equals(action)){
    long now=System.currentTimeMillis();
    Alert a=new Alert("demo-yelizovo-inset","earthquake","demo","M6,7 · Yelizovo, Rússia","Profundidade: 191 km · RECONSTRUÇÃO DE TESTE","earthquake",now,now,false);
    a.countryCode="RU";a.source="TESTE · MODELO ESTIMADO";a.magnitude=6.7;a.depth=191;a.originLongitude=158.22;a.originLatitude=53.67;
    scheduleLocal(Collections.singletonList(a),true,false);
    if(Prefs.get(this).getBoolean("enabled",false))ensurePolling();
    return Prefs.get(this).getBoolean("enabled",false)?START_STICKY:START_NOT_STICKY;
  }
  if((TEST+"_M6_INTRO").equals(action)){
    Alert a=new Alert("DEMO-M6-INTRO","earthquake","demo",
      "M6,8 · Costa de Honshu, Japão","Profundidade: 28 km · DADOS FICTÍCIOS",
      "earthquake",System.currentTimeMillis(),System.currentTimeMillis(),false);
    a.countryCode="JP";a.catalog="GEOFON_GLOBAL";a.source="SIMULAÇÃO · NÃO É ALERTA REAL";
    a.magnitude=6.8;a.depth=28;a.originLongitude=141.4;a.originLatitude=38.1;
    Prefs.status(this,"Abertura M6+ fictícia em 10 segundos. Volte ao vídeo.");
    scheduleLocal(Collections.singletonList(a),true,false);
    if(Prefs.get(this).getBoolean("enabled",false))ensurePolling();
    return Prefs.get(this).getBoolean("enabled",false)?START_STICKY:START_NOT_STICKY;
   }
   if((TEST+"_BRAZIL").equals(action)){
    Alert a=new Alert("DEMO-BRAZIL","earthquake","demo",
       "M3,8 · Jacobina, Bahia, Brasil","Profundidade: 10 km · FICTÍCIO",
       "earthquake",System.currentTimeMillis(),System.currentTimeMillis(),false);
    a.countryCode="BR";a.catalog="USGS_BR";a.source="SIMULAÇÃO · DADOS FICTÍCIOS";
    a.magnitude=3.8;a.depth=10;a.originLongitude=-40.516;a.originLatitude=-11.181;
    Prefs.status(this,"Prévia do modelo nacional selecionado · dados fictícios · 10 segundos. Volte ao vídeo.");
    scheduleLocal(Collections.singletonList(a),true,false);
    if(Prefs.get(this).getBoolean("enabled",false))ensurePolling();
    return Prefs.get(this).getBoolean("enabled",false)?START_STICKY:START_NOT_STICKY;
   }
   if((TEST+"_TARGET").equals(action)){Alert a=new Alert("DEMO-TARGET","earthquake","demo","M5,4 · Katmandu, Nepal","","earthquake",System.currentTimeMillis(),System.currentTimeMillis(),false);a.magnitude=5.4;a.depth=12;a.source="EXEMPLO";a.targetArea="Katmandu · Nepal";a.countryCode="NP";a.compact=true;a.originLongitude=85.324;a.originLatitude=27.717;Prefs.status(this,"Aviso menor fictício em 10 segundos.");Runnable task=new Runnable(){public void run(){demoTasks.remove(this);if(!destroyed){showTargetCard(a,true);}}};demoTasks.add(task);main.postDelayed(task,10000);if(Prefs.get(this).getBoolean("enabled",false))ensurePolling();return Prefs.get(this).getBoolean("enabled",false)?START_STICKY:START_NOT_STICKY;}
  if(action!=null&&action.startsWith(TEST+"_LAB_")){
   if(screenReady())scheduleDemo("lab-"+action.substring((TEST+"_LAB_").length()).toLowerCase(java.util.Locale.ROOT));
   else Prefs.status(this,"Simulação indisponível durante alerta prioritário ou sem sobreposição.");
   if(Prefs.get(this).getBoolean("enabled",false))ensurePolling();
   return Prefs.get(this).getBoolean("enabled",false)?START_STICKY:START_NOT_STICKY;
  }
  if(TEST.equals(action)||TEST_REVISION.equals(action)||TEST_TSUNAMI.equals(action)||TEST_END.equals(action)||TEST_NO_THREAT.equals(action)||TEST_SEQUENCE.equals(action)){
   String scenario=TEST_REVISION.equals(action)?"revision":TEST_TSUNAMI.equals(action)?"tsunami":TEST_END.equals(action)?"ended":TEST_NO_THREAT.equals(action)?"noThreat":TEST_SEQUENCE.equals(action)?"sequence":"quake";
   scheduleDemo(scenario);if(Prefs.get(this).getBoolean("enabled",false)){ensurePolling();return START_STICKY;}return START_NOT_STICKY;
  }
  if(!Prefs.get(this).getBoolean("enabled",false)){stopSelf();return START_NOT_STICKY;}
  ensurePolling();checkDaily();rain.tick();brent.tick();return START_STICKY;
 }
 private void cancelDemos(){effectsDemoActive=false;civilDemoActive=false;civilReplayActive=false;civilReplayPending=false;++localGeneration;for(Runnable r:demoTasks)main.removeCallbacks(r);demoTasks.clear();/* apresentacao ja na fila serial termina o tempo inteiro */}
 private void scheduleDemo(String scenario){scheduleLocal(DemoAlerts.create(scenario,System.currentTimeMillis()),true,false);}
 private void scheduleLocal(List<Alert> examples,boolean demo,boolean replay){scheduleLocal(examples,demo,replay,10000);}
 private void scheduleLocal(List<Alert> examples,boolean demo,boolean replay,long minimumDelayMs){
  if(CinemaMode.enabled(this))return;
  cancelDemos();long delay=minimumDelayMs;
  for(Alert a:examples){Runnable task=()->{if(!destroyed)display(a,demo,replay);};demoTasks.add(task);main.postDelayed(task,delay);delay+=1000;}
  Runnable stop=()->{demoTasks.clear();if(!draining){activeUntil=0;tryTarget();tryDaily();}if(!Prefs.get(this).getBoolean("enabled",false)&&!draining){if(banner.mapOnly())main.postDelayed(this::stopIfIdle,46000);else stopSelf();}};demoTasks.add(stop);main.postDelayed(stop,delay+2000);
  Prefs.status(this,draining?"Exibição local agendada para depois do alerta real atual.":replay?(minimumDelayMs<10000?"Replay histórico em instantes, sem novo som de alerta.":"Replay histórico em 10 segundos, sem novo som de alerta."):"Teste fictício em 10 segundos. Você pode abrir outro aplicativo.");
 }
 /**
  * Silent context refresh (population/cities enrichment finished
  * after first display): update the page on screen, queued copies
  * and the saved replay record. Never enqueues, sounds or
  * re-enters anything.
  */
 private void applyContextUpdates(List<Alert> updates){
  for(Alert update:updates){
   for(Alert queued:queue)SeismicSummaryMerge.applyUpdate(queued,update);
   // Banner first: the page may hold the very same Alert object,
   // and its ticker must be recomputed from the new summaries.
   if(activeReal!=null&&(activeReal.id.equals(update.id)
    ||activeReal.companion!=null&&activeReal.companion.id.equals(update.id))){
    banner.updateContext(update);
    SeismicSummaryMerge.applyUpdate(activeReal,update);
    if(activeReal.companion!=null)
     SeismicSummaryMerge.applyUpdate(activeReal.companion,update);
   }
   Alert saved=Prefs.lastReal(this);
   if(saved!=null&&saved.id.equals(update.id)
    &&SeismicSummaryMerge.applyUpdate(saved,update))
    Prefs.rememberReal(this,saved);
  }
 }
 private void enqueue(List<Alert> alerts,List<Alert> snapshot,boolean quakeOk,boolean tsunamiOk){
  if(CinemaMode.enabled(this))alerts=alerts.stream().filter(CinemaMode::allowsEarthquake).collect(java.util.stream.Collectors.toList());
  AlertPairing.refreshQueuedCompanions(queue,snapshot,quakeOk,tsunamiOk);
  targetQueue.primary(alerts);
  // Fila serial unica (Helber, 2026-12-18): FIFO pela chegada,
  // sem prioridade, sem preempcao, sem teto, nenhum perdido.
  // Tsunami/update de outra agencia/severo/extremo esperam a vez
  // atras do que ja esta exibindo ou na fila; o Banner enfileira
  // na ordem de submissao e avanca so no fim confirmado.
  List<Alert> notices=AlertPairing.coalesce(alerts);
  for(Alert a:notices){
   queue.add(a);draining=true;if(activeReal==null)activeReal=a;
   display(a,false,false,()->{
    queue.remove(a);
    if(activeReal==a)activeReal=queue.peek();
    draining=!queue.isEmpty();
    if(queue.isEmpty()){activeUntil=0;tryTarget();tryDaily();stopIfIdle();}
   });
  }
 }
 private void ensureExecutor(){if(executor==null)executor=Executors.newSingleThreadScheduledExecutor();}
 private void ensurePolling(){
  ensureExecutor();
  if(!polling){
   polling=true;
   executor.scheduleWithFixedDelay(this::poll,0,30,TimeUnit.SECONDS);
   executor.scheduleWithFixedDelay(this::pollCivilAlerts,2,60,TimeUnit.SECONDS);
   executor.scheduleWithFixedDelay(this::pollDailyWeather,5,60,TimeUnit.SECONDS);
   executor.scheduleWithFixedDelay(this::pollSeisBenchProvisional,7,60,TimeUnit.SECONDS);
  }
  if(civilPhoneExecutor==null&&TvCivilPhoneRelay.paired(this)){
    civilPhoneExecutor=Executors.newSingleThreadScheduledExecutor();
    civilPhoneExecutor.scheduleWithFixedDelay(this::pollPhoneCivil,2,20,TimeUnit.SECONDS);
   }
   if(!dailyRunning){dailyRunning=true;main.post(dailyTick);}
  // Separate network executor: slow seismic catalogues must not delay voice.
  if(!alexaPolling&&!AlexaLinkClient.token(this).isEmpty()){
   alexaPolling=true;alexaExecutor=Executors.newSingleThreadScheduledExecutor();
   alexaExecutor.scheduleWithFixedDelay(this::pollAlexa,2,8,TimeUnit.SECONDS);
  }
 }
 private long nextWeatherBriefAttempt;

 private void pollSeisBenchProvisional(){
  if(destroyed)return;
  try{
   List<Alert> found=SeisBenchProvisional.fetch();
   if(found.isEmpty())return;
   Set<String> seen=new HashSet<>(Prefs.get(this).getStringSet("seisbenchProvisionalSeen",Collections.emptySet()));
   List<Alert> fresh=new ArrayList<>();
   for(Alert a:found)if(seen.add(a.id))fresh.add(a);
   if(fresh.isEmpty())return;
   Prefs.get(this).edit().putStringSet("seisbenchProvisionalSeen",seen).apply();
   // Mesma fila serial unica: entra em L na vez, sem furar nem repetir.
   main.post(()->{if(!destroyed)enqueue(fresh,Collections.emptyList(),true,true);});
  }catch(Exception ignored){/* feed ausente/desligado: silencio honesto */}
 }
 private void pollDailyWeather(){
  long now=System.currentTimeMillis();
  DailyWeatherBrief.Slot slot=DailyWeatherBrief.due(now);
  // Frame da lateral pronto antes do slot (11:30/23:45): preparar
  // so na exibicao deixava a lateral vazia o slot todo.
  if(slot==null&&rain!=null
   &&DailyWeatherBrief.next(now)-now<=12*60_000L)rain.prepareForecastFrame();
  android.content.SharedPreferences prefs=Prefs.get(this);
  if(destroyed||slot==null||!screenReady()||now<nextWeatherBriefAttempt||
     slot.key().equals(prefs.getString("dailyWeatherDisplayed","")))return;
  nextWeatherBriefAttempt=now+4*60_000L;
  try{
   DailyWeatherBrief.Forecast forecast=DailyWeatherBrief.readForecast(slot,now);
   main.post(()->{
    DailyWeatherBrief.Slot current=DailyWeatherBrief.due(System.currentTimeMillis());
    if(destroyed||current==null||!current.key().equals(slot.key()))return;
    // Fila serial: enfileira atras do que estiver exibindo; so
    // marca exibido no finished (fim confirmado).
    banner.showDailyWeather(slot.title(),forecast,15000,()->{
     prefs.edit().putString("dailyWeatherDisplayed",slot.key()).apply();
     drain();
    },rain.forecastFrameSupplier(),rain.forecastFrameLoading());
   });
  }catch(java.io.IOException|org.json.JSONException|java.time.DateTimeException ignored){}
 }
 private void pollAlexa(){
  if(destroyed||!Prefs.get(this).getBoolean("enabled",false))return;
  try{
   AlexaLinkClient.Command pending=AlexaLinkClient.next(this);
   if(pending==null)return;
   if(pending.id.equals(Prefs.get(this).getString(AlexaLinkClient.LAST_COMMAND_PREF,""))){
    AlexaLinkClient.acknowledge(this,pending.id);return;
   }
   String action;
   switch(pending.type){
    case "brent":action=CHECK_BRENT;break;
    case "weather":action=WEATHER_NOW;break;
    case "brazil":action=VOICE_BRAZIL;break;
    case "recent-quake":action=REPLAY;break;
    case "last-summary":action=SUMMARY_REPLAY;break;
    case "today":action=SUMMARY_TODAY;break;
    case "regional":action=REPLAY_TARGET;break;
    case "rain":action=VOICE_RAIN;break;
    default:return;
   }
   if(destroyed)return;
   // Same on-demand card actions as the TV buttons. Do not invent prices or
   // bypass tsunami/earthquake priority. Record id before ACK for idempotency.
   startService(new Intent(this,MonitorService.class).setAction(action).putExtra("alexaRequest",true));
   Prefs.get(this).edit().putString(AlexaLinkClient.LAST_COMMAND_PREF,pending.id)
    .putString("alexaStatus","Comando "+pending.type+" recebido de "+("google".equals(pending.source)?"Google Home":"Alexa")).apply();
   AlexaLinkClient.acknowledge(this,pending.id);
  }catch(Exception e){
   // Internet or pairing may be unavailable; keep existing real-time alerts alive.
   if(!destroyed)Prefs.get(this).edit().putString("alexaStatus","Ponte Alexa indisponível; verifique a conexão e o vínculo.").apply();
  }
 }
 private void voiceInfo(String title,String detail){
  if(destroyed)return;
  Prefs.status(this,title+" · "+detail);
  // Even unavailable/empty Alexa results use the SAME standard full-width
  // broadcaster, never a separate corner status card. Fila serial:
  // espera a vez, nao e descartado por tela ocupada.
  final long duration=12000L;
  banner.showVoiceStatus(title,detail,duration,this::stopIfIdle);
 }
 private void scheduleVoiceBrazil(Alert alert,long delayMs){
  // Consultas historicas do Brasil usam a MESMA tarja jornalistica dos
  // sismos M6+ (BREAKING NEWS, bandeira e mapa do epicentro, se disponivel).
  // A exibicao e REPLAY: sem som de alerta novo nem notificacao de evento.
  scheduleLocal(Collections.singletonList(alert),false,true,delayMs);
 }
 private void fetchLatestBrazil(boolean fromButton){
  if(historyBusy){Prefs.status(this,"Consulta sísmica já em andamento; tente novamente.");return;}
  historyBusy=true;
  if(historyExecutor==null)historyExecutor=Executors.newSingleThreadExecutor();
  final int request=++historyRequest;
  Prefs.status(this,"Buscando o último sismo no Brasil nas últimas 72 horas…");
  historyExecutor.execute(()->{
   try{
    FeedClient.Snapshot result=new FeedClient().history("brazil");
    main.post(()->{
     historyBusy=false;
     if(destroyed||request!=historyRequest)return;
     if(!result.quakeOk){
      voiceInfo("Fontes sísmicas indisponíveis","Não é possível confirmar a situação no Brasil agora.");
     }else if(result.alerts.isEmpty()){
      voiceInfo("Nenhum sismo encontrado","Nenhum registro encontrado nas últimas 72 horas nas fontes brasileiras consultadas. Isso não garante ausência de sismos.");
     }else{
      scheduleVoiceBrazil(result.alerts.get(0),fromButton?10000:1500);
      Prefs.status(this,"Brasil · último sismo disponível nas últimas 72 horas · "+(fromButton?"replay em 10 segundos.":"exibindo o registro real em instantes."));
     }
     stopIfIdle();
    });
   }catch(Exception e){main.post(()->{
    historyBusy=false;if(destroyed||request!=historyRequest)return;
    voiceInfo("Consulta do Brasil indisponível","Não foi possível verificar os registros reais das últimas 72 horas. Tente novamente.");
    stopIfIdle();
   });}
  });
 }
 private void fetchHistory(boolean summary,boolean completed,boolean replay){
  if(historyBusy){Prefs.status(this,"Consulta de histórico em andamento. Aguarde.");return;}historyBusy=true;if(historyExecutor==null)historyExecutor=Executors.newSingleThreadExecutor();final int request=++historyRequest;Prefs.status(this,summary?(completed?"Consultando o resumo completo de ontem…":"Consultando os maiores sismos de hoje · parcial…"):"Buscando o último sismo M6+ mundial nas últimas 72 horas…");
  historyExecutor.execute(()->{try{
   FeedClient.Snapshot snapshot=new FeedClient().history(summary?(completed?"completed":"daily"):"global-replay");
   if(summary&&completed&&!SummaryRecord.completedFor(snapshot,System.currentTimeMillis()))throw new java.io.IOException("Resumo do dia anterior não confirmado");
   if(!snapshot.quakeOk)throw new java.io.IOException("Catálogo indisponível");
   main.post(()->{historyBusy=false;if(destroyed||request!=historyRequest)return;
    if(snapshot.alerts.isEmpty()){Prefs.status(this,summary?(completed?"Nenhum sismo disponível no catálogo do dia anterior.":"Nenhum sismo disponível no catálogo de hoje até esta consulta."):"Nenhum sismo M6+ mundial encontrado nas últimas 72 horas.");stopIfIdle();return;}
    if(summary){if(snapshot.complete)Prefs.rememberSummary(this,snapshot);scheduleSummary(snapshot,replay);}else{Alert latest=snapshot.alerts.get(0),local=Prefs.lastReplay(this);
     if(local!=null&&!(Double.isFinite(local.magnitude)&&local.magnitude>=6))local=null;
     // Prefer the newer origin; only a newer revision of that same event may replace it.
     latest=ReplaySelection.latest(latest,local);Prefs.rememberRecovered(this,latest);
     scheduleLocal(List.of(latest),false,true);
    }
   });
  }catch(Exception e){main.post(()->{historyBusy=false;if(destroyed||request!=historyRequest)return;Alert local=summary?null:Prefs.lastReplay(this);
   if(local!=null&&!(Double.isFinite(local.magnitude)&&local.magnitude>=6))local=null;
   FeedClient.Snapshot saved=summary&&completed?Prefs.lastCompletedSummary(this):null;
   if(SummaryRecord.completedFor(saved,System.currentTimeMillis())){scheduleSummary(saved,replay);Prefs.status(this,"Sem consulta atual · resumo completo de "+BrDates.day(saved.day)+" salvo no aparelho em 10 segundos.");return;}
   if(local!=null){scheduleLocal(List.of(local),false,true);Prefs.status(this,"Servidor indisponível · replay do último registro local em 10 segundos.");}
   else{Prefs.status(this,"Histórico indisponível. Tente novamente com internet.");stopIfIdle();}
  });}});
 }
 private void stopIfIdle(){if(!Prefs.get(this).getBoolean("enabled",false)&&!Banner.gateBusy()&&demoTasks.isEmpty()&&!rain.manualPending())stopSelf();}
 private void scheduleSummary(FeedClient.Snapshot snapshot,boolean replay){
  if(CinemaMode.enabled(this))return;
  cancelDemos();final int generation=localGeneration;long delay=10000;
  Runnable stop=()->{if(generation!=localGeneration)return;demoTasks.clear();activeUntil=0;stopIfIdle();tryTarget();tryDaily();};
  Runnable show=()->{if(destroyed||generation!=localGeneration)return;
   // Fila serial: resumo espera a vez atras de qualquer aviso.
   if(banner.showSummary(snapshot.alerts,snapshot.day,replay,snapshot.complete,snapshot.dailyTotals,stop)){
    if(!replay||!snapshot.complete)Prefs.rememberSummary(this,snapshot);
   }else stop.run();
  };demoTasks.add(show);main.postDelayed(show,delay);
  Prefs.status(this,(replay?"Replay do resumo de ":"Resumo de ")+BrDates.day(snapshot.day)+" em 10 segundos · "+snapshot.alerts.size()+" sismos · 6 segundos de leitura por sismo + animações.");
 }
 private void interruptDaily(){
  // Fila serial: resumo diario nao e interrompido por outro aviso;
  // ele termina o tempo inteiro e os demais esperam a vez.
 }
 private boolean dailyEnabled(){return !CinemaMode.enabled(this)&&Prefs.get(this).getBoolean("enabled",false)&&Prefs.get(this).getBoolean("dailyAuto",true);}
 private boolean screenReady(){PowerManager power=getSystemService(PowerManager.class);return power==null||power.isInteractive();}
 private boolean localBusy(){return historyBusy||Banner.gateBusy();}
 private void checkDaily(){
  if(destroyed)return;if(!dailyEnabled()){interruptDaily();pendingDaily=null;return;}if(!screenReady()){interruptDaily();return;}
  String day=daily.due(System.currentTimeMillis());if(day.isEmpty()||daily.displaying()||dailyBusy||android.os.SystemClock.elapsedRealtime()<dailyRetryAt)return;
  if(pendingDaily!=null&&!day.equals(pendingDaily.day))pendingDaily=null;
  if(pendingDaily==null){FeedClient.Snapshot saved=Prefs.lastSummary(this);if(saved!=null&&saved.complete&&day.equals(saved.day))pendingDaily=saved;}
  if(pendingDaily!=null){tryDaily();return;}
  dailyBusy=true;if(historyExecutor==null)historyExecutor=Executors.newSingleThreadExecutor();
  historyExecutor.execute(()->{try{
   FeedClient.Snapshot result=new FeedClient().history("completed");
   if(!result.quakeOk||!result.complete||!day.equals(result.day))throw new java.io.IOException("Dia encerrado não confirmado");
   main.post(()->{dailyBusy=false;if(destroyed||!dailyEnabled()||!day.equals(daily.due(System.currentTimeMillis())))return;
    if(result.alerts.isEmpty()){int attempt=daily.start(day);if(daily.finish(day,attempt))Prefs.get(this).edit().putString("dailyDeliveredDay",daily.deliveredDay).apply();Prefs.status(this,"Resumo de "+BrDates.day(day)+": nenhum sismo disponível nos catálogos consultados.");return;}
    pendingDaily=result;dailyRetryAt=0;tryDaily();
   });
  }catch(Exception e){main.post(()->{dailyBusy=false;if(destroyed)return;dailyRetryAt=android.os.SystemClock.elapsedRealtime()+5*60000L;Prefs.status(this,"Resumo diário indisponível. Nova tentativa em 5 minutos.");});}});
 }
 private void tryDaily(){
  if(destroyed||!dailyEnabled()||pendingDaily==null||daily.displaying()||android.os.SystemClock.elapsedRealtime()<dailyRetryAt)return;
  if(!pendingDaily.day.equals(daily.due(System.currentTimeMillis())))return;
  FeedClient.Snapshot snapshot=pendingDaily;
  int attempt=daily.start(snapshot.day);
  dailyEnd=()->{if(destroyed||!daily.finish(snapshot.day,attempt))return;Prefs.get(this).edit().putString("dailyDeliveredDay",daily.deliveredDay).apply();pendingDaily=null;dailyEnd=null;activeUntil=0;tryTarget();Prefs.status(this,"Resumo diário de "+BrDates.day(snapshot.day)+" exibido. Disponível no replay do resumo.");};
  // Fila serial: enfileira; entregue so no finished. Som sai no
  // redirect quando entrar (sem tocar duas vezes aqui).
  if(!banner.showSummary(snapshot.alerts,snapshot.day,false,true,snapshot.dailyTotals,dailyEnd)){daily.interrupt();dailyEnd=null;dailyRetryAt=android.os.SystemClock.elapsedRealtime()+5*60000L;return;}
  Prefs.rememberSummary(this,snapshot);
  Prefs.status(this,"Resumo automático de "+BrDates.day(snapshot.day)+" · dia encerrado · 6 segundos de leitura por sismo + animações.");
 }
 private PendingIntent open(){return PendingIntent.getActivity(this,1,new Intent(this,MainActivity.class),PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);}
 private void pollCinema(){
  if(destroyed||!screenReady())return;
  SharedPreferences prefs=Prefs.get(this);
  boolean allowed=prefs.getBoolean(CinemaMode.REMOTE,false);
  if(!allowed&&!prefs.getBoolean(CinemaMode.SYNC,false))return;
  String credential=TvCivilPhoneRelay.token(this);
  if(!TvCivilPhoneRelay.paired(this))return;
  try{
   org.json.JSONObject command=TvCivilPhoneRelay.syncCinema(credential,allowed,CinemaMode.enabled(this),prefs.getString(CinemaMode.APPLIED,""));
   main.post(()->{
    if(destroyed||!credential.equals(TvCivilPhoneRelay.token(this))||allowed!=prefs.getBoolean(CinemaMode.REMOTE,false))return;
    if(!allowed){prefs.edit().remove(CinemaMode.SYNC).apply();return;}
    if(command==null||!prefs.getBoolean("enabled",false)||!screenReady())return;
    String id=command.optString("id");long expires=command.optLong("expiresAt");
    long now=System.currentTimeMillis();
    if(!id.matches("[a-f0-9-]{36}")||id.equals(prefs.getString(CinemaMode.APPLIED,""))||
      expires<=now||expires>now+90_000||!(command.opt("enabled") instanceof Boolean))return;
    boolean requested=command.optBoolean("enabled");
    boolean changed=CinemaMode.enabled(this)!=requested;
    prefs.edit().putBoolean(CinemaMode.PREF,requested).putString(CinemaMode.APPLIED,id).apply();
    if(changed)cinemaPopup.show(requested);
    civilPhoneExecutor.execute(this::pollCinema);
   });
  }catch(Exception unavailable){/* Civil Defense polling remains independent. */}
 }

 // Fase 2: toggle das tarjas vindo do celular (escopo overlay do relay).
 // Mesmo ritmo/confirmacao do Cinema; estado aplicado vive em OverlayMode.
 private void pollOverlay(){
  if(destroyed||!screenReady())return;
  SharedPreferences prefs=Prefs.get(this);
  boolean allowed=prefs.getBoolean(OverlayMode.REMOTE,false);
  if(!allowed&&!prefs.getBoolean(OverlayMode.SYNC,false))return;
  String credential=TvCivilPhoneRelay.token(this);
  if(!TvCivilPhoneRelay.paired(this))return;
  try{
   org.json.JSONObject command=TvCivilPhoneRelay.syncOverlay(credential,allowed,
    OverlayMode.enabled(this),prefs.getString(OverlayMode.APPLIED,""),
    prefs.getLong(OverlayMode.APPLIED_VERSION,0));
   main.post(()->{
    if(destroyed||!credential.equals(TvCivilPhoneRelay.token(this))||
      allowed!=prefs.getBoolean(OverlayMode.REMOTE,false))return;
    if(!allowed){prefs.edit().remove(OverlayMode.SYNC).apply();return;}
    if(command==null||!prefs.getBoolean("enabled",false)||!screenReady())return;
    String id=command.optString("id");long expires=command.optLong("expiresAt");
    long version=command.optLong("version",-1);
    long now=System.currentTimeMillis();
    if(!id.matches("[a-f0-9-]{36}")||id.equals(prefs.getString(OverlayMode.APPLIED,""))||
      version<=prefs.getLong(OverlayMode.APPLIED_VERSION,0)||
      expires<=now||expires>now+90_000||!(command.opt("enabled") instanceof Boolean))return;
    boolean requested=command.optBoolean("enabled");
    prefs.edit().putBoolean(OverlayMode.PREF,requested)
     .putString(OverlayMode.APPLIED,id).putLong(OverlayMode.APPLIED_VERSION,version).apply();
    Prefs.status(this,requested
     ?"Tarjas da TV ligadas pelo celular."
     :"Tarjas da TV desligadas pelo celular: só dentro do Mosaico, exceto alerta crítico.");
    civilPhoneExecutor.execute(this::pollOverlay);
   });
  }catch(Exception unavailable){/* Civil Defense polling remains independent. */}
 }
 // Painel Argos TV no celular (escopo panel do relay): snapshot completo
 // das opcoes + um comando por vez, mesmo ritmo/autenticacao do Cinema e
 // das tarjas. Schema e aplicacao validados em TvPanelControl.
 private void pollPanel(){
  if(destroyed||!screenReady())return;
  SharedPreferences prefs=Prefs.get(this);
  boolean allowed=prefs.getBoolean(TvPanelControl.REMOTE,false);
  if(!allowed&&!prefs.getBoolean(TvPanelControl.SYNC,false))return;
  String credential=TvCivilPhoneRelay.token(this);
  if(!TvCivilPhoneRelay.paired(this))return;
  try{
   org.json.JSONObject command=TvCivilPhoneRelay.syncPanel(credential,allowed,
    TvPanelControl.snapshot(this),prefs.getString(TvPanelControl.APPLIED,""),
    prefs.contains(TvPanelControl.APPLIED_OK)
     ?prefs.getBoolean(TvPanelControl.APPLIED_OK,false):null);
   main.post(()->{
    if(destroyed||!credential.equals(TvCivilPhoneRelay.token(this)))return;
    if(!prefs.getBoolean(TvPanelControl.REMOTE,false)){
     // Trava desligada (na TV ou pelo proprio painel): o sync acima ja
     // avisou allowed=false com a confirmacao; nenhum comando e aplicado.
     if(!allowed)prefs.edit().remove(TvPanelControl.SYNC)
      .remove(TvPanelControl.APPLIED).remove(TvPanelControl.APPLIED_OK).apply();
     return;
    }
    if(!allowed||command==null||!screenReady())return;
    String id=command.optString("id");long expires=command.optLong("expiresAt");
    long now=System.currentTimeMillis();
    if(!id.matches("[a-f0-9-]{36}")||id.equals(prefs.getString(TvPanelControl.APPLIED,""))||
      expires<=now||expires>now+90_000||!command.has("key")||!command.has("value"))return;
    String key=command.optString("key");
    boolean appliedOk=TvPanelControl.apply(this,key,command.opt("value"));
    prefs.edit().putString(TvPanelControl.APPLIED,id)
     .putBoolean(TvPanelControl.APPLIED_OK,appliedOk).apply();
    // Confirmacao imediata com snapshot novo; drena o proximo comando.
    civilPhoneExecutor.execute(this::pollPanel);
    if("enabled".equals(key)&&appliedOk&&!prefs.getBoolean("enabled",false)){
     // Desligar o monitoramento pelo painel: para o servico so depois
     // da janela de confirmacao acima, como o botao Parar da TV.
     main.postDelayed(()->{
      if(!destroyed&&!Prefs.get(this).getBoolean("enabled",false))stopSelf();
     },4000);
    }
   });
  }catch(Exception unavailable){/* Civil Defense polling remains independent. */}
 }
 private void pollPhoneCivil(){
   if(destroyed||!Prefs.get(this).getBoolean("enabled",false)||!screenReady())return;
   try{
    java.util.List<TvCivilPhoneRelay.Event> events=TvCivilPhoneRelay.poll(this);
    Prefs.get(this).edit().putLong("civilPhoneLastPollAt",System.currentTimeMillis())
     .putString("civilPhoneLastPollStatus","Worker consultado com sucesso").apply();
    // Log sender provenance on EVERY poll, even after the strip was displayed.
    // A second phone may arrive seconds later; that updates diagnostics only.
    for(TvCivilPhoneRelay.Event event:events){
     CivilPhoneHistory.remember(this,event);
     if(event.test)continue;
     android.content.SharedPreferences p=Prefs.get(this);
     long latest=p.getLong("civilPhoneFirstWorkerAt",0L);
     if(event.firstReceivedAt<latest)continue;
     android.content.SharedPreferences.Editor change=p.edit();
     String previousId=p.getString("civilPhoneTrackedEvent","");
     if(!previousId.isEmpty()&&!previousId.equals(event.id)){
      change.putString("civilPhonePreviousEvent",previousId)
       .putString("civilPhonePreviousDevice",p.getString("civilPhoneFirstDevice",""))
       .putLong("civilPhonePreviousWorkerAt",latest);
     }
     change.putString("civilPhoneTrackedEvent",event.id)
      .putLong("civilPhoneFirstWorkerAt",event.firstReceivedAt)
      .putString("civilPhoneFirstDevice",event.firstDevice)
      .putLong("civilPhoneFirstObservedAt",event.firstObservedAt)
      .putString("civilPhoneSecondDevice",event.secondDevice)
      .putLong("civilPhoneSecondWorkerAt",event.secondReceivedAt)
      .putLong("civilPhoneSecondObservedAt",event.secondObservedAt).apply();
    }
    if(!events.isEmpty())main.post(()->showPhoneCivilEvents(events));
   }catch(Exception unavailable){
    Prefs.get(this).edit().putLong("civilPhoneLastPollAt",System.currentTimeMillis())
     .putString("civilPhoneLastPollStatus","Falha na consulta: "+unavailable.getClass().getSimpleName()).apply();
   }
   if(!destroyed){pollCinema();pollOverlay();pollPanel();}
 }
  private void showPhoneCivilEvents(java.util.List<TvCivilPhoneRelay.Event> events){
  long now=System.currentTimeMillis();
  // Cell broadcast Severo/Extremo: requisito duro, nunca perdido.
  // Fila serial: espera a vez atras de qualquer aviso (som quando
  // entrar), sem preemptar chuva/cotacao/resumo nem ser preemptado.
  // So marca shown com exibicao CONFIRMADA (ACK do L ou overlay);
  // sem confirmacao volta na proxima consulta, nunca suprimido.
  // Todos os nao exibidos enfileiram na ordem de chegada.
  if(destroyed||!Prefs.get(this).getBoolean("enabled",false))return;
  android.content.SharedPreferences prefs=Prefs.get(this);
  java.util.Set<String> seen=new java.util.HashSet<>(prefs.getStringSet("civilPhoneShown",java.util.Collections.emptySet()));
  // Identidade do aviso do celular = fingerprint do conteudo
  // substantivo sem o chrome volatil. A releitura da acessibilidade
  // ("Google - 8 minutos atras Recolher ...") traz UUID novo a
  // cada minuto e furava o dedupe por UUID: o EXTREMO repetia.
  // Fingerprint ja exibido (persistido, marcado so na exibicao
  // confirmada) nao reentra; distinto (outro texto ou severo vs
  // extremo) entra; primeira captura, mesmo velha, mostra uma vez.
  String shownFingerprints=prefs.getString(
   CivilPhoneShownFingerprints.PREF_KEY,"");
  java.util.Set<String> queuedFingerprints=new java.util.HashSet<>();
  for(TvCivilPhoneRelay.Event event:events){
   if(seen.contains(event.id))continue;
   String fingerprint=event.test?"":CellBroadcastText.fingerprint(
    event.notice.severity,event.notice.message);
   if(!event.test&&(CivilPhoneShownFingerprints.contains(
        shownFingerprints,fingerprint)
       ||queuedFingerprints.contains(fingerprint)))continue;
   if(event.test){
    if(CinemaMode.enabled(this)||event.expiresAt<=now+5000||now-event.receivedAt>5*60000)continue;
   }else if(now-event.receivedAt>2*60*60000L)continue;
   if(!event.test&&Banner.gateContainsExact(
      Banner.civilGateKey("civil_phone",event.notice)))continue;
   if(!event.test)queuedFingerprints.add(fingerprint);
   showPhoneCivilEvent(event,prefs,now,fingerprint);
  }
 }
 private void showPhoneCivilEvent(TvCivilPhoneRelay.Event event,
     android.content.SharedPreferences prefs,long now,String fingerprint){
  final TvCivilPhoneRelay.Event e=event;
  long duration=e.test?Math.min(20000,e.expiresAt-now-1000):20000;
  Runnable onDisplayed=()->{
   java.util.Set<String> shown=new java.util.HashSet<>(
    prefs.getStringSet("civilPhoneShown",java.util.Collections.emptySet()));
   shown.add(e.id);
   if(shown.size()>40){shown.clear();shown.add(e.id);}
   android.content.SharedPreferences.Editor displayed=prefs.edit()
    .putStringSet("civilPhoneShown",shown).putString("civilPhoneLastType",e.test?"SIMULAÇÃO":"CELULAR");
   // Fingerprint marcado SO aqui, na exibicao confirmada: sem
   // confirmacao nada e marcado e o aviso volta, nunca se perde.
   // Simulacao nao marca (teste continua repetivel e nao bloqueia
   // um aviso real de mesmo texto).
   if(!e.test)displayed.putString(CivilPhoneShownFingerprints.PREF_KEY,
    CivilPhoneShownFingerprints.remember(
     prefs.getString(CivilPhoneShownFingerprints.PREF_KEY,""),fingerprint));
   displayed
    .putLong("civilPhoneLastAt",e.receivedAt)
    .putLong("civilPhoneLastDisplayedAt",System.currentTimeMillis())
    .putString("civilPhoneLastDisplayStatus",e.test?"Simulação exibida":"Alerta do celular exibido");
   if(!e.test){
    String last=prefs.getString("civilPhoneLastDisplayedEvent","");
    if(!last.isEmpty()&&!last.equals(e.id)){
     displayed.putString("civilPhonePreviousDisplayedEvent",last)
      .putString("civilPhonePreviousDisplayedDevice",prefs.getString("civilPhoneLastDisplayedDevice",""))
      .putLong("civilPhonePreviousDisplayedAt",prefs.getLong("civilPhoneLastDisplayedAt",0L));
    }
    displayed.putString("civilPhoneLastDisplayedEvent",e.id)
     .putString("civilPhoneLastDisplayedDevice",e.firstDevice);
   }
   displayed.apply();
   Prefs.status(this,e.test?"Simulação recebida do celular e exibida na TV; não é alerta real.":
    "Alerta capturado no celular e retransmitido na TV; não confirmado via CAP.");
  };
  banner.showCivilPhone(e.notice,duration,
      ()->{drain();tryTarget();tryDaily();stopIfIdle();},e.test,e.firstDevice,
      onDisplayed);
 }
 private void pollCivilAlerts(){
  if(destroyed||!screenReady())return;
  DefesaCivilSp local=null;
  DefesaCivilBr national=null;
  try{local=DefesaCivilSp.read();}catch(java.io.IOException|org.json.JSONException unavailable){}
  try{national=DefesaCivilBr.read();}catch(java.io.IOException|org.json.JSONException unavailable){}
  long now=System.currentTimeMillis();
  Map<String,DefesaCivilSp.Notice> notices=new LinkedHashMap<>();
  Set<String> nationalKeys=new HashSet<>();
  if(local!=null&&local.fresh(now))for(DefesaCivilSp.Notice n:local.notices)notices.put(civilKey(n),n);
  if(national!=null&&national.fresh(now))for(DefesaCivilBr.Notice n:national.alerts){
   DefesaCivilSp.Notice notice=new DefesaCivilSp.Notice(n.id,n.issuer,n.message,n.severity,n.sent,n.expires,n.area,n.municipalities,n.safetyInstructions);
   String key=civilKey(notice);
   DefesaCivilSp.Notice existing=notices.get(key);
   if(existing==null){
    notices.put(key,notice);
    nationalKeys.add(key);
   }else{
    // Same notice local + national: keep the more specific local
    // record, filling only what it lacks from the national one.
    // Neither version is lost and the local alert is not downgraded.
    notices.put(key,new DefesaCivilSp.Notice(existing.id,existing.issuer,
     existing.message,existing.severity,existing.sent,existing.expires,
     existing.area.isEmpty()?notice.area:existing.area,
     existing.municipalities.isEmpty()?notice.municipalities:existing.municipalities,
     existing.safetyInstructions.isEmpty()?notice.safetyInstructions:existing.safetyInstructions));
   }
  }
  Set<String> seen=Prefs.get(this).getStringSet("civilSpShown",Collections.emptySet());
  // Fila serial: todos os elegiveis enfileiram FIFO pela chegada
  // (sent), sem prioridade de severidade e sem escolher um so.
  java.util.List<DefesaCivilSp.Notice> eligible=notices.values().stream()
   .filter(n->eligibleCivil(n,now,seen,nationalKeys.contains(civilKey(n))))
   .sorted(Comparator.comparingLong((DefesaCivilSp.Notice n)->n.sent))
   .collect(java.util.stream.Collectors.toList());
  if(eligible.isEmpty()||destroyed||CinemaMode.enabled(this))return;
  for(DefesaCivilSp.Notice selected:eligible){
   if(Banner.gateContainsExact(
      Banner.civilGateKey("civil_defense",selected)))continue;
   WeatherSatelliteClient.Frame radar=civilRadar(selected);
   boolean fromNational=nationalKeys.contains(civilKey(selected));
   main.post(()->showCivilAlert(selected,radar,fromNational));
  }
 }
 /**
  * Mapa civil: satelite (imagem + infravermelho GOES) e a base,
  * pins dos municipios; eco real RainViewer translucido por cima.
  * Sem eco, satelite + pins -- nunca caixa cinza vazia. Orcamento
  * total ~12 s sem segurar o alerta (satelite 4,5 + RainViewer 7) e
  * null: a lateral fica so com texto, sem inset vazio.
  */
 private WeatherSatelliteClient.Frame civilRadar(DefesaCivilSp.Notice notice){
  if(!Prefs.get(this).getBoolean("weatherSatellite",true))return null;
  InfraredPlan.Scope scope=StormLocation.civilScope(
   this,notice.municipalities,notice.area);
  if(scope==null)scope=civilRadarScope(BrazilGeoStates.load(this),notice.area);
  if(scope==null)return null;
  java.util.List<StormLocation> pins=StormLocation.pins(
   this,notice.municipalities,notice.area);
  final long deadline=SystemClock.elapsedRealtime()+12000;
  WeatherSatelliteClient.Frame satellite=null;
  try(WeatherSatelliteClient geography=new WeatherSatelliteClient(this)) {
   long now=System.currentTimeMillis();
   try{
    satellite=geography.latest(scope,now,4500);
    if(satellite!=null&&System.currentTimeMillis()-satellite.at
        >20*60000L){satellite.close();satellite=null;}
   }catch(Exception|OutOfMemoryError unavailable){satellite=null;}
   // Mapa novo nao depende do GOES (foto Cerro Negro SC
   // 2027-01-01 02:52): satelite null/vencido nao pode
   // deixar o eco sobre fundo escuro/cinza. Sem GOES, a
   // base satelite+relevo Esri entra reservando tempo
   // para o radar; credito nomeia Esri, nunca finge GOES.
   if(satellite==null&&!destroyed
       &&!Thread.currentThread().isInterrupted()){
    long baseDeadline=Math.min(deadline-4000,
     SystemClock.elapsedRealtime()+3500);
    if(baseDeadline>SystemClock.elapsedRealtime())
     satellite=geography.imageryBase(scope,baseDeadline);
   }
   long remaining=deadline-SystemClock.elapsedRealtime();
   if(!destroyed&&!Thread.currentThread().isInterrupted()&&remaining>0){
    try(RainViewerTvRadar radar=new RainViewerTvRadar(this)){
     WeatherSatelliteClient.Frame image=radar.regional(geography,scope,
      Math.min(7000,remaining),satellite,pins);
     if(image!=null&&System.currentTimeMillis()-image.at
         <=20*60000L){
      if(satellite!=null)satellite.close();
      return image;
     }
     if(image!=null)image.close();
    }catch(Exception|OutOfMemoryError unavailable){}
   }
   // Sem eco confirmado: satelite puro com os pins do aviso,
   // rotulado como satelite (fonte/meta NASA/REALEARTH).
   if(satellite!=null&&!satellite.imageryOnly){
    WeatherSatelliteClient.Frame goes=satellite;satellite=null;
    return goes.withPins(pins);
   }
   if(satellite!=null)satellite.close();
   return null;
  }catch(Exception|OutOfMemoryError unavailable){
   if(satellite!=null)satellite.close();
   return null;
  }
 }
 static InfraredPlan.Scope civilRadarScope(BrazilGeoStates states,String area){
  if(area.isEmpty())return new InfraredPlan.Scope("SÃO PAULO",-47.28,-24.20,-45.98,-22.90).portraitColumn();
  if(states==null)return null;
  // Recognize a single explicit state. A CAP area name does not locate a storm.
  String label=java.text.Normalizer.normalize(area.trim(),java.text.Normalizer.Form.NFD).replaceAll("\\p{M}","");
  for(BrazilGeoStates.State state:states.states){
   String name=java.text.Normalizer.normalize(state.name,java.text.Normalizer.Form.NFD).replaceAll("\\p{M}","");
   if(label.equalsIgnoreCase(name)||label.equalsIgnoreCase(state.uf)||label.equalsIgnoreCase(name+"/"+state.uf))
    return new InfraredPlan.Scope(state.uf,state.west-.15,state.south-.15,state.east+.15,state.north+.15).portraitColumn();
  }
  return null;
 }

 private static String civilKey(DefesaCivilSp.Notice notice){
  boolean saoPaulo="Defesa Civil Estadual de São Paulo".equalsIgnoreCase(notice.issuer)
   ||"Defesa Civil de São Paulo (SP)".equalsIgnoreCase(notice.issuer);
  return saoPaulo?notice.id+"@"+notice.sent:
   notice.issuer+"|"+notice.id+"|"+notice.sent+"@"+notice.expires;
 }
 static boolean eligibleCivil(DefesaCivilSp.Notice notice,long now,Set<String> seen,boolean fromNational){
  // Teto do Helber (2026-12-22 20:54): alerta com validade total
  // maior que 6h nacional / 1h local NÃO entra — aparece muito de
  // 12h/24h. Calor entra pelo INMET só quando a janela do aviso
  // couber no teto; o coletor nem emite janela maior que 6h.
  long maxValidity=(fromNational?6:1)*60*60_000L;
  return notice.sent>0&&notice.sent<=now&&notice.expires-now>=5000&&notice.expires-notice.sent<=maxValidity&&
   (!notice.area.isEmpty()||now-notice.sent<=30*60_000L)&&!seen.contains(civilKey(notice));
 }
 private void showCivilAlert(DefesaCivilSp.Notice notice,WeatherSatelliteClient.Frame radar,boolean fromNational){
  try{
   long now=System.currentTimeMillis();
   if(destroyed||CinemaMode.enabled(this))return;
   android.content.SharedPreferences prefs=Prefs.get(this);
   if(!prefs.getBoolean("enabled",false))return;
   Set<String> seen=new HashSet<>(prefs.getStringSet("civilSpShown",Collections.emptySet()));
   if(seen.contains(civilKey(notice)))return;
   // Fila serial: severo/extremo espera a vez, sem preemptar
   // rotina e sem ser descartado por tela ocupada. Teto de 17s
   // da Defesa Civil mantido no slot.
   if(Banner.gateContainsExact(
      Banner.civilGateKey("civil_defense",notice)))return;
   long duration=BannerTimeline.civilDurationMillis(notice.expires-now);
   if(radar!=null&&(!radar.validAt(now+duration)||radar.isRainViewer()&&now-radar.at>30*60_000L)){radar.close();radar=null;}
   // Historico guarda o recebido; shown so com exibicao confirmada
   // (ACK do L ou overlay). Sem confirmacao, nao marca e a proxima
   // consulta tenta de novo: Severo/Extremo nunca perdido.
   CivilReplayStore.remember(this,notice);
   Runnable onDisplayed=()->{
    java.util.Set<String> shown=new HashSet<>(
     prefs.getStringSet("civilSpShown",Collections.emptySet()));
    shown.removeIf(item->{try{return item.contains("|")&&now-Long.parseLong(item.substring(item.lastIndexOf('@')+1))>7*24*60*60_000L;}catch(NumberFormatException ignored){return true;}});
    shown.add(civilKey(notice));
    prefs.edit().putStringSet("civilSpShown",shown).apply();
   };
   if(banner.showCivilAlert(notice,radar,duration,()->{drain();stopIfIdle();},onDisplayed)){
    radar=null; // Banner/fila agora guarda o frame ate a vez.
   }
  }finally{if(radar!=null)radar.close();}
 }
 private void poll(){if(destroyed)return;try{boolean enabledTargets=Prefs.get(this).getBoolean("targetAlerts",true);long settingsRevision=Prefs.get(this).getLong("targetSettingsRevision",0);if(enabledTargets!=targetsEnabled||settingsRevision!=targetSettingsRevision){targetSettingsRevision=settingsRevision;feed.invalidate();tracker.targetsReady=false;targetsEnabled=enabledTargets;main.post(()->{targetQueue.clear();stopTarget();});}FeedClient.Snapshot snapshot=feed.read();if(destroyed)return;long now=System.currentTimeMillis();Prefs.get(this).edit().putLong("lastCheck",now).apply();if(snapshot.unchanged){refreshOfficialConfig();return;}Set<String> disabled=Prefs.get(this).getStringSet("disabledTargetAreas",Collections.emptySet());for(Alert a:snapshot.alerts){if(!a.targetAreas.isEmpty())a.targetArea=a.targetAreas.stream().filter(area->!disabled.contains(area)).findFirst().orElse("");else if(disabled.contains(a.targetArea))a.targetArea="";}List<Alert> all=tracker.accept(snapshot.alerts,snapshot.quakeOk,snapshot.tsunamiOk,now,snapshot.catalogs,targetsEnabled);List<Alert> small=new ArrayList<>(),alerts=new ArrayList<>();for(Alert a:all){if(a.compact)small.add(a);else alerts.add(a);}AlertPairing.attach(alerts,snapshot.alerts,snapshot.quakeOk,snapshot.tsunamiOk);Prefs.save(this,tracker);StringBuilder health=new StringBuilder();for(Map.Entry<String,Boolean> e:snapshot.catalogs.entrySet())if(!e.getValue()){if(health.length()>0)health.append(", ");health.append(catalogLabel(e.getKey()));}if(!snapshot.tsunamiOk){if(health.length()>0)health.append(", ");health.append("boletins de tsunami");}Prefs.get(this).edit().putString("sourceHealth",health.length()==0?"Fontes disponíveis":"Indisponível: "+health).apply();Prefs.status(this,health.length()==0?"Conectado · fontes disponíveis":"Monitoramento parcial · "+health);List<Alert> contextUpdates=new ArrayList<>(tracker.contextUpdates);main.post(()->{if(destroyed)return;applyContextUpdates(contextUpdates);enqueue(alerts,snapshot.alerts,snapshot.quakeOk,snapshot.tsunamiOk);if(!CinemaMode.enabled(this))for(Alert a:small)targetQueue.add(a);tryTarget();});refreshOfficialConfig();
 }catch(Exception e){Prefs.status(this,"Sem atualização confirmada. Tentando novamente em 30 s.");}}
 private static String catalogLabel(String key){return key.equals("USGS_BR")?"USGS Brasil":key.equals("EMSC_GLOBAL")?"EMSC global":key.equals("GEOFON_GLOBAL")?"GEOFON global":key.equals("EMSC")?"EMSC Brasil":key.equals("GEOFON")?"GEOFON Brasil":key;}
 private void refreshOfficialConfig(){if(destroyed||android.os.SystemClock.elapsedRealtime()<nextConfigCheck)return;nextConfigCheck=android.os.SystemClock.elapsedRealtime()+15*60000L;try{org.json.JSONObject root=OfficialConfig.read();if(destroyed)return;OfficialConfig.applyTheme(this,root);OfficialConfig.Release release=OfficialConfig.release(root);if(release.enabled&&TrustPolicy.newer(BuildConfig.VERSION_CODE,release.code))Prefs.get(this).edit().putString("updateStatus","Atualização oficial "+release.version+" disponível. Abra Verificar atualização oficial.").apply();}catch(Exception ignored){}}
 private void stopTarget(){if(targetEnd!=null)main.removeCallbacks(targetEnd);targetEnd=null;compactBusy=false;targetBannerActive=false;compact.hide();/* regional na fila serial nao e cortado */}
 private void tryTarget(){
  if(destroyed||CinemaMode.enabled(this)||!targetsEnabled)return;
  // Todos os regionais enfileiram FIFO na fila serial, sem teto.
  Alert a;while((a=targetQueue.next(System.currentTimeMillis()))!=null)
   showTargetCard(a,false);
 }
 private void showTargetCard(Alert a,boolean demo){showTargetCard(a,demo,false);}
 private void showTargetCard(Alert a,boolean demo,boolean replay){showTargetCard(a,demo,replay,false);}
 private void showTargetCard(Alert a,boolean demo,boolean replay,boolean voiceQuery){
  if(CinemaMode.enabled(this))return;
  // A tarja de sismo é a referência única: o regional não pode abrir um card
  // menor sem mapa. Replay permanece silencioso e com 15 s de apresentação.
  if(!demo&&!replay)Prefs.rememberTarget(this,a);
  compactBusy=true;targetBannerActive=true;
  // Avanco so no fim confirmado (finished), nunca por timer que
  // corta slot+tail do regional em L.
  boolean shown=banner.showRegional(a,demo,replay,()->{
   compactBusy=false;targetBannerActive=false;
   tryTarget();tryDaily();stopIfIdle();
  });
  if(!shown){compactBusy=false;targetBannerActive=false;Prefs.status(this,"Aviso regional: confira a permissão para exibir a tarja sobre a TV.");stopIfIdle();return;}
  targetEnd=null;
 }
 private void drain(){
  // A fila serial do Banner avanca sozinha no fim confirmado;
  // aqui so disparamos produtores que esperam oportunidade.
  if(destroyed)return;
  tryTarget();tryDaily();
 }
 private void display(Alert a,boolean demo,boolean replay){
  display(a,demo,replay,null);
 }
 private void display(Alert a,boolean demo,boolean replay,Runnable finished){
  if(CinemaMode.enabled(this)&&(demo||replay||!CinemaMode.allowsEarthquake(a))){
   if(finished!=null)finished.run();
   return;
  }
  if(!demo&&!replay)Prefs.rememberReal(this,a);
  boolean overlay=banner.show(a,demo,replay,finished);if(!overlay)try{getSystemService(NotificationManager.class).notify(100+Math.floorMod(a.id.hashCode(),1000000),new Notification.Builder(this,"alerts").setSmallIcon(R.drawable.ic_monitor).setContentTitle((demo?"DEMONSTRAÇÃO · ":replay?"REPLAY · ":!a.revision.isEmpty()?"ATUALIZAÇÃO · ":"")+a.title).setContentText(a.detail).setStyle(new Notification.BigTextStyle().bigText((a.revision.isEmpty()?"":a.revision+" · ")+a.detail)).setContentIntent(open()).setAutoCancel(true).build());}catch(SecurityException e){Prefs.status(this,"Notificações bloqueadas pelo sistema. Confira a permissão de sobreposição.");}
 }
 @Override public void onDestroy(){destroyed=true;cinemaPopup.hide();Prefs.get(this).unregisterOnSharedPreferenceChangeListener(cinemaChanges);RuntimeDiagnostics.stop();brent.close();rain.close();try{unregisterReceiver(screenChanges);}catch(IllegalArgumentException ignored){}if(daily!=null)daily.interrupt();if(executor!=null)executor.shutdownNow();if(alexaExecutor!=null)alexaExecutor.shutdownNow();if(civilPhoneExecutor!=null)civilPhoneExecutor.shutdownNow();if(historyExecutor!=null)historyExecutor.shutdownNow();main.removeCallbacksAndMessages(null);banner.forceHide();Banner.clearGateForDestroy();MosaicoSinkClient.get(this).shutdown();compact.hide();targetQueue.clear();queue.clear();TvSounds.stop();super.onDestroy();}
 @Override public IBinder onBind(Intent intent){return null;}
}

