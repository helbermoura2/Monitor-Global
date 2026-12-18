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
 private WeatherForecast.Summary lastWeatherSummary;private boolean mosaicoCinemaAllowed;private Runnable mosaicoCleanup;private android.animation.ValueAnimator wipe;private Runnable exitDeadline,onFinished;private TvEffectsController activeEffects;private boolean slotAnimated,mapOnly,cinemaAllowed;private long seismicTail;private String narration="";private java.util.List<String> narrationSummary=java.util.Collections.emptyList();private View awaiting;private ViewTreeObserver.OnPreDrawListener starter;private final Runnable dismiss=this::dismiss;
 Banner(Context c){context=c;}
 static int insetDp(Context c){return MapInset.insetDp(c);}
 private int dp(int n){return Math.round(n*context.getResources().getDisplayMetrics().density);}
 boolean show(Alert a,boolean demo,boolean replay){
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
  return redirect(event,mode,phrase,summary,null,null,cinemaAllowed,overlay,TvSoundPattern.alert(a,replay));
 }
 /** Regionally monitored M5.0–5.9 uses the genuine seismic bulletin and epicenter
  * map, preserving the original 15s regional slot and seismic 700ms wipe. */
 boolean showRegional(Alert alert,boolean demo,boolean replay){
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
  return redirect(event,mode,phrase,summary,null,null,false,overlay,replay?null:TvSoundPattern.REGIONAL);
 }
 boolean showSummary(java.util.List<Alert> alerts,String day,boolean replay,boolean complete){return showSummary(alerts,day,replay,complete,null);}
 boolean showSummary(java.util.List<Alert> alerts,String day,boolean replay,boolean complete,Runnable finished){return showSummary(alerts,day,replay,complete,null,finished);}
 boolean showSummary(java.util.List<Alert> alerts,String day,boolean replay,boolean complete,DailySeismicTotals totals,Runnable finished){if(suppressed()){if(finished!=null)finished.run();return true;}String phrase=TvNarration.category("Resumo diário.",false,replay);return narrated(showView(new NewsBannerView(context,alerts,day,replay,complete,totals,TvBannerHost.config(context)),0,alerts.size(),finished),phrase,TvNarration.dailySummary(alerts,totals,phrase));}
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
   attachment,TvSoundPattern.WEATHER);
  if(shown&&supplierLive&&event.eventId.equals(mosaicoEventId))
   startRainFramePoll(event.eventId,frameSupplier,duration,
    attachment!=null&&initial!=null?initial.at:0,
    attachment!=null&&initial!=null?initial.source.name():"");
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
  String phrase=TvNarration.category("Chuva.",demo,false);
  java.util.List<String> summary=TvNarration.rainSummary(rain,demo,phrase);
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
  details.rainBriefing=demo?""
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
   eventId("rain",rain==null?"":rain.key()+"-"+rain.at),
   (demo?"TESTE · ":"")+(rain==null?"Chuva":rain.title),
   rain==null?"":rain.rateText+" · "+rain.amountText+" · "+rain.stopText,
   rain==null?"":rain.level,"rain",mode,duration,
   rain==null?System.currentTimeMillis()+duration:rain.expiresAt,
   details);
  boolean shown=redirect(event,mode,phrase,summary,finished,null,false,overlay,
   attachment,TvSoundPattern.RAIN);
  if(shown&&supplierLive&&event.eventId.equals(mosaicoEventId))
   startRainFramePoll(event.eventId,frameSupplier,duration,
    attachment!=null&&initial!=null?initial.at:0,
    attachment!=null&&initial!=null?initial.source.name():"");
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
  long deadline=android.os.SystemClock.uptimeMillis()+Math.max(0,durationMs);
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
 boolean showBrent(BrentQuote quote,DollarQuote dollar,boolean demo,long duration,Runnable finished){
  String phrase=TvNarration.category("Cotações.",demo,false);
  return showMarketRedirect(quote,dollar,demo,duration,finished,phrase,
   ()->narrated(showView(TvBroadcastInfoView.market(context,quote,dollar,demo,TvBannerHost.config(context)),duration,0,finished),phrase,TvNarration.marketSummary(quote,dollar,demo,phrase)));
 }
 boolean showMarket(BrentQuote quote,DollarQuote dollar,MarketState bs,MarketState ds,boolean demo,long duration,Runnable finished){
  String phrase=quote!=null||dollar!=null?TvNarration.category("Cotações.",demo,false):"";
  return showMarketRedirect(quote,dollar,demo,duration,finished,phrase,
   ()->narrated(showView(TvBroadcastInfoView.market(context,quote,dollar,bs,ds,demo,TvBannerHost.config(context)),duration,0,finished),phrase,TvNarration.marketSummary(quote,dollar,demo,phrase)));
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
  return redirect(event,MosaicoProtocol.marketMode(),phrase,
   TvNarration.marketSummary(quote,dollar,demo,phrase),finished,null,false,
   overlay,TvSoundPattern.MARKET);
 }
 /** On-demand Alexa Brent opens the SAME hourly strip immediately, never a second corner window. */
 boolean showMarketPending(long duration,Runnable finished){
  if(suppressed()){if(finished!=null)finished.run();return true;}
  return showView(TvBroadcastInfoView.marketPending(context,TvBannerHost.config(context)),duration,0,finished);
 }
 /** Generic voice responses also use the broadcast lower-third instead of VoiceStatusOverlay. */
 boolean showDailyWeather(String title,String detail,long duration,Runnable finished){
  return narrated(showView(TvBroadcastInfoView.dailyWeather(context,title,detail,TvBannerHost.config(context)),duration,0,finished),"Previsão do tempo.",TvNarration.forecastSummary(title,detail,"Previsão do tempo."));
 }
 boolean showVoiceStatus(String title,String detail,long duration,Runnable finished){
  {TvBroadcastInfoView view=TvBroadcastInfoView.voiceStatus(context,title,detail,TvBannerHost.config(context));view.narratingSource(TvNarration::speaking);return showView(view,duration,0,finished);}
 }
 private WeatherSatelliteClient.Frame ownedCivilRadar;
 boolean showCivilAlert(DefesaCivilSp.Notice notice,WeatherSatelliteClient.Frame radar,long duration,Runnable finished){
  return showCivilAlert(notice,radar,duration,finished,null);
 }
 /** onDisplayed so roda com exibicao CONFIRMADA (ACK_SHOWING do
  *  Mosaico ou overlay assumindo): quem chama nao marca shown sem
  *  isso, e o evento volta na proxima consulta se nada exibiu. */
 boolean showCivilAlert(DefesaCivilSp.Notice notice,WeatherSatelliteClient.Frame radar,long duration,Runnable finished,Runnable onDisplayed){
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
  MosaicoFrameCodec.Attachment attachment=attachFrame(details,radar);
  Runnable cleanup=radar==null?null:radar::close;
  return redirect(civilEvent(notice,"civil_defense",false,false,false,duration,details),
   MosaicoProtocol.civilMode(notice.severity),phrase,summary,finished,cleanup,false,overlay,
   attachment,TvSoundPattern.civil(notice.severity,false,false),onDisplayed);
 }
 private void releaseCivilRadar(){
  if(ownedCivilRadar!=null){ownedCivilRadar.close();ownedCivilRadar=null;}
 }
 boolean showCivilAlert(DefesaCivilSp.Notice notice,long duration,Runnable finished){
  return showCivilAlert(notice,duration,finished,false);
 }
 boolean showCivilAlert(DefesaCivilSp.Notice notice,long duration,Runnable finished,boolean demo){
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
  String phrase=TvNarration.civil(notice,false,true);
  java.util.List<String> summary=TvNarration.civilSummary(notice,false,phrase);
  java.util.function.BooleanSupplier overlay=()->
   narrated(showView(TvBroadcastInfoView.civilAlert(context,notice,false,true,TvBannerHost.config(context)),duration,0,finished),phrase,summary);
  return redirect(civilEvent(notice,"civil_replay",false,true,false,duration),
   MosaicoProtocol.civilMode(notice.severity),phrase,summary,finished,null,false,overlay);
 }
 boolean showCivilPhoneReplay(DefesaCivilSp.Notice notice,long duration,Runnable finished){
  String phrase=TvNarration.civil(notice,false,true);
  java.util.List<String> summary=TvNarration.civilSummary(notice,false,phrase);
  java.util.function.BooleanSupplier overlay=()->
   narrated(showView(TvBroadcastInfoView.civilPhoneReplay(context,notice,TvBannerHost.config(context)),duration,0,finished),phrase,summary);
  return redirect(civilEvent(notice,"civil_phone_replay",false,true,true,duration),
   MosaicoProtocol.civilMode(notice.severity),phrase,summary,finished,null,false,overlay);
 }
 boolean showSatellite(WeatherSatelliteClient.Frame frame,String status,long duration,Runnable finished){
  return showView(TvBroadcastInfoView.satellite(context,ArgosMapFrames.from(frame),status,TvBannerHost.config(context)),duration,0,finished);
 }
 boolean showHailForecast(NationalStormClient.Risk risk,BrazilGeoStates.State state,InfraredPlan.Scope scope,WeatherSatelliteClient.Frame radar,long duration,Runnable finished){
  String phrase=TvNarration.category("Possibilidade de granizo.",false,false);
  java.util.List<String> summary=TvNarration.stormPointSummary(context,"frag_civil_granizo",state,risk.lat,risk.lon,phrase);
  java.util.function.BooleanSupplier overlay=()->{
   TvBroadcastInfoView view=TvBroadcastInfoView.hailForecast(context,risk.lat,risk.lon,risk.models,risk.at,scope,ArgosMapFrames.from(radar),TvBannerHost.config(context));
   view.forecastStateLines(WeatherBroadcastCartography.stateLines(context,scope));
   return narrated(showView(view,duration,0,finished),phrase,summary);
  };
  MosaicoEventDetails details=MosaicoEventDetails.stormHail(risk,radar!=null);
  MosaicoFrameCodec.Attachment attachment=attachFrame(details,radar);
  MosaicoProtocol.Event event=new MosaicoProtocol.Event(eventId("storm_hail",state.uf+"-"+risk.at),
   "Possibilidade de granizo",state.name+"/"+state.uf+" · modelo "+risk.models+" · "+BrDates.time(risk.at),
   "hail","storm_hail",MosaicoProtocol.stormMode(),duration,System.currentTimeMillis()+duration,
   details);
  return redirect(event,MosaicoProtocol.stormMode(),phrase,summary,finished,null,false,overlay,
   attachment);
 }
 boolean showPotentialForecast(NationalStormClient.Potential point,BrazilGeoStates.State state,InfraredPlan.Scope scope,WeatherSatelliteClient.Frame radar,long duration,Runnable finished){
  String phrase=TvNarration.category("Storm Tracker.",false,false);
  java.util.List<String> summary=TvNarration.stormPointSummary(context,"frag_potencial_severo",state,point.lat,point.lon,phrase);
  java.util.function.BooleanSupplier overlay=()->{
   TvBroadcastInfoView view=TvBroadcastInfoView.potentialForecast(context,point.lat,point.lon,point.models,point.at,scope,ArgosMapFrames.from(radar),TvBannerHost.config(context));
   view.forecastStateLines(WeatherBroadcastCartography.stateLines(context,scope));
   return narrated(showView(view,duration,0,finished),phrase,summary);
  };
  MosaicoEventDetails details=MosaicoEventDetails.stormPotential(point,radar!=null);
  MosaicoFrameCodec.Attachment attachment=attachFrame(details,radar);
  MosaicoProtocol.Event event=new MosaicoProtocol.Event(eventId("storm_potential",state.uf+"-"+point.at),
   "Storm Tracker · potencial severo",state.name+"/"+state.uf+" · "+point.label(),
   "severe_potential","storm_potential",MosaicoProtocol.stormMode(),duration,System.currentTimeMillis()+duration,
   details);
  return redirect(event,MosaicoProtocol.stormMode(),phrase,summary,finished,null,false,overlay,
   attachment);
 }
 boolean showStormObservation(WeatherSatelliteClient.Frame frame,NationalStormClient.Potential potential,long duration,Runnable finished){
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
  MosaicoFrameCodec.Attachment attachment=attachFrame(details,frame);
  MosaicoProtocol.Event event=new MosaicoProtocol.Event(
   eventId("storm_observation",String.valueOf(frame==null?0:frame.at)),
   hail?"Storm Tracker · possibilidade de granizo":"Storm Tracker · núcleo de tempestade",
   detail,hail?"hail":"storm","storm_observation",MosaicoProtocol.stormMode(),duration,
   System.currentTimeMillis()+duration,details);
  return redirect(event,MosaicoProtocol.stormMode(),phrase,summary,finished,null,false,overlay,
   attachment);
 }
 boolean showWeatherObservation(NationalStormClient.Observation point,InfraredPlan.Scope scope,WeatherSatelliteClient.Frame radar,NationalStormClient.Potential potential,long duration,Runnable finished){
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
  MosaicoFrameCodec.Attachment attachment=attachFrame(details,radar);
  MosaicoProtocol.Event event=new MosaicoProtocol.Event(
   eventId("storm_observation",point.state.uf+"-"+point.end),
   point.title(),point.state.name+"/"+point.state.uf,
   point.kind==null?"storm":point.kind.name().toLowerCase(java.util.Locale.ROOT),
   "storm_observation",MosaicoProtocol.stormMode(),duration,System.currentTimeMillis()+duration,
   details);
  return redirect(event,MosaicoProtocol.stormMode(),phrase,summary,finished,null,false,overlay,
   attachment);
 }
 boolean showEffectsDemo(TvEffectsController.EffectsCategory category){return showView(TvEffectsDemo.create(context,category),TvEffectsDemo.duration(category),category==TvEffectsController.EffectsCategory.SUMMARY?2:0,null);}
 boolean showIconFixtureDemo(int fixture){return showView(TvEffectsDemo.createIconFixture(context,fixture),TvEffectsDemo.iconFixtureDuration(fixture),0,null);}
 boolean applyCinemaMode(){
  if(mosaicoEventId!=null&&!mosaicoCinemaAllowed){hideMosaico();return true;}
  if(current==null||cinemaAllowed)return false;hide();return true;
 }
 View activeView(){return current;}
 /** Tela ocupada: overlay local ou evento redirecionado ao Mosaico. */
 boolean presenting(){return current!=null||mosaicoEventId!=null;}
 boolean mosaicoActive(){return mosaicoEventId!=null;}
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
  * no ACK_SHOWING; dispensado no Mosaico, ela para e nao recomeca.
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
  boolean critical=event.critical;
  java.util.concurrent.atomic.AtomicBoolean displayed=new java.util.concurrent.atomic.AtomicBoolean();
  Runnable confirmDisplayed=()->{
   if(onDisplayed!=null&&displayed.compareAndSet(false,true))onDisplayed.run();
  };
  // Som: ligado ou critico toca na hora, sem esperar ack. Desligado e
  // nao critico so toca com exibicao confirmada (ack do Mosaico ou
  // overlay assumindo); tarja suprimida = silencio.
  boolean soundNow=sound!=null&&OverlayMode.sound(context,critical)==OverlayMode.Sound.NOW;
  if(mode==MosaicoProtocol.Mode.NONE){
   if(attachment!=null)attachment.close();
   // Nao redireciona nesta fase: overlay so se ligado ou critico; senao
   // suprime sem narrar nem tocar, encerrando como exibido p/ fila avancar.
   if(OverlayMode.allowsOverlay(context,critical)){
    boolean shown=overlay.getAsBoolean();
    if(shown){confirmDisplayed.run();if(sound!=null)TvSounds.play(context,sound);}
    return shown;
   }
   if(cleanup!=null)cleanup.run();
   if(finished!=null)finished.run();
   return true;
  }
  if(CinemaMode.enabled(context)&&!cinemaAllowed){
   if(attachment!=null)attachment.close();
   boolean shown=overlay.getAsBoolean();
   if(shown){confirmDisplayed.run();if(sound!=null)TvSounds.play(context,sound);}
   return shown;
  }
  if(soundNow)TvSounds.play(context,sound);
  // Evento novo desta instancia substitui o anterior no Mosaico
  // (ACK_DONE replaced do antigo), sem HIDE no meio para o L nao expandir.
  mosaicoEventId=event.eventId;
  mosaicoCinemaAllowed=cinemaAllowed;
  mosaicoCleanup=cleanup;
  boolean sent=MosaicoSinkClient.get(context).tryShow(event,mode,new MosaicoSinkClient.Callback(){
   @Override public void onShowing(){
    if(event.eventId.equals(mosaicoEventId)){
     confirmDisplayed.run();
     if(sound!=null&&!soundNow)TvSounds.play(context,sound);
     TvNarration.announce(context,Banner.this,phrase,false,summary);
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
     if(cleanup!=null)cleanup.run();
     if(finished!=null)finished.run();
     return;
    }
    boolean shown=overlay.getAsBoolean();
    if(shown){confirmDisplayed.run();if(sound!=null&&!soundNow)TvSounds.play(context,sound);}
    if(!shown&&finished!=null)finished.run();
   }
   @Override public void onDone(String reason){
    if(!event.eventId.equals(mosaicoEventId)){if(cleanup!=null)cleanup.run();return;}
    mosaicoEventId=null;mosaicoCleanup=null;
    TvNarration.cancel(Banner.this);
    if(cleanup!=null)cleanup.run();
    if(!"replaced".equals(reason)&&finished!=null)finished.run();
   }
  },attachment);
  if(sent)return true;
  // Nao saiu: a posse do snapshot volta para ca e ele e reciclado;
  // o overlay usa o frame original, como hoje.
  if(attachment!=null)attachment.close();
  mosaicoEventId=null;mosaicoCleanup=null;
  if(!OverlayMode.allowsOverlay(context,critical)){
   if(cleanup!=null)cleanup.run();
   if(finished!=null)finished.run();
   return true;
  }
  boolean shown=overlay.getAsBoolean();
  if(shown){confirmDisplayed.run();if(sound!=null&&!soundNow)TvSounds.play(context,sound);}
  return shown;
 }
 /** Preempcao explicita: HIDE_EVENT, sem finished (semantica do hide atual). */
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
 void clearMapOnly(){if(mapOnly)hide();}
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
  // Overlay local assumindo a tela (resumo, cotacoes, boletim, fallback de
  // outro evento): preempta o evento redirecionado desta instancia.
  hideMosaico();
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
   }};row.getViewTreeObserver().addOnPreDrawListener(starter);return true;
  }catch(RuntimeException e){hide();Prefs.status(context,"Não foi possível exibir sobre outro aplicativo. Confira a permissão.");return false;}
 }
 private void animateWipe(BannerRevealLayout host,float from,float to){clearWipe();wipe=android.animation.ValueAnimator.ofFloat(from,to);wipe.setDuration(to==0?EXIT_MS:activeEffects.entranceMs());wipe.setInterpolator(new android.view.animation.AccelerateDecelerateInterpolator());wipe.addUpdateListener(a->{if(current==host)host.reveal((float)a.getAnimatedValue());});wipe.start();}
 private void clearWipe(){if(wipe!=null){wipe.cancel();wipe.removeAllUpdateListeners();wipe=null;}}
 private void clearStarter(){if(awaiting!=null&&starter!=null&&awaiting.getViewTreeObserver().isAlive())awaiting.getViewTreeObserver().removeOnPreDrawListener(starter);awaiting=null;starter=null;}
 private void clearExit(){if(exitDeadline!=null)main.removeCallbacks(exitDeadline);exitDeadline=null;}
 private void finish(View host,View row){if(current!=host||((FrameLayout)host).getChildAt(0)!=row)return;Runnable callback=onFinished;hide();if(callback!=null)callback.run();}
 private void dismiss(){
  if(!(current instanceof BannerRevealLayout))return;BannerRevealLayout host=(BannerRevealLayout)current;View row=host.getChildAt(0);if(row==null){hide();return;}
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
 void hide(){stopRainFramePoll();hideMosaico();TvNarration.cancel(this);narration="";narrationSummary=java.util.Collections.emptyList();mapOnly=false;seismicTail=0;if(activeEffects!=null)activeEffects.stop();main.removeCallbacks(dismiss);clearStarter();clearWipe();clearExit();onFinished=null;if(current!=null){try{((WindowManager)context.getSystemService(Context.WINDOW_SERVICE)).removeView(current);}catch(RuntimeException ignored){}current=null;}releaseCivilRadar();}
}

