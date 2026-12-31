package top.monitorglobal.tv;
import android.content.*;import android.graphics.PixelFormat;import android.os.*;import android.provider.Settings;import android.view.*;import android.widget.FrameLayout;
final class Banner {
 private static final int TRAVEL_DP=12;
 private static final long EXIT_MS=250;
 private final Context context;private final Handler main=new Handler(Looper.getMainLooper());private View current;
 // Fase 0 Argos no Mosaico: evento redirecionado desta instancia do Banner.
 // Sem view local (current==null), mas apresentando no Mosaico: presenting()
 // conta como tela ocupada e hide()/showView() preemptam com HIDE_EVENT.
 private static final java.util.concurrent.atomic.AtomicLong MOSAICO_SEQUENCE=new java.util.concurrent.atomic.AtomicLong();
 private String mosaicoEventId;
 // Fila serial unica (Helber, 2026-12-18): TODOS os produtores
 // (sismo/tsunami, regional, civil/cell, chuva, temperatura,
 // cotacao, storm, resumo, previsao, voz, satelite, demo) passam
 // por esta fila FIFO compartilhada entre as instancias de Banner.
 // Um de cada vez, tempo inteiro (slot+tail) da exibicao
 // confirmada, nada atropela, nenhum perdido: severo/extremo e
 // tsunami warning esperam a vez e o som toca quando entram.
 // Avanco so no fim confirmado (ACK_DONE finished/dismissed, fim
 // do overlay, supressao pelo toggle); watchdog so seguranca,
 // ancorado na exibicao confirmada. replaced/hidden reenfileira.
 private static final SerialPresentationQueue<GateItem> GATE=
  new SerialPresentationQueue<>();
 private static final class GateItem {
  final Banner owner;final String label,tag,coalesceKey;final long durationMs;
  final java.util.function.BooleanSupplier start;
  final Runnable finished;
  boolean started,completed,showingConfirmed;
  Runnable watchdog;
  GateItem(Banner owner,String label,String tag,long durationMs,
           java.util.function.BooleanSupplier start,Runnable finished){
   this(owner,label,tag,null,durationMs,start,finished);
  }
  GateItem(Banner owner,String label,String tag,String coalesceKey,long durationMs,
           java.util.function.BooleanSupplier start,Runnable finished){
   this.owner=owner;this.label=label;this.tag=tag;this.coalesceKey=coalesceKey;
   this.durationMs=Math.max(0,durationMs);this.start=start;
   this.finished=finished;
  }
 }
 private GateItem activeGateItem;
 private Runnable gateStartedListener;
 /** Produtor periodico acompanha a vez real do seu item na fila
  *  (current local so existe quando o item comeca, nao no enqueue). */
 void setGateStartedListener(Runnable listener){gateStartedListener=listener;}
 static boolean gateBusy(){return GATE.busy();}
 static boolean gateContainsExact(String exactKey){
  return GATE.containsExact(exactKey);
 }
 static String civilGateKey(String category,DefesaCivilSp.Notice notice){
  return civilExactKey(category,notice,false,false);
 }
 static int gatePendingCount(){return GATE.pendingCount();}
 /**
  * Enfileira a apresentacao. Retorno true = aceita (ativa,
  * pendente, coalescida ou duplicata exata ja na fila: nao se
  * perde). Exibido de verdade so o onDisplayed/finished confirma;
  * retorno nao marca shown. False so quando a vez era imediata e
  * nada conseguiu exibir (sem overlay/sem host nao critico).
  */
 private boolean enqueueGate(String exactKey,String coalesceKey,String tag,
                             long durationMs,
                             java.util.function.BooleanSupplier start){
  return enqueueGate(exactKey,coalesceKey,tag,durationMs,start,null);
 }
 private boolean enqueueGate(String exactKey,String coalesceKey,String tag,
                             long durationMs,
                             java.util.function.BooleanSupplier start,
                             Runnable finished){
  return enqueueGate(exactKey,coalesceKey,tag,durationMs,start,finished,false);
 }
 private boolean enqueueGate(String exactKey,String coalesceKey,String tag,
                             long durationMs,
                             java.util.function.BooleanSupplier start,
                             Runnable finished,boolean cinemaAllowed){
  // Cinema ligado: apresentacao nao permitida nem entra na fila.
  if(CinemaMode.enabled(context)&&!cinemaAllowed)return false;
  // Periodico ja apresentando: tick repetido nao enfileira o
  // mesmo card atras do ativo (repetiria apos o fim). O proximo
  // ciclo, apos o fim confirmado, decide de novo pela elegibilidade.
  if(coalesceKey!=null&&!coalesceKey.isEmpty()
   &&GATE.active()!=null
   &&coalesceKey.equals(GATE.active().value.coalesceKey))return true;
  GateItem item=new GateItem(this,exactKey,tag,coalesceKey,durationMs,start,finished);
  SerialPresentationQueue.Admission admission=
   GATE.enqueue(exactKey,coalesceKey,item);
  if(admission==SerialPresentationQueue.Admission.DUPLICATE_EXACT){
   // Duplicata exata ja esta na fila/ativa: nao se perde, e o
   // finished deste produtor roda para nao travar o estado dele.
   if(finished!=null)finished.run();
   return true;
  }
  boolean[] immediateResult={true};
  boolean[] wasImmediate={false};
  pumpGate(immediateResult,wasImmediate,item);
  return wasImmediate[0]?immediateResult[0]:true;
 }
 private void pumpGate(boolean[] immediateResult,boolean[] wasImmediate,
                       GateItem justEnqueued){
  // Tela desligada nao consome a fila: espera, nenhum perdido.
  android.os.PowerManager power=(android.os.PowerManager)
   context.getSystemService(Context.POWER_SERVICE);
  if(power!=null&&!power.isInteractive()&&GATE.active()==null
   &&GATE.pendingCount()>0){
   main.postDelayed(()->pumpGate(new boolean[]{true},
    new boolean[]{false},null),5000L);
   return;
  }
  SerialPresentationQueue.Item<GateItem> next;
  while((next=GATE.startNext())!=null){
   GateItem item=next.value;
   item.started=true;
   item.owner.activeGateItem=item;
   boolean shown;
   try{shown=item.start.getAsBoolean();}
   catch(RuntimeException error){shown=false;}
   if(justEnqueued!=null&&item==justEnqueued){
    wasImmediate[0]=true;immediateResult[0]=shown;
   }
   if(item.completed){
    // Encerrou sincrono (suprimido pelo toggle): proximo da fila.
    continue;
   }
   if(shown&&item.owner.gateStartedListener!=null)
    item.owner.gateStartedListener.run();
   if(!shown){
    // Nada exibiu na vez (sem host/overlay impossivel): encerra
    // este item sem marcar exibido e avanca; o produtor decide
    // retry/notificacao pelo retorno quando a vez era imediata.
    completeGate(item);
    continue;
   }
   return;
  }
 }
 private void completeGate(GateItem item){
  if(item==null||item.completed)return;
  item.completed=true;
  if(item.watchdog!=null)item.owner.main.removeCallbacks(item.watchdog);
  if(GATE.active()!=null&&GATE.active().value==item)GATE.completeActive();
  if(item.owner.activeGateItem==item)item.owner.activeGateItem=null;
  pumpGate(new boolean[]{true},new boolean[]{false},null);
 }
 private void requeueGate(GateItem item){
  if(item==null||item.completed)return;
  if(item.watchdog!=null)item.owner.main.removeCallbacks(item.watchdog);
  item.showingConfirmed=false;
  if(GATE.active()!=null&&GATE.active().value==item)
   GATE.requeueActiveFront();
  if(item.owner.activeGateItem==item)item.owner.activeGateItem=null;
  pumpGate(new boolean[]{true},new boolean[]{false},null);
 }
 /**
  * Exibicao confirmada (ACK_SHOWING ou overlay assumindo): ancora
  * o watchdog de seguranca no tempo inteiro a partir daqui. Sem
  * confirmacao nao ha watchdog cortando a espera na fila do host.
  */
 private void confirmGateShowing(GateItem item){
  if(item==null||item.completed||item.showingConfirmed)return;
  item.showingConfirmed=true;
  if(item.watchdog!=null)main.removeCallbacks(item.watchdog);
  item.watchdog=()->{
   // Seguranca: host/overlay travou alem do tempo inteiro+folga.
   if(item.finished!=null)item.finished.run();
   completeGate(item);
  };
  main.postDelayed(item.watchdog,item.durationMs+30000L);
 }
 /**
  * Placeholder da MESMA apresentacao (cotacao pendente -> resultado,
  * satelite consultando -> frame): encerra so o placeholder ativo
  * com esta tag. Nao e preempcao de outro aviso: itens de outros
  * produtores na fila mantem a ordem.
  */
 private void completeGatePlaceholder(String tag){
  if(GATE.active()==null)return;
  GateItem item=GATE.active().value;
  if(!tag.equals(item.tag))return;
  item.owner.hideMosaico();
  item.owner.forceHideLocal();
  completeGate(item);
 }
 private static String alertExactKey(Alert a,boolean demo,boolean replay){
  if(demo||replay||a==null)return null;
  return "alert:"+a.id+":"+a.version
   +(a.companion==null?"":":"+a.companion.id+":"+a.companion.version);
 }
 private static String civilExactKey(String category,
     DefesaCivilSp.Notice notice,boolean demo,boolean replay){
  if(demo||replay||notice==null)return null;
  // Celular: a identidade e o fingerprint do conteudo substantivo.
  // A releitura da acessibilidade traz UUID e tempo de chrome novos
  // ("8 minutos atras") para o MESMO aviso; id+sent deixava cada
  // releitura enfileirar de novo atras da exibicao em curso.
  if("civil_phone".equals(category))
   return "civil:civil_phone:fp:"
    +CellBroadcastText.fingerprint(notice.severity,notice.message);
  return "civil:"+category+":"+notice.id+":"+notice.sent;
 }
 private WeatherForecast.Summary lastWeatherSummary;private boolean mosaicoCinemaAllowed;private Runnable mosaicoCleanup;private android.animation.ValueAnimator wipe;private Runnable exitDeadline,onFinished;private TvEffectsController activeEffects;private boolean slotAnimated,mapOnly,cinemaAllowed;private long seismicTail;private String narration="";private java.util.List<String> narrationSummary=java.util.Collections.emptyList();private View awaiting;private ViewTreeObserver.OnPreDrawListener starter;private final Runnable dismiss=this::dismiss;
 Banner(Context c){context=c;}
 static int insetDp(Context c){return MapInset.insetDp(c);}
 private int dp(int n){return Math.round(n*context.getResources().getDisplayMetrics().density);}
 boolean show(Alert a,boolean demo,boolean replay){
  return show(a,demo,replay,null);
 }
 boolean show(Alert a,boolean demo,boolean replay,Runnable finished){
  long slot=BannerTimeline.durationMillis(a,Prefs.get(context).getInt("seconds",20));
  return enqueueGate(alertExactKey(a,demo,replay),null,null,
   MosaicoProtocol.seismicRedirectDurationMs(slot,SeismicInsetModel.tail(a)),
   ()->showNow(a,demo,replay,finished),finished,
   !demo&&!replay&&CinemaMode.allowsEarthquake(a));
 }
 private boolean showNow(Alert a,boolean demo,boolean replay,Runnable finished){
  long duration=BannerTimeline.durationMillis(a,Prefs.get(context).getInt("seconds",20));
  String phrase=TvNarration.seismic(a,demo,replay,false);
  java.util.List<String> summary=TvNarration.seismicSummary(context,a,demo,phrase);
  boolean cinemaAllowed=!demo&&!replay&&CinemaMode.allowsEarthquake(a);
  java.util.function.BooleanSupplier overlay=()->{
   // Real Brazil earthquakes (any magnitude) use the approved editorial strip.
   // Paired tsunami reports retain the existing multi-page seismic bulletin.
   View row=BrazilNationalBannerView.isBrazilAlert(context,a)&&!AlertPairing.isPair(a,a.companion)
    ?new BrazilNationalBannerView(context,a,demo,replay,TvBannerHost.config(context,a)):new NewsBannerView(context,a,demo,replay,TvBannerHost.config(context,a));
   return narrated(showSeismic(row,a,duration,cinemaAllowed),phrase,summary);
  };
  boolean brazil=MosaicoProtocol.isBrazil(a.countryCode,a.catalog);
  MosaicoProtocol.Mode mode=MosaicoProtocol.alertMode(a.kind,a.state,a.magnitude,brazil,false,
   a.companion==null?null:a.companion.kind,a.companion==null?null:a.companion.state);
  String category="tsunami".equals(a.kind)||a.companion!=null&&"tsunami".equals(a.companion.kind)
   ?"tsunami":mode==MosaicoProtocol.Mode.L?"breaking_news":brazil?"brazil_earthquake":"earthquake";
  String severity="tsunami".equals(a.kind)?a.state
   :a.companion!=null&&"tsunami".equals(a.companion.kind)?a.companion.state
   :Double.isFinite(a.magnitude)?"M"+a.magnitude:"";
  // Tempo inteiro tambem em L: slot da tarja + tail do overlay
  // (M6 +25s, M7 +35s, M8 +45s, Brasil/demais +15s; pareado e
  // tsunami tail 0 pelo SeismicInsetModel). expires e validade
  // separada com folga: latencia nao come tempo de tela.
  long redirectDuration=MosaicoProtocol.seismicRedirectDurationMs(
   duration,SeismicInsetModel.tail(a));
  MosaicoProtocol.Event event=new MosaicoProtocol.Event(eventId(category,a.id),
   (demo?"TESTE · ":replay?"REPLAY · ":"")+a.title,
   (a.revision==null||a.revision.isEmpty()?"":a.revision+" · ")+a.detail,
   severity,category,mode,redirectDuration,
   MosaicoProtocol.seismicRedirectExpiresAtEpochMs(
    System.currentTimeMillis(),redirectDuration),
   MosaicoEventDetails.seismic(a,demo,replay),
   MosaicoProtocol.alertCritical(a.kind,a.state,a.magnitude,
    a.companion==null?null:a.companion.kind,a.companion==null?null:a.companion.state));
  return redirect(event,mode,phrase,summary,finished,null,cinemaAllowed,overlay,TvSoundPattern.alert(a,replay));
 }
 /** Regionally monitored M5.0–5.9 uses the genuine seismic bulletin and epicenter
  * map, preserving the original 15s regional slot and seismic 700ms wipe. */
 boolean showRegional(Alert alert,boolean demo,boolean replay){
  return showRegional(alert,demo,replay,null);
 }
 boolean showRegional(Alert alert,boolean demo,boolean replay,Runnable finished){
  return enqueueGate(alertExactKey(alert,demo,replay),null,null,
   MosaicoProtocol.seismicRedirectDurationMs(
    CompactNotice.DURATION_MS,SeismicInsetModel.tail(alert)),
   ()->showRegionalNow(alert,demo,replay,finished),finished);
 }
 private boolean showRegionalNow(Alert alert,boolean demo,boolean replay,Runnable finished){
  String phrase=TvNarration.seismic(alert,demo,replay,true);
  java.util.List<String> summary=TvNarration.seismicSummary(context,alert,demo,phrase);
  java.util.function.BooleanSupplier overlay=()->
   narrated(showSeismic(new NewsBannerView(context,alert,demo,replay,true,TvBannerHost.config(context,alert)),alert,CompactNotice.DURATION_MS,false),phrase,summary);
  MosaicoProtocol.Mode mode=MosaicoProtocol.alertMode(alert.kind,alert.state,alert.magnitude,
   MosaicoProtocol.isBrazil(alert.countryCode,alert.catalog),true,
   alert.companion==null?null:alert.companion.kind,alert.companion==null?null:alert.companion.state);
  // Regional idem: 15s do slot + tail inteiro, tambem em L/overlay
  // redirecionado; expires com folga separada do slot.
  long redirectDuration=MosaicoProtocol.seismicRedirectDurationMs(
   CompactNotice.DURATION_MS,SeismicInsetModel.tail(alert));
  MosaicoProtocol.Event event=new MosaicoProtocol.Event(eventId("regional_earthquake",alert.id),
   (demo?"TESTE · ":replay?"REPLAY · ":"")+alert.title,alert.detail,
   Double.isFinite(alert.magnitude)?"M"+alert.magnitude:"","regional_earthquake",mode,
   redirectDuration,
   MosaicoProtocol.seismicRedirectExpiresAtEpochMs(
    System.currentTimeMillis(),redirectDuration),
   MosaicoEventDetails.seismic(alert,demo,replay),
   MosaicoProtocol.alertCritical(alert.kind,alert.state,alert.magnitude,null,null));
  return redirect(event,mode,phrase,summary,finished,null,false,overlay,replay?null:TvSoundPattern.REGIONAL);
 }
 boolean showSummary(java.util.List<Alert> alerts,String day,boolean replay,boolean complete){return showSummary(alerts,day,replay,complete,null);}
 boolean showSummary(java.util.List<Alert> alerts,String day,boolean replay,boolean complete,Runnable finished){return showSummary(alerts,day,replay,complete,null,finished);}
 boolean showSummary(java.util.List<Alert> alerts,String day,boolean replay,boolean complete,DailySeismicTotals totals,Runnable finished){
  String exact="summary:"+day+":"+(replay?"replay":"auto")+":"
   +(complete?"complete":"partial")+":"+alerts.size()
   +(alerts.isEmpty()?"":":"+alerts.get(0).id);
  long duration=BannerTimeline.summaryTotalDuration(alerts.size(),
   android.animation.ValueAnimator.areAnimatorsEnabled());
  return enqueueGate(exact,null,null,Math.max(duration,1000),
   ()->showSummaryNow(alerts,day,replay,complete,totals,finished,duration),finished);
 }
 private boolean showSummaryNow(java.util.List<Alert> alerts,String day,boolean replay,boolean complete,DailySeismicTotals totals,Runnable finished,long duration){
  String phrase=TvNarration.category("Resumo diário.",false,replay);
  java.util.List<String> summary=TvNarration.dailySummary(alerts,totals,phrase);
  java.util.function.BooleanSupplier overlay=()->
   narrated(showView(new NewsBannerView(context,alerts,day,replay,complete,totals,TvBannerHost.config(context)),0,alerts.size(),finished),phrase,summary);
  // Resumo tambem em L com a tarja pronta inteira: a lista de
  // sismos vai em JSON do AlertCodec (formato do SummaryRecord) e
  // os totais em JSON do DailySeismicTotals, para o host montar a
  // NewsBannerView de resumo do core. Sem host/ack, overlay atual.
  MosaicoEventDetails details=new MosaicoEventDetails();
  details.replay=replay;
  details.summaryDay=day;details.summaryComplete=complete;
  details.source="USGS · EMSC · GEOFON";details.issuer=details.source;
  try{
   org.json.JSONArray items=new org.json.JSONArray();
   for(Alert a:alerts)items.put(AlertCodec.write(a.copy()));
   details.summaryAlertsJson=items.toString();
   if(totals!=null)details.summaryTotalsJson=totals.json().toString();
  }catch(org.json.JSONException ignored){details.summaryAlertsJson="";}
  String title=(replay?"REPLAY · ":"")+"Resumo · "+BrDates.day(day);
  MosaicoProtocol.Event event=new MosaicoProtocol.Event(
   eventId("summary",day),title,
   alerts.size()+" sismos · maiores magnitudes do dia",
   "","summary",MosaicoProtocol.summaryMode(),duration,
   System.currentTimeMillis()+duration,details);
  return redirect(event,MosaicoProtocol.summaryMode(),phrase,summary,
   finished,null,false,overlay,
   replay?null:TvSoundPattern.SUMMARY);
 }
 boolean showWeather(RainForecast.Summary rain,WeatherForecast.Summary weather,boolean demo,long duration,Runnable finished){
  return showWeather(rain,weather,demo,duration,finished,null,null);
 }
 /**
  * Temperatura no L (Helber, 2026-12-16): o boletim horario pede
  * squeeze/L como a chuva, com o frame radar/satelite do supplier
  * vivo contido na lateral (EVENT_FRAME, meta honesta, frame tardio
  * igual ao da chuva) e nenhum efeito de tela toda. Sem Mosaico/ack,
  * fallback e o overlay atual; tarjas desligadas pelo celular, so o
  * Mosaico exibe (redirect decide, nao suppressed()).
  */
 boolean showWeather(RainForecast.Summary rain,WeatherForecast.Summary weather,boolean demo,long duration,Runnable finished,
                  java.util.function.Supplier<WeatherSatelliteClient.Frame> frameSupplier,
                  java.util.function.BooleanSupplier frameLoading){
  return showWeather(rain,weather,demo,duration,finished,frameSupplier,frameLoading,null);
 }
 boolean showWeather(RainForecast.Summary rain,WeatherForecast.Summary weather,boolean demo,long duration,Runnable finished,
                  java.util.function.Supplier<WeatherSatelliteClient.Frame> frameSupplier,
                  java.util.function.BooleanSupplier frameLoading,Runnable onDisplayed){
  // Periodico: coalesce 1 pendente com dado refrescado.
  return enqueueGate(null,demo?null:"weather",null,duration,
   ()->showWeatherNow(rain,weather,demo,duration,finished,frameSupplier,frameLoading,onDisplayed),finished);
 }
 private boolean showWeatherNow(RainForecast.Summary rain,WeatherForecast.Summary weather,boolean demo,long duration,Runnable finished,
                  java.util.function.Supplier<WeatherSatelliteClient.Frame> frameSupplier,
                  java.util.function.BooleanSupplier frameLoading,Runnable onDisplayed){
  String phrase=TvNarration.category("Temperatura.",demo,false);
  java.util.List<String> summary=TvNarration.weatherSummary(weather,demo,phrase);
  java.util.function.BooleanSupplier overlay=()->{
   TvBroadcastInfoView view=TvBroadcastInfoView.weather(context,rain,weather,demo,TvBannerHost.config(context));
   if(frameSupplier!=null)view.satelliteSource(
    ()->ArgosMapFrames.from(frameSupplier.get()),
    frameLoading==null?()->false:frameLoading);
   return narrated(showView(view,duration,0,finished),phrase,summary);
  };
  MosaicoProtocol.Mode mode=MosaicoProtocol.weatherMode(weather!=null||rain!=null);
  MosaicoEventDetails details=MosaicoEventDetails.weather(rain,weather,demo);
  // Tarja pronta INTEIRA no host: briefing IA, outlook e
  // tendencia sao conteudo do ticker original e vivem no cache/
  // boletim anterior do Argos; vao no evento, sem enxugar.
  // Mesmo sem boletim horario (so chuva no cartao) o ticker
  // normal le briefing/outlook do cache: atravessam igual.
  details.weatherBriefing=demo?""
   :WeatherBriefingClient.text(context,"hourly",weather,rain);
  details.weatherOutlook=WeatherBriefingClient.outlookText(context,rain);
  if(weather!=null){
   details.weatherTrend=WeatherTicker.trend(lastWeatherSummary,weather);
   lastWeatherSummary=weather;
  }
  boolean supplierLive=!demo&&frameSupplier!=null
   &&mode!=MosaicoProtocol.Mode.NONE;
  WeatherSatelliteClient.Frame initial=supplierLive?frameSupplier.get():null;
  if(initial!=null&&!initial.validAt(System.currentTimeMillis()))initial=null;
  // Mesma reserva honesta da chuva: so com frame na mao ou busca em
  // andamento; sem imagem nenhuma, sem inset (nunca caixa preta).
  details.frameExpected=supplierLive&&(initial!=null
   ||frameLoading!=null&&frameLoading.getAsBoolean());
  MosaicoFrameCodec.Attachment attachment=initial==null?null
   :attachFrame(details,initial);
  if(attachment==null)details.framePresent=false;
  long expires=weather!=null?weather.expiresAt
   :rain!=null?rain.expiresAt:System.currentTimeMillis()+duration;
  MosaicoProtocol.Event event=new MosaicoProtocol.Event(
   eventId("weather",weather==null?"":weather.referenceAt+"-"+weather.temperatureValue),
   (demo?"TESTE · ":"")+"Temperatura",
   weather==null?"":weather.temperature+" · "+weather.condition,
   "","weather",mode,duration,expires,details);
  boolean shown=redirect(event,mode,phrase,summary,finished,null,false,overlay,
   attachment,TvSoundPattern.WEATHER,onDisplayed,
   supplierLive?mapSequenceSeed(initial):null);
  if(shown&&supplierLive&&event.eventId.equals(mosaicoEventId)){
   startRainFramePoll(event.eventId,frameSupplier,duration,
    attachment!=null&&initial!=null?initial.at:0,
    attachment!=null&&initial!=null?initial.source.name():"");
  }
  return shown;
 }
 boolean showRain(RainForecast.Summary rain,WeatherForecast.Summary weather,boolean demo,long duration,Runnable finished){
  return showRain(rain,weather,demo,duration,finished,null,null);
 }
 /**
  * Chuva com o supplier vivo do frame (radar/satelite do
  * WeatherSatelliteSequence). Overlay: o supplier alimenta o inset da
  * tarja pronta, como hoje. Mosaico: frame real ja disponivel vai
  * como civil/storm (meta no SHOW_EVENT + JPEG no EVENT_FRAME); frame
  * ainda a caminho marca frameExpected (reserva honesta, sem meta
  * inventada) e o poll abaixo entrega o EVENT_FRAME tardio com a
  * meta do frame que chegou, so dado real e valido. Demo nunca
  * recebe frame nem frameExpected: ficticio nao ganha radar real.
  */
 boolean showRain(RainForecast.Summary rain,WeatherForecast.Summary weather,boolean demo,long duration,Runnable finished,
                  java.util.function.Supplier<WeatherSatelliteClient.Frame> frameSupplier,
                  java.util.function.BooleanSupplier frameLoading){
  return enqueueGate(null,demo?null:"rain",null,duration,
   ()->showRainNow(rain,weather,demo,duration,finished,frameSupplier,frameLoading,false),finished);
 }
 /** Alarme de chuva da Liberdade (eco de radar): entra na mesma
  *  fila serial, coalesce proprio (um pendente refrescado, nunca
  *  atropela nem repete atras do ativo), tarja oficial de chuva
  *  inteira com os fatos do eco, L com mapa lateral e Camila
  *  narrando distancia/intensidade/chegada. Categoria no fio
  *  segue "rain" com campos rainAlarm*: host antigo desenha a
  *  tarja de chuva dos campos rain*, host novo le o alarme. */
 boolean showRainAlarm(RainForecast.Summary rain,WeatherForecast.Summary weather,long duration,Runnable finished,
                  java.util.function.Supplier<WeatherSatelliteClient.Frame> frameSupplier,
                  java.util.function.BooleanSupplier frameLoading){
  return enqueueGate(null,"rain-alarm",null,duration,
   ()->showRainNow(rain,weather,false,duration,finished,frameSupplier,frameLoading,true),finished);
 }
 private boolean showRainNow(RainForecast.Summary rain,WeatherForecast.Summary weather,boolean demo,long duration,Runnable finished,
                  java.util.function.Supplier<WeatherSatelliteClient.Frame> frameSupplier,
                  java.util.function.BooleanSupplier frameLoading,boolean alarm){
  String phrase=TvNarration.category("Chuva.",demo,false);
  java.util.List<String> summary=alarm?TvNarration.rainAlarmSummary(rain,phrase)
   :TvNarration.rainSummary(rain,demo,phrase);
  java.util.function.BooleanSupplier overlay=()->{
   // Rota chuva (fallback overlay): chuva ambiente atras do
   // conteudo da tarja. No redirect, o host liga a mesma flag
   // do core ao consumir a tarja oficial do evento de chuva.
   TvBroadcastInfoView view=TvBroadcastInfoView.rain(context,rain,weather,demo,
    TvBannerHost.config(context).toBuilder().rainAmbient(true).build());
   if(frameSupplier!=null)view.satelliteSource(
    ()->ArgosMapFrames.from(frameSupplier.get()),
    frameLoading==null?()->false:frameLoading);
   return narrated(showView(view,duration,0,finished),phrase,summary);
  };
  // Chuva exibida pede squeeze/L (Helber, 2026-12-16), nao so a
  // forte; a animacao fica contida na lateral com o frame, sem
  // efeito de tela toda. Fallback sem ack: overlay atual.
  MosaicoProtocol.Mode mode=rain==null?MosaicoProtocol.Mode.NONE
   :MosaicoProtocol.rainMode(rain.level,rain.rate);
  MosaicoEventDetails details=MosaicoEventDetails.weather(rain,weather,demo);
  // O ticker da chuva e o da tarja de chuva; o do boletim so vale
  // no evento de temperatura. Temperatura/sensacao vao nos
  // weather* do mesmo cartao e a analise IA da chuva (cache
  // "rain", que o host nao tem) vai no rainBriefing: a tarja
  // da chuva no L sai inteira, igual a normal.
  details.ticker=MosaicoEventDetails.rain(rain,demo).ticker;
  details.rainBriefing=demo||alarm?""
   :WeatherBriefingClient.text(context,"rain",weather,rain);
  boolean supplierLive=!demo&&frameSupplier!=null
   &&mode!=MosaicoProtocol.Mode.NONE;
  WeatherSatelliteClient.Frame initial=supplierLive?frameSupplier.get():null;
  if(initial!=null&&!initial.validAt(System.currentTimeMillis()))initial=null;
  // Reserva do inset so com frame na mao ou busca em andamento:
  // supplier parado/falho sem frame nao abre caixa preta de
  // "Dados indisponiveis" -- sem imagem, sem inset. O poll tardio
  // continua: frame que chegar com reserva entra; sem reserva o
  // host recusa e a tarja segue limpa.
  boolean expectFrame=supplierLive&&(initial!=null
   ||frameLoading!=null&&frameLoading.getAsBoolean());
  details.frameExpected=expectFrame;
  MosaicoFrameCodec.Attachment attachment=initial==null?null
   :attachFrame(details,initial);
  if(attachment==null){
   // Snapshot/meta falhou: sem meta no SHOW_EVENT (frameExpected
   // continua, o poll tenta o frame tardio); nunca meta sem imagem.
   details.framePresent=false;
  }
  MosaicoProtocol.Event event=new MosaicoProtocol.Event(
   eventId(alarm?"rain-alarm":"rain",rain==null?"":rain.key()+"-"+rain.at),
   (demo?"TESTE · ":"")+(rain==null?"Chuva":rain.title),
   rain==null?"":alarm?new RainBannerContent(rain).accessible
    :rain.rateText+" · "+rain.amountText+" · "+rain.stopText,
   rain==null?"":rain.level,"rain",mode,duration,
   rain==null?System.currentTimeMillis()+duration:rain.expiresAt,
   details);
  boolean shown=redirect(event,mode,phrase,summary,finished,null,false,overlay,
   attachment,TvSoundPattern.RAIN,null,
   supplierLive?mapSequenceSeed(initial):null);
  if(shown&&supplierLive&&event.eventId.equals(mosaicoEventId)){
   startRainFramePoll(event.eventId,frameSupplier,duration,
    attachment!=null&&initial!=null?initial.at:0,
    attachment!=null&&initial!=null?initial.source.name():"");
  }
  return shown;
 }
 // Poll do supplier vivo da chuva redirecionada: espelha a leitura do
 // inset no overlay (supplier polled no desenho). Um frame por vez,
 // so frame real/valido/novo (lateFrameAccepts), ate o fim da
 // duracao ou o evento deixar de ser o atual. Falha aqui nunca toca
 // ack/fallback/narracao; sem frame, fica a reserva do core.
 private Runnable rainFramePoll;
 private void startRainFramePoll(String eventId,
    java.util.function.Supplier<WeatherSatelliteClient.Frame> supplier,
    long durationMs,long lastAt,String lastSource){
  stopRainFramePoll();
  long deadline=android.os.SystemClock.uptimeMillis()+Math.max(0,durationMs)+900000L;
  long[] sentAt={lastAt};String[] sentSource={lastSource};
  rainFramePoll=new Runnable(){
   @Override public void run(){
    if(!eventId.equals(mosaicoEventId)
     ||android.os.SystemClock.uptimeMillis()>=deadline){
     rainFramePoll=null;return;
    }
    WeatherSatelliteClient.Frame frame=supplier.get();
    if(frame!=null&&frame.validAt(System.currentTimeMillis())
     &&MosaicoProtocol.lateFrameAccepts(sentAt[0],sentSource[0],
        frame.at,frame.source.name())){
     MosaicoEventDetails meta=new MosaicoEventDetails();
     MosaicoFrameCodec.Attachment attachment=attachFrame(meta,frame);
     if(attachment!=null){
      if(MosaicoSinkClient.get(context).sendLateFrame(
          eventId,meta,attachment)){
       sentAt[0]=frame.at;sentSource[0]=frame.source.name();
       startMapSequence(eventId,frame);
      }else attachment.close();
     }
    }
    if(rainFramePoll==this)main.postDelayed(this,500);
   }
  };
  main.postDelayed(rainFramePoll,500);
 }
 private void stopRainFramePoll(){
  if(rainFramePoll!=null){main.removeCallbacks(rainFramePoll);rainFramePoll=null;}
 }
 // Mapa animado (item 3): sequencia tardia/opcional depois da
 // tarja ja redirecionada. Producao fora da main, uma vez por
 // evento; critico nunca passa por aqui esperando frame e falha
 // nenhuma toca ack/fallback/narracao -- sem sequencia, fica o
 // frame unico de hoje. Eco composto via RainViewer past na
 // regiao validada; fora dela, satelite puro rotulado (e com eco
 // no frame inicial sem fonte de eco, nenhuma sequencia: nunca
 // animar so a base). Raios GLM entram como fase final.
 private String mapSequenceEventId;
 /**
  * Seed da sequencia capturada do frame REAL da rota, antes de
  * qualquer cleanup fechar o frame: so scope/echoExpected, nenhum
  * bitmap. Demo/replay/phone nao tem frame e nao ganham seed --
  * ficticio nao ganha sequencia. Toda rota com inset real passa a
  * seed ao redirect, que dispara apos exibicao confirmada.
  */
 static MapSequencePlan.Seed mapSequenceSeed(
     WeatherSatelliteClient.Frame frame){
  return frame==null?null
   :MapSequencePlan.Seed.of(frame.scope,frame.isRadar());
 }
 private TvBroadcastInfoView currentOverlayView(){
  View row=current instanceof BannerRevealLayout
   ?((BannerRevealLayout)current).getChildAt(0):current;
  return row instanceof TvBroadcastInfoView
   ?(TvBroadcastInfoView)row:null;
 }
 private static final java.util.concurrent.ExecutorService MAP_SEQUENCE_EXECUTOR=
  java.util.concurrent.Executors.newSingleThreadExecutor(runnable->{
   Thread thread=new Thread(runnable,"argos-map-sequence");
   thread.setDaemon(true);return thread;
  });
 private void startMapSequence(String eventId,
     WeatherSatelliteClient.Frame initial){
  startMapSequence(eventId,mapSequenceSeed(initial),null);
 }
 // overlayView!=null: exibicao confirmada foi o overlay local e a
 // sequencia entra nele (TvBroadcastInfoView.setMapSequence, posse
 // dos bitmaps transferida ao core). Null: redirect confirmado no
 // Mosaico, sequencia vai pelo EVENT_FRAME. Uma vez por evento;
 // falha opcional libera nova tentativa (poll da chuva).
 private void startMapSequence(String eventId,
     MapSequencePlan.Seed seed,TvBroadcastInfoView overlayView){
  if(!MapSequencePlan.seedStarts(eventId,seed,mapSequenceEventId))
   return;
  mapSequenceEventId=eventId;
  InfraredPlan.Scope scope=seed.scope;
  boolean echoExpected=seed.echoExpected;
  java.util.List<StormLocation> pins=
   scope==WeatherSatelliteSequence.RADAR_REGION
    ?WeatherSatelliteSequence.regionPins()
    :scope==WeatherSatelliteSequence.HOURLY_SCOPE
     ?WeatherSatelliteSequence.hourlyPins()
     :java.util.Collections.emptyList();
  MAP_SEQUENCE_EXECUTOR.execute(()->{
   WeatherSatelliteClient client=new WeatherSatelliteClient(context);
   RainViewerTvRadar rainViewer=new RainViewerTvRadar(context);
   NationalStormClient storm=new NationalStormClient(context);
   java.util.List<WeatherSatelliteClient.Frame> frames=
    java.util.Collections.emptyList();
   boolean sent=false;
   try{
    long now=System.currentTimeMillis();
    frames=client.latestSequence(scope,MapSequencePlan.MAX_FRAMES,
     now,25000,pins,
     scope==WeatherSatelliteSequence.RADAR_REGION
      ?rainViewer.echoSource():null,
     echoExpected,storm.lightningWindows(now));
    if(frames.size()<2)return;
    if(overlayView!=null){
     // Overlay: so entrega se a MESMA view continua na tela; a
     // posse dos bitmaps passa ao core (nao fechar os frames).
     java.util.List<ArgosMapFrame> delivered=new java.util.ArrayList<>();
     for(WeatherSatelliteClient.Frame frame:frames)
      delivered.add(ArgosMapFrames.from(frame));
     boolean[] accepted={false};
     java.util.concurrent.CountDownLatch latch=
      new java.util.concurrent.CountDownLatch(1);
     main.post(()->{
      try{
       accepted[0]=currentOverlayView()==overlayView
        &&overlayView.mapSpace>0
        &&overlayView.setMapSequence(delivered);
      }finally{latch.countDown();}
     });
     // Sem timeout: fechar os frames com a entrega ainda pendente
     // reciclaria bitmap que o core acabou de assumir. Quem espera
     // e so o executor opcional da sequencia, nunca a main/critico.
     latch.await();
     sent=accepted[0];
     if(sent)frames=java.util.Collections.emptyList();
     return;
    }
    if(!eventId.equals(mosaicoEventId))return;
    String sequenceId=MapSequencePlan.sequenceId(eventId,
     frames.get(frames.size()-1).at);
    java.util.List<MosaicoSinkClient.SequenceFrame> sequence=
     new java.util.ArrayList<>();
    for(int i=0;i<frames.size();i++){
     MosaicoEventDetails meta=new MosaicoEventDetails();
     MosaicoFrameCodec.Attachment attachment=
      attachFrame(meta,frames.get(i));
     if(attachment==null)continue;
     meta.sequenceId=sequenceId;
     sequence.add(new MosaicoSinkClient.SequenceFrame(meta,attachment));
    }
    // Indices/contagem finais so dos frames que de fato saem.
    for(int i=0;i<sequence.size();i++){
     sequence.get(i).details.frameIndex=i;
     sequence.get(i).details.frameCount=sequence.size();
    }
    sent=sequence.size()>=2
     &&MosaicoSinkClient.get(context).sendSequence(eventId,sequence);
    if(!sent){
     for(MosaicoSinkClient.SequenceFrame frame:sequence)
      frame.attachment.close();
    }
   }catch(Exception|OutOfMemoryError unavailable){
    // Opcional: frame unico continua valendo.
   }finally{
    // Falha opcional nao bloqueia nova tentativa do mesmo evento.
    if(!sent&&eventId.equals(mapSequenceEventId))
     mapSequenceEventId=null;
    for(WeatherSatelliteClient.Frame frame:frames)frame.close();
    client.close();rainViewer.close();storm.close();
   }
  });
 }
 boolean showBrent(BrentQuote quote,DollarQuote dollar,boolean demo,long duration,Runnable finished){
  completeGatePlaceholder("marketPending");
  return enqueueGate(null,demo?null:"market",null,duration,
   ()->showBrentNow(quote,dollar,demo,duration,finished),finished);
 }
 private boolean showBrentNow(BrentQuote quote,DollarQuote dollar,boolean demo,long duration,Runnable finished){
  String phrase=TvNarration.category("Cotações.",demo,false);
  return showMarketRedirect(quote,dollar,demo,duration,finished,phrase,
   ()->narrated(showView(TvBroadcastInfoView.market(context,quote,dollar,demo,TvBannerHost.config(context)),duration,0,finished),phrase,TvNarration.marketSummary(quote,dollar,demo,phrase)));
 }
 boolean showMarket(BrentQuote quote,DollarQuote dollar,MarketState bs,MarketState ds,boolean demo,long duration,Runnable finished){
  completeGatePlaceholder("marketPending");
  return enqueueGate(null,demo?null:"market",null,duration,
   ()->showMarketNow(quote,dollar,bs,ds,demo,duration,finished),finished);
 }
 private boolean showMarketNow(BrentQuote quote,DollarQuote dollar,MarketState bs,MarketState ds,boolean demo,long duration,Runnable finished){
  String phrase=quote!=null||dollar!=null?TvNarration.category("Cotações.",demo,false):"";
  long now=System.currentTimeMillis();
  BrentQuote spokenBrent=demo||bs==null||!bs.closed()?quote:null;
  DollarQuote spokenDollar=demo||ds==null||!ds.closed()?dollar:null;
  return showMarketRedirect(quote,dollar,demo,duration,finished,phrase,
   ()->narrated(showView(TvBroadcastInfoView.market(context,quote,dollar,bs,ds,demo,TvBannerHost.config(context)),duration,0,finished),phrase,TvNarration.marketSummary(spokenBrent,spokenDollar,demo,phrase)));
 }
 /**
  * Cotacao no L estilo CNN Money (Helber, 2026-12-16): pede
  * squeeze/L; a tarja inferior do redirect e so "COTAÇÕES"
  * (titulo/detalhe/ticker sem valores, variante minima do core) e
  * o painel dolar/Brent com valor/variacao/mini grafico de serie
  * real vai nos campos market* para a lateral. Sem Mosaico/ack,
  * fallback e a tarja de mercado atual inteira (com valores);
  * tarjas desligadas pelo celular, so o Mosaico exibe. Som pela
  * regra atual, dentro do redirect (sem tocar duas vezes).
  */
 private boolean showMarketRedirect(BrentQuote quote,DollarQuote dollar,boolean demo,
                                    long duration,Runnable finished,String phrase,
                                    java.util.function.BooleanSupplier overlay){
  MosaicoEventDetails details=MosaicoEventDetails.market(quote,dollar,demo);
  MosaicoProtocol.Event event=new MosaicoProtocol.Event(
   eventId("market",details.marketAsOfEpochMs+""),
   (demo?"TESTE · ":"")+"COTAÇÕES","",
   "","market",MosaicoProtocol.marketMode(),duration,
   System.currentTimeMillis()+duration,details);
  // Ultimo fechamento de mercado fechado aparece rotulado FECHADO,
  // mas a Camila nao o fala como preco vivo.
  long now=System.currentTimeMillis();
  BrentQuote spokenBrent=demo||!MarketState.brentRegular(now).closed()
   ?quote:null;
  DollarQuote spokenDollar=demo||dollar!=null
   &&!MarketState.forexRegular(now).closed()&&!dollar.session.closed()
   &&now-dollar.at<=DollarQuote.MAX_AGE?dollar:null;
  return redirect(event,MosaicoProtocol.marketMode(),phrase,
   TvNarration.marketSummary(spokenBrent,spokenDollar,demo,phrase),
   finished,null,false,overlay,TvSoundPattern.MARKET);
 }
 /** On-demand Alexa Brent opens the SAME hourly strip immediately, never a second corner window. */
 boolean showMarketPending(long duration,Runnable finished){
  // Placeholder da consulta: tag propria; o resultado da MESMA
  // consulta encerra so ele (completeGatePlaceholder), sem
  // atropelar nenhum outro aviso da fila.
  return enqueueGate(null,"marketPending","marketPending",duration,
   ()->showInfoNow("market_pending","COTAÇÕES",
    "Consultando cotação real…",duration,finished,
    ()->showView(TvBroadcastInfoView.marketPending(context,TvBannerHost.config(context)),duration,0,finished),
    "",null),finished);
 }
 /**
  * Previsao/voz/satelite/cotacao pendente em L com a tarja pronta
  * inteira: infoKind/infoTitle/infoDetail (+ frame do satelite)
  * para o host montar a TvBroadcastInfoView correspondente do
  * core. Sem host/ack, fallback e o overlay atual.
  */
 private boolean showInfoNow(String kind,String title,String detail,
     long duration,Runnable finished,
     java.util.function.BooleanSupplier overlay,String phrase,
     java.util.List<String> summary){
  return showInfoNow(kind,title,detail,duration,finished,overlay,phrase,summary,null);
 }
 private boolean showInfoNow(String kind,String title,String detail,
     long duration,Runnable finished,
     java.util.function.BooleanSupplier overlay,String phrase,
     java.util.List<String> summary,
     WeatherSatelliteClient.Frame frame){
  return showInfoNow(kind,title,detail,duration,finished,overlay,phrase,
   summary,frame,null,null);
 }
 private boolean showInfoNow(String kind,String title,String detail,
     long duration,Runnable finished,
     java.util.function.BooleanSupplier overlay,String phrase,
     java.util.List<String> summary,
     WeatherSatelliteClient.Frame frame,
     java.util.function.Consumer<MosaicoEventDetails> customizer,
     java.util.function.Supplier<WeatherSatelliteClient.Frame> frameSupplier){
  MosaicoEventDetails details=new MosaicoEventDetails();
  details.infoKind=kind;details.infoTitle=title;details.infoDetail=detail;
  details.ticker=title+(detail==null||detail.isEmpty()?"":" · "+detail);
  if(customizer!=null)customizer.accept(details);
  if(frame!=null){
   // O frame e o mapa, nao a fonte do evento: fonte/validade
   // que a categoria ja declarou (previsao Open-Meteo, CGE sem
   // expiracao publicada) nunca sao sobrescritas pelo horario/
   // credito da imagem. So ausencia e preenchida -- e validade
   // so no boletim satelite, onde o frame E o evento. O horario
   // do frame viaja em frameAtEpochMs.
   if(details.source.isEmpty())details.source=frame.credit();
   if(details.issuer.isEmpty())details.issuer=frame.credit();
   if(details.issuedAtEpochMs<=0)details.issuedAtEpochMs=frame.at;
   if(details.validUntilEpochMs<=0&&"satellite".equals(kind))
    details.validUntilEpochMs=frame.at;
   details.frameExpected=true;
  }
  MosaicoFrameCodec.Attachment attachment=frame==null?null
   :attachFrame(details,frame);
  if(attachment==null)details.framePresent=false;
  MosaicoProtocol.Event event=new MosaicoProtocol.Event(
   eventId(kind,title),title,detail==null?"":detail,"",kind,
   MosaicoProtocol.infoMode(),duration,
   System.currentTimeMillis()+duration,details);
  boolean shown=redirect(event,MosaicoProtocol.infoMode(),phrase,summary,
   finished,null,false,overlay,attachment,null,null,
   mapSequenceSeed(frame));
  if(shown&&frameSupplier!=null&&event.eventId.equals(mosaicoEventId)){
   startRainFramePoll(event.eventId,frameSupplier,duration,
    attachment!=null&&frame!=null?frame.at:0,
    attachment!=null&&frame!=null?frame.source.name():"");
  }
  return shown;
 }
 /** Generic voice responses also use the broadcast lower-third instead of VoiceStatusOverlay. */
 /** Previsao premium: estruturada, ticker complementar (nunca repete
  *  o corpo), validade/fonte/coordenadas e frame satelite+IR com pin
  *  da Liberdade na lateral; overlay desenha a mesma tarja rica. */
 boolean showDailyWeather(String title,DailyWeatherBrief.Forecast forecast,
     long duration,Runnable finished,
     java.util.function.Supplier<WeatherSatelliteClient.Frame> frameSupplier,
     java.util.function.BooleanSupplier frameLoading){
  String detail=forecast.summary;
  return enqueueGate("daily_weather:"+title+":"+detail.hashCode(),
   null,null,duration,
   ()->{
    WeatherSatelliteClient.Frame initial=frameSupplier==null?null:frameSupplier.get();
    if(initial!=null&&!initial.validAt(System.currentTimeMillis()))initial=null;
    boolean loading=frameLoading!=null&&frameLoading.getAsBoolean();
    WeatherSatelliteClient.Frame frame=initial;
    return showInfoNow("daily_weather",title,detail,duration,finished,
     ()->narrated(showView(TvBroadcastInfoView.dailyWeather(context,title,forecast,TvBannerHost.config(context)),duration,0,finished),"Previsão do tempo.",TvNarration.forecastSummary(title,detail,"Previsão do tempo.")),
     "Previsão do tempo.",
     TvNarration.forecastSummary(title,detail,"Previsão do tempo."),
     frame,details->{
      details.ticker=forecast.ticker;
      // Lateral DETALHES do L: % de chuva hora a hora + granizo
      // so com dado real da fonte (nunca inventado).
      details.infoDetail=forecast.detailText();
      details.source="Open-Meteo";details.issuer="Open-Meteo";
      details.validUntilEpochMs=forecast.validUntil;
      details.originLatitude=RainForecast.LATITUDE;
      details.originLongitude=RainForecast.LONGITUDE;
      try{details.forecastJson=DailyWeatherBrief.json(forecast);}
      catch(org.json.JSONException ignored){details.forecastJson="";}
      details.frameExpected=frame!=null||loading;
     },frameSupplier);
   },finished);
 }
 /**
  * Estados de criticidade do CGE São Paulo: tarja oficial inteira
  * (mesma geometria info, sem redesenhar), fila serial em L,
  * lateral DETALHES com as áreas por estado e mapa satélite+IR,
  * Camila narrando a frase inteira. 15 s (tempo de boletim).
  */
 boolean showCgeState(String title,String detail,String narration,
     String cgeJson,long duration,Runnable finished,
     java.util.function.Supplier<WeatherSatelliteClient.Frame> frameSupplier,
     java.util.function.BooleanSupplier frameLoading){
  return enqueueGate("cge:"+title+":"+detail.hashCode(),null,null,duration,
   ()->{
    WeatherSatelliteClient.Frame initial=frameSupplier==null?null:frameSupplier.get();
    if(initial!=null&&!initial.validAt(System.currentTimeMillis()))initial=null;
    WeatherSatelliteClient.Frame frame=initial;
    // Frase inteira da Camila (sem frase fixa gravada); a reserva
    // offline da Dora e vazia -- ela nao tem fragmento das areas.
    java.util.List<String> summary=java.util.Collections.singletonList(
     TvNarration.placeFragment(narration,""));
    return showInfoNow("cge",title,detail,duration,finished,
     ()->{
      // Overlay: mesma tarja premium do L, com inset satelite+IR
      // de Sao Paulo reservado e supplier vivo preenchendo o
      // frame tardio sem re-entrada (antes o supplier nem era
      // lido nesta rota e o mapa nunca aparecia).
      TvBroadcastInfoView view=TvBroadcastInfoView.cgeState(context,
       title,detail,cgeJson,ArgosMapFrames.from(frame),
       frameSupplier!=null,TvBannerHost.config(context));
      if(frameSupplier!=null)view.satelliteSource(
       ()->ArgosMapFrames.from(frameSupplier.get()),
       frameLoading==null?()->false:frameLoading);
      return narrated(showView(view,duration,0,finished),
       "Estado de criticidade.",summary);
     },
     "Estado de criticidade.",summary,frame,details->{
      details.ticker=title+" \u00b7 "+detail.replace('\n',' ')
       +" \u00b7 CGE Prefeitura de São Paulo";
      details.source="CGE \u00b7 Prefeitura de São Paulo";
      details.issuer="CGE \u00b7 Prefeitura de São Paulo";
      // Estruturado pro host (tarja premium + cards da lateral);
      // infoDetail agrupado preservado como reserva.
      details.cgeJson=cgeJson==null?"":cgeJson;
      // Validade honesta: o CGE nao publica expiracao do estado.
      // validUntil fica ausencia (0) -- o fim do slot de 15 s
      // nunca mais aparece como "VALIDO ATE" na lateral.
      details.validUntilEpochMs=0;
      details.originLatitude=RainForecast.LATITUDE;
      details.originLongitude=RainForecast.LONGITUDE;
      // Mapa satelite+IR de Sao Paulo SEMPRE esperado nesta rota
      // (satelite ligado): reserva do inset mesmo se a busca
      // ainda nao entregou/falhou na hora da exibicao -- sem
      // reserva o host recusava o frame tardio e a lateral
      // ficava sem mapa. Placeholder/cards honestos enquanto
      // espera, nunca caixa preta nem lateral vazia.
      details.frameExpected=frameSupplier!=null;
     },frameSupplier);
   },finished);
 }
 boolean showDailyWeather(String title,String detail,long duration,Runnable finished){
  return enqueueGate("daily_weather:"+title+":"+detail.hashCode(),
   null,null,duration,
   ()->showInfoNow("daily_weather",title,detail,duration,finished,
    ()->narrated(showView(TvBroadcastInfoView.dailyWeather(context,title,detail,TvBannerHost.config(context)),duration,0,finished),"Previsão do tempo.",TvNarration.forecastSummary(title,detail,"Previsão do tempo.")),
    "Previsão do tempo.",
    TvNarration.forecastSummary(title,detail,"Previsão do tempo.")),finished);
 }
 boolean showVoiceStatus(String title,String detail,long duration,Runnable finished){
  return enqueueGate(null,null,null,duration,
   ()->showInfoNow("voice",title,detail,duration,finished,
    ()->{TvBroadcastInfoView view=TvBroadcastInfoView.voiceStatus(context,title,detail,TvBannerHost.config(context));view.narratingSource(TvNarration::speaking);return showView(view,duration,0,finished);},
    "",null),finished);
 }
 private WeatherSatelliteClient.Frame ownedCivilRadar;
 boolean showCivilAlert(DefesaCivilSp.Notice notice,WeatherSatelliteClient.Frame radar,long duration,Runnable finished){
  return showCivilAlert(notice,radar,duration,finished,null);
 }
 /** onDisplayed so roda com exibicao CONFIRMADA (ACK_SHOWING do
  *  Mosaico ou overlay assumindo): quem chama nao marca shown sem
  *  isso, e o evento volta na proxima consulta se nada exibiu. */
 boolean showCivilAlert(DefesaCivilSp.Notice notice,WeatherSatelliteClient.Frame radar,long duration,Runnable finished,Runnable onDisplayed){
  return enqueueGate(civilExactKey("civil_defense",notice,false,false),
   null,null,duration,
   ()->showCivilAlertNow(notice,radar,duration,finished,onDisplayed),finished);
 }
 private boolean showCivilAlertNow(DefesaCivilSp.Notice notice,WeatherSatelliteClient.Frame radar,long duration,Runnable finished,Runnable onDisplayed){
  String phrase=TvNarration.civil(notice,false,false);
  java.util.List<String> summary=TvNarration.civilSummary(notice,false,phrase);
  java.util.function.BooleanSupplier overlay=()->{
   boolean shown=showView(TvBroadcastInfoView.civilAlert(context,notice,false,false,ArgosMapFrames.from(radar),TvBannerHost.config(context)),duration,0,finished);
   if(shown)ownedCivilRadar=radar;
   return narrated(shown,phrase,summary);
  };
  // Fase 3 r2: snapshot reduzido sincrono do radar real + meta no
  // SHOW_EVENT, antes de qualquer cleanup fechar o frame; a imagem vai
  // no EVENT_FRAME so com CAP_RADAR_FRAME. Se redirecionar, o frame
  // original fecha no fim/dispensa; no fallback a posse passa ao overlay.
  MosaicoEventDetails details=MosaicoEventDetails.civil(
   notice,false,false,false,System.currentTimeMillis());
  details.frameExpected=radar!=null;
  MosaicoFrameCodec.Attachment attachment=attachFrame(details,radar);
  if(attachment==null)details.framePresent=false;
  Runnable cleanup=radar==null?null:radar::close;
  // Seed capturada ANTES do cleanup (radar::close): a sequencia
  // tardia nao toca o bitmap fechado, so scope/echoExpected.
  return redirect(civilEvent(notice,"civil_defense",false,false,false,duration,details),
   MosaicoProtocol.civilMode(notice.severity),phrase,summary,finished,cleanup,false,overlay,
   attachment,TvSoundPattern.civil(notice.severity,false,false),onDisplayed,
   mapSequenceSeed(radar));
 }
 private void releaseCivilRadar(){
  if(ownedCivilRadar!=null){ownedCivilRadar.close();ownedCivilRadar=null;}
 }
 boolean showCivilAlert(DefesaCivilSp.Notice notice,long duration,Runnable finished){
  return showCivilAlert(notice,duration,finished,false);
 }
 boolean showCivilAlert(DefesaCivilSp.Notice notice,long duration,Runnable finished,boolean demo){
  return enqueueGate(civilExactKey("civil_defense",notice,demo,false),
   null,null,duration,
   ()->showCivilAlertDemoNow(notice,duration,finished,demo),finished);
 }
 private boolean showCivilAlertDemoNow(DefesaCivilSp.Notice notice,long duration,Runnable finished,boolean demo){
  String phrase=TvNarration.civil(notice,demo,false);
  java.util.List<String> summary=TvNarration.civilSummary(notice,demo,phrase);
  java.util.function.BooleanSupplier overlay=()->
   narrated(showView(TvBroadcastInfoView.civilAlert(context,notice,demo,TvBannerHost.config(context)),duration,0,finished),phrase,summary);
  // Teste ficticio da Defesa Civil segue o mesmo caminho, marcado TESTE.
  return redirect(civilEvent(notice,"civil_defense",demo,false,false,duration),
   MosaicoProtocol.civilMode(notice.severity),phrase,summary,finished,null,false,overlay,
   TvSoundPattern.civil(notice.severity,demo,false));
 }
 boolean showCivilPhone(DefesaCivilSp.Notice notice,long duration,Runnable finished,boolean simulated,String sender){
  return showCivilPhone(notice,duration,finished,simulated,sender,null);
 }
 boolean showCivilPhone(DefesaCivilSp.Notice notice,long duration,Runnable finished,boolean simulated,String sender,Runnable onDisplayed){
  return enqueueGate(civilExactKey("civil_phone",notice,simulated,false),
   null,null,duration,
   ()->showCivilPhoneNow(notice,duration,finished,simulated,sender,onDisplayed),finished,!simulated);
 }
 private boolean showCivilPhoneNow(DefesaCivilSp.Notice notice,long duration,Runnable finished,boolean simulated,String sender,Runnable onDisplayed){
  String phrase=TvNarration.civil(notice,simulated,false);
  java.util.List<String> summary=TvNarration.civilSummary(notice,simulated,phrase);
  java.util.function.BooleanSupplier overlay=()->
   narrated(showView(TvBroadcastInfoView.civilPhone(context,notice,simulated,sender,TvBannerHost.config(context)),duration,0,finished,!simulated),phrase,summary);
  return redirect(civilEvent(notice,"civil_phone",simulated,false,true,duration,
    MosaicoEventDetails.civil(notice,simulated,false,true,
     System.currentTimeMillis(),sender)),
   MosaicoProtocol.civilMode(notice.severity),phrase,summary,finished,null,!simulated,overlay,
   null,TvSoundPattern.civil(notice.severity,simulated,false),onDisplayed);
 }
 boolean showCivilPhone(DefesaCivilSp.Notice notice,long duration,Runnable finished,boolean simulated){
  return showCivilPhone(notice,duration,finished,simulated,"Celular sem identificação");
 }
 boolean showCivilReplay(DefesaCivilSp.Notice notice,long duration,Runnable finished){
  return enqueueGate(null,null,null,duration,
   ()->showCivilReplayNow(notice,duration,finished),finished);
 }
 private boolean showCivilReplayNow(DefesaCivilSp.Notice notice,long duration,Runnable finished){
  String phrase=TvNarration.civil(notice,false,true);
  java.util.List<String> summary=TvNarration.civilSummary(notice,false,phrase);
  java.util.function.BooleanSupplier overlay=()->
   narrated(showView(TvBroadcastInfoView.civilAlert(context,notice,false,true,TvBannerHost.config(context)),duration,0,finished),phrase,summary);
  return redirect(civilEvent(notice,"civil_replay",false,true,false,duration),
   MosaicoProtocol.civilMode(notice.severity),phrase,summary,finished,null,false,overlay);
 }
 boolean showCivilPhoneReplay(DefesaCivilSp.Notice notice,long duration,Runnable finished){
  return enqueueGate(null,null,null,duration,
   ()->showCivilPhoneReplayNow(notice,duration,finished),finished);
 }
 private boolean showCivilPhoneReplayNow(DefesaCivilSp.Notice notice,long duration,Runnable finished){
  String phrase=TvNarration.civil(notice,false,true);
  java.util.List<String> summary=TvNarration.civilSummary(notice,false,phrase);
  java.util.function.BooleanSupplier overlay=()->
   narrated(showView(TvBroadcastInfoView.civilPhoneReplay(context,notice,TvBannerHost.config(context)),duration,0,finished),phrase,summary);
  return redirect(civilEvent(notice,"civil_phone_replay",false,true,true,duration),
   MosaicoProtocol.civilMode(notice.severity),phrase,summary,finished,null,false,overlay);
 }
 boolean showSatellite(WeatherSatelliteClient.Frame frame,String status,long duration,Runnable finished){
  boolean waiting=frame==null&&status!=null&&status.startsWith("Consultando");
  if(!waiting)completeGatePlaceholder("satelliteWaiting");
  return enqueueGate(null,"satellite",waiting?"satelliteWaiting":null,duration,
   ()->showSatelliteNow(frame,status,duration,finished),finished);
 }
 private boolean showSatelliteNow(WeatherSatelliteClient.Frame frame,String status,long duration,Runnable finished){
  WeatherSatelliteClient.Frame usable=frame!=null&&frame.image!=null
   &&!frame.image.isRecycled()?frame:null;
  String detail=status==null?"":status;
  return showInfoNow("satellite",
   usable==null?"Mapa meteorológico":"Radar e satélite",detail,
   duration,finished,
   ()->showView(TvBroadcastInfoView.satellite(context,ArgosMapFrames.from(usable),detail,TvBannerHost.config(context)),duration,0,finished),
   "",null,usable);
 }
 boolean showHailForecast(NationalStormClient.Risk risk,BrazilGeoStates.State state,InfraredPlan.Scope scope,WeatherSatelliteClient.Frame radar,long duration,Runnable finished,Runnable onDisplayed){
  // Storm periodico: coalesce 1 pendente com dado refrescado.
  return enqueueGate(null,"storm",null,duration,
   ()->showHailForecastNow(risk, state, scope, radar, duration, finished, onDisplayed),finished);
 }
 private boolean showHailForecastNow(NationalStormClient.Risk risk,BrazilGeoStates.State state,InfraredPlan.Scope scope,WeatherSatelliteClient.Frame radar,long duration,Runnable finished,Runnable onDisplayed){
  String phrase=TvNarration.category("Possibilidade de granizo.",false,false);
  java.util.List<String> summary=TvNarration.stormPointSummary(context,"frag_civil_granizo",state,risk.lat,risk.lon,phrase);
  java.util.function.BooleanSupplier overlay=()->{
   TvBroadcastInfoView view=TvBroadcastInfoView.hailForecast(context,risk.lat,risk.lon,risk.models,risk.at,scope,ArgosMapFrames.from(radar),TvBannerHost.config(context));
   view.forecastStateLines(WeatherBroadcastCartography.stateLines(context,scope));
   return narrated(showView(view,duration,0,finished),phrase,summary);
  };
  MosaicoEventDetails details=MosaicoEventDetails.stormHail(risk,radar!=null);
  details.frameExpected=radar!=null;
  MosaicoFrameCodec.Attachment attachment=attachFrame(details,radar);
  if(attachment==null)details.framePresent=false;
  MosaicoProtocol.Event event=new MosaicoProtocol.Event(eventId("storm_hail",state.uf+"-"+risk.at),
   "Possibilidade de granizo",state.name+"/"+state.uf+" · modelo "+risk.models+" · "+BrDates.time(risk.at),
   "hail","storm_hail",MosaicoProtocol.stormMode(),duration,System.currentTimeMillis()+duration,
   details);
  return redirect(event,MosaicoProtocol.stormMode(),phrase,summary,finished,null,false,overlay,
   attachment,null,onDisplayed,mapSequenceSeed(radar));
 }
 boolean showPotentialForecast(NationalStormClient.Potential point,BrazilGeoStates.State state,InfraredPlan.Scope scope,WeatherSatelliteClient.Frame radar,long duration,Runnable finished,Runnable onDisplayed){
  // Storm periodico: coalesce 1 pendente com dado refrescado.
  return enqueueGate(null,"storm",null,duration,
   ()->showPotentialForecastNow(point, state, scope, radar, duration, finished, onDisplayed),finished);
 }
 private boolean showPotentialForecastNow(NationalStormClient.Potential point,BrazilGeoStates.State state,InfraredPlan.Scope scope,WeatherSatelliteClient.Frame radar,long duration,Runnable finished,Runnable onDisplayed){
  String phrase=TvNarration.category("Storm Tracker.",false,false);
  java.util.List<String> summary=TvNarration.stormPointSummary(context,"frag_chuva_modelos",state,point.lat,point.lon,phrase);
  java.util.function.BooleanSupplier overlay=()->{
   TvBroadcastInfoView view=TvBroadcastInfoView.potentialForecast(context,point.lat,point.lon,point.models,point.at,scope,ArgosMapFrames.from(radar),TvBannerHost.config(context));
   view.forecastStateLines(WeatherBroadcastCartography.stateLines(context,scope));
   return narrated(showView(view,duration,0,finished),phrase,summary);
  };
  MosaicoEventDetails details=MosaicoEventDetails.stormPotential(point,radar!=null);
  details.frameExpected=radar!=null;
  MosaicoFrameCodec.Attachment attachment=attachFrame(details,radar);
  if(attachment==null)details.framePresent=false;
  MosaicoProtocol.Event event=new MosaicoProtocol.Event(eventId("storm_potential",state.uf+"-"+point.at),
   "Storm Tracker · ambiente favorável a tempestade forte",state.name+"/"+state.uf+" · "+point.label(),
   "severe_potential","storm_potential",MosaicoProtocol.stormMode(),duration,System.currentTimeMillis()+duration,
   details);
  return redirect(event,MosaicoProtocol.stormMode(),phrase,summary,finished,null,false,overlay,
   attachment,null,onDisplayed,mapSequenceSeed(radar));
 }
 boolean showStormObservation(WeatherSatelliteClient.Frame frame,NationalStormClient.Potential potential,long duration,Runnable finished,Runnable onDisplayed){
  // Storm periodico: coalesce 1 pendente com dado refrescado.
  return enqueueGate(null,"storm",null,duration,
   ()->showStormObservationNow(frame, potential, duration, finished, onDisplayed),finished);
 }
 private boolean showStormObservationNow(WeatherSatelliteClient.Frame frame,NationalStormClient.Potential potential,long duration,Runnable finished,Runnable onDisplayed){
  String phrase=TvNarration.category("Storm Tracker.",false,false);
  java.util.List<String> summary=frame!=null&&frame.storm!=null?TvNarration.stormTrackSummary(context,frame.storm,phrase):TvNarration.stormSummary("frag_nucleo_tempestade",null,phrase);
  java.util.function.BooleanSupplier overlay=()->{
   TvBroadcastInfoView view=TvBroadcastInfoView.satellite(context,ArgosMapFrames.from(frame),"",TvBannerHost.config(context));
   view.showPotential(potential==null?null:potential.label());
   return narrated(showView(view,duration,0,finished),phrase,summary);
  };
  boolean hail=frame!=null&&frame.storm!=null&&frame.storm.hailPossible();
  String detail=frame==null?"":(frame.stormPlace==null?"":frame.stormPlace)
   +(frame.storm==null?"":" · "+frame.storm.movement());
  MosaicoEventDetails details=MosaicoEventDetails.stormObservation(
   frame,potential,System.currentTimeMillis());
  details.frameExpected=frame!=null;
  MosaicoFrameCodec.Attachment attachment=attachFrame(details,frame);
  if(attachment==null)details.framePresent=false;
  MosaicoProtocol.Event event=new MosaicoProtocol.Event(
   eventId("storm_observation",String.valueOf(frame==null?0:frame.at)),
   hail?"Storm Tracker · possibilidade de granizo":"Storm Tracker · núcleo de tempestade",
   detail,hail?"hail":"storm","storm_observation",MosaicoProtocol.stormMode(),duration,
   System.currentTimeMillis()+duration,details);
  return redirect(event,MosaicoProtocol.stormMode(),phrase,summary,finished,null,false,overlay,
   attachment,null,onDisplayed,mapSequenceSeed(frame));
 }
 boolean showWeatherObservation(NationalStormClient.Observation point,InfraredPlan.Scope scope,WeatherSatelliteClient.Frame radar,NationalStormClient.Potential potential,long duration,Runnable finished,Runnable onDisplayed){
  // Storm periodico: coalesce 1 pendente com dado refrescado.
  return enqueueGate(null,"storm",null,duration,
   ()->showWeatherObservationNow(point, scope, radar, potential, duration, finished, onDisplayed),finished);
 }
 private boolean showWeatherObservationNow(NationalStormClient.Observation point,InfraredPlan.Scope scope,WeatherSatelliteClient.Frame radar,NationalStormClient.Potential potential,long duration,Runnable finished,Runnable onDisplayed){
  String phrase=TvNarration.category("Storm Tracker.",false,false);
  java.util.List<String> summary=TvNarration.observationSummary(context,point,phrase);
  java.util.function.BooleanSupplier overlay=()->{
   TvBroadcastInfoView view=TvBroadcastInfoView.weatherObservation(context,point.kind==NationalStormClient.Phenomenon.LIGHTNING,point.title(),point.state.uf,point.station,point.start,point.end,point.count,scope,ArgosMapFrames.from(radar),TvBannerHost.config(context));
   view.forecastStateLines(WeatherBroadcastCartography.stateLines(context,scope));
   view.showPotential(potential==null?null:potential.label());
   return narrated(showView(view,duration,0,finished),phrase,summary);
  };
  MosaicoEventDetails details=MosaicoEventDetails.weatherObservation(
   point,potential==null?"":potential.label());
  details.frameExpected=radar!=null;
  MosaicoFrameCodec.Attachment attachment=attachFrame(details,radar);
  if(attachment==null)details.framePresent=false;
  MosaicoProtocol.Event event=new MosaicoProtocol.Event(
   eventId("storm_observation",point.state.uf+"-"+point.end),
   point.title(),point.state.name+"/"+point.state.uf,
   point.kind==null?"storm":point.kind.name().toLowerCase(java.util.Locale.ROOT),
   "storm_observation",MosaicoProtocol.stormMode(),duration,System.currentTimeMillis()+duration,
   details);
  return redirect(event,MosaicoProtocol.stormMode(),phrase,summary,finished,null,false,overlay,
   attachment,null,onDisplayed,mapSequenceSeed(radar));
 }
 boolean showEffectsDemo(TvEffectsController.EffectsCategory category){
  long duration=TvEffectsDemo.duration(category);
  return enqueueGate(null,null,null,duration,
   ()->showView(TvEffectsDemo.create(context,category),duration,category==TvEffectsController.EffectsCategory.SUMMARY?2:0,null));
 }
 boolean showIconFixtureDemo(int fixture){
  long duration=TvEffectsDemo.iconFixtureDuration(fixture);
  return enqueueGate(null,null,null,duration,
   ()->showView(TvEffectsDemo.createIconFixture(context,fixture),duration,0,null));
 }
 boolean applyCinemaMode(){
  // Cinema e ordem explicita do usuario, nao preempcao de produtor.
  if(mosaicoEventId!=null&&!mosaicoCinemaAllowed){
   hideMosaico();completeGate(activeGateItem);return true;
  }
  if(current==null||cinemaAllowed)return false;forceHide();return true;
 }
 View activeView(){return current;}
 /** Tela ocupada: overlay local ou evento redirecionado ao Mosaico. */
 /** Tela/fila ocupada: apresentacao ativa ou esperando a vez. */
 boolean presenting(){return current!=null||mosaicoEventId!=null||GATE.busy();}
 /**
  * Silent seismic-context refresh of the page already on screen:
  * background enrichment (population/cities) finished late. No
  * sound, no re-entry, no clock restart. When the event was
  * redirected to Mosaico there is no local view to refresh here;
  * the caller still updates the queued/saved alert for replay.
  */
 boolean updateContext(Alert update){
  View row=current instanceof BannerRevealLayout
   ?((BannerRevealLayout)current).getChildAt(0):current;
  if(row instanceof NewsBannerView)return ((NewsBannerView)row).updateContext(update);
  if(row instanceof BrazilNationalBannerView)return ((BrazilNationalBannerView)row).updateContext(update);
  return false;
 }
 boolean mosaicoActive(){return mosaicoEventId!=null||gateOwnsActiveOrPending();}
 boolean gateOwnsActiveOrPending(){
  if(activeGateItem!=null&&!activeGateItem.completed)return true;
  for(GateItem item:GATE.pendingValues())if(item.owner==this)return true;
  return false;
 }
 private static String eventId(String category,String sourceId){
  return category+"-"+(sourceId==null?"":sourceId)+"-"+MOSAICO_SEQUENCE.incrementAndGet();
 }
 private MosaicoProtocol.Event civilEvent(DefesaCivilSp.Notice notice,String category,
                                         boolean demo,boolean replay,boolean fromPhone,long duration){
  return civilEvent(notice,category,demo,replay,fromPhone,duration,
   MosaicoEventDetails.civil(notice,demo,replay,fromPhone,System.currentTimeMillis()));
 }
 private MosaicoProtocol.Event civilEvent(DefesaCivilSp.Notice notice,String category,
                                         boolean demo,boolean replay,boolean fromPhone,long duration,
                                         MosaicoEventDetails details){
  String detail=notice.message+(notice.area==null||notice.area.isEmpty()?"":" · "+notice.area)
   +" · "+notice.issuer;
  long now=System.currentTimeMillis();
  // Expiracao do EVENTO no fio sempre futura (slot inteiro): replay
  // historico tem notice.expires vencido e o sink/host rejeitaria o
  // SHOW_EVENT. A data real do aviso nao muda: issuedAt/civilExpires
  // dos details continuam sent/expires originais.
  long eventExpires=Math.max(notice.expires,now+Math.max(duration,0)+1000);
  // Severo/Extremo real (CAP ou cell) e critico: nunca suprimido,
  // fallback overlay sem confirmacao do L. Demo/simulacao nao.
  boolean critical=!demo&&MosaicoProtocol.isCritical(category,notice.severity);
  return new MosaicoProtocol.Event(eventId(category,notice.id+"-"+notice.sent),
   (demo?"TESTE · ":replay?"REPLAY · ":"")+notice.level()+" · Defesa Civil",detail,
   notice.severity,category,MosaicoProtocol.civilMode(notice.severity),duration,
   eventExpires,details,critical);
 }
 /**
  * Fase 3 r2: snapshot reduzido sincrono do frame real + meta nos
  * details, antes de qualquer cleanup. Sem frame vivo, sem meta e sem
  * attachment (demo/replay/phone nao passam por aqui; chuva passa com frame real).
  */
 private static MosaicoFrameCodec.Attachment attachFrame(
    MosaicoEventDetails details,WeatherSatelliteClient.Frame frame){
  MosaicoFrameCodec.Attachment attachment=MosaicoFrameCodec.snapshot(frame);
  if(attachment!=null&&!details.attachFrame(frame)){
   attachment.close();
   return null;
  }
  return attachment;
 }
 /**
  * Ponto unico de redirecionamento. Canal morto/nao assistindo/sem
  * capacidade: overlay atual na hora, como hoje. Canal vivo: SHOW_EVENT e
  * nenhum overlay local (anti-dupla); sem ack em 1500 ms ou
  * not_watching/error, o fallback desenha o overlay original. Dismissed/
  * finished encerram sem overlay e rodam o finished do chamador; replaced
  * nao roda finished (a apresentacao continua no evento novo, como na
  * substituicao de view do overlay). Narracao continua no Argos e so comeca
  * na exibicao real (ACK_SHOWING ou overlay assumindo); dispensado no
  * Mosaico, ela para e nao recomeca. Defesa 1.0.269: heartbeat
  * watching=0 com evento aceito sem SHOWING cai para o fallback
  * (toggle/critico como hoje, sem marcar exibido pelo Mosaico) e
  * critico real toca o som uma vez ja na tentativa.
  */
 /** Tarjas da TV desligadas pelo celular (Fase 2): so o Mosaico exibe. */
 private boolean suppressed(){return !OverlayMode.enabled(context);}
 private boolean redirect(MosaicoProtocol.Event event,MosaicoProtocol.Mode mode,String phrase,
                         java.util.List<String> summary,Runnable finished,Runnable cleanup,
                         boolean cinemaAllowed,java.util.function.BooleanSupplier overlay){
  return redirect(event,mode,phrase,summary,finished,cleanup,cinemaAllowed,overlay,null,null);
 }
 private boolean redirect(MosaicoProtocol.Event event,MosaicoProtocol.Mode mode,String phrase,
                         java.util.List<String> summary,Runnable finished,Runnable cleanup,
                         boolean cinemaAllowed,java.util.function.BooleanSupplier overlay,
                         TvSoundPattern sound){
  return redirect(event,mode,phrase,summary,finished,cleanup,cinemaAllowed,overlay,null,sound);
 }
 private boolean redirect(MosaicoProtocol.Event event,MosaicoProtocol.Mode mode,String phrase,
                         java.util.List<String> summary,Runnable finished,Runnable cleanup,
                         boolean cinemaAllowed,java.util.function.BooleanSupplier overlay,
                         MosaicoFrameCodec.Attachment attachment){
  return redirect(event,mode,phrase,summary,finished,cleanup,cinemaAllowed,overlay,attachment,null);
 }
 private boolean redirect(MosaicoProtocol.Event event,MosaicoProtocol.Mode mode,String phrase,
                         java.util.List<String> summary,Runnable finished,Runnable cleanup,
                         boolean cinemaAllowed,java.util.function.BooleanSupplier overlay,
                         MosaicoFrameCodec.Attachment attachment,TvSoundPattern sound){
  return redirect(event,mode,phrase,summary,finished,cleanup,cinemaAllowed,
   overlay,attachment,sound,null);
 }
 private boolean redirect(MosaicoProtocol.Event event,MosaicoProtocol.Mode mode,String phrase,
                         java.util.List<String> summary,Runnable finished,Runnable cleanup,
                         boolean cinemaAllowed,java.util.function.BooleanSupplier overlay,
                         MosaicoFrameCodec.Attachment attachment,TvSoundPattern sound,
                         Runnable onDisplayed){
  return redirect(event,mode,phrase,summary,finished,cleanup,
   cinemaAllowed,overlay,attachment,sound,onDisplayed,null);
 }
 /**
  * Ponto unico da sequencia tardia (item 3): rota com frame real
  * passa a seed e o disparo acontece SO apos exibicao confirmada
  * -- ACK_SHOWING do Mosaico ou overlay assumindo -- nunca antes,
  * nunca atrasando critico (producao assincrona, falha opcional)
  * e nunca em demo/replay/suprimido/cinema (sem seed ou sem
  * exibicao). Uma vez por evento (mapSequenceEventId).
  */
 private boolean redirect(MosaicoProtocol.Event event,MosaicoProtocol.Mode mode,String phrase,
                         java.util.List<String> summary,Runnable finished,Runnable cleanup,
                         boolean cinemaAllowed,java.util.function.BooleanSupplier overlay,
                         MosaicoFrameCodec.Attachment attachment,TvSoundPattern sound,
                         Runnable onDisplayed,MapSequencePlan.Seed sequenceSeed){
  boolean critical=event.critical;
  GateItem gateItem=activeGateItem;
  java.util.concurrent.atomic.AtomicBoolean displayed=new java.util.concurrent.atomic.AtomicBoolean();
  Runnable confirmDisplayed=()->{
   if(onDisplayed!=null&&displayed.compareAndSet(false,true))onDisplayed.run();
  };
  // Som quando entrar (regra da fila serial): nem na chegada nem
  // esperando a vez. Nao critico: so na exibicao confirmada
  // (ACK_SHOWING do host ou overlay assumindo), como hoje; tarja
  // suprimida = silencio junto com o visual. Critico de verdade
  // (severo/extremo cell/CAP, tsunami warning/threat, Breaking
  // M6+; demo/replay nunca): som imediato UMA vez ja na tentativa
  // de exibicao, sem esperar ack -- ack nao e visibilidade
  // (defeito "Nuvio na frente, ouve alerta, nenhuma tarja",
  // 1.0.269). A tarja vem logo em seguida pelo caminho que
  // confirmar (L ou overlay), a narracao so na exibicao real e a
  // confirmacao nao toca o som de novo (playSoundOnce).
  java.util.concurrent.atomic.AtomicBoolean soundPlayed=
   new java.util.concurrent.atomic.AtomicBoolean();
  Runnable playSoundOnce=()->{
   if(sound!=null&&soundPlayed.compareAndSet(false,true))
    TvSounds.play(context,sound);
  };
  boolean immediateSound=MosaicoProtocol.immediateCriticalSound(
   critical,event.details.demo,event.details.replay)
   &&OverlayMode.sound(context,critical)==OverlayMode.Sound.NOW;
  Runnable finishGate=()->{
   if(finished!=null)finished.run();
   completeGate(gateItem);
  };
  if(mode==MosaicoProtocol.Mode.NONE){
   if(attachment!=null)attachment.close();
   if(immediateSound)playSoundOnce.run();
   // Nao redireciona nesta fase: overlay so se ligado ou critico; senao
   // suprime sem narrar nem tocar, encerrando como exibido p/ fila avancar.
   if(OverlayMode.allowsOverlay(context,critical)){
    boolean shown=overlay.getAsBoolean();
    if(shown){confirmDisplayed.run();confirmGateShowing(gateItem);playSoundOnce.run();
     startMapSequence(event.eventId,sequenceSeed,currentOverlayView());}
    else finishGate.run();
    return shown;
   }
   if(cleanup!=null)cleanup.run();
   finishGate.run();
   return true;
  }
  if(CinemaMode.enabled(context)&&!cinemaAllowed){
   // Cinema ligou com o item na fila: nao exibe (ordem explicita
   // do usuario), finished roda e a fila avanca.
   if(attachment!=null)attachment.close();
   if(cleanup!=null)cleanup.run();
   finishGate.run();
   return false;
  }
  // Tentativa de exibicao na vez da fila: critico real toca o
  // som agora, uma vez, antes de qualquer ack. Cinema explicito
  // acima continua suprimindo sem som.
  if(immediateSound)playSoundOnce.run();
  // Fila serial: este evento e o unico ativo; nenhum outro
  // produtor substitui nem esconde o anterior.
  mosaicoEventId=event.eventId;
  mosaicoCinemaAllowed=cinemaAllowed;
  mosaicoCleanup=cleanup;
  boolean sent=MosaicoSinkClient.get(context).tryShow(event,mode,new MosaicoSinkClient.Callback(){
   @Override public void onShowing(){
    if(event.eventId.equals(mosaicoEventId)){
     confirmDisplayed.run();
     confirmGateShowing(gateItem);
     playSoundOnce.run();
     TvNarration.announce(context,Banner.this,phrase,false,summary);
     startMapSequence(event.eventId,sequenceSeed,null);
    }
   }
   @Override public void onFallback(String reason){
    if(!event.eventId.equals(mosaicoEventId)){if(cleanup!=null)cleanup.run();return;}
    mosaicoEventId=null;mosaicoCleanup=null;
    TvNarration.cancel(Banner.this);
    // Fallback: overlay original, com a mesma narracao do caminho atual.
    // Fase 2: tarjas desligadas e evento nao critico sem confirmacao do
    // Mosaico = suprime (so dentro do Mosaico); critico sempre cai aqui.
    if(!OverlayMode.allowsOverlay(context,critical)){
     // Toggle desligado e L impossivel: nao exibe overlay e NAO
     // marca exibido (onDisplayed nao roda); o produtor tenta de
     // novo na proxima consulta. A fila avanca.
     if(cleanup!=null)cleanup.run();
     finishGate.run();
     return;
    }
    boolean shown=overlay.getAsBoolean();
    if(shown){confirmDisplayed.run();confirmGateShowing(gateItem);playSoundOnce.run();
     startMapSequence(event.eventId,sequenceSeed,currentOverlayView());}
    else finishGate.run();
   }
   @Override public void onDone(String reason){
    if(!event.eventId.equals(mosaicoEventId)){if(cleanup!=null)cleanup.run();return;}
    mosaicoEventId=null;mosaicoCleanup=null;
    TvNarration.cancel(Banner.this);
    if(cleanup!=null)cleanup.run();
    if(MosaicoProtocol.doneNeedsRequeue(reason)){
     // replaced/hidden: nao teve o tempo inteiro, nao encerra
     // como exibido -- volta para a frente da fila serial.
     stopRainFramePoll();
     requeueGate(gateItem);
     return;
    }
    finishGate.run();
   }
  },attachment);
  if(sent)return true;
  // Nao saiu: a posse do snapshot volta para ca e ele e reciclado;
  // o overlay usa o frame original, como hoje.
  if(attachment!=null)attachment.close();
  mosaicoEventId=null;mosaicoCleanup=null;
  if(!OverlayMode.allowsOverlay(context,critical)){
   if(cleanup!=null)cleanup.run();
   finishGate.run();
   return true;
  }
  boolean shown=overlay.getAsBoolean();
  if(shown){confirmDisplayed.run();confirmGateShowing(gateItem);playSoundOnce.run();
   startMapSequence(event.eventId,sequenceSeed,currentOverlayView());}
  else finishGate.run();
  return shown;
 }
 /** HIDE_EVENT explicito (placeholder da mesma apresentacao,
  *  cinema, destruicao). Produtor nenhum esconde aviso de outro. */
 void hideMosaico(){
  stopRainFramePoll();
  String eventId=mosaicoEventId;
  if(eventId==null)return;
  mosaicoEventId=null;
  Runnable cleanup=mosaicoCleanup;mosaicoCleanup=null;
  TvNarration.cancel(this);
  MosaicoSinkClient.get(context).hide(eventId);
  if(cleanup!=null)cleanup.run();
 }
 boolean mapOnly(){return mapOnly;}
 /** O tail do mapa e parte do tempo inteiro: nao corta. */
 void clearMapOnly(){}
 private boolean showSeismic(View row,Alert a,long duration,boolean allowedInCinema){
  long tail=!CinemaMode.enabled(context)&&android.animation.ValueAnimator.areAnimatorsEnabled()&&!Prefs.get(context).getBoolean("themeTop",false)&&insetDp(context)>0?SeismicInsetModel.tail(a):0;
  TvEffectsController policy=row instanceof NewsBannerView?((NewsBannerView)row).effects:((BrazilNationalBannerView)row).effects;
  if(!policy.animated())tail=0;
  if(row instanceof NewsBannerView)((NewsBannerView)row).configureSeismic(duration,tail);
  else ((BrazilNationalBannerView)row).configureSeismic(duration,tail);
  boolean shown=showView(row,duration,0,null,allowedInCinema);
  if(shown)seismicTail=tail;
  return shown;
 }
 private boolean narrated(boolean shown,String text){return narrated(shown,text,null);}
 private boolean narrated(boolean shown,String text,java.util.List<String> summary){if(shown){narration=text;narrationSummary=summary==null?java.util.Collections.emptyList():summary;}return shown;}
 private boolean showView(View row,long duration,int summaryCount,Runnable finished){
  return showView(row,duration,summaryCount,finished,false);
 }
 private boolean showView(View row,long duration,int summaryCount,Runnable finished,boolean allowedInCinema){
  if(CinemaMode.enabled(context)&&!allowedInCinema)return false;
  // Fila serial: overlay so assume na vez deste item (fallback do
  // proprio evento ou apresentacao direta); nunca preempta o L
  // de outro aviso.
  cinemaAllowed=allowedInCinema;
  narration="";narrationSummary=java.util.Collections.emptyList();
  clearMapOnly();seismicTail=0;
  if(!Settings.canDrawOverlays(context))return false;main.removeCallbacks(dismiss);clearStarter();clearWipe();clearExit();onFinished=null;
  boolean animated=android.animation.ValueAnimator.areAnimatorsEnabled();
  slotAnimated=animated;
  activeEffects=row instanceof NewsBannerView?((NewsBannerView)row).effects:row instanceof BrazilNationalBannerView?((BrazilNationalBannerView)row).effects:((TvBroadcastInfoView)row).effects;
  if(row instanceof TvBroadcastInfoView&&current instanceof BannerRevealLayout){
   View previous=((BannerRevealLayout)current).getChildAt(0);
   if(previous instanceof TvBroadcastInfoView)((TvBroadcastInfoView)row).comparePrevious((TvBroadcastInfoView)previous);
  }
  // Upgrade the old saved 92% theme default to a 96% newsroom strip on existing installations.
  // Preserve explicitly configured non-default widths.
  int requestedWidth=Prefs.get(context).getInt("themeWidthPercent",96);
  int bannerWidthPercent=requestedWidth==92?96:requestedWidth;
  int contentHeight=row instanceof BrazilNationalBannerView?(int)BrazilNationalBannerView.HEIGHT+((BrazilNationalBannerView)row).mapSpace:126+(row instanceof TvBroadcastInfoView?((TvBroadcastInfoView)row).mapSpace:insetDp(context));
  WindowManager wm=(WindowManager)context.getSystemService(Context.WINDOW_SERVICE);WindowManager.LayoutParams p=new WindowManager.LayoutParams(context.getResources().getDisplayMetrics().widthPixels*bannerWidthPercent/100,dp(contentHeight)+2*dp(TRAVEL_DP),WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE|WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE,PixelFormat.TRANSLUCENT);p.gravity=(Prefs.get(context).getBoolean("themeTop",false)?Gravity.TOP:Gravity.BOTTOM)|Gravity.CENTER_HORIZONTAL;p.y=dp(32)-dp(TRAVEL_DP);
  try{
   BannerRevealLayout host;if(current instanceof BannerRevealLayout){host=(BannerRevealLayout)current;host.setConfig(TvBannerHost.config(context));host.reveal(activeEffects.animated()?0:1);host.removeAllViews();host.addView(row,new FrameLayout.LayoutParams(-1,-1));wm.updateViewLayout(host,p);}
   else{host=new BannerRevealLayout(context,TvBannerHost.config(context));host.setPadding(0,dp(TRAVEL_DP),0,dp(TRAVEL_DP));host.setClipToPadding(false);host.reveal(activeEffects.animated()?0:1);host.addView(row,new FrameLayout.LayoutParams(-1,-1));wm.addView(host,p);current=host;}
   releaseCivilRadar();
   host.configure(activeEffects,summaryCount>0?BannerTimeline.summaryContentDuration(summaryCount,animated):duration);onFinished=finished;awaiting=row;
   starter=new ViewTreeObserver.OnPreDrawListener(){public boolean onPreDraw(){
    clearStarter();if(current!=host||host.getChildAt(0)!=row)return true;
    // Anchor both drawing and dismissal to the first visible frame, not construction/font loading.
    long presentationStart=android.os.SystemClock.uptimeMillis();
    host.startPresentation(presentationStart);
    long summaryLead=summaryCount>0?host.openingLead():0;
    if(row instanceof NewsBannerView)((NewsBannerView)row).startPresentation(presentationStart+summaryLead,animated);
    else if(row instanceof TvBroadcastInfoView)((TvBroadcastInfoView)row).startPresentation(presentationStart+host.openingLead(),animated);
    else if(row instanceof BrazilNationalBannerView)((BrazilNationalBannerView)row).startPresentation(presentationStart,animated);
    if(activeEffects.animated())animateWipe(host,0,1);
    TvNarration.announce(context,Banner.this,narration,false,narrationSummary);narration="";narrationSummary=java.util.Collections.emptyList();
    long delay=summaryCount>0?summaryLead+BannerTimeline.summaryContentDuration(summaryCount,animated)+(animated?BannerTimeline.WIPE_MS:0):seismicTail>0?duration:Math.max(0,duration-(animated?(activeEffects.animated()?EXIT_MS:BannerTimeline.WIPE_MS):0));
    main.postDelayed(dismiss,delay);return true;
   }};row.getViewTreeObserver().addOnPreDrawListener(starter);confirmGateShowing(activeGateItem);return true;
  }catch(RuntimeException e){forceHideLocal();Prefs.status(context,"Não foi possível exibir sobre outro aplicativo. Confira a permissão.");return false;}
 }
 private void animateWipe(BannerRevealLayout host,float from,float to){clearWipe();wipe=android.animation.ValueAnimator.ofFloat(from,to);wipe.setDuration(to==0?EXIT_MS:activeEffects.entranceMs());wipe.setInterpolator(new android.view.animation.AccelerateDecelerateInterpolator());wipe.addUpdateListener(a->{if(current==host)host.reveal((float)a.getAnimatedValue());});wipe.start();}
 private void clearWipe(){if(wipe!=null){wipe.cancel();wipe.removeAllUpdateListeners();wipe=null;}}
 private void clearStarter(){if(awaiting!=null&&starter!=null&&awaiting.getViewTreeObserver().isAlive())awaiting.getViewTreeObserver().removeOnPreDrawListener(starter);awaiting=null;starter=null;}
 private void clearExit(){if(exitDeadline!=null)main.removeCallbacks(exitDeadline);exitDeadline=null;}
 private void finish(View host,View row){
  if(current!=host||((FrameLayout)host).getChildAt(0)!=row)return;
  Runnable callback=onFinished;GateItem item=activeGateItem;
  forceHideLocal();
  if(callback!=null)callback.run();
  completeGate(item);
 }
 private void dismiss(){
  if(!(current instanceof BannerRevealLayout))return;BannerRevealLayout host=(BannerRevealLayout)current;View row=host.getChildAt(0);if(row==null){GateItem item=activeGateItem;forceHideLocal();completeGate(item);return;}
  if(seismicTail>0&&!mapOnly){
   boolean entered=row instanceof NewsBannerView?((NewsBannerView)row).enterSeismicMapOnly():row instanceof BrazilNationalBannerView&&((BrazilNationalBannerView)row).enterSeismicMapOnly();
   if(entered){
    mapOnly=true;clearWipe();clearExit();host.reveal(1);
    exitDeadline=()->finish(host,row);main.postDelayed(exitDeadline,seismicTail);return;
   }
  }
  if(activeEffects==null||!activeEffects.animated()){
   if(slotAnimated){clearExit();exitDeadline=()->finish(host,row);main.postDelayed(exitDeadline,BannerTimeline.WIPE_MS);}else finish(host,row);return;
  }
  host.exiting();
  clearExit();exitDeadline=()->finish(host,row);main.postDelayed(exitDeadline,EXIT_MS);animateWipe(host,1,0);
 }
 /**
  * Cancelamento explicito do produtor DONO (modo desligado,
  * cinema, cancel/close): retira so os itens desta instancia --
  * pendentes e o ativo -- sem tocar em aviso de outro produtor
  * nem mudar a ordem dos demais. Nao e preempcao: nenhum outro
  * aviso corta este; e o proprio produtor retirando o seu card
  * periodico. finished NAO roda: cancelado nao foi exibido o
  * tempo inteiro, entao nao marca delivered/notice como exibido
  * (chuva interrompida continua elegivel). A fila avanca para o
  * proximo da vez.
  */
 void hide(){
  for(GateItem item:new java.util.ArrayList<>(GATE.pendingValues())){
   if(item.owner!=this)continue;
   if(item.watchdog!=null)main.removeCallbacks(item.watchdog);
   item.completed=true;
   GATE.removePending(item);
  }
  GateItem active=activeGateItem;
  if(active!=null&&!active.completed
   &&GATE.active()!=null&&GATE.active().value==active){
   if(active.watchdog!=null)main.removeCallbacks(active.watchdog);
   hideMosaico();
   forceHideLocal();
   completeGate(active);
  }else if(active==null){
   forceHideLocal();
  }
 }
 /** Encerramento explicito (destruicao/cinema/tela desligada). */
 void forceHide(){
  hideMosaico();
  forceHideLocal();
  completeGate(activeGateItem);
 }
 static void clearGateForDestroy(){GATE.clear();}
 private void forceHideLocal(){stopRainFramePoll();TvNarration.cancel(this);narration="";narrationSummary=java.util.Collections.emptyList();mapOnly=false;seismicTail=0;if(activeEffects!=null)activeEffects.stop();main.removeCallbacks(dismiss);clearStarter();clearWipe();clearExit();onFinished=null;if(current!=null){try{((WindowManager)context.getSystemService(Context.WINDOW_SERVICE)).removeView(current);}catch(RuntimeException ignored){}current=null;}releaseCivilRadar();}
}
