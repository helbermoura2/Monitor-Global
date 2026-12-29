package top.monitorglobal.tv;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.Message;
import android.os.Messenger;
import android.os.RemoteException;
import android.os.SystemClock;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
/**
 * Cliente do bound service do Mosaico (Fase 0/1/3, protocolo v1).
 * Fase 1: o SHOW_EVENT carrega sempre os campos opcionais da tarja
 * oficial (MosaicoEventDetails saneado); beta88 ignora campo extra e
 * handshake/ack/fallback/anti-dupla seguem os da Fase 0.
 * Fase 3 rodada 1: idem para os campos do mapa oficial da coluna do L
 * (mapJson/companion/identidade), sempre enviados; sem ducking.
 * Fase 3 rodada 2 + pendencia chuva: SHOW_EVENT leva a meta do frame
 * real (chuva: frameExpected quando o supplier vivo ainda nao
 * entregou) e, so com CAP_RADAR_FRAME anunciado, o EVENT_FRAME leva
 * o JPEG (snapshot sincrono do Banner, encode fora da main num
 * executor unico, um pendente por vez, so se o evento ainda e o
 * atual). Chuva pode mandar EVENT_FRAME tardio (sendLateFrame) com a
 * meta do frame que chegou. Mosaico antigo nunca recebe EVENT_FRAME;
 * falha de frame nunca afeta ack/fallback/narracao. Sem ducking.
 * Mapa animado (item 3): com CAP_MAP_SEQUENCE o EVENT_FRAME se
 * repete ate 6 vezes (frameIndex/frameCount/sequenceId +
 * satelliteBase/satelliteAt); sem o bit, so o frame unico mais
 * novo. Fila de encode <=6 jobs, aceitacao por (sequenceId,index)
 * -- frame historico nao e recusado pelo relogio. Sequencia e
 * tardia/opcional (sendSequence depois do SHOW_EVENT); critico
 * nunca espera e falha nunca toca ack/fallback/narracao.
 *
 * O Argos continua decidindo fila, elegibilidade, anti-repeticao e narracao;
 * aqui so transportamos o evento ja decidido e devolvemos os acks. Sem
 * ACK_RECEIVED em 1500 ms, ou com ACK_DONE not_watching/error, o chamador
 * exibe no overlay atual (fallback) e o evento nao se perde -- ele ja foi
 * marcado como visto antes de exibir. ACK_DONE dismissed/finished/replaced
 * encerra sem overlay depois (anti-dupla-tarja).
 * Defesa 1.0.269 ("Nuvio na frente, ouve alerta, nenhuma tarja"):
 * ACK_RECEIVED e aceito, nao exibido. Se o heartbeat passar a
 * declarar watching=0 (ou o canal vencer o TTL) com evento aceito
 * ainda sem ACK_SHOWING, o evento cai para o fallback overlay em
 * vez de esperar para sempre; ACK_SHOWING tardio depois do
 * fallback e ignorado e esconde no host (anti-dupla).
 *
 * Singleton porque MonitorService, RainOverlay e StormMonitor tem Banner
 * proprios, mas o canal com o Mosaico e um so. Todo o estado vive na thread
 * principal: bind, heartbeat, acks e callbacks.
 */
final class MosaicoSinkClient {
 interface Callback {
  /** Primeiro frame no Mosaico: sincroniza a narracao do Argos. */
  void onShowing();
  /** Nao exibiu no Mosaico: chamador mostra o overlay atual agora. */
  void onFallback(String reason);
  /** Encerrou no Mosaico (finished/dismissed/replaced/hidden): sem overlay. */
  void onDone(String reason);
 }
 // Fingerprint SHA-256 do certificado de assinatura do APK oficial da
 // release mosaico-v2.2.0-beta87, extraido do bloco de assinatura v2/v3 e
 // do META-INF/ANDROIDD.RSA (mesmo certificado nos dois). A conferencia e
 // pacote (br.com.mosaicotv) + fingerprint, alem do bind explicito.
 static final String MOSAICO_SIGNER_SHA256="639bb993a68abf90d15f4dbada25427473435a3cd98576089ed66b4a2ead8edb";

 private static MosaicoSinkClient instance;
 static synchronized MosaicoSinkClient get(Context context){
  if(instance==null)instance=new MosaicoSinkClient(context.getApplicationContext());
  return instance;
 }

 private final Context context;
 private final Handler main=new Handler(Looper.getMainLooper());
 private final Messenger replyTo=new Messenger(new Handler(Looper.getMainLooper(),this::onMessage));
 private final Map<String,Pending> pending=new HashMap<>();
 private Messenger remote;
 private IBinder binder;
 private boolean binding,bound,registered,helloAck,watching,shutdown;
 private int capabilities;
 private long lastHeartbeatAckUptime,nextBindUptime;
 private IBinder.DeathRecipient deathRecipient;

 private static final class Pending {
  final MosaicoProtocol.Event event;
  final Callback callback;
  boolean received,showing,terminal,fallbackSent;
  /** Lido pelo executor do frame: false = nao codificar/enviar mais. */
  volatile boolean current=true;
  MosaicoEventDetails details;
  Runnable timeout;
  Pending(MosaicoProtocol.Event event,Callback callback){this.event=event;this.callback=callback;}
 }
 // Encode do frame fora da main: executor unico, um pendente por vez
 // (o mais novo substitui o que ainda nao comecou).
 private final java.util.concurrent.ExecutorService frameExecutor=
  java.util.concurrent.Executors.newSingleThreadExecutor(runnable->{
   Thread thread=new Thread(runnable,"mosaico-frame-encode");
   thread.setDaemon(true);return thread;
  });
 private final Object frameLock=new Object();
 /** Job imutavel: chuva pode enfileirar frame tardio apos o inicial. */
 private static final class FrameJob {
  final Pending entry;final MosaicoEventDetails details;
  final MosaicoFrameCodec.Attachment attachment;
  FrameJob(Pending entry,MosaicoEventDetails details,
           MosaicoFrameCodec.Attachment attachment){
   this.entry=entry;this.details=details;this.attachment=attachment;
  }
 }
 private final java.util.ArrayDeque<FrameJob> queuedFrames=
  new java.util.ArrayDeque<>();
 private boolean frameRunning;

 private MosaicoSinkClient(Context context){this.context=context;}

 private final ServiceConnection connection=new ServiceConnection(){
  @Override public void onServiceConnected(ComponentName name,IBinder service){
   main.post(()->connected(name,service));
  }
  @Override public void onServiceDisconnected(ComponentName name){
   main.post(()->disconnected("service_disconnected"));
  }
  @Override public void onBindingDied(ComponentName name){
   main.post(()->disconnected("binding_died"));
  }
  @Override public void onNullBinding(ComponentName name){
   main.post(()->disconnected("null_binding"));
  }
 };
 private final Runnable heartbeat=new Runnable(){
  @Override public void run(){
   if(shutdown)return;
   long now=SystemClock.uptimeMillis();
   if(!bound){
    if(now>=nextBindUptime)bind();
   }else{
    // TTL: sem ack de heartbeat por 12 s o canal esta morto para
    // redirecionar (watching=false), mesmo com o binder ainda de pe.
    // Evento aceito sem SHOWING nao espera para sempre num canal
    // morto: cai para o fallback overlay (defesa 1.0.269).
    if(lastHeartbeatAckUptime>0&&now-lastHeartbeatAckUptime>MosaicoProtocol.TTL_MS){
     watching=false;
     failReceivedNotShowing("heartbeat_ttl");
    }
    send(MosaicoProtocol.HEARTBEAT,0,0,null);
   }
   main.postDelayed(this,MosaicoProtocol.HEARTBEAT_MS);
  }
 };

 /** Liga o canal (bind + HELLO + heartbeat). Idempotente. */
 void start(){
  if(shutdown)shutdown=false;
  main.removeCallbacks(heartbeat);
  main.post(heartbeat);
 }
 /** BYE + unbind limpo; pendentes caem para fallback. */
 void shutdown(){
  shutdown=true;
  main.removeCallbacks(heartbeat);
  synchronized(frameLock){
   for(FrameJob job:queuedFrames)job.attachment.close();
   queuedFrames.clear();
  }
  if(bound)send(MosaicoProtocol.BYE,0,0,null);
  failAllPending("shutdown");
  teardownBinding();
 }
 boolean aliveWatching(MosaicoProtocol.Mode mode){
  return MosaicoProtocol.capabilityAllows(capabilities,mode)
   &&MosaicoProtocol.channelAliveWatching(bound,helloAck,watching,
     lastHeartbeatAckUptime,SystemClock.uptimeMillis());
 }
 /**
  * Tenta redirecionar. Retorna false sem tocar em nada quando o canal nao
  * esta vivo/assistindo ou nao tem a capacidade do modo: o chamador segue
  * no overlay atual, como hoje. Retorna true quando o SHOW_EVENT saiu; dai
  * em diante vale o ack (fallback em 1500 ms sem ACK_RECEIVED).
  */
 boolean tryShow(MosaicoProtocol.Event event,MosaicoProtocol.Mode mode,Callback callback){
  return tryShow(event,mode,callback,null);
 }
 /**
  * Com frame real anexado (snapshot ja tirado pelo Banner). Retorno
  * false = posse do attachment continua do chamador (ele recicla);
  * true = posse daqui, reciclado apos o encode ou no descarte.
  */
 boolean tryShow(MosaicoProtocol.Event event,MosaicoProtocol.Mode mode,Callback callback,
                 MosaicoFrameCodec.Attachment attachment){
  start();
  if(event==null||callback==null||!aliveWatching(mode))return false;
  Pending entry=new Pending(event,callback);
  pending.put(event.eventId,entry);
  Bundle data=new Bundle();
  MosaicoEventDetails details=event.details.sanitized();
  entry.details=details;
  data.putString("eventId",event.eventId);
  // Sem bit da tarja oficial (beta88): title/detail exatamente como na
  // Fase 0, com prefixo TESTE/REPLAY/revisao. Com o bit, prefixo sai
  // para a tarja oficial nao duplicar o rotulo que ela mesma monta.
  data.putString("title",MosaicoProtocol.wireTitle(
   event.title,details.demo,details.replay,capabilities));
  data.putString("detail",MosaicoProtocol.wireDetail(
   event.detail,details.revision,capabilities));
  data.putString("severity",event.severity);
  data.putString("category",event.category);
  data.putString("displayMode",event.displayMode);
  data.putLong("durationMs",event.durationMs);
  // Validade calculada NA VEZ: o evento pode ter esperado na fila
  // serial; a espera nao vence o evento nem come tempo de tela.
  event.expiresAtEpochMs=MosaicoProtocol.expiresAtForTurnEpochMs(
   System.currentTimeMillis(),event.durationMs);
  data.putLong("expiresAtEpochMs",event.expiresAtEpochMs);
  // Fase 1, sempre (ausencia = vazio/NaN/0/-1/false): comuns.
  data.putBoolean("demo",details.demo);
  data.putBoolean("replay",details.replay);
  data.putBoolean("fromPhone",details.fromPhone);
  data.putString("ticker",details.ticker);
  data.putString("source",details.source);
  data.putLong("issuedAtEpochMs",details.issuedAtEpochMs);
  data.putLong("eventTimeEpochMs",details.eventTimeEpochMs);
  // Sismo/tsunami/regional/Brasil (+ coordenadas para o mapa futuro).
  data.putString("kind",details.kind);
  data.putString("state",details.state);
  data.putDouble("magnitude",details.magnitude);
  data.putDouble("previousMagnitude",details.previousMagnitude);
  data.putDouble("depthKm",details.depthKm);
  data.putString("revision",details.revision);
  data.putString("countryCode",details.countryCode);
  data.putString("targetArea",details.targetArea);
  data.putString("tsunamiSummary",details.tsunamiSummary);
  data.putString("companionKind",details.companionKind);
  data.putString("companionState",details.companionState);
  data.putString("companionTitle",details.companionTitle);
  data.putString("companionDetail",details.companionDetail);
  data.putString("companionSource",details.companionSource);
  data.putString("alertId",details.alertId);
  data.putLong("originTimeEpochMs",details.originTimeEpochMs);
  data.putString("companionId",details.companionId);
  data.putLong("companionIssuedAtEpochMs",details.companionIssuedAtEpochMs);
  data.putLong("companionEventTimeEpochMs",details.companionEventTimeEpochMs);
  data.putLong("companionOriginTimeEpochMs",details.companionOriginTimeEpochMs);
  data.putString("companionCountryCode",details.companionCountryCode);
  data.putString("companionTargetArea",details.companionTargetArea);
  data.putString("companionTsunamiSummary",details.companionTsunamiSummary);
  data.putString("companionRevision",details.companionRevision);
  data.putDouble("companionPreviousMagnitude",details.companionPreviousMagnitude);
  data.putString("companionPopulationSummary",details.companionPopulationSummary);
  data.putString("companionNearbySummary",details.companionNearbySummary);
  data.putString("companionFeltSummary",details.companionFeltSummary);
  data.putDouble("originLatitude",details.originLatitude);
  data.putDouble("originLongitude",details.originLongitude);
  // Sismo vivo no L: MMI estimado no epicentro (NaN = ausencia)
  // + resumos reais do rodape sismico, sem resumir.
  data.putDouble("seismicMmi",details.seismicMmi);
  data.putString("populationSummary",details.populationSummary);
  data.putString("nearbySummary",details.nearbySummary);
  data.putString("feltSummary",details.feltSummary);
  // Fase 3: mapa oficial da coluna do L (ausencia = vazio/NaN/lista vazia).
  data.putString("mapJson",details.mapJson);
  data.putString("provider",details.provider);
  data.putString("catalog",details.catalog);
  data.putString("officialEventId",details.officialEventId);
  data.putStringArrayList("aliases",new ArrayList<>(details.aliases));
  data.putDouble("companionOriginLatitude",details.companionOriginLatitude);
  data.putDouble("companionOriginLongitude",details.companionOriginLongitude);
  data.putDouble("companionMagnitude",details.companionMagnitude);
  data.putDouble("companionDepthKm",details.companionDepthKm);
  data.putString("companionMapJson",details.companionMapJson);
  data.putString("companionProvider",details.companionProvider);
  data.putString("companionCatalog",details.companionCatalog);
  data.putString("companionOfficialEventId",details.companionOfficialEventId);
  data.putStringArrayList("companionAliases",new ArrayList<>(details.companionAliases));
  // Defesa Civil (message inteira, sem truncar). municipalities e a
  // lista completa (a area corta com +N) e safetyInstructions o
  // instruction do CAP: conteudo da lateral do L, nao da tarja.
  data.putString("issuer",details.issuer);
  data.putString("message",details.message);
  data.putString("area",details.area);
  data.putStringArrayList("municipalities",
   new ArrayList<>(details.municipalities));
  data.putString("safetyInstructions",details.safetyInstructions);
  data.putString("civilSender",details.civilSender);
  // Chuva forte.
  data.putString("rainState",details.rainState);
  data.putString("rainLevel",details.rainLevel);
  data.putString("stopText",details.stopText);
  data.putDouble("rainRateMmH",details.rainRateMmH);
  data.putDouble("rainAmountMm",details.rainAmountMm);
  data.putDouble("rainForecastRateMmH",details.rainForecastRateMmH);
  data.putInt("rainArrivalMinutes",details.rainArrivalMinutes);
  data.putInt("rainEndMinutes",details.rainEndMinutes);
  data.putInt("rainDurationMinutes",details.rainDurationMinutes);
  data.putString("rainTitle",details.rainTitle);
  data.putString("rainDurationText",details.rainDurationText);
  data.putLong("rainAtEpochMs",details.rainAtEpochMs);
  data.putLong("rainExpiresEpochMs",details.rainExpiresEpochMs);
  data.putBoolean("rainLiquid",details.rainLiquid);
  data.putBoolean("rainAlarm",details.rainAlarm);
  data.putBoolean("rainAlarmRainNow",details.rainAlarmRainNow);
  data.putBoolean("rainAlarmPartial",details.rainAlarmPartial);
  data.putDouble("rainAlarmDistanceKm",details.rainAlarmDistanceKm);
  data.putDouble("rainAlarmSpeedKmh",details.rainAlarmSpeedKmh);
  data.putDouble("rainAlarmPeakRateMmH",details.rainAlarmPeakRateMmH);
  data.putInt("rainAlarmIntensityScore",details.rainAlarmIntensityScore);
  data.putInt("rainAlarmAreaScore",details.rainAlarmAreaScore);
  data.putInt("rainAlarmEtaMinutes",details.rainAlarmEtaMinutes);
  data.putString("rainAlarmDirection",details.rainAlarmDirection);
  data.putString("rainAlarmMotionDirection",details.rainAlarmMotionDirection);
  data.putLong("rainAlarmFrameAtEpochMs",details.rainAlarmFrameAtEpochMs);
  data.putLong("civilExpiresEpochMs",details.civilExpiresEpochMs);
  // Cotacao no L: arrays paralelos String[] (contrato exato), so
  // cotacao real; ausencia = arrays vazios/epoch 0/fonte vazia.
  data.putStringArray("marketLabels",
   details.marketLabels.toArray(new String[0]));
  data.putStringArray("marketValues",
   details.marketValues.toArray(new String[0]));
  data.putStringArray("marketChanges",
   details.marketChanges.toArray(new String[0]));
  data.putStringArray("marketSeries",
   details.marketSeries.toArray(new String[0]));
  data.putLong("marketAsOf",details.marketAsOfEpochMs);
  data.putString("marketSource",details.marketSource);
  data.putString("marketContext",details.marketContext);
  // Boletim de temperatura: Summary real do modelo horario.
  data.putString("weatherTemperature",details.weatherTemperature);
  data.putString("weatherCondition",details.weatherCondition);
  data.putString("weatherHumidity",details.weatherHumidity);
  data.putString("weatherWind",details.weatherWind);
  data.putString("weatherTiming",details.weatherTiming);
  data.putString("weatherTemperatureValue",details.weatherTemperatureValue);
  data.putString("weatherFeelsValue",details.weatherFeelsValue);
  data.putString("weatherHumidityValue",details.weatherHumidityValue);
  data.putString("weatherWindValue",details.weatherWindValue);
  data.putString("weatherGustValue",details.weatherGustValue);
  data.putString("weatherWindDirection",details.weatherWindDirection);
  data.putString("weatherConditionKey",details.weatherConditionKey);
  data.putLong("weatherExpiresEpochMs",details.weatherExpiresEpochMs);
  data.putLong("weatherGeneratedAtEpochMs",details.weatherGeneratedAtEpochMs);
  data.putLong("weatherReferenceAtEpochMs",details.weatherReferenceAtEpochMs);
  data.putBoolean("weatherStormForecast",details.weatherStormForecast);
  data.putString("weatherBriefing",details.weatherBriefing);
  data.putString("weatherOutlook",details.weatherOutlook);
  data.putString("weatherTrend",details.weatherTrend);
  data.putString("rainBriefing",details.rainBriefing);
  data.putString("stormMode",details.stormMode);
  data.putString("stormTitle",details.stormTitle);
  data.putString("stormStateUf",details.stormStateUf);
  data.putString("stormStation",details.stormStation);
  data.putString("stormModels",details.stormModels);
  data.putString("stormSeverePotential",details.stormSeverePotential);
  data.putString("stormPlace",details.stormPlace);
  data.putString("stormMovement",details.stormMovement);
  data.putString("stormRadarSource",details.stormRadarSource);
  data.putDouble("stormPeakDbz",details.stormPeakDbz);
  data.putLong("stormPreviousAtEpochMs",details.stormPreviousAtEpochMs);
  data.putLong("stormStartEpochMs",details.stormStartEpochMs);
  data.putLong("stormEndEpochMs",details.stormEndEpochMs);
  data.putInt("stormCount",details.stormCount);
  data.putBoolean("stormLightning",details.stormLightning);
  data.putBoolean("stormHailSignal",details.stormHailSignal);
  data.putBoolean("stormRadarPresent",details.stormRadarPresent);
  // Fase 3 rodada 2: meta do frame real (ausencia = false/0/vazio/NaN).
  // A imagem so vai no EVENT_FRAME, e so com CAP_RADAR_FRAME.
  data.putBoolean("framePresent",details.framePresent);
  data.putLong("frameAtEpochMs",details.frameAtEpochMs);
  data.putString("frameSource",details.frameSource);
  data.putString("frameScopeName",details.frameScopeName);
  data.putDouble("frameScopeWest",details.frameScopeWest);
  data.putDouble("frameScopeSouth",details.frameScopeSouth);
  data.putDouble("frameScopeEast",details.frameScopeEast);
  data.putDouble("frameScopeNorth",details.frameScopeNorth);
  data.putString("frameCredit",details.frameCredit);
  data.putBoolean("framePartialCoverage",details.framePartialCoverage);
  data.putString("frameMotionText",details.frameMotionText);
  data.putLong("frameMotionNewerAtEpochMs",details.frameMotionNewerAtEpochMs);
  data.putLong("frameMotionOlderAtEpochMs",details.frameMotionOlderAtEpochMs);
  data.putBoolean("frameExpected",details.frameExpected);
  // Base satelite do composto (furo corrigido): host rotula
  // SATELITE + RADAR e valida a idade da base GOES.
  data.putBoolean("satelliteBase",details.satelliteBase);
  data.putLong("satelliteAt",details.satelliteAt);
  // Tudo em L: resumo diario + info generica + validade da
  // categoria para a lateral DETALHES.
  data.putString("summaryDay",details.summaryDay);
  data.putBoolean("summaryComplete",details.summaryComplete);
  data.putString("summaryAlertsJson",details.summaryAlertsJson);
  data.putString("summaryTotalsJson",details.summaryTotalsJson);
  data.putString("infoKind",details.infoKind);
  data.putString("infoTitle",details.infoTitle);
  data.putString("infoDetail",details.infoDetail);
  data.putString("forecastJson",details.forecastJson);
  data.putString("cgeJson",details.cgeJson);
  data.putLong("validUntilEpochMs",details.validUntilEpochMs);
  long sentUptime=SystemClock.uptimeMillis();
  if(!send(MosaicoProtocol.SHOW_EVENT,0,0,data)){
   entry.current=false;
   pending.remove(event.eventId);
   return false;
  }
  submitFrame(entry,details,attachment);
  entry.timeout=()->{
   if(entry.terminal||entry.fallbackSent)return;
   // Timeout e so de ACK_RECEIVED. Depois de RECEIVED, demora de
   // ACK_SHOWING com watching=1 nunca cai para overlay -- com
   // CAPABILITY_SERIAL_ALL_L o evento esta na fila FIFO do host
   // esperando a vez; sem o bit, idem (o host antigo exibe ao
   // receber). Som/narracao esperam o SHOWING. Se o heartbeat
   // declarar watching=0, failReceivedNotShowing derruba para o
   // fallback: aceito sem watching nao esta exibindo (1.0.269).
   if(MosaicoProtocol.ackTimedOut(sentUptime,SystemClock.uptimeMillis(),entry.received))
    fallback(entry,"ack_timeout");
  };
  main.postDelayed(entry.timeout,MosaicoProtocol.ACK_TIMEOUT_MS);
  return true;
 }
 /** HIDE_EVENT ao preemptar/substituir por apresentacao que nao redireciona. */
 void hide(String eventId){
  if(eventId==null||eventId.isEmpty())return;
  Pending entry=pending.get(eventId);
  if(entry!=null&&!entry.terminal){
   // O ACK_DONE hidden/replaced ainda pode chegar; o callback ja foi
   // encerrado pelo chamador, entao marcamos terminal para nao reabrir.
   entry.terminal=true;entry.current=false;
   if(entry.timeout!=null)main.removeCallbacks(entry.timeout);
   pending.remove(eventId);
  }
  Bundle data=new Bundle();
  data.putString("eventId",eventId);
  send(MosaicoProtocol.HIDE_EVENT,0,0,data);
 }

 /**
  * Agenda o EVENT_FRAME apos o SHOW_EVENT. Sem CAP_RADAR_FRAME o
  * snapshot e reciclado aqui e nada sai (Mosaico antigo nunca recebe).
  * Frame unico substitui jobs ainda nao enviados do mesmo evento
  * (sequencia velha nao atropela frame tardio novo) e a fila
  * global nunca passa de 6 jobs.
  */
 private void submitFrame(Pending entry,MosaicoEventDetails details,
                          MosaicoFrameCodec.Attachment attachment){
  if(attachment==null)return;
  if(!MosaicoProtocol.radarFrameAllowed(capabilities)
   ||details==null||!details.framePresent){
   attachment.close();
   return;
  }
  synchronized(frameLock){
   dropQueuedFor(entry);
   enqueueLocked(new FrameJob(entry,details,attachment));
  }
 }
 /** Remove (reciclando) jobs nao enviados do evento. frameLock. */
 private void dropQueuedFor(Pending entry){
  java.util.Iterator<FrameJob> it=queuedFrames.iterator();
  while(it.hasNext()){
   FrameJob job=it.next();
   if(job.entry==entry){job.attachment.close();it.remove();}
  }
 }
 /** Fila <=6: excedente descarta o job mais velho. frameLock. */
 private void enqueueLocked(FrameJob job){
  while(queuedFrames.size()>=MosaicoProtocol.MAX_SEQUENCE_FRAMES){
   FrameJob oldest=queuedFrames.pollFirst();
   if(oldest==null)break;
   oldest.attachment.close();
  }
  queuedFrames.addLast(job);
  if(!frameRunning){
   frameRunning=true;
   frameExecutor.execute(this::drainFrames);
  }
 }
 /**
  * EVENT_FRAME tardio da chuva: o frame real chegou pelo supplier
  * vivo depois do SHOW_EVENT. So sai se o evento ainda e o atual
  * (pendente, nao terminal, sem fallback) e o bit segue anunciado;
  * a meta e a do frame que chegou, saneada aqui. Retorno false =
  * posse do attachment continua do chamador (ele recicla); true =
  * posse daqui. Falha nunca toca ack/fallback/narracao.
  */
 boolean sendLateFrame(String eventId,MosaicoEventDetails meta,
                       MosaicoFrameCodec.Attachment attachment){
  if(eventId==null||meta==null||attachment==null)return false;
  Pending entry=pending.get(eventId);
  if(entry==null||entry.terminal||entry.fallbackSent||!entry.current
   ||!bound||!MosaicoProtocol.radarFrameAllowed(capabilities))
   return false;
  MosaicoEventDetails details=meta.sanitized();
  if(!details.framePresent)return false;
  // Frame unico tardio nao carrega meta de sequencia.
  details.frameIndex=-1;details.frameCount=0;details.sequenceId="";
  submitFrame(entry,details,attachment);
  return true;
 }
 /** Um frame da sequencia: meta saneada + snapshot ja tirado. */
 static final class SequenceFrame {
  final MosaicoEventDetails details;
  final MosaicoFrameCodec.Attachment attachment;
  SequenceFrame(MosaicoEventDetails details,
                MosaicoFrameCodec.Attachment attachment){
   this.details=details;this.attachment=attachment;
  }
 }
 /**
  * Sequencia tardia/opcional do mapa animado, depois da tarja.
  * Com CAP_MAP_SEQUENCE: EVENT_FRAME repetido na ordem dos
  * indices, aceitacao por (sequenceId,index), fila <=6. Sem o
  * bit: so o frame mais novo, como frame unico de hoje, sem
  * chaves de sequencia. Posse dos attachments e daqui quando
  * retorna true; false = chamador recicla tudo. Nunca bloqueia
  * ack/fallback/narracao; evento que deixou de ser o atual nao
  * recebe nada.
  */
 boolean sendSequence(String eventId,List<SequenceFrame> frames){
  if(eventId==null||frames==null||frames.isEmpty())return false;
  Pending entry=pending.get(eventId);
  if(entry==null||entry.terminal||entry.fallbackSent||!entry.current
   ||!bound||!MosaicoProtocol.radarFrameAllowed(capabilities))
   return false;
  List<SequenceFrame> sane=new ArrayList<>();
  String sequenceId=null;int frameCount=0;
  java.util.Set<Integer> seen=new java.util.HashSet<>();
  for(SequenceFrame frame:frames){
   if(frame==null||frame.details==null||frame.attachment==null)continue;
   MosaicoEventDetails details=frame.details.sanitized();
   if(!details.framePresent){frame.attachment.close();continue;}
   if(sequenceId==null&&MapSequencePlan.sequenceMetaValid(
       details.sequenceId,details.frameIndex,details.frameCount)){
    sequenceId=details.sequenceId;frameCount=details.frameCount;
   }
   if(!MosaicoProtocol.sequenceFrameAccepts(
       sane.isEmpty()?null:sequenceId,seen,details.sequenceId,
       details.frameIndex,details.frameCount)
     ||details.frameCount!=frameCount){
    frame.attachment.close();continue;
   }
   seen.add(details.frameIndex);
   sane.add(new SequenceFrame(details,frame.attachment));
  }
  if(sane.isEmpty())return true;
  sane.sort(java.util.Comparator.comparingInt(
   frame->frame.details.frameIndex));
  if(!MosaicoProtocol.mapSequenceAllowed(capabilities)
    ||sane.size()<2){
   // Host sem capability: frame unico mais novo, sem sequencia.
   SequenceFrame newest=sane.get(sane.size()-1);
   for(SequenceFrame frame:sane)
    if(frame!=newest)frame.attachment.close();
   newest.details.frameIndex=-1;newest.details.frameCount=0;
   newest.details.sequenceId="";
   submitFrame(entry,newest.details,newest.attachment);
   return true;
  }
  synchronized(frameLock){
   dropQueuedFor(entry);
   for(SequenceFrame frame:sane)
    enqueueLocked(new FrameJob(entry,frame.details,frame.attachment));
  }
  return true;
 }
 /** Fora da main: encode um por vez; evento que deixou de ser o atual
  *  nem codifica. O snapshot e reciclado apos o encode, sempre. */
 private void drainFrames(){
  for(;;){
   FrameJob job;
   synchronized(frameLock){
    job=queuedFrames.pollFirst();
    if(job==null){frameRunning=false;return;}
   }
   if(!job.entry.current){job.attachment.close();continue;}
   MosaicoFrameCodec.Encoded encoded=null;
   try{encoded=MosaicoFrameCodec.encode(job.attachment.bitmap());}
   catch(RuntimeException|OutOfMemoryError unavailable){encoded=null;}
   finally{job.attachment.close();}
   if(encoded==null)continue;
   MosaicoFrameCodec.Encoded ready=encoded;
   main.post(()->sendFrame(job,ready));
  }
 }
 /** Main: so envia se o evento ainda e o atual e o bit segue anunciado.
  *  Falha de envio do frame nao toca ack/fallback/narracao. */
 private void sendFrame(FrameJob job,MosaicoFrameCodec.Encoded encoded){
  Pending entry=job.entry;
  if(pending.get(entry.event.eventId)!=entry||entry.terminal||entry.fallbackSent
   ||!bound||!MosaicoProtocol.radarFrameAllowed(capabilities))return;
  if(job.details.frameCount>=2
    &&!MosaicoProtocol.mapSequenceAllowed(capabilities))return;
  send(MosaicoProtocol.EVENT_FRAME,0,0,
   frameBundle(entry.event.eventId,job.details,encoded));
 }

 /**
  * Bundle do EVENT_FRAME: eventId + a MESMA meta do SHOW_EVENT +
  * imagem. framePresent=true e obrigatorio: sem ele o receptor
  * trata a meta como ausencia e descarta o frame inteiro em
  * silencio -- era o inset preto com meta visivel (civil no L e
  * chuva no overlay, 2026-12-16): placeholder desenhava fonte/
  * horario, a imagem nunca entrava.
  */
 static Bundle frameBundle(String eventId,MosaicoEventDetails details,
                           MosaicoFrameCodec.Encoded encoded){
  Bundle data=new Bundle();
  data.putString("eventId",eventId);
  data.putBoolean("framePresent",true);
  data.putLong("frameAtEpochMs",details.frameAtEpochMs);
  data.putString("frameSource",details.frameSource);
  data.putString("frameScopeName",details.frameScopeName);
  data.putDouble("frameScopeWest",details.frameScopeWest);
  data.putDouble("frameScopeSouth",details.frameScopeSouth);
  data.putDouble("frameScopeEast",details.frameScopeEast);
  data.putDouble("frameScopeNorth",details.frameScopeNorth);
  data.putString("frameCredit",details.frameCredit);
  data.putBoolean("framePartialCoverage",details.framePartialCoverage);
  data.putString("frameMotionText",details.frameMotionText);
  data.putLong("frameMotionNewerAtEpochMs",details.frameMotionNewerAtEpochMs);
  data.putLong("frameMotionOlderAtEpochMs",details.frameMotionOlderAtEpochMs);
  data.putBoolean("satelliteBase",details.satelliteBase);
  data.putLong("satelliteAt",details.satelliteAt);
  // Sequencia (so com meta valida; frame unico nao leva as chaves).
  if(MapSequencePlan.sequenceMetaValid(details.sequenceId,
      details.frameIndex,details.frameCount)){
   data.putInt("frameIndex",details.frameIndex);
   data.putInt("frameCount",details.frameCount);
   data.putString("sequenceId",details.sequenceId);
  }
  data.putString("frameMime","image/jpeg");
  data.putInt("frameWidth",encoded.width);
  data.putInt("frameHeight",encoded.height);
  data.putByteArray("frameBytes",encoded.bytes);
  return data;
 }

 private void bind(){
  if(binding||bound||shutdown)return;
  nextBindUptime=SystemClock.uptimeMillis()+15000L;
  if(!verifyMosaicoPackage())return;
  Intent intent=new Intent(MosaicoProtocol.ACTION).setPackage(MosaicoProtocol.MOSAICO_PACKAGE);
  try{
   binding=context.bindService(intent,connection,Context.BIND_AUTO_CREATE);
   registered=binding;
  }catch(RuntimeException unavailable){
   binding=false;
   registered=false;
  }
 }
 private void connected(ComponentName name,IBinder service){
  binding=false;
  if(shutdown||service==null
   ||!MosaicoProtocol.MOSAICO_PACKAGE.equals(name.getPackageName())
   ||!verifyMosaicoPackage()){
   teardownBinding();
   return;
  }
  binder=service;
  remote=new Messenger(service);
  bound=true;
  helloAck=false;
  watching=false;
  capabilities=0;
  lastHeartbeatAckUptime=0;
  deathRecipient=()->main.post(()->disconnected("binder_died"));
  try{binder.linkToDeath(deathRecipient,0);}catch(RemoteException dead){
   disconnected("binder_died");
   return;
  }
  send(MosaicoProtocol.HELLO,MosaicoProtocol.VERSION,0,null);
  send(MosaicoProtocol.HEARTBEAT,0,0,null);
 }
 private void disconnected(String reason){
  boolean wasBound=bound||binding;
  teardownBinding();
  if(wasBound)failAllPending(reason);
  nextBindUptime=SystemClock.uptimeMillis()+5000L;
 }
 private void teardownBinding(){
  if(binder!=null&&deathRecipient!=null){
   try{binder.unlinkToDeath(deathRecipient,0);}catch(RuntimeException ignored){}
  }
  binder=null;
  deathRecipient=null;
  remote=null;
  bound=false;
  binding=false;
  helloAck=false;
  watching=false;
  capabilities=0;
  lastHeartbeatAckUptime=0;
  // Idempotente: so desregistra quem foi registrado. unbindService sem
  // bind (ou repetido) lanca no Android e, no Robolectric, dispara
  // onServiceDisconnected -> disconnected -> teardown de novo, em loop
  // pela fila do Handler ate estourar a heap (OOM da 1.0.215). Limpar a
  // flag antes do unbind tambem corta a reentrancia sincrona.
  boolean wasRegistered=registered;
  registered=false;
  if(wasRegistered){
   try{context.unbindService(connection);}catch(RuntimeException ignored){}
  }
 }
 private void failAllPending(String reason){
  if(pending.isEmpty())return;
  List<Pending> entries=new ArrayList<>(pending.values());
  pending.clear();
  for(Pending entry:entries){
   if(entry.timeout!=null)main.removeCallbacks(entry.timeout);
   entry.current=false;
   if(!entry.terminal&&!entry.fallbackSent){
    entry.terminal=true;
    entry.callback.onFallback(reason);
   }
  }
 }
 private boolean send(int what,int arg1,int arg2,Bundle data){
  Messenger target=remote;
  if(!bound||target==null)return false;
  Message message=Message.obtain(null,what,arg1,arg2);
  message.replyTo=replyTo;
  if(data!=null)message.setData(data);
  try{
   target.send(message);
   return true;
  }catch(RemoteException|RuntimeException dead){
   main.post(()->disconnected("send_failed"));
   return false;
  }
 }
 private boolean onMessage(Message message){
  switch(message.what){
   case MosaicoProtocol.HELLO_ACK:
    if(message.arg1!=MosaicoProtocol.VERSION){
     // Protocolo incompativel: nao redireciona nada, overlay assume.
     disconnected("protocol_version");
     return true;
    }
    helloAck=true;
    capabilities=message.arg2;
    return true;
   case MosaicoProtocol.HEARTBEAT_ACK:
    watching=message.arg1==1;
    lastHeartbeatAckUptime=SystemClock.uptimeMillis();
    // Host declarou que nao esta assistindo (outro app na frente):
    // evento aceito ainda sem SHOWING nao esta na tela nem vai
    // entrar -- fallback overlay agora, sem marcar exibido pelo
    // Mosaico e sem esperar o SHOWING que nao vem (1.0.269).
    if(!watching)failReceivedNotShowing("not_watching");
    return true;
   case MosaicoProtocol.ACK_RECEIVED:{
    Pending entry=entryFor(message);
    if(entry==null)return true;
    if(entry.fallbackSent){
     // Ack tardio depois do fallback: esconde no Mosaico para nao duplicar
     // a tarja que o overlay ja esta mostrando.
     hide(entry.event.eventId);
     return true;
    }
    entry.received=true;
    if(entry.timeout!=null)main.removeCallbacks(entry.timeout);
    // Corrida: o heartbeat ja declarou watching=0 antes do
    // RECEIVED chegar. Aceito fora da frente nao exibe: fallback.
    if(!watching&&MosaicoProtocol.watchingLostNeedsFallback(
        entry.received,entry.showing,entry.terminal,entry.fallbackSent))
     fallback(entry,"not_watching");
    return true;
   }
   case MosaicoProtocol.ACK_SHOWING:{
    Pending entry=entryFor(message);
    if(entry==null)return true;
    if(entry.fallbackSent){
     // SHOWING tardio depois do fallback: ignorado (onShowing nao
     // roda, exibido nao marca de novo, som/narracao nao repetem)
     // e o host esconde a copia dele -- anti-dupla-tarja.
     hide(entry.event.eventId);
     return true;
    }
    entry.received=true;
    if(entry.timeout!=null)main.removeCallbacks(entry.timeout);
    if(!entry.showing&&!entry.terminal){
     entry.showing=true;
     entry.callback.onShowing();
    }
    return true;
   }
   case MosaicoProtocol.ACK_DONE:{
    Pending entry=entryFor(message);
    if(entry==null)return true;
    Bundle data=message.getData();
    String reason=data==null?"":data.getString("reason","");
    if(entry.timeout!=null)main.removeCallbacks(entry.timeout);
    pending.remove(entry.event.eventId);
    if(entry.terminal||entry.fallbackSent){entry.current=false;return true;}
    entry.terminal=true;entry.current=false;
    if(MosaicoProtocol.doneNeedsFallback(reason))entry.callback.onFallback(reason);
    else entry.callback.onDone(reason==null||reason.isEmpty()?"finished":reason);
    return true;
   }
   default:
    return false;
  }
 }
 private Pending entryFor(Message message){
  Bundle data=message.getData();
  if(data==null)return null;
  String eventId=data.getString("eventId","");
  return eventId==null?null:pending.get(eventId);
 }
 /**
  * Watching perdido (heartbeat watching=0 ou TTL do canal) com
  * evento aceito e ainda sem ACK_SHOWING: cada um cai para o
  * fallback overlay do chamador, que respeita toggle/critico
  * como hoje. Quem ja esta exibindo no host nao e derrubado;
  * quem ainda nao foi aceito segue no timeout de 1500 ms do
  * ACK_RECEIVED. Uma vez so por evento: fallback() guarda
  * fallbackSent e o ACK_SHOWING tardio e ignorado.
  */
 private void failReceivedNotShowing(String reason){
  if(pending.isEmpty())return;
  for(Pending entry:new ArrayList<>(pending.values())){
   if(MosaicoProtocol.watchingLostNeedsFallback(entry.received,
       entry.showing,entry.terminal,entry.fallbackSent))
    fallback(entry,reason);
  }
 }
 private void fallback(Pending entry,String reason){
  if(entry.terminal||entry.fallbackSent)return;
  entry.fallbackSent=true;entry.current=false;
  // Mantem o pendente: um ACK_RECEIVED/SHOWING tardio dispara HIDE_EVENT
  // (anti-dupla) e o ACK_DONE limpa o registro. Sem ack nenhum, o registro
  // expira junto da duracao do evento para nao vazar.
  long keepMs=Math.max(MosaicoProtocol.ACK_TIMEOUT_MS,entry.event.durationMs)+5000L;
  main.postDelayed(()->pending.remove(entry.event.eventId,entry),keepMs);
  entry.callback.onFallback(reason);
 }
 /**
  * Pacote + fingerprint do Mosaico instalado: o certificado instalado tem
  * que conferir com MOSAICO_SIGNER_SHA256.
  */
 private boolean verifyMosaicoPackage(){
  try{
   PackageInfo info=context.getPackageManager().getPackageInfo(
    MosaicoProtocol.MOSAICO_PACKAGE,PackageManager.GET_SIGNING_CERTIFICATES);
   if(info==null||!MosaicoProtocol.MOSAICO_PACKAGE.equals(info.packageName))return false;
   if(MosaicoProtocol.normalizeFingerprint(MOSAICO_SIGNER_SHA256).isEmpty())return true;
   List<String> actual=new ArrayList<>();
   if(info.signingInfo!=null){
    Signature[] signatures=info.signingInfo.hasMultipleSigners()
     ?info.signingInfo.getApkContentsSigners()
     :info.signingInfo.getSigningCertificateHistory();
    if(signatures!=null)for(Signature signature:signatures){
     String digest=sha256Hex(signature.toByteArray());
     if(!digest.isEmpty())actual.add(digest);
    }
   }
   return MosaicoProtocol.fingerprintMatches(MOSAICO_SIGNER_SHA256,actual);
  }catch(PackageManager.NameNotFoundException|RuntimeException unavailable){
   return false;
  }
 }
 private static String sha256Hex(byte[] bytes){
  try{
   byte[] digest=MessageDigest.getInstance("SHA-256").digest(bytes);
   StringBuilder out=new StringBuilder(digest.length*2);
   for(byte value:digest)out.append(String.format(java.util.Locale.ROOT,"%02x",value&0xff));
   return out.toString();
  }catch(Exception unavailable){
   return "";
  }
 }
}
