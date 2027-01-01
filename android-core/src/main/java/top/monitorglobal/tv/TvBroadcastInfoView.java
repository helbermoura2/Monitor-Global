package top.monitorglobal.tv;

import android.content.Context;
import android.graphics.*;
import android.os.SystemClock;
import android.view.View;
import java.util.Locale;

/** The SAME broadcast geometry as seismic Breaking News, but no fake seismic Alert.
 * Weather / satellite map above AO VIVO, Brent + USD/BRL in the lower-third.
 * Informational banners stay silent and preserve the existing timers.
 *
 * Promoted to the shared android-core (civil/rain/storm content phase):
 * the Argos TV overlay and Mosaico TV draw this exact view, so the strip
 * inside Mosaico carries the same information as the Argos tarja. Host
 * decisions arrive through ArgosBannerConfig (effects, map placement and
 * size, weather-map toggle, frame diagnostics); map frames arrive as the
 * pure ArgosMapFrame model. The core reads no host preferences.
 */
final class TvBroadcastInfoView extends View implements BannerScene {
 static final int WEATHER=1,BRENT=2,SATELLITE=3,RAIN=4,VOICE_STATUS=5,CIVIL_ALERT=6,STORM_FORECAST=7,WEATHER_OBSERVATION=8,POTENTIAL_FORECAST=9,CGE=10;
 private final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
 private final Typeface brand,data;
 private final int kind,accent,foreground,background;
 private final RainForecast.Summary rain;
 private final RainBannerContent rainFacts;
 private final WeatherForecast.Summary weather;
 private final BrentQuote brent;
 private final DollarQuote dollar;private MarketState brentSession,dollarSession;
 private boolean brentChanged=true,dollarChanged=true,temperatureChanged=true,rainStateChanged;
 private String weatherTrend="";
 // Conteudo do ticker que no overlay vem do cache do Argos
 // (briefing IA + outlook) e da comparacao com o boletim
 // anterior (tendencia): o host injeta os textos reais do
 // evento para a tarja pronta sair INTEIRA, sem enxugar.
 private String injectedBriefing="",injectedOutlook="",injectedTrend="";
 // Analise IA da chuva vinda do evento (cache "rain" do Argos):
 // no processo do host o cache local e vazio e o ticker da
 // chuva perdia temperatura/sensacao/analise; injetada, a
 // tarja no L e inteira, igual a normal.
 private String injectedRainBriefing="";
 // Contexto de sessao do mercado vindo do evento (ticker da
 // tarja normal de cotacoes), rolado no ticker do L.
 private String injectedMarketContext="";
 private boolean brentStateChanged,dollarStateChanged,voiceChanged;
 private DefesaCivilSp.Notice civilNotice;
 private boolean civilReplay,civilFromPhone;
 private android.text.StaticLayout civilMessage;
 private boolean civilMessageScrolls;
 // Edge fade for the scrolling civil message, same DST_IN technique as the footer ticker.
 private final Paint civilFadePaint=new Paint(Paint.ANTI_ALIAS_FLAG);
 private final PorterDuffXfermode civilFadeMask=new PorterDuffXfermode(PorterDuff.Mode.DST_IN);
 private final LinearGradient civilFadeLeading=new LinearGradient(190f,0f,209f,0f,new int[]{0x00ffffff,0xffffffff},null,Shader.TileMode.CLAMP);
 private final LinearGradient civilFadeTrailing=new LinearGradient(793f,0f,812f,0f,new int[]{0xffffffff,0x00ffffff},null,Shader.TileMode.CLAMP);
 private boolean marketPending;private String voiceTitle="",voiceDetail="";
 // Voice bars move only while narration really plays (host-injected).
 private java.util.function.BooleanSupplier narrating=()->false;
 void narratingSource(java.util.function.BooleanSupplier source){if(source!=null)narrating=source;}
 // Cotacao no L: tarja inferior so "COTAÇÕES" (valores na lateral).
 private boolean marketHeadlineOnly;
 boolean marketHeadlineOnly(){return marketHeadlineOnly;}
 // Serie real (dolar) atras do titulo COTAÇÕES e sinal real do
 // Brent p/ seta do icone: nenhum valor repetido na tarja do L.
 private double[] headlineSeries=new double[0];
 private int headlineDirection;
 @Override public double[] marketSeries(){return headlineSeries;}
 int marketDirection(){return headlineDirection;}
 // Mutavel desde a Fase 3 r2: o placeholder reserva o inset e
 // setMapFrame troca a imagem quando o frame real chega, sem re-entrada.
 private ArgosMapFrame satellite;
 // Mapa animado (item 3): sequencia saneada (2..6 frames) ou vazia
 // no caminho de sempre (frame unico). satellite continua sendo o
 // frame mais novo: ancora do last-good, do cabecalho e do ticker;
 // so o inset anima, com o horario do footer avancando por frame.
 private java.util.List<ArgosMapFrame> mapSequence=
  java.util.Collections.emptyList();
 private long mapSequenceStart;
 private java.util.function.Supplier<ArgosMapFrame> weatherSatellite;
 private final BroadcastIcons.Icon[] weatherIcons=new BroadcastIcons.Icon[4];
 private java.util.function.BooleanSupplier weatherMapLoading=()->false;
 private ArgosMapFrame mapFrameRoot;private long mapFrameStart;
 /**
  * Fase 3 r2: troca o frame do inset sem re-entrada (so invalidate).
  * Last-good: at menor que o do frame na tela e recusado. Os fatos do
  * nucleo observado (pico/movimento/granizo/lugar) sobrevivem a troca:
  * a imagem que chega nao os carrega. forecastScope acompanha o scope
  * real do frame novo. Sem inset reservado (mapSpace 0) nao aceita.
  */
 boolean setMapFrame(ArgosMapFrame frame){
  if(frame==null||mapSpace<=0)return false;
  if(!ArgosTarja.mapFrameAccepts(satellite==null?0:satellite.at,frame.at))
   return false;
  if(satellite!=null&&satellite.isStorm()&&!frame.isStorm()){
   frame.stormPeakDbz=satellite.stormPeakDbz;
   frame.stormPreviousAt=satellite.stormPreviousAt;
   frame.stormMovementText=satellite.stormMovementText;
   frame.stormHailSignal=satellite.stormHailSignal;
   frame.stormPlace=satellite.stormPlace;
  }
  satellite=frame;
  if(forecastScope!=null&&frame.scope!=null)forecastScope=frame.scope;
  // Frame unico mais novo encerra a sequencia (host antigo intacto);
  // os bitmaps dela sao do core e sao liberados, exceto um eventual
  // bitmap compartilhado com o frame que entra.
  retireMapSequence(frame.image);
  invalidate();
  return true;
 }
 /**
  * Mapa animado estilo Moji: sequencia de frames compostos (ver
  * ArgosMapSequence para timeline, fases e posse dos bitmaps).
  * Chega tarde e opcional, sem re-entrada: a tarja e o frame unico
  * ja estao na tela. Last-good pelo frame mais novo; reentrega da
  * mesma sequencia nao reinicia o loop. Um frame so equivale a
  * setMapFrame. Sem inset reservado nao aceita.
  */
 boolean setMapSequence(java.util.List<ArgosMapFrame> delivered){
  if(mapSpace<=0||delivered==null)return false;
  java.util.List<ArgosMapFrame> frames=ArgosMapSequence.sanitize(delivered);
  if(frames.isEmpty())return false;
  if(frames.size()==1)return setMapFrame(frames.get(0));
  ArgosMapFrame newest=frames.get(frames.size()-1);
  if(!ArgosTarja.mapFrameAccepts(satellite==null?0:satellite.at,newest.at)){
   recycleDelivered(delivered,mapSequence);
   return false;
  }
  if(ArgosMapSequence.sameSequence(mapSequence,frames)){
   recycleDelivered(delivered,mapSequence);
   return true;
  }
  for(ArgosMapFrame frame:frames)downscaleForSequence(frame);
  if(satellite!=null&&satellite.isStorm()&&!newest.isStorm()){
   newest.stormPeakDbz=satellite.stormPeakDbz;
   newest.stormPreviousAt=satellite.stormPreviousAt;
   newest.stormMovementText=satellite.stormMovementText;
   newest.stormHailSignal=satellite.stormHailSignal;
   newest.stormPlace=satellite.stormPlace;
  }
  java.util.List<ArgosMapFrame> replaced=mapSequence;
  mapSequence=frames;
  mapSequenceStart=SystemClock.uptimeMillis();
  satellite=newest;
  if(forecastScope!=null&&newest.scope!=null)forecastScope=newest.scope;
  recycleFrames(replaced,frames);
  recycleDelivered(delivered,frames);
  invalidate();
  return true;
 }
 /** Libera a sequencia (bitmaps reciclados, menos o mais novo, que
  *  fica na tela como frame unico parado). */
 void clearMapSequence(){
  if(mapSequence.isEmpty())return;
  retireMapSequence(satellite==null?null:satellite.image);
  invalidate();
 }
 private void retireMapSequence(Bitmap keep){
  if(mapSequence.isEmpty())return;
  java.util.List<ArgosMapFrame> replaced=mapSequence;
  mapSequence=java.util.Collections.emptyList();
  for(ArgosMapFrame frame:replaced)
   if(frame.image!=null&&frame.image!=keep&&!frame.image.isRecycled())
    frame.image.recycle();
 }
 private static void recycleFrames(java.util.List<ArgosMapFrame> frames,
                                   java.util.List<ArgosMapFrame> keep){
  java.util.Set<Bitmap> kept=java.util.Collections.newSetFromMap(
   new java.util.IdentityHashMap<>());
  for(ArgosMapFrame frame:keep)if(frame.image!=null)kept.add(frame.image);
  for(ArgosMapFrame frame:frames)
   if(frame.image!=null&&!kept.contains(frame.image)
       &&!frame.image.isRecycled())frame.image.recycle();
 }
 /** Bitmaps entregues que nao entraram (duplicados, alem do teto,
  *  sequencia recusada/repetida) tambem sao do core: libera. */
 private void recycleDelivered(java.util.List<ArgosMapFrame> delivered,
                               java.util.List<ArgosMapFrame> keep){
  java.util.List<ArgosMapFrame> kept=new java.util.ArrayList<>(keep);
  if(satellite!=null)kept.add(satellite);
  recycleFrames(delivered,kept);
 }
 /** Teto de memoria do Fire Stick: aresta maxima de 512 px. */
 private static void downscaleForSequence(ArgosMapFrame frame){
  Bitmap image=frame.image;
  if(image==null||image.isRecycled())return;
  int edge=Math.max(image.getWidth(),image.getHeight());
  if(edge<=ArgosMapSequence.MAX_EDGE_PX)return;
  float ratio=ArgosMapSequence.MAX_EDGE_PX/(float)edge;
  Bitmap scaled=Bitmap.createScaledBitmap(image,
   Math.max(1,Math.round(image.getWidth()*ratio)),
   Math.max(1,Math.round(image.getHeight()*ratio)),true);
  if(scaled!=image){frame.image=scaled;image.recycle();}
 }
 private boolean sequenceAnimating(){
  if(mapSequence.size()<2)return false;
  TvEffectsController.EffectsMode mode=effects.bodyMode();
  if(mode==TvEffectsController.EffectsMode.OFF)return false;
  // SOFT: uma passada e para no mais novo -- sem redraw eterno.
  return mode==TvEffectsController.EffectsMode.FULL
   ||SystemClock.uptimeMillis()-mapSequenceStart
     <ArgosMapSequence.cycleMs(mapSequence.size());
 }
 void satelliteSource(java.util.function.Supplier<ArgosMapFrame> source){satelliteSource(source,()->false);}
 void satelliteSource(java.util.function.Supplier<ArgosMapFrame> source,java.util.function.BooleanSupplier loading){weatherSatellite=source;weatherMapLoading=loading;invalidate();}
 private final String satelliteStatus;
 private final boolean demo,mapBelow;
 final int mapSpace;
   private long marketSecond=Long.MIN_VALUE;private long started,clockMinute=Long.MIN_VALUE;private String clockText="--:--";
 private float mapReveal=1;
 private long iconOpeningDelay;
 private String ticker,tickerDisplay="",tickerSource="";private final String baseTicker;
 private final Path outline=new Path(),telegramPlane=new Path();
 private final float[] identityWidths=new float[2],identityTextWidths=new float[2];
 private boolean running;
 private final boolean animate;
 private boolean motionEnabled(){return animate&&effects.animated();}
 final TvEffectsController effects;
 private ArgosMapFrame fadingFrame;private long imageReadyAt=-1;

 private final ArgosBannerConfig config;
 private final StripGeometry geo;
 private TvBroadcastInfoView(Context c,int kind,RainForecast.Summary rain,WeatherForecast.Summary weather,
                             BrentQuote brent,DollarQuote dollar,ArgosMapFrame satellite,
                             String status,boolean demo,ArgosBannerConfig config){
  super(c);OfficialArgosLogo.prepare(c);
  this.config=config==null?ArgosBannerConfig.defaults(c):config;geo=this.config.stripGeometry();
  effects=new TvEffectsController(kind==WEATHER?TvEffectsController.EffectsCategory.WEATHER:kind==RAIN?TvEffectsController.EffectsCategory.RAIN:kind==BRENT?TvEffectsController.EffectsCategory.MARKET:kind==SATELLITE?TvEffectsController.EffectsCategory.SATELLITE:kind==CIVIL_ALERT?TvEffectsController.EffectsCategory.CIVIL:kind==CGE?TvEffectsController.EffectsCategory.CGE:TvEffectsController.EffectsCategory.VOICE,false,demo,TvEffectsController.fromConfig(this.config.effectsMode()),this.config.frameListener(),geo);
  animate=effects.animated();this.kind=kind;this.rain=rain;this.rainFacts=kind==RAIN?new RainBannerContent(rain):null;this.weather=weather;this.brent=brent;this.dollar=dollar;
  brentSession=brent==null?closedBrentOrUnknown():brent.session;dollarSession=dollar==null?MarketState.unknown():dollar.session;
  this.satellite=satellite;this.satelliteStatus=status==null?"":status;this.demo=demo;
  this.mapBelow=this.config.mapBelow();
  this.mapSpace=kind==BRENT||kind==VOICE_STATUS||((kind==CIVIL_ALERT||kind==CGE)&&satellite==null)||((kind==WEATHER_OBSERVATION||kind==POTENTIAL_FORECAST)&&satellite==null)||(kind==WEATHER||kind==RAIN)&&satellite==null&&!this.config.weatherMapEnabled()?0:this.config.mapSpace();
  brand=OledNewsChrome.titleFont(null);
  data=OledNewsChrome.regularFont();
  accent=this.config.accentColor();
  foreground=OledNewsChrome.INK;
  background=OledNewsChrome.OLED;
  outline.addRoundRect(0,24,960,126,new float[]{0,0,0,0,8,8,8,8},Path.Direction.CW);
  // Match NewsBannerView's alternating site/Telegram footer exactly.
  p.setTypeface(brand);p.setTextSize(15);
  identityTextWidths[0]=p.measureText("argosorbis.com.br");
  identityTextWidths[1]=p.measureText("@argosorbis");
  identityWidths[0]=(float)Math.ceil(identityTextWidths[0])+12;
  identityWidths[1]=(float)Math.ceil(identityTextWidths[1])+34;
  telegramPlane.moveTo(-5.5f,-.5f);telegramPlane.lineTo(5,-4.5f);
  telegramPlane.lineTo(3,5);telegramPlane.lineTo(-.5f,2);
  telegramPlane.lineTo(2.5f,-1.5f);telegramPlane.lineTo(-2,1);telegramPlane.close();
  if(kind==RAIN){ticker=(demo?"SIMULAÇÃO FICTÍCIA · ":"")+rainFacts.accessible;
  }else if(kind==WEATHER){
   StringBuilder t=new StringBuilder(demo?"SIMULAÇÃO FICTÍCIA · ":"");
   t.append("CONDIÇÃO ESTIMADA: ").append(WeatherConditionDisplay.headline(weather,rain));
   if(weather!=null)t.append(" · MODELO HORÁRIO: ").append(weather.condition).append(" · ").append(weather.temperature)
      .append(" · ").append(weather.humidity).append(" · ").append(weather.wind).append(" · Rajadas ").append(weather.gustValue);
   if(rain!=null&&rain.state.equals("evidence"))t.append(" · ").append(rain.title).append(" · ").append(rain.stopText);
   else if(rain!=null)t.append(" · CHUVA POR MINUTO: ").append(rain.title).append(" · ").append(rain.amountText);
   t.append(" · ").append(WeatherConditionDisplay.sourceNote(weather,rain));
   t.append(" · Modelos meteorológicos; não representam observação direta do céu");
   ticker=t.toString();
  }else{
   if(kind==BRENT){
    String v=brent==null?"indisponível":"US$ "+amount(brent.price);
    String usd=dollar==null?"indisponível":"R$ "+fxAmount(dollar.price);
    ticker=(demo?"SIMULAÇÃO · NÃO É COTAÇÃO REAL · ":"")+"BRENT: "+v+
      (brent!=null?" · ref. "+BrentQuote.clock(brent.at):"")+"     •     DÓLAR USD/BRL: "+usd+
      (dollar!=null?" · "+(dollar.percent==null?"Variação indisponível":(dollar.percent>=0?"+":"")+amount(dollar.percent)+"%")+" · ref. "+BrentQuote.clock(dollar.at):"")+
      "     •     Variação sobre o fechamento anterior · Fonte: Yahoo Finance · dados podem sofrer atraso";
   }else{
    ticker=(satellite!=null?(satellite.isStorm()?stormHeadline(satellite)+" · "+satellite.stormPlace+" · "+satellite.stormMovementText+" · ":satellite.isRadar()?(satellite.satelliteBase?"SATÉLITE + RADAR · ":"RADAR OBSERVADO · "):"SATÉLITE GOES-EAST · ")+satellite.credit()+" · "+InfraredPlan.timing(satellite.at,System.currentTimeMillis())+
      (satellite.isRadar()?" · "+satellite.radarUnits():" · Infravermelho não mede intensidade da chuva"):"MAPA METEOROLÓGICO · "+this.satelliteStatus);
   }
  }
  if(kind==WEATHER||kind==RAIN){int[] icons=kind==RAIN?new int[]{BroadcastIcons.Icon.RAIN,BroadcastIcons.Icon.DROP,BroadcastIcons.Icon.RAIN,BroadcastIcons.Icon.HOURGLASS}:new int[]{BroadcastIcons.conditionIcon(weather==null?"":weather.conditionKey),BroadcastIcons.Icon.DROP,BroadcastIcons.Icon.WIND,BroadcastIcons.Icon.GUST};for(int i=0;i<4;i++){weatherIcons[i]=new BroadcastIcons.Icon(c,icons[i]);weatherIcons[i].layout(0,0,24,24);}}
  baseTicker=ticker;
  if(kind==WEATHER||kind==RAIN)refreshBriefing();
  setContentDescription((demo?"Teste fictício. ":"")+baseTicker+" · "+ticker);
  setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
 }
 // Compatibility factories without explicit config (tests/fixtures):
 // strip defaults, as ArgosBannerConfig.defaults. Production hosts pass
 // their config so effects/map placement match the overlay exactly.
 static TvBroadcastInfoView weather(Context c,RainForecast.Summary rain,WeatherForecast.Summary weather,boolean demo){
  return weather(c,rain,weather,demo,ArgosBannerConfig.defaults(c));
 }
 static TvBroadcastInfoView rain(Context c,RainForecast.Summary rain,WeatherForecast.Summary weather,boolean demo){
  return rain(c,rain,weather,demo,ArgosBannerConfig.defaults(c));
 }
 static TvBroadcastInfoView market(Context c,BrentQuote brent,DollarQuote dollar,boolean demo){
  return market(c,brent,dollar,demo,ArgosBannerConfig.defaults(c));
 }
 static TvBroadcastInfoView market(Context c,BrentQuote b,DollarQuote d,MarketState bs,MarketState ds,boolean demo){
  return market(c,b,d,bs,ds,demo,ArgosBannerConfig.defaults(c));
 }
 static TvBroadcastInfoView marketPending(Context c){return marketPending(c,ArgosBannerConfig.defaults(c));}
 /**
  * Variante minima da tarja oficial de mercado para o L: mesmo
  * chrome oficial (abas, logo animado, relogio, ticker), corpo so
  * "COTAÇÕES" -- nenhum valor repetido, porque o painel
  * dolar/Brent mora na lateral. Nao e peca nova generica: e a
  * mesma view de mercado sem as colunas de preco.
  */
 static TvBroadcastInfoView marketHeadline(Context c,boolean demo,ArgosBannerConfig config){
  return marketHeadline(c,demo,config,null,0);
 }
 /** Mesma tarja minima, com a serie real do dolar desenhando o
  *  grafico de area vivo atras do titulo e o sinal real do Brent
  *  na seta; valores continuam so na lateral do L. Serie vazia =
  *  nenhum grafico (vazio honesto). */
 static TvBroadcastInfoView marketHeadline(Context c,boolean demo,
                                           ArgosBannerConfig config,
                                           double[] dollarSeries,
                                           int brentDirection){
  TvBroadcastInfoView v=new TvBroadcastInfoView(c,BRENT,null,null,null,null,null,null,demo,config);
  v.marketHeadlineOnly=true;v.marketSecond=Long.MIN_VALUE;
  v.headlineSeries=DollarQuote.cleanSeries(dollarSeries);
  v.headlineDirection=brentDirection>0?1:brentDirection<0?-1:0;
  v.refreshMarket();return v;
 }
 static TvBroadcastInfoView dailyWeather(Context c,String title,String detail){
  return dailyWeather(c,title,detail,ArgosBannerConfig.defaults(c));
 }
 static TvBroadcastInfoView voiceStatus(Context c,String title,String detail){
  return voiceStatus(c,title,detail,ArgosBannerConfig.defaults(c));
 }
 static TvBroadcastInfoView civilAlert(Context c,DefesaCivilSp.Notice notice){
  return civilAlert(c,notice,ArgosBannerConfig.defaults(c));
 }
 static TvBroadcastInfoView civilAlert(Context c,DefesaCivilSp.Notice notice,boolean demo){
  return civilAlert(c,notice,demo,ArgosBannerConfig.defaults(c));
 }
 static TvBroadcastInfoView civilAlert(Context c,DefesaCivilSp.Notice notice,boolean demo,boolean replay){
  return civilAlert(c,notice,demo,replay,ArgosBannerConfig.defaults(c));
 }
 static TvBroadcastInfoView civilPhone(Context c,DefesaCivilSp.Notice notice,boolean simulated){
  return civilPhone(c,notice,simulated,ArgosBannerConfig.defaults(c));
 }
 static TvBroadcastInfoView civilPhoneReplay(Context c,DefesaCivilSp.Notice notice){
  return civilPhoneReplay(c,notice,ArgosBannerConfig.defaults(c));
 }
 static TvBroadcastInfoView satelliteDemo(Context c){return satelliteDemo(c,ArgosBannerConfig.defaults(c));}
 static TvBroadcastInfoView satellite(Context c,ArgosMapFrame frame,String message){
  return satellite(c,frame,message,ArgosBannerConfig.defaults(c));
 }
 static TvBroadcastInfoView weather(Context c,RainForecast.Summary rain,WeatherForecast.Summary weather,boolean demo,ArgosBannerConfig config){
  return weather(c,rain,weather,demo,config,null);
 }
 static TvBroadcastInfoView weather(Context c,RainForecast.Summary rain,WeatherForecast.Summary weather,boolean demo,ArgosBannerConfig config,ArgosMapFrame frame){
  return new TvBroadcastInfoView(c,WEATHER,rain,weather,null,null,frame,null,demo,config);
 }
 static TvBroadcastInfoView rain(Context c,RainForecast.Summary rain,WeatherForecast.Summary weather,boolean demo,ArgosBannerConfig config){return rain(c,rain,weather,demo,config,null);}
 static TvBroadcastInfoView rain(Context c,RainForecast.Summary rain,WeatherForecast.Summary weather,boolean demo,ArgosBannerConfig config,ArgosMapFrame frame){return new TvBroadcastInfoView(c,RAIN,rain,weather,null,null,frame,null,demo,config);}
 static TvBroadcastInfoView market(Context c,BrentQuote brent,DollarQuote dollar,boolean demo,ArgosBannerConfig config){
  TvBroadcastInfoView v=new TvBroadcastInfoView(c,BRENT,null,null,brent,dollar,null,null,demo,config);v.refreshMarket();return v;
 }
 private static MarketState closedBrentOrUnknown(){MarketState state=MarketState.brentRegular(System.currentTimeMillis());return state.closed()?state:MarketState.unknown();}
 static TvBroadcastInfoView market(Context c,BrentQuote b,DollarQuote d,MarketState bs,MarketState ds,boolean demo,ArgosBannerConfig config){TvBroadcastInfoView v=market(c,b,d,demo,config);if(bs!=null)v.brentSession=bs;if(ds!=null)v.dollarSession=ds;v.marketSecond=Long.MIN_VALUE;v.refreshMarket();return v;}
 private String variationText(Double value){return value==null?"Variação indisponível":(value>=0?"+":"")+amount(value)+"%";}
 private void refreshMarket(){
  if(kind!=BRENT)return;
  if(marketHeadlineOnly){
   ticker=(demo?"SIMULAÇÃO · NÃO É COTAÇÃO REAL · ":"")
    +"COTAÇÕES · valores indicativos sujeitos a atraso · Yahoo Finance"
    +(injectedMarketContext.isEmpty()?""
     :" · "+injectedMarketContext);
   setContentDescription(ticker);return;
  }
  if(marketPending){
   ticker="BRENT · CONSULTANDO COTAÇÃO REAL · Verificando fontes do mercado · DÓLAR USD/BRL aguardando resultado · Sem valores fictícios";
   setContentDescription(ticker);return;
  }
  // OFF/reduced-motion: quadro parado de verdade -- sessao e
  // ticker congelam no primeiro desenho (como a validade civil);
  // sem isso a virada de segundo/minuto mexia no quadro parado.
  if(!effects.animated()&&marketSecond!=Long.MIN_VALUE)return;
  long now=System.currentTimeMillis(),sec=now/1000;if(marketSecond==sec)return;marketSecond=sec;brentSession=brentSession.current(now,true);dollarSession=MarketState.forexRegular(now).closed()?MarketState.forexRegular(now):dollarSession.current(now,false);
  String marketDetails=(demo?"SIMULAÇÃO · NÃO É COTAÇÃO REAL · ":"")+"BRENT · NYMEX · "+brentSession.label()+": "+(brent==null?"sem cotação confirmada":"US$ "+amount(brent.price)+" · "+variationText(brent.percent)+" · "+(brentSession.value==MarketState.OPEN?"ref. ":"última conhecida ")+BrentQuote.reference(brent.at))+"     •     DÓLAR USD/BRL · YAHOO · "+dollarSession.label()+": "+(dollar==null?"sem cotação confirmada":"R$ "+fxAmount(dollar.price)+" · "+variationText(dollar.percent)+" · "+(dollarSession.value==MarketState.OPEN?"ref. ":"última conhecida ")+BrentQuote.reference(dollar.at));
  ticker=(demo?"SIMULAÇÃO · NÃO É COTAÇÃO REAL · ":"")+"Valores indicativos sujeitos a atraso · Variação sobre o fechamento anterior · "+MarketState.brazilDollarContext(now)+" · "+brentSession.basis+" · "+dollarSession.basis+" · Yahoo Finance";
  setContentDescription(marketDetails+" · "+ticker);
 }
 /** All voice status results reuse the SAME official seismic broadcast geometry. */
 private android.text.StaticLayout dailyWeatherText;
 private DailyWeatherBrief.Forecast forecast;
 private InfraredPlan.Scope forecastScope;
 private boolean satelliteLightning;
 private String severePotential="";
 // Ingrediente de modelo (2026-12-31, Helber): a tarja de ambiente
 // favoravel nao e boletim do tempo nem tempestade observada; o
 // nome do que de fato e vai na abertura, no corpo e no ticker.
 private boolean modelIngredient;
 void showPotential(String potentialLabel){
  if(potentialLabel==null||potentialLabel.isEmpty())return;
  // Defesa em profundidade (2026-12-31): rotulo pronto de produtor
  // antigo ("POTENCIAL SEVERO" de modelo) rebaixa na porta do
  // desenho; o nucleo observado em volta nao muda.
  severePotential=downgradeModelSevere(potentialLabel);
  setContentDescription(getContentDescription()+" · "+severePotential);
 }
 private Path forecastStateLines;
 /** Host-supplied state outline for the forecast point (Argos TV
  *  cartography); null draws only the point circle. */
 void forecastStateLines(Path lines){forecastStateLines=lines;}
 static TvBroadcastInfoView dailyWeather(Context c,String title,String detail,ArgosBannerConfig config){
  return weatherText(voiceStatus(c,title,detail,config),title,detail);
 }
 /** Premium forecast: structured hourly + days, ticker complementary. */
 static TvBroadcastInfoView dailyWeather(Context c,String title,
   DailyWeatherBrief.Forecast forecast,ArgosBannerConfig config){
  TvBroadcastInfoView view=weatherText(voiceStatus(c,title,forecast.summary,config),
   title,forecast.summary);
  view.forecast=forecast;
  // Com lateral HORA A HORA aberta (fato explicito do host), o
  // ticker nao repete agora/proximo dia da central: complementa
  // com condicao atual e dias que a central nao mostra.
  view.ticker=config.forecastSideColumn()
   ?DailyWeatherBrief.sideColumnTicker(forecast):forecast.ticker;
  view.setContentDescription(title+" · "+forecast.summary+" · "+forecast.ticker);
  return view;
 }
 static int forecastIcon(int code,boolean storm){
  if(storm||code==95||code==96||code==99)return BroadcastIcons.Icon.STORM;
  if(code>=61&&code<=67||code>=80&&code<=82||code>=51&&code<=57)return BroadcastIcons.Icon.RAIN;
  if(code==0||code==1)return BroadcastIcons.Icon.SUN;
  if(code==2)return BroadcastIcons.Icon.SUN_CLOUD;
  if(code==45||code==48)return BroadcastIcons.Icon.FOG;
  if(code>=71&&code<=77)return BroadcastIcons.Icon.SNOW;
  return BroadcastIcons.Icon.CLOUD;
 }
 /** Titulo pronto de previsao de modelo vindo de produtor antigo:
  *  "POTENCIAL SEVERO" rebaixa antes de desenhar (modelo nao e
  *  severo; severo so nucleo observado ou alerta oficial, que nao
  *  passam por aqui). Resto do titulo intacto. */
 static String downgradeModelSevere(String value){
  if(value==null)return "";
  return value.replaceAll("(?i)potencial severo",
    "AMBIENTE FAVORÁVEL A TEMPESTADE FORTE · CAPITAL · INGREDIENTE DE MODELO")
   .replace("AMBIENTE FAVORÁVEL A TEMPESTADE FORTE · Liberdade",
    "AMBIENTE FAVORÁVEL A TEMPESTADE FORTE · CAPITAL · INGREDIENTE DE MODELO")
   .replace("INGREDIENTE DE MODELO · Liberdade ·",
    "INGREDIENTE DE MODELO ·")
   .replace("Liberdade · São Paulo – SP · ponto do modelo",
    "São Paulo, capital · ponto do modelo")
   .replace("· Liberdade · São Paulo – SP","· São Paulo, capital");
 }
 static boolean isModelIngredientTitle(String title){
  if(title==null)return false;
  String t=title.toUpperCase(java.util.Locale.ROOT);
  return t.contains("AMBIENTE FAVORÁVEL")||t.contains("POTENCIAL SEVERO")
   ||t.contains("INGREDIENTE DE MODELO");
 }
 static TvBroadcastInfoView stormForecast(Context c,String title,String detail,
                                         InfraredPlan.Scope scope,ArgosMapFrame radar,ArgosBannerConfig config){
  TvBroadcastInfoView view=new TvBroadcastInfoView(c,STORM_FORECAST,null,null,null,null,radar,null,false,config);
  view.forecastScope=scope;
  weatherText(view,downgradeModelSevere(title),detail);
  view.setContentDescription(view.ticker+(radar==null?" · Sem imagem recente no ponto":" · Radar observado RainViewer · "+BrDates.time(radar.at)));
  return view;
 }
 static TvBroadcastInfoView hailForecast(Context c,double lat,double lon,String models,long at,
                                         InfraredPlan.Scope scope,ArgosMapFrame radar,ArgosBannerConfig config){
  return localizedForecast(c,"POSSIBILIDADE DE GRANIZO",lat,lon,models,at,scope,radar,config);
 }
 static TvBroadcastInfoView potentialForecast(Context c,double lat,double lon,String models,long at,
                                              InfraredPlan.Scope scope,ArgosMapFrame radar,ArgosBannerConfig config){
  return localizedForecast(c,"AMBIENTE FAVORÁVEL A TEMPESTADE FORTE",lat,lon,models,at,scope,radar,config);
 }
 static TvBroadcastInfoView localizedForecastPublic(Context c,String title,double lat,double lon,
                                                       String models,long at,boolean radarPresent,
                                                       ArgosBannerConfig config){
  // No map frame crosses to the host: radarPresent only keeps the
  // "Sem radar recente" wording honest, as in the overlay.
  TvBroadcastInfoView view=localizedForecast(c,title,lat,lon,models,at,null,null,config);
  if(radarPresent&&!view.modelIngredient){
   String detail="Liberdade · São Paulo – SP · ponto do modelo "
    +String.format(java.util.Locale.forLanguageTag("pt-BR"),"%.2f°, %.2f°",lat,lon)
    +"\n"+models+" · "+BrDates.time(at);
   weatherText(view,downgradeModelSevere(title)+" · Liberdade",detail);
   view.setContentDescription(view.ticker);
  }
  return view;
 }
 static TvBroadcastInfoView localizedForecast(Context c,String title,
                                                       double lat,double lon,String models,long at,
                                                       InfraredPlan.Scope scope,ArgosMapFrame radar,ArgosBannerConfig config){
  String coordinates=String.format(java.util.Locale.forLanguageTag("pt-BR"),"%.2f°, %.2f°",lat,lon);
  boolean ingredient=isModelIngredientTitle(title);
  // Ingrediente de modelo: capital, sem bairro, e dizendo que nao
  // e tempestade observada (o ponto e amostra da capital inteira).
  String detail=ingredient
   ?"São Paulo, capital · ponto do modelo "+coordinates
    +"\n"+models+" · "+BrDates.time(at)+" BRT · não é tempestade observada"
    +(radar==null?" · sem radar recente":"")
   :"Liberdade · São Paulo – SP · ponto do modelo "+coordinates
    +"\n"+models+" · "+BrDates.time(at)+(radar==null?" · Sem radar recente":"");
  TvBroadcastInfoView view=new TvBroadcastInfoView(c,POTENTIAL_FORECAST,null,null,null,null,radar,null,false,config);
  view.modelIngredient=ingredient;
  if(radar!=null)view.forecastScope=scope;
  weatherText(view,ingredient
   ?"AMBIENTE FAVORÁVEL A TEMPESTADE FORTE · CAPITAL"
   :downgradeModelSevere(title)+" · Liberdade",detail);
  if(ingredient)view.ticker="INGREDIENTE DE MODELO · "+view.ticker;
  view.setContentDescription(view.ticker+(radar==null?" · Sem radar recente na área":" · Radar observado RainViewer · "+BrDates.time(radar.at)));
  return view;
 }
 static TvBroadcastInfoView weatherObservation(Context c,boolean lightning,String title,String stateUf,
                                            String station,long start,long end,int count,
                                            InfraredPlan.Scope scope,ArgosMapFrame radar,ArgosBannerConfig config){
  TvBroadcastInfoView view=new TvBroadcastInfoView(c,WEATHER_OBSERVATION,null,null,null,null,radar,null,false,config);
  view.forecastScope=scope;
  view.satelliteLightning=lightning;
  String headline=title+" · "+stateUf;
  String detail=view.satelliteLightning
   ?"Liberdade · São Paulo – SP · "+BrDates.time(start)+" a "+BrDates.time(end)
    +"\n"+count+(count==1?" detecção":" detecções")+" na área · NOAA GOES-19"
   :"Liberdade · São Paulo – SP · "+station+" · "+BrDates.time(end)+"\nBoletim de observação METAR";
  weatherText(view,headline,detail);
  view.ticker=headline+" · "+detail.replace('\n',' ');
  view.setContentDescription(view.ticker);
  return view;
 }
 private static TvBroadcastInfoView weatherText(TvBroadcastInfoView view,String title,String detail){
  // Porta comum do titulo/ticker destas tarjas (previsao/observacao):
  // rotulo antigo de modelo rebaixa aqui tambem. Alerta oficial
  // civil nao usa weatherText e nao muda.
  title=downgradeModelSevere(title);
  view.voiceTitle=title;
  android.text.TextPaint text=new android.text.TextPaint(Paint.ANTI_ALIAS_FLAG);
  text.setColor(0xffbdcfdd);text.setTypeface(view.data);text.setTextSize(14);
  view.dailyWeatherText=android.text.StaticLayout.Builder.obtain(detail,0,detail.length(),text,650)
   .setIncludePad(false).setLineSpacing(0f,1.05f).setMaxLines(2).setEllipsize(android.text.TextUtils.TruncateAt.END).build();
  view.ticker=title+" · "+detail+" · Previsão Open-Meteo";
  view.setContentDescription(view.ticker);
  return view;
 }
 static TvBroadcastInfoView voiceStatus(Context c,String title,String detail,ArgosBannerConfig config){
  TvBroadcastInfoView v=new TvBroadcastInfoView(c,VOICE_STATUS,null,null,null,null,null,null,false,config);
  v.voiceTitle=title==null?"CONSULTA POR VOZ":title;
  v.voiceDetail=detail==null?"":detail;
  v.ticker="ARGOS ORBIS · CONSULTA POR VOZ · "+v.voiceTitle+" · "+v.voiceDetail;
  v.setContentDescription(v.ticker);return v;
 }
 /** Estado de criticidade do CGE, tarja premium propria
  *  (1.0.253): placa CGE/SAO PAULO, icone animado pelo
  *  fenomeno/nivel, aba com o estado, chips das areas por nivel
  *  sem "...", ticker inteiro e inset satelite+IR de Sao Paulo.
  *  frame null + expectFrame reserva o inset com placeholder
  *  honesto (frame tardio entra por setMapFrame/supplier, sem
  *  re-entrada); sem expectativa de frame, nenhum inset vazio. */
 static TvBroadcastInfoView cgeState(Context c,String title,String detail,
     String cgeJson,ArgosMapFrame frame,boolean expectFrame,
     ArgosBannerConfig config){
  CgeStates states=CgeStates.parse(title,detail,cgeJson);
  ArgosMapFrame inset=frame!=null?frame:expectFrame?cgePlaceholder():null;
  TvBroadcastInfoView v=new TvBroadcastInfoView(c,CGE,null,null,null,null,
   inset,null,false,config);
  v.cge=states;
  v.voiceTitle=states.title;
  v.voiceDetail=states.detailText();
  v.ticker=states.ticker();
  v.setContentDescription(v.ticker);return v;
 }
 static TvBroadcastInfoView cgeState(Context c,String title,String detail,
     ArgosBannerConfig config){
  return cgeState(c,title,detail,null,null,false,config);
 }
 /** Placeholder honesto do inset CGE: escopo real de Sao Paulo
  *  (mesmo hourly da Liberdade), sem imagem nem horario
  *  inventados; o frame satelite+IR real substitui ao chegar. */
 static ArgosMapFrame cgePlaceholder(){
  return new ArgosMapFrame(null,null,0,
   new InfraredPlan.Scope("SÃO PAULO",
    RainForecast.LONGITUDE-.65,RainForecast.LATITUDE-.65,
    RainForecast.LONGITUDE+.65,RainForecast.LATITUDE+.65),
   ArgosMapFrame.Source.NASA,"",false,null,0,0);
 }
 private CgeStates cge;
 CgeStates cgeStates(){return cge;}
 static TvBroadcastInfoView civilAlert(Context c,DefesaCivilSp.Notice notice,ArgosBannerConfig config){return civilAlert(c,notice,false,config);}
 static TvBroadcastInfoView civilAlert(Context c,DefesaCivilSp.Notice notice,boolean demo,ArgosBannerConfig config){
  return civilAlert(c,notice,demo,false,config);
 }
 static TvBroadcastInfoView civilAlert(Context c,DefesaCivilSp.Notice notice,boolean demo,boolean replay,ArgosBannerConfig config){
  return civilAlert(c,notice,demo,replay,null,config);
 }
 static TvBroadcastInfoView civilAlert(Context c,DefesaCivilSp.Notice notice,boolean demo,boolean replay,ArgosMapFrame radar,ArgosBannerConfig config){
  TvBroadcastInfoView v=new TvBroadcastInfoView(c,CIVIL_ALERT,null,null,null,null,radar,null,demo,config);
  v.civilNotice=notice;v.civilReplay=replay;
  android.text.TextPaint paint=new android.text.TextPaint(android.graphics.Paint.ANTI_ALIAS_FLAG);
  paint.setColor(v.foreground);paint.setTypeface(v.data);paint.setTextSize(15);
  v.civilMessage=android.text.StaticLayout.Builder.obtain(notice.message,0,notice.message.length(),paint,622)
   .setIncludePad(false).setMaxLines(2).setEllipsize(android.text.TextUtils.TruncateAt.END).build();
  // A message that needs a third line would lose its tail to the ellipsis —
  // often the emergency phone number — so it scrolls instead (see drawCivilAlert).
  v.civilMessageScrolls=android.text.StaticLayout.Builder.obtain(notice.message,0,notice.message.length(),paint,622)
   .setIncludePad(false).build().getLineCount()>2;
  v.ticker=CivilSourceContext.describe(notice,System.currentTimeMillis(),false,replay,demo)+" · "+(notice.area.isEmpty()?"São Paulo, capital":notice.area)+" · "+notice.message;
  v.setContentDescription(notice.level()+" · "+v.ticker);
  return v;
 }
 boolean civilIsExtreme(){return kind==CIVIL_ALERT&&civilNotice!=null&&"Extreme".equals(civilNotice.severity);}
 boolean civilIsReplay(){return kind==CIVIL_ALERT&&civilReplay;}
 boolean civilIsSimulation(){return kind==CIVIL_ALERT&&demo;}
 /** Opt-in phone relay is NOT official CAP verification. Even live captures are labelled. */
 static TvBroadcastInfoView civilPhone(Context c,DefesaCivilSp.Notice notice,boolean simulated,ArgosBannerConfig config){
  return civilPhone(c,notice,simulated,"Celular sem identificação",config);
 }
 static TvBroadcastInfoView civilPhone(Context c,DefesaCivilSp.Notice notice,boolean simulated,String sender,ArgosBannerConfig config){
  // Texto exibido sem o chrome da notificacao do celular, mesmo
  // quando o host entrega a captura bruta (ajuda tambem a localidade).
  String cleaned=CellBroadcastText.clean(notice.message);
  if(!cleaned.equals(notice.message)&&!cleaned.isEmpty())
   notice=new DefesaCivilSp.Notice(notice.id,notice.issuer,cleaned,
    notice.severity,notice.sent,notice.expires,notice.area,
    notice.municipalities,notice.safetyInstructions);
  TvBroadcastInfoView v=civilAlert(c,notice,simulated,false,config);
  v.civilFromPhone=true;
  v.ticker=CivilSourceContext.describe(notice,System.currentTimeMillis(),true,false,simulated)+" · "+notice.message;
  v.setContentDescription(notice.level()+" · "+v.ticker);
  return v;
 }
 /** Replay retains the phone origin and never impersonates an official CAP record. */
 static TvBroadcastInfoView civilPhoneReplay(Context c,DefesaCivilSp.Notice notice,ArgosBannerConfig config){
  TvBroadcastInfoView v=civilPhone(c,notice,false,config);
  v.civilReplay=true;
  v.ticker=CivilSourceContext.describe(notice,System.currentTimeMillis(),true,true,false)+" · "+notice.message;
  v.setContentDescription(notice.level()+" · "+v.ticker);
  return v;
 }
 /** The voice request immediately enters the hourly Brent/Dollar banner. */
 static TvBroadcastInfoView marketPending(Context c,ArgosBannerConfig config){
  TvBroadcastInfoView v=market(c,null,null,MarketState.unknown(),MarketState.unknown(),false,config);
  v.marketPending=true;v.marketSecond=Long.MIN_VALUE;v.refreshMarket();
  return v;
 }
 static TvBroadcastInfoView satelliteDemo(Context c,ArgosBannerConfig config){return new TvBroadcastInfoView(c,SATELLITE,null,null,null,null,null,"SIMULAÇÃO · sem imagem real carregada",true,config);}
 static TvBroadcastInfoView satellite(Context c,ArgosMapFrame frame,String message,ArgosBannerConfig config){
  return new TvBroadcastInfoView(c,SATELLITE,null,null,null,null,frame,message,false,config);
 }
 void comparePrevious(TvBroadcastInfoView previous){
  if(previous.kind!=kind||previous.demo!=demo)return;
  if(kind==BRENT){
   brentChanged=brent!=null&&(previous.brent==null||Double.compare(brent.price,previous.brent.price)!=0);
   dollarChanged=dollar!=null&&(previous.dollar==null||Double.compare(dollar.price,previous.dollar.price)!=0);
   brentStateChanged=previous.marketPending!=marketPending||brentSession.value!=previous.brentSession.value;
   dollarStateChanged=previous.marketPending!=marketPending||dollarSession.value!=previous.dollarSession.value;
  }else if(kind==WEATHER){
   temperatureChanged=weather!=null&&(previous.weather==null||!weather.temperatureValue.equals(previous.weather.temperatureValue));
   weatherTrend=WeatherTicker.trend(previous.weather,weather);
   if(!weatherTrend.isEmpty())refreshBriefing();
  }else if(kind==RAIN){
   rainStateChanged=rain!=null&&(previous.rain==null||!rain.state.equals(previous.rain.state));
  }else if(kind==VOICE_STATUS||kind==CGE){
   voiceChanged=!voiceTitle.equals(previous.voiceTitle)||!voiceDetail.equals(previous.voiceDetail);
  }
  // Reuse the active strip position for incoming readings and voice results.
  effects.disableOpening();
 }
 @Override public void iconOpeningDelay(long delay){iconOpeningDelay=delay;}
 @Override public int mapSpace(){return mapSpace;}
 @Override public String openingHeadline(){return bannerHeadline();}
 @Override public String openingStatus(){return bannerStatus();}
 void startPresentation(long when,boolean animated){started=when;effects.start(when);invalidate();}
 @Override public void mapReveal(float reveal){if(mapReveal!=reveal){mapReveal=reveal;invalidate();}}
 /** Textos reais do ticker de temperatura vindos do evento
  *  (briefing IA, outlook e tendencia calculados no Argos).
  *  Vazio = comportamento do overlay (cache local/comparacao). */
 void weatherBriefing(String briefing,String outlook,String trend){
  injectedBriefing=briefing==null?"":briefing;
  injectedOutlook=outlook==null?"":outlook;
  injectedTrend=trend==null?"":trend;
  refreshBriefing();
 }
 /** Analise IA real da chuva vinda do evento. Vazio =
  *  comportamento do overlay (cache local do Argos). */
 void rainBriefing(String briefing){
  injectedRainBriefing=briefing==null?"":briefing;
  refreshBriefing();
 }
 /** Contexto de sessao real do mercado vindo do evento. */
 void marketContext(String context){
  injectedMarketContext=context==null?"":context;
  refreshMarket();
 }
 void refreshBriefing(){
  if(kind==RAIN){
   String ai=demo?"":!injectedRainBriefing.isEmpty()?injectedRainBriefing
    :WeatherBriefingClient.text(getContext(),"rain",weather,rain);
   String analysis=ai.isEmpty()?"":WeatherTicker.composeRain(ai);
   ticker="LIBERDADE / SP";
   if(weather!=null&&weather.expiresAt>System.currentTimeMillis()&&!weather.temperatureValue.equals("—"))ticker+=" · "+weather.temperatureValue+" · sensação "+weather.feelsValue;
   if(!weatherTrend.isEmpty())ticker+=" · "+weatherTrend;
   ticker+=" · "+WeatherTicker.sourceContext(weather,rain,System.currentTimeMillis());
   if(!analysis.isEmpty()&&!analysis.startsWith("Sem análise complementar"))ticker+="     •     IA · "+analysis;
   ticker+="     •     Previsão por minuto · sujeita a mudanças · efeitos visuais, quando ativos, são ilustrativos";
   setContentDescription(baseTicker+" · "+ticker);invalidate();return;
  }
  if(kind!=WEATHER)return;
  String outlook=injectedOutlook.isEmpty()
   ?WeatherBriefingClient.outlookText(getContext(),rain):injectedOutlook;
  String ai=!injectedBriefing.isEmpty()?injectedBriefing
   :demo?"":WeatherBriefingClient.text(getContext(),"hourly",weather,rain);
  String trend=!injectedTrend.isEmpty()?injectedTrend:weatherTrend;
  ticker="ANÁLISE · "+WeatherTicker.compose(ai,outlook)+" · "+(trend.isEmpty()?"Tendência: aguardando nova atualização horária":trend)+" · "+WeatherTicker.sourceContext(weather,rain,System.currentTimeMillis());
  setContentDescription(baseTicker+" · "+ticker);invalidate();
 }
 private static String amount(double n){return String.format(Locale.forLanguageTag("pt-BR"),"%.2f",n);}
 private void fill(Canvas c,float x,float y,float w,float h,int color){p.setStyle(Paint.Style.FILL);p.setColor(color);c.drawRect(x,y,x+w,y+h,p);}
 private void rounded(Canvas c,float x,float y,float w,float h,int color,float radius){
  p.setStyle(Paint.Style.FILL);p.setColor(color);c.drawRoundRect(x,y,x+w,y+h,radius,radius,p);
 }
 private void label(Canvas c,String raw,float x,float y,float size,int color,Typeface font,float max){
  String s=raw==null?"":raw;p.setTypeface(font);p.setTextSize(size);
  if(p.measureText(s)>max){while(!s.isEmpty()&&p.measureText(s+"…")>max)s=s.substring(0,s.offsetByCodePoints(s.length(),-1));s+="…";}
  p.setStyle(Paint.Style.FILL);p.setColor(color);c.drawText(s,x,y,p);
 }
   // Scale text before considering an ellipsis; the distance to the TV makes
 // clipped words (e.g. INDISPONÍ...) materially harder to understand.
 private void fitted(Canvas c,String value,float x,float y,float size,float minimum,int color,Typeface font,float width){
  String raw=value==null?"":value;p.setTypeface(font);p.setTextScaleX(1f);p.setTextSize(size);
  while(size>minimum&&p.measureText(raw)>width){size-=.5f;p.setTextSize(size);}
  label(c,raw,x,y,size,color,font,width);
 }
 // Align category names and the large value on one optical center. Font sizes
 // can differ while their painted bounding boxes keep the same vertical center.
 private void primary(Canvas c,String text,float x,float size,int tint,float maxWidth){
  String value=text==null?"":text;
  float chosen=size;
  p.setTypeface(brand);p.setTextSize(chosen);
  while(chosen>16f&&p.measureText(value)>maxWidth){chosen-=.5f;p.setTextSize(chosen);}
  float baseline=BroadcastVisuals.centeredBodyBaseline(p,brand,chosen);
  label(c,value,x,baseline,chosen,tint,brand,maxWidth);
 }
 private void eventCategory(Canvas c,String title,String caption){
  BroadcastVisuals.eventCategory(c,p,brand,title,caption,0xffff6d7f);
 }
 private void drawOfficialMarketLogo(Canvas c,long elapsed){
  // Kept for existing render tests; it delegates to the shared logo.
  drawRadar(c,elapsed);
 }
 private void drawRadar(Canvas c,long elapsed){
  BroadcastVisuals.radar(c,p,SystemClock.uptimeMillis(),motionEnabled(),geo);
 }
 private float identityLeft(long elapsed){
  int current=BannerTimeline.page(elapsed,2),within=(int)(elapsed%BannerTimeline.PAGE_MS);
  float width=identityWidths[current];
  if(motionEnabled()&&elapsed>=BannerTimeline.PAGE_MS&&within<BannerTimeline.FADE_MS)
   width=Math.max(identityWidths[0],identityWidths[1]);
  return geo.brandPlateLeft;
 }
 private String satelliteMotionTicker(ArgosMapFrame frame){
  if(frame==null)return "";
  if(frame.isStorm())return " · "+frame.stormPlace+" · "+stormMovement(frame)+" · "+stormTime(frame)+" · Pico "+Math.round(frame.stormPeakDbz)+" dBZ · "+frame.credit()+" · "+InfraredPlan.timing(frame.at,System.currentTimeMillis())+" · Deslocamento entre quadros; não é previsão ou alerta oficial";
  if(frame.isRadar())return " · "+(frame.satelliteBase?"SATÉLITE + RADAR":"RADAR OBSERVADO")+" · "+frame.credit()+" · "+InfraredPlan.timing(frame.at,System.currentTimeMillis())+" · "+frame.radarUnits()+(frame.satelliteBase?" · eco translúcido sobre o satélite; sem eco não confirma ausência de chuva":" · fora da cobertura: sem dado confirmado");
  String motion=frame.motionText==null
    ?"MOVIMENTO DAS NUVENS: SEM ESTIMATIVA CONFIÁVEL"
    :frame.motionText+" · COMPARAÇÃO "+
      Math.max(1,(frame.motionNewerAt-frame.motionOlderAt)/60000)+" MIN";
  return " · "+motion+" · DESLOCAMENTO VISUAL DAS NUVENS; NÃO É PREVISÃO DE CHUVA · "+
    frame.credit()+" · "+InfraredPlan.timing(frame.at,System.currentTimeMillis());
 }
 static void drawClockPlate(Canvas c,Paint p,String clock){OledNewsChrome.clockPlate(c,p,clock);}
 private void drawIdentity(Canvas c,long elapsed,ArgosMapFrame frame){
  // Same one-at-a-time site/Telegram fade used by seismic and daily summary banners.
  long now=System.currentTimeMillis(),minute=now/60000;
  // OFF/reduced-motion: relogio congela no primeiro desenho do
  // quadro parado; FULL/SOFT seguem com a hora certa viva.
  if(minute!=clockMinute
   &&(effects.animated()||clockMinute==Long.MIN_VALUE)){
   clockMinute=minute;clockText=NewsBannerView.formatClock(now);
  }
  OledNewsChrome.clockPlate(c,p,clockText,elapsed,effects.mode());
  OledNewsChrome.brandFooter(c,p,elapsed,motionEnabled(),geo);
  float tickerLeft=112f,tickerRight=identityLeft(elapsed)-8f;
  c.save();c.clipRect(tickerLeft,BroadcastVisuals.FOOTER_TOP+1,tickerRight,124);
  int tickerLayer=c.saveLayer(tickerLeft,95,tickerRight,124,null);
  String visibleTicker=kind==SATELLITE?(frame==null?(mapLoading()?"MAPA METEOROLÓGICO · CONSULTANDO FONTES":"MAPA METEOROLÓGICO · DADOS INDISPONÍVEIS"):(frame.isStorm()?stormHeadline(frame):frame.isRadar()?(frame.satelliteBase?"SATÉLITE + RADAR":"RADAR OBSERVADO"):"SATÉLITE GOES-EAST")):ticker;
  if(kind==SATELLITE||kind==WEATHER||kind==RAIN||kind==CGE)visibleTicker+=satelliteMotionTicker(frame);
  if(!severePotential.isEmpty())visibleTicker=severePotential+" · "+visibleTicker;
  // Detalhes do host no ticker rolante existente (coluna do L);
  // vazio = ticker identico ao de sempre, tarja intocada.
  visibleTicker=ArgosBannerConfig.appendTickerDetails(visibleTicker,config.footerTickerDetails());
  if(!visibleTicker.equals(tickerSource)){tickerSource=visibleTicker;tickerDisplay=OledNewsChrome.tickerDisplay(visibleTicker);}
  String display=tickerDisplay;
  Typeface tickerFace=OledNewsChrome.tickerFont();
  p.setTypeface(tickerFace);p.setTextSize(14);float length=p.measureText(display)+104;
  // Let viewers read the beginning of emergency notices before the ticker starts moving.
  // Other event tickers keep their established cadence.
  long tickerTime=kind==CIVIL_ALERT?Math.max(0L,elapsed-3500L):elapsed;
  float tickerSpeed=(kind==SATELLITE||frame!=null&&(kind==WEATHER||kind==RAIN||kind==CGE))?65f:BroadcastVisuals.TICKER_PX_PER_SECOND;
  float offset=BroadcastVisuals.tickerOffset(tickerTime,length,motionEnabled(),tickerSpeed);
  label(c,display,tickerLeft-offset,118.5f,14,Color.WHITE,tickerFace,Float.MAX_VALUE);
  label(c,display,tickerLeft-offset+length,118.5f,14,Color.WHITE,tickerFace,Float.MAX_VALUE);
  OledNewsChrome.fadeTickerEdges(c,tickerLeft,tickerRight);
  c.restoreToCount(tickerLayer);c.restore();
 }
 String bannerHeadline(){
  if(kind==CGE&&cge!=null)return cge.headline();
  if(kind==CIVIL_ALERT)return civilNotice.level().toUpperCase(java.util.Locale.ROOT);
  if(modelIngredient)return "INGREDIENTE DE MODELO";
  if(dailyWeatherText!=null)return "BOLETIM DO TEMPO";
  if(kind==STORM_FORECAST||kind==WEATHER_OBSERVATION||kind==POTENTIAL_FORECAST)return voiceTitle;
  return BannerOpening.title(effects.category);
 }
 String bannerStatus(){return demo?"TESTE FICTÍCIO":civilReplay?"REPLAY":civilFromPhone?"CELULAR":"AO VIVO";}
 // --- Chuva ambiente da tarja (so rota chuva, flag do host) ---
 // Gotas com profundidade, como a coluna lateral do L: tamanho,
 // velocidade e alpha variam por camada, leve inclinacao, sem
 // tracos. Deterministico por elapsed (sem estado nem alocacao
 // por frame alem do clip): tabela fixa gerada uma vez.
 static final int AMBIENT_DROPS=90;
 private static final float[][] AMBIENT_TABLE=ambientTable();
 private static float[][] ambientTable(){
  float[][] table=new float[AMBIENT_DROPS][3];
  long seed=0x4152474f53L;
  for(int i=0;i<AMBIENT_DROPS;i++){
   for(int j=0;j<3;j++){
    seed=seed*6364136223846793005L+1442695040888963407L;
    table[i][j]=((seed>>>33)&0xffff)/65535f;
   }
  }
  return table;
 }
 /** Fundo limpo (Helber, 2026-12-18): a chuva ambiente atras das
  * letras saiu da tarja -- area atras do texto limpa pra enxergar
  * legal; o movimento e do icone/numero/letra. A flag do host
  * continua aceita na config, mas nao pinta mais atras do conteudo
  * (a chuva realista segue na lateral do L, contida nela). */
 static boolean rainAmbientActive(int kind,ArgosBannerConfig config,
                                  boolean motionEnabled){
  return false;
 }
 /** Posicao/profundidade da gota i no elapsed: {x,y,depth} no
  * canvas virtual; y recicla acima/abaixo do corpo e x deriva
  * com a inclinacao, sempre dentro da largura da tarja. */
 static float[] ambientDrop(int index,long elapsed){
  return ambientDrop(index,elapsed,StripGeometry.DEFAULT);
 }
 static float[] ambientDrop(int index,long elapsed,StripGeometry geo){
  float[] seed=AMBIENT_TABLE[Math.floorMod(index,AMBIENT_DROPS)];
  float depth=seed[2];
  float speed=48f+depth*120f; // unidades virtuais/s por camada
  float travel=150f;
  float y=(float)((seed[1]*travel+Math.max(0,elapsed)/1000.0*speed)%travel)-12f;
  // Sem wrap em x: a base ocupa a largura menos a deriva maxima da
  // inclinacao (150*0.18=27), entao a gota deriva sempre para o
  // mesmo lado ao descer e nunca salta da borda direita para a
  // esquerda no meio da queda.
  float x=8f+seed[0]*((geo.right-8f)-travel*0.18f)+(y+12f)*0.18f;
  return new float[]{x,y,depth};
 }
 private void drawAmbientRain(Canvas c,long elapsed){
  int count=effects.full()?AMBIENT_DROPS:AMBIENT_DROPS/2;
  float fade=Math.min(1f,Math.max(0,elapsed)/600f);
  c.save();c.clipRect(8f,30f,geo.right,126f);
  p.setStyle(Paint.Style.FILL);p.setShader(null);
  for(int i=0;i<count;i++){
   float[] drop=ambientDrop(i,elapsed,geo);
   float depth=drop[2];
   float radiusX=0.7f+depth*1.1f,radiusY=2.2f+depth*3.4f;
   int alpha=Math.round((36f+depth*96f)*fade);
   if(alpha<=0)continue;
   p.setColor(Color.argb(alpha,159,212,255));
   c.save();c.translate(drop[0],drop[1]);c.rotate(10f);
   c.drawOval(-radiusX,-radiusY,radiusX,radiusY,p);
   c.restore();
  }
  c.restore();p.setAlpha(255);
 }
 /** Linha de acento viva no pe do corpo. Defesa Civil com validade
  *  real: a parte acesa e o tempo restante de verdade, com shimmer
  *  viajando por cima; sem validade informada, so o brilho. */
 private float civilRemainingFrozen=-1f;
 private void drawAccentLine(Canvas c,long elapsed){
  boolean extreme=civilIsExtreme()||kind==CGE&&cge!=null
   &&"alerta_maximo".equals(cge.worstLevel());
  if(kind==CIVIL_ALERT&&civilNotice!=null&&civilNotice.expires>civilNotice.sent
   &&civilNotice.sent>0){
   long now=System.currentTimeMillis();
   float remaining=Math.max(0f,Math.min(1f,
    (civilNotice.expires-now)/(float)(civilNotice.expires-civilNotice.sent)));
   // OFF/reduced-motion: quadro parado de verdade, validade
   // congelada no primeiro desenho (o texto continua exato).
   if(effects.mode()==TvEffectsController.EffectsMode.OFF){
    if(civilRemainingFrozen<0)civilRemainingFrozen=remaining;
    remaining=civilRemainingFrozen;
   }
   p.setShader(null);p.setStyle(Paint.Style.FILL);
   float accentBottom=TarjaViva.ACCENT_Y
    +TarjaViva.accentThickness(extreme);
   p.setColor(Color.argb(46,255,255,255));
   c.drawRect(TarjaViva.ACCENT_LEFT,TarjaViva.ACCENT_Y,
    geo.accentRight,accentBottom,p);
   p.setColor(extreme?BroadcastIcons.TINT_EXTREME
    :BroadcastIcons.TINT_SEVERE);
   c.drawRect(TarjaViva.ACCENT_LEFT,TarjaViva.ACCENT_Y,
    TarjaViva.ACCENT_LEFT+(geo.accentRight
     -TarjaViva.ACCENT_LEFT)*remaining,accentBottom,p);
  }
  TarjaViva.drawShineLine(c,p,TarjaViva.ACCENT_LEFT,geo.accentRight,TarjaViva.ACCENT_Y,elapsed,effects.mode(),
   extreme);
 }
 /** Titulo com stagger de letras (nunca em critico: civil nao usa). */
 private void stagger(Canvas c,String text,float x,float baseline,
                      float size,float minimum,int color,Typeface face,
                      float maxWidth,long elapsed){
  // Titulo da tarja: integro sempre, encolhe antes de reticencias.
  TarjaViva.drawStaggerText(c,p,text,x,baseline,size,minimum,color,face,
   maxWidth,elapsed,effects.mode(),false,false,true);
 }
 /** Valor real contando ate ele mesmo e parando nele. */
 private String counted(String value,long elapsed){
  return TarjaViva.countText(value,elapsed,0,effects.mode());
 }
 private void drawHeader(Canvas c,long elapsed,ArgosMapFrame frame){
  OledNewsChrome.base(c,p,geo);
  // Fundo limpo: nada pintado atras das letras do corpo.
  OledNewsChrome.tab(c,p,bannerHeadline(),true,geo);
  OledNewsChrome.tab(c,p,bannerStatus(),false,geo);
  TarjaViva.drawLiveDot(c,p,bannerStatus(),elapsed,effects.mode(),geo);
  // Retain every event-specific native metric, status, timestamp and dynamic value.
  c.save();c.clipRect(0,31,geo.contentRight,BroadcastVisuals.FOOTER_TOP);
  int alpha=effects.opacity(elapsed);
  int effectLayer=alpha==255?c.save():c.saveLayerAlpha(0,31,geo.contentRight,BroadcastVisuals.FOOTER_TOP,alpha);
  effects.behindContent(c,elapsed);
  if(kind==RAIN)drawRain(c,elapsed);
  else if(kind==WEATHER)drawWeather(c,elapsed);
  else if(kind==BRENT)drawBrent(c,elapsed);
  else if(kind==VOICE_STATUS||kind==STORM_FORECAST||kind==WEATHER_OBSERVATION||kind==POTENTIAL_FORECAST)drawVoiceStatus(c,elapsed);
  else if(kind==CGE)drawCge(c,elapsed);
  else if(kind==CIVIL_ALERT)drawCivilAlert(c,elapsed);
  else drawSatelliteNews(c,frame,elapsed);
  c.restoreToCount(effectLayer);effects.draw(c,elapsed,TvEffectsController.wet(rain),TvEffectsController.storm(rain,weather));
  // Shared source / content / logo divisions in every information banner.
  BroadcastVisuals.newsroomDividers(c,p,kind==CIVIL_ALERT
    ?BroadcastVisuals.CIVIL_SOURCE_DIVIDER_X:BroadcastVisuals.SOURCE_DIVIDER_X,geo);
  // Brent and USD/BRL have two distinct market columns within the content.
  if(kind==BRENT&&!marketHeadlineOnly)BroadcastVisuals.sectionDivider(c,p,BroadcastVisuals.MARKET_DIVIDER_X);
  c.restore();
  // Brilho dourado viajando na linha de acento, sempre enquanto na
  // tela (FULL); extremo mais rapido/forte que severo. Na Defesa
  // Civil a linha tambem e a validade real restante (sent->expires).
  drawAccentLine(c,elapsed);
  drawRadar(c,elapsed); // One official eye in every informational strip.
  drawIdentity(c,elapsed,frame);
 }
 private void icon(Canvas c,int index,float x,float y,float size){c.save();c.translate(x,y);c.scale(size/24,size/24);weatherIcons[index].draw(c);c.restore();}
 // The hero icon is the ONE animated icon of the strip, premium finish
 // inside its existing box; metric icons stay still. With ambient rain
 // on, the rain hero rests (plano §6.3: no duplicated rain).
 private void categoryIcon(Canvas c,int index,float x,float y,float size,long elapsed){
  int hero=weatherIcons[index].kind;
  if(kind==RAIN&&TvEffectsController.storm(rain,weather))hero=BroadcastIcons.Icon.STORM;
  TvEffectsController.EffectsMode mode=effects.mode();
  if(rainAmbientActive(kind,config,motionEnabled()))
   mode=TvEffectsController.EffectsMode.OFF;
  BroadcastIcons.drawAnimated(c,hero,x,y,size,heroTint(hero),elapsed,
   iconOpeningDelay,mode,false,0);
 }
 private static int heroTint(int hero){
  switch(hero){
   case BroadcastIcons.Icon.STORM:case BroadcastIcons.Icon.HAIL:
    return BroadcastIcons.TINT_STORM;
   case BroadcastIcons.Icon.SUN:case BroadcastIcons.Icon.SUN_CLOUD:
    return BroadcastIcons.TINT_TEMP;
   case BroadcastIcons.Icon.RAIN:return BroadcastIcons.TINT_RAIN;
   default:return BroadcastIcons.TINT_SATELLITE;
  }
 }
 // Event icon for routes whose plate has no hero slot: drawn in the free
 // column between the category plate and the title, moving no text.
 private void eventIcon(Canvas c,int hero,int tint,float x,float y,float size,
                        long elapsed,TvEffectsController.EffectsMode mode){
  BroadcastIcons.drawAnimated(c,hero,x,y,size,tint,elapsed,iconOpeningDelay,
   mode,narrating.getAsBoolean(),0);
 }
 private void metric(Canvas c,int index,String value,String caption,float x,long elapsed){
  // Every value/icon shares the same center as TEMPO, CHUVA and BRENT.
  icon(c,index,x,51,20);
  primary(c,counted(value,elapsed),x+27,19,effects.valueInk(foreground,0xff92e4ff,elapsed),Math.min(95,geo.contentRight-x-31));
  fitted(c,caption,x,86,13,10,0xffd8e4ee,brand,Math.min(112,geo.contentRight-x-4));
 }
 private void drawRain(Canvas c,long elapsed){
  RainBannerContent facts=rainFacts;
  eventCategory(c,facts.topic,"LIBERDADE · SP");
  categoryIcon(c,0,127,41,28,elapsed);
  stagger(c,facts.headline,165,60,23,17,rain==null||!rainStateChanged?foreground:effects.valueInk(foreground,0xff92e4ff,elapsed),brand,235,elapsed);
  label(c,counted(facts.end,elapsed),127,86,16,0xffb8d2df,brand,275);
  if(rain!=null&&rain.alarm){drawRainAlarmMetrics(c,facts,elapsed);return;}
  metric(c,1,facts.amount,facts.amountLabel,430,elapsed);
  metric(c,2,facts.rate,facts.rateLabel,558,elapsed);
  metric(c,3,facts.duration,facts.durationCaption,704,elapsed);
 }
 // Alarme premium VIP: QUATRO metricos grandes e separados --
 // eco, intensidade, AREA DA CHUVA e chegada -- cada um com
 // valor grande, palavra que explica e barra viva animada.
 // Foto 2026-12-26: area ia espremida no rotulo e cortava.
 private void drawRainAlarmMetrics(Canvas c,RainBannerContent facts,
  long elapsed){
  float x0=414f,cell=(geo.contentRight-x0)/4f;
  alarmMetric(c,1,facts.amount,facts.amountLabel,"",-1,x0,cell,elapsed);
  alarmMetric(c,2,facts.rate,facts.rateLabel,facts.intensityWord,
   rain.alarmIntensityScore,x0+cell,cell,elapsed);
  alarmMetric(c,3,facts.areaValue,facts.areaLabel,
   facts.areaWord+" · 50 km",rain.alarmAreaScore,
   x0+2*cell,cell,elapsed);
  alarmMetric(c,4,facts.duration,facts.durationCaption,"",-1,
   x0+3*cell,cell,elapsed);
 }
 private void alarmMetric(Canvas c,int index,String value,String caption,
  String word,int score,float x,float cell,long elapsed){
  icon(c,index==4?3:index==3?2:index,x+2,38,16);
  // Valor e rotulo em linhas proprias: primary() centra no corpo
  // (baseline ~68) e colidia com o rotulo em 72 (foto 26/12).
  fitted(c,counted(value,elapsed),x+22,56,20,15,
   effects.valueInk(foreground,0xff92e4ff,elapsed),brand,cell-26);
  fitted(c,caption,x+2,70,11.5f,9f,0xffd8e4ee,brand,cell-6);
  if(score>=0){
   // Barra viva: cresce ate o valor real e respira com brilho
   // viajando enquanto a tarja esta na tela (FULL); OFF repousa.
   float grow=motionEnabled()?Math.min(1f,elapsed/900f):1f;
   float w=cell-10;
   rounded(c,x+2,74,w,4.5f,0x33ffffff,2.2f);
   int color=score>=8?0xffff7a59:score>=5?0xff4db8ff:0xff7fd0ff;
   rounded(c,x+2,74,w*score/10f*grow,4.5f,color,2.2f);
   if(motionEnabled()&&score>0){
    float phase=(elapsed%1800)/1800f;
    float sx=x+2+w*score/10f*phase;
    p.setStyle(Paint.Style.FILL);
    p.setColor(Color.argb(Math.round(140*(1-phase)),255,255,255));
    c.drawCircle(sx,76.2f,2.6f,p);
   }
   fitted(c,word,x+2,89,10.5f,8.5f,0xff9fd8ff,data,cell-6);
  }
 }
 private void drawWeather(Canvas c,long elapsed){
  eventCategory(c,"TEMPO","LIBERDADE · SP");
  primary(c,weather==null?"—":counted(weather.temperatureValue,elapsed),124,39,weather==null||!temperatureChanged?foreground:effects.valueInk(foreground,0xff92e4ff,elapsed),112);
  categoryIcon(c,0,251,42,30,elapsed);
  // Do not present an hourly MODEL rain code as rain observed right now.
  String sky=WeatherConditionDisplay.headline(weather,rain);
  stagger(c,sky,290,58,sky.length()>19?18:21,14,foreground,brand,190,elapsed);
  String detail=counted(WeatherConditionDisplay.detail(weather,rain),elapsed);
  p.setTypeface(brand);float detailSize=16;p.setTextSize(detailSize);
  while(detailSize>11&&p.measureText(detail)>190){detailSize-=.5f;p.setTextSize(detailSize);}
  label(c,detail,290,84,detailSize,0xffb8d2df,brand,190);
  metric(c,1,weather==null?"—":weather.humidityValue,"UMIDADE",492,elapsed);
  metric(c,2,weather==null?"—":weather.windValue,weather==null?"VENTO · N/D":"VENTO · "+weather.windDirection,603,elapsed);
  metric(c,3,weather==null?"—":weather.gustValue,"RAJADAS",712,elapsed);
 }
 static String fxAmount(double price){return String.format(Locale.forLanguageTag("pt-BR"),"%.4f",price);}
 static String brazilFxHint(long now){
  return "YAHOO · USD/BRL · CÂMBIO";
 }
 private int sessionColor(MarketState s){return s.value==MarketState.OPEN?0xff75edb2:s.value==MarketState.CLOSED?0xffff7687:s.value==MarketState.PAUSED?0xffffd17d:0xffb8d2df;}
 // Compact labels fit next to each market name without truncating PAUSADO.
 // Full market state remains available in ticker/accessibility information.
 static String marketHeaderStatus(MarketState session){
  if(session==null)return "N/D";
  switch(session.value){
   case MarketState.OPEN:return "ABERTO";
   case MarketState.CLOSED:return "FECHADO";
   case MarketState.PAUSED:return "PAUSADO";
   default:return "N/D";
  }
 }

 // A dedicated, centered source plate for Civil Defense, instead of the tiny
 // seismic magnitude column. This affects official CAP, replay and phone notices alike.
 private void civilCentered(Canvas c,String text,float centerX,float centerY,float size,float min,
                            float width,Typeface face,int color){
  p.setShader(null);p.setStyle(Paint.Style.FILL);p.setTypeface(face);
  p.setTextScaleX(1f);p.setTextSize(size);
  while(size>min&&p.measureText(text)>width){size-=.5f;p.setTextSize(size);}
  Paint.FontMetrics metrics=p.getFontMetrics();
  float baseline=centerY-(metrics.ascent+metrics.descent)/2f;
  p.setColor(color);
  c.drawText(text,centerX-p.measureText(text)/2f,baseline,p);
 }
 private String civilLocation(){
  String area=civilNotice.area.trim();
  String capPrefix="Sedes na área CAP: ";
  if(area.startsWith(capPrefix))area=area.substring(capPrefix.length()).trim();
  if(!area.isEmpty())return area.replaceAll("\\s*/\\s*", " – ");
  if(!civilFromPhone)return "São Paulo – SP";
  // Cell Broadcast não traz área estruturada: a localidade é o trecho
  // que a própria mensagem nomeia, sem inventar município.
  String declared=CellBroadcastLocality.extract(civilNotice.message);
  return declared.isEmpty()?"Localidade não informada":declared;
 }
 // Placa-emblema da Defesa Civil: UM centro optico (x=97, entre a
 // borda e a divisoria civil em x=178) para DEFESA CIVIL no topo,
 // icone de 20 centrado, regua dividida dos dois lados do icone e
 // legenda embaixo. Nada fora de centro, nada minusculo no canto.
 static final float CIVIL_PLATE_CENTER_X=97f;
 static final float CIVIL_ICON_SIZE=20f;
 static final float CIVIL_ICON_X=CIVIL_PLATE_CENTER_X-CIVIL_ICON_SIZE/2f;
 static final float CIVIL_ICON_Y=52f;
 static final float CIVIL_RULE_LEFT=38f,CIVIL_RULE_RIGHT=156f;
 static final float CIVIL_RULE_INNER_GAP=9f;
 private void drawCivilAlert(Canvas c,long elapsed){
  String caption=civilReplay?(civilFromPhone?"REPLAY • CELULAR":"REGISTRO HISTÓRICO"):
   demo?(civilFromPhone?"TESTE • CELULAR":"TESTE • TV"):
   civilFromPhone?"CELULAR • NÃO É CAP":civilNotice.area.isEmpty()?"SÃO PAULO • CAPITAL":"CAP • OFICIAL";
  civilCentered(c,"DEFESA CIVIL",CIVIL_PLATE_CENTER_X,42f,19.5f,16f,144f,brand,Color.WHITE);
  // Explicit severe/extreme variant (EffectsCategory.CIVIL collapses
  // both): outline triangle + single rule breathing slowly, filled
  // triangle + double rule breathing stronger, in sync -- icone e
  // regua compartilham o mesmo pulso. Born legible: nothing moves
  // before the entrance settles (fim da abertura; ver
  // BannerOpening.bodyIconDelayMs). FULL loop, SOFT um gesto,
  // OFF repouso final. Vale p/ CAP, cell/celular e replay: todos
  // passam por esta mesma placa.
  boolean extreme=civilIsExtreme();
  long settle=Math.max(iconOpeningDelay,effects.entranceMs());
  float pulse=BroadcastIcons.alertPulse(extreme,elapsed,settle,effects.mode());
  BroadcastIcons.drawAnimated(c,extreme?BroadcastIcons.Icon.ALERT_EXTREME
   :BroadcastIcons.Icon.ALERT_SEVERE,CIVIL_ICON_X,CIVIL_ICON_Y,
   CIVIL_ICON_SIZE,
   extreme?BroadcastIcons.TINT_EXTREME:BroadcastIcons.TINT_SEVERE,
   elapsed,settle,effects.mode(),false,0);
  int tint=extreme?BroadcastIcons.TINT_EXTREME
   :BroadcastIcons.TINT_SEVERE;
  int rule=Color.argb(Math.round(255*((extreme?.8f:.85f)
   +(extreme?.2f:.15f)*pulse)),Color.red(tint),Color.green(tint),
   Color.blue(tint));
  float centerY=CIVIL_ICON_Y+CIVIL_ICON_SIZE/2f;
  float innerLeft=CIVIL_ICON_X-CIVIL_RULE_INNER_GAP;
  float innerRight=CIVIL_ICON_X+CIVIL_ICON_SIZE+CIVIL_RULE_INNER_GAP;
  if(extreme){
   // Regua dupla dos dois lados, simetrica no centro do icone.
   fill(c,CIVIL_RULE_LEFT,centerY-3.1f,innerLeft-CIVIL_RULE_LEFT,1.7f,rule);
   fill(c,innerRight,centerY-3.1f,CIVIL_RULE_RIGHT-innerRight,1.7f,rule);
   fill(c,CIVIL_RULE_LEFT,centerY+1.4f,innerLeft-CIVIL_RULE_LEFT,1.7f,rule);
   fill(c,innerRight,centerY+1.4f,CIVIL_RULE_RIGHT-innerRight,1.7f,rule);
  }else{
   fill(c,CIVIL_RULE_LEFT,centerY-.7f,innerLeft-CIVIL_RULE_LEFT,1.4f,rule);
   fill(c,innerRight,centerY-.7f,CIVIL_RULE_RIGHT-innerRight,1.4f,rule);
  }
  civilCentered(c,caption,CIVIL_PLATE_CENTER_X,82f,11.5f,9.5f,144f,data,0xffdae2e8);
  // Location and two-line message use the wider newsroom column, leaving a safe
  // separation from the official animated eye at the far right.
  fitted(c,civilLocation(),190f,52f,25f,16f,0xffffb49c,brand,622f);
  if(civilMessageScrolls&&motionEnabled())drawCivilMessageScroll(c,elapsed);
  else{c.save();c.translate(190f,56f);civilMessage.draw(c);c.restore();}
 }
 // One clean scrolling line for messages that do not fit in two lines.
 // Same speed and start delay as the footer ticker; without motion the
 // two-line static text above stays, exactly as before.
 private void drawCivilMessageScroll(Canvas c,long elapsed){
  String message=civilNotice.message;
  p.setTypeface(data);p.setTextScaleX(1f);p.setTextSize(15);
  float length=p.measureText(message)+104;
  float offset=BroadcastVisuals.tickerOffset(Math.max(0L,elapsed-3500L),length,motionEnabled(),BroadcastVisuals.TICKER_PX_PER_SECOND);
  c.save();c.clipRect(190f,56f,geo.accentRight,94f);
  int layer=c.saveLayer(190f,56f,geo.accentRight,94f,null);
  // Single line centered in the 56..94 message band (15px line height 18, baseline 80).
  label(c,message,190f-offset,80f,15,foreground,data,Float.MAX_VALUE);
  label(c,message,190f-offset+length,80f,15,foreground,data,Float.MAX_VALUE);
  // Fade the edges so the line never hard-cuts a glyph, like the footer ticker.
  civilFadePaint.setStyle(Paint.Style.FILL);civilFadePaint.setXfermode(civilFadeMask);
  civilFadePaint.setShader(civilFadeLeading);c.drawRect(190f,56f,209f,94f,civilFadePaint);
  android.graphics.Matrix fadeShift=new android.graphics.Matrix();fadeShift.setTranslate(geo.dx,0f);civilFadeTrailing.setLocalMatrix(fadeShift);
  civilFadePaint.setShader(civilFadeTrailing);c.drawRect(793f+geo.dx,56f,geo.accentRight,94f,civilFadePaint);
  civilFadePaint.setShader(null);civilFadePaint.setXfermode(null);
  c.restoreToCount(layer);c.restore();
 }
 /** Geometria das celulas hora a hora da previsao premium
  *  (foto 2026-12-27 11:31, Helber: 8 horas espremidas na
  *  central). Celula larga o bastante para hora+temperatura
  *  grande numa linha e icone+chance grande+barra inteira na
  *  outra, sem espremer nem cortar: largura util da tarja
  *  (164 ate contentRight) repartida pelas horas exibidas. */
 static final float FORECAST_CELLS_LEFT=164f;
 static final float FORECAST_TEMP_SIZE=19f;
 static final float FORECAST_CHANCE_SIZE=16f;
 static final float FORECAST_ICON_SIZE=18f;
 static final float FORECAST_DIVIDER_TOP=58f;
 static final float FORECAST_DIVIDER_BOTTOM=90f;
 static final float FORECAST_DIVIDER_WIDTH=1f;
 static float forecastCellWidth(int hours,float contentRight){
  int n=Math.max(1,Math.min(8,hours));
  return (contentRight-4f-FORECAST_CELLS_LEFT)/n;
 }
 /** Hora a hora vivo: temperatura, chance (barra animada), vento/umidade
  *  na primeira hora e próximos dias — dado real Open-Meteo, fundo limpo. */
 private void drawForecastPremium(Canvas c,long elapsed){
  // Foto 2026-12-27 23:46 + beta181 2026-12-28 (Helber): faixa
  // clara central com titulo branco ilegivel e hora a hora
  // duplicada central+lateral. Causa da duplicacao: o L era
  // inferido de geo.dx>0, mas previsao nao tem inset de mapa,
  // entao o bridge nunca passava stripRightEdge e dx ficava 0
  // mesmo com a lateral HORA A HORA aberta. Agora e fato
  // explicito do host (config.forecastSideColumn). Fundo PRETO
  // ABSOLUTO OLED: placa preta opaca sobre todo o corpo da previsao, alpha/xfermode zerados para nenhum
  // estado de pintura anterior clarear a faixa do titulo.
  // Linhas separadas: titulo+min/max, depois (lateral com hora
  // a hora) pico+agora e proximos dias; overlay sem lateral
  // mantem as celulas hora a hora grandes na segunda linha.
  p.setShader(null);p.setXfermode(null);p.setAlpha(255);
  p.setStyle(Paint.Style.FILL);
  p.setColor(Color.BLACK);
  c.drawRect(158f,30f,geo.contentRight,94f,p);
  // Foto 2026-12-29 23:48 (Helber): linha vermelha vertical
  // logo depois do sol nao deveria estar la. Causa provada:
  // este retangulo 158..161 x 31..94 em 0xffbf1827 era o
  // divisor entre a coluna do icone e o corpo. Removido so
  // ele; fundo preto absoluto continua.
  stagger(c,voiceTitle,170,50,22,15,foreground,brand,430,elapsed);
  fitted(c,counted("Mín. "+Math.round(forecast.min)+"° · máx. "
   +Math.round(forecast.max)+"°",elapsed),612,50,19,13,0xffffd778,brand,208);
  String peak=forecast.storm?"Tempestade ~"+forecast.peakHour+"h"
   :forecast.peakChance>=30?"Chuva "+forecast.peakChance+"% às "+forecast.peakHour+"h"
   :"Baixa chance de chuva";
  if(forecast.hail())peak+=" · granizo possível ~"+forecast.hailHour
   +"h ("+forecast.hailChance+"%)";
  String now="";
  if(!forecast.hours.isEmpty()){
   DailyWeatherBrief.Hour h0=forecast.hours.get(0);
   StringBuilder b=new StringBuilder();
   b.append(Math.round(h0.temp)).append("°C agora");
   if(Double.isFinite(h0.wind))b.append(" · vento ").append(Math.round(h0.wind)).append(" km/h");
   if(Double.isFinite(h0.gust))b.append(" · rajadas ").append(Math.round(h0.gust)).append(" km/h");
   if(h0.humidity>=0)b.append(" · umidade ").append(h0.humidity).append("%");
   now=b.toString();
  }
  if(config.forecastSideColumn()){
   // Ordem 2026-12-29 23:53: lateral do L so com a Alberta
   // maior; hora a hora/validade/fonte nao caem -- hora a
   // hora mora aqui na tarja principal paginando com o
   // resumo (pico/agora/proximos dias), validade+fonte no
   // ticker complementar. Pagina troca a cada 4,5s, sem
   // repetir numero entre paginas/ticker.
   if(forecastSidePage(elapsed)==0){
    drawForecastHours(c,elapsed,170f);
    return;
   }
   float pulse=motionEnabled()
    ?.55f+.45f*(float)Math.sin(elapsed/280.0):1f;
   p.setStyle(Paint.Style.FILL);
   p.setColor(Color.argb(Math.round(255*pulse),127,208,255));
   c.drawCircle(175,67,3.4f,p);
   fitted(c,peak,184,72,16f,11f,0xffcfe6f5,data,300);
   if(!now.isEmpty())fitted(c,now,492,72,14.5f,10f,0xff9fd8ff,data,328);
   StringBuilder days=new StringBuilder();
   for(int i=1;i<forecast.days.size()&&i<=3;i++){
    DailyWeatherBrief.Day d=forecast.days.get(i);
    if(days.length()>0)days.append("   ·   ");
    String dd=d.date.length()>=10?d.date.substring(8,10)+"/"+d.date.substring(5,7):d.date;
    days.append(dd).append(" ").append(Math.round(d.min)).append("–")
     .append(Math.round(d.max)).append("°");
    if(d.chance>=0)days.append(" chuva ").append(d.chance).append("%");
   }
   if(days.length()>0)fitted(c,days.toString(),170,90,14.5f,10f,0xffbdcfdd,data,650);
   return;
  }
  drawForecastHours(c,elapsed,FORECAST_CELLS_LEFT);
 }
 /** Pagina da previsao no L: 0=hora a hora, 1=resumo. */
 static int forecastSidePage(long elapsed){
  return (int)((Math.max(0L,elapsed)/4500L)%2L);
 }
 /** Celulas hora a hora grandes (overlay e pagina 0 do L). */
 private void drawForecastHours(Canvas c,long elapsed,float x0){
  int n=Math.min(8,forecast.hours.size());
  if(n<=0)return;
  float cell=(geo.contentRight-4f-x0)/n;
  float grow=motionEnabled()?Math.min(1f,elapsed/900f):1f;
  for(int i=0;i<n;i++){
   DailyWeatherBrief.Hour h=forecast.hours.get(i);
   float x=x0+i*cell;
   boolean hailHour=h.code==96||h.code==99;
   boolean peakHour=h.hour==forecast.peakHour&&forecast.peakChance>=30;
   if(i>0){
    // Divisor fino entre celulas: drawRect recebe
    // esquerda/topo/direita/baixo. A forma antiga
    // drawRect(x-3,58,1,32) desenhava um retangulo
    // translucido enorme sobre a linha do titulo, um por
    // celula, empilhando alpha na faixa branca degradê
    // filmada pelo Helber em 2026-12-29.
    p.setStyle(Paint.Style.FILL);p.setColor(0x33ffffff);
    c.drawRect(x-3,FORECAST_DIVIDER_TOP,
     x-3+FORECAST_DIVIDER_WIDTH,FORECAST_DIVIDER_BOTTOM,p);
   }
   if(peakHour){
    float a=motionEnabled()
     ?.35f+.3f*(float)Math.sin(elapsed/350.0):.6f;
    p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(1.6f);
    p.setColor(Color.argb(Math.round(255*a),77,184,255));
    c.drawRoundRect(x-2,56,x+cell-6,93,7,7,p);
    p.setStyle(Paint.Style.FILL);
   }
   label(c,h.hour+"h",x,68,11.5f,0xff8fa8ba,data,30);
   fitted(c,counted(Math.round(h.temp)+"°",elapsed),x+28,69,
    FORECAST_TEMP_SIZE,15f,foreground,brand,cell-32);
   BroadcastIcons.drawAnimated(c,forecastIcon(h.code,
     h.code==95||hailHour),x,70,FORECAST_ICON_SIZE,
     hailHour?0xffffc46b:0xff7fd0ff,elapsed,iconOpeningDelay,
     effects.mode(),false,0);
   fitted(c,h.chance+"%",x+23,88,FORECAST_CHANCE_SIZE,12f,
    hailHour?0xffffc46b:0xff7fd0ff,brand,cell-27);
   rounded(c,x,90f,cell-8,2.5f,0x33ffffff,1.75f);
   int barColor=hailHour?0xffffb84d:h.chance>=70?0xff4db8ff
    :h.chance>=30?0xff7fd0ff:0xff3d7ea6;
   rounded(c,x,90f,(cell-8)*h.chance/100f*grow,2.5f,barColor,1.75f);
  }
 }

 /** Cor viva de cada estado do CGE (chips, icone, regua). */
 static int cgeLevelColor(String level){
  switch(level==null?"":level){
   case "emergencia":return BroadcastIcons.TINT_EXTREME;
   case "alerta_maximo":return BroadcastIcons.TINT_EXTREME;
   case "alerta":return 0xffff7a59;
   case "atencao":return 0xffffc46b;
   default:return 0xff62c689;
  }
 }
 /** Icone do fenomeno/nivel: calor=sol, deslizamento=triangulo,
  *  alagamento=chuva; alerta maximo sempre o triangulo extremo. */
 static int cgeIcon(CgeStates states){
  CgeStates.State worst=states==null?null:states.worst();
  if(worst==null)return BroadcastIcons.Icon.RAIN;
  if("emergencia".equals(worst.level)
   ||"alerta_maximo".equals(worst.level))
   return BroadcastIcons.Icon.ALERT_EXTREME;
  if("temperatura".equals(worst.kind)
   ||"umidade".equals(worst.kind))return BroadcastIcons.Icon.SUN;
  if("temperatura_baixa".equals(worst.kind))
   return BroadcastIcons.Icon.SNOW;
  if("deslizamento".equals(worst.kind))
   return BroadcastIcons.Icon.ALERT_SEVERE;
  return BroadcastIcons.Icon.RAIN;
 }
 /** Rolante devagar com pausas nas pontas (nunca "..."): pausa
  *  inicial, desliza a 28 un/s, pausa no fim e volta. Sem
  *  movimento (OFF/SOFT assentado) fica no inicio legivel. */
 static float cgeScrollOffset(long elapsed,float overflow,
                              boolean animated){
  if(!animated||overflow<=0)return 0f;
  float travelMs=overflow/28f*1000f;
  float cycle=2500f+travelMs+1800f;
  float t=Math.max(0,elapsed)%cycle;
  if(t<2500f)return 0f;
  if(t>2500f+travelMs)return overflow;
  return overflow*(t-2500f)/travelMs;
 }
 /**
  * Tarja CGE premium: placa CGE/SAO PAULO com regua na cor do
  * estado, icone animado do fenomeno, titulo stagger, chips das
  * areas por nivel (contagem real, pulso no pior estado) e a
  * linha das areas inteira rolando devagar com pausas quando nao
  * cabe -- fundo limpo, nada atras das letras, nenhuma area
  * cortada com "...". Relogio/ticker/logo oficiais do chrome.
  */
 private void drawCge(Canvas c,long elapsed){
  CgeStates states=cge;
  if(states==null)return;
  String worstLevel=states.worstLevel();
  int levelColor=cgeLevelColor(worstLevel);
  boolean extreme="emergencia".equals(worstLevel)
   ||"alerta_maximo".equals(worstLevel);
  // Placa-emblema (mesmo centro optico das outras placas).
  civilCentered(c,"CGE",68f,42f,21f,16f,96f,brand,Color.WHITE);
  long settle=Math.max(iconOpeningDelay,effects.entranceMs());
  float pulse=BroadcastIcons.alertPulse(extreme,elapsed,settle,
   effects.mode());
  int rule=Color.argb(Math.round(255*(.75f+.25f*pulse)),
   Color.red(levelColor),Color.green(levelColor),
   Color.blue(levelColor));
  float centerY=62f;
  if(extreme){
   fill(c,24f,centerY-3.1f,34f,1.7f,rule);
   fill(c,78f,centerY-3.1f,34f,1.7f,rule);
   fill(c,24f,centerY+1.4f,34f,1.7f,rule);
   fill(c,78f,centerY+1.4f,34f,1.7f,rule);
  }else{
   fill(c,24f,centerY-.7f,34f,1.4f,rule);
   fill(c,78f,centerY-.7f,34f,1.4f,rule);
  }
  BroadcastIcons.drawAnimated(c,cgeIcon(states),58f,52f,20f,
   levelColor,elapsed,settle,effects.mode(),false,0);
  civilCentered(c,"SÃO PAULO",68f,84f,11.5f,9.5f,96f,data,
   0xffdae2e8);
  // Icone heroi do fenomeno na coluna livre, titulo stagger.
  eventIcon(c,cgeIcon(states),levelColor,128f,40f,32f,elapsed,
   effects.mode());
  stagger(c,states.title,170,50,22,15,
   voiceChanged?effects.valueInk(foreground,0xff92e4ff,elapsed)
   :foreground,brand,650,elapsed);
  // Chips por nivel: rotulo + contagem real de areas (+ CALOR
  // quando o grupo e so de altas temperaturas).
  float x=170f;
  int chipIndex=0;
  for(String level:CgeStates.LEVELS){
   java.util.List<CgeStates.State> group=states.byLevel(level);
   if(group.isEmpty())continue;
   String onlyKind=null;boolean singleKind=true;
   for(CgeStates.State state:group){
    if(onlyKind==null)onlyKind=state.kind;
    else if(!onlyKind.equals(state.kind))singleKind=false;
   }
   String tag=!singleKind?"":"temperatura".equals(onlyKind)?" · CALOR"
    :"temperatura_baixa".equals(onlyKind)?" · FRIO"
    :"umidade".equals(onlyKind)?" · UMIDADE"
    :"deslizamento".equals(onlyKind)?" · DESLIZAMENTO":"";
   String text=CgeStates.levelLabel(level)+tag+" · "
    +counted(group.size()+(group.size()==1?" área":" áreas"),elapsed);
   p.setTypeface(brand);p.setTextScaleX(1f);p.setTextSize(13);
   float width=p.measureText(text)+22f;
   if(x+width>820f)break; // linha das areas abaixo leva tudo
   int color=cgeLevelColor(level);
   boolean worst=level.equals(worstLevel);
   float grow=motionEnabled()
    ?Math.min(1f,Math.max(0f,(elapsed-chipIndex*140)/500f)):1f;
   int fillAlpha=Math.round((worst?64+44*pulse:44)*grow);
   p.setShader(null);p.setStyle(Paint.Style.FILL);
   p.setColor(Color.argb(fillAlpha,Color.red(color),
    Color.green(color),Color.blue(color)));
   c.drawRoundRect(x,56f,x+width,74f,9f,9f,p);
   p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(1.1f);
   p.setColor(Color.argb(Math.round(200*grow),Color.red(color),
    Color.green(color),Color.blue(color)));
   c.drawRoundRect(x,56f,x+width,74f,9f,9f,p);
   p.setStyle(Paint.Style.FILL);
   p.setColor(Color.argb(Math.round(255*grow),Color.red(color),
    Color.green(color),Color.blue(color)));
   c.drawCircle(x+10f,65f,3.2f,p);
   label(c,text,x+17f,69.5f,13,
    Color.argb(Math.round(255*grow),255,255,255),brand,width-18f);
   x+=width+8f;chipIndex++;
  }
  // Areas inteiras por estado, com desde quando: encolhe antes
  // de rolar devagar com pausas; nunca reticencias.
  StringBuilder areas=new StringBuilder();
  for(String level:CgeStates.LEVELS){
   java.util.List<CgeStates.State> group=states.byLevel(level);
   if(group.isEmpty())continue;
   if(areas.length()>0)areas.append("   ·   ");
   areas.append(CgeStates.levelLabel(level)).append(": ");
   for(int i=0;i<group.size();i++){
    if(i>0)areas.append(" · ");
    areas.append(group.get(i).line());
   }
  }
  String line=areas.length()==0
   ?"Sem estado acima de observação no boletim vigente."
   :areas.toString();
  p.setTypeface(data);p.setTextScaleX(1f);p.setTextSize(14);
  float textWidth=p.measureText(line);
  if(textWidth<=650f){
   label(c,line,170,88,14,0xffbdcfdd,data,650);
  }else{
   float offset=cgeScrollOffset(elapsed,textWidth-650f,
    motionEnabled());
   c.save();c.clipRect(170f,76f,820f,93f);
   label(c,line,170f-offset,88,14,0xffbdcfdd,data,Float.MAX_VALUE);
   c.restore();
  }
 }
 private void drawVoiceStatus(Canvas c,long elapsed){
  if(kind==WEATHER_OBSERVATION)eventCategory(c,"OBSERVADO",satelliteLightning?"GOES-19":"METAR");
  else eventCategory(c,modelIngredient?"MODELO":dailyWeatherText!=null?"PREVISÃO":"CONSULTA",dailyWeatherText!=null?"OPEN-METEO":"POR VOZ");
  // One animated icon in the free column before the title, FULL
  // continuo em todas as categorias (tarjas vivas); voice bars move
  // only while narration really plays.
  String head=voiceTitle==null?"":voiceTitle.toUpperCase(Locale.ROOT);
  TvEffectsController.EffectsMode mode=effects.mode();
  if(kind==WEATHER_OBSERVATION)
   eventIcon(c,satelliteLightning?BroadcastIcons.Icon.STORM
    :BroadcastIcons.Icon.SATELLITE,satelliteLightning
    ?BroadcastIcons.TINT_STORM:BroadcastIcons.TINT_SATELLITE,
    128f,40f,32f,elapsed,mode);
  else if(head.contains("TEMPESTADE")||head.contains("RAIOS"))
   eventIcon(c,BroadcastIcons.Icon.STORM,BroadcastIcons.TINT_STORM,
    128f,40f,32f,elapsed,mode);
  else if(head.contains("GRANIZO"))
   eventIcon(c,BroadcastIcons.Icon.HAIL,BroadcastIcons.TINT_STORM,
    128f,40f,32f,elapsed,mode);
  else if(head.contains("POTENCIAL SEVERO"))
   eventIcon(c,BroadcastIcons.Icon.ALERT_SEVERE,BroadcastIcons.TINT_SEVERE,
    128f,40f,32f,elapsed,mode);
  else if(dailyWeatherText!=null){
   int hero=forecast==null?BroadcastIcons.Icon.SUN
    :forecast.hail()?BroadcastIcons.Icon.HAIL
    :forecastIcon(forecast.hours.isEmpty()?-1:forecast.hours.get(0).code,forecast.storm);
   eventIcon(c,hero,heroTint(hero),128f,40f,32f,elapsed,mode);
  }
  else
   eventIcon(c,BroadcastIcons.Icon.VOICE,BroadcastIcons.TINT_VOICE,
    128f,40f,32f,elapsed,mode);
  if(forecast!=null){drawForecastPremium(c,elapsed);return;}
  if(dailyWeatherText!=null){
   stagger(c,voiceTitle,170,52,23,17,foreground,brand,650,elapsed);
   // Diagramação (foto 2026-12-22 23:46): corpo recortado na faixa
   // do corpo (acima do rodapé/relógio, à direita do ícone) — texto
   // nunca atrás do relógio nem sobre o ticker, fundo limpo.
   c.save();c.clipRect(170,54,820,93);c.translate(170,56);
   dailyWeatherText.draw(c);c.restore();
   if(!severePotential.isEmpty())label(c,severePotential,170,95,12,0xffffd778,data,650);
   return;
  }
  stagger(c,voiceTitle,170,BroadcastVisuals.centeredBodyBaseline(p,brand,27),
   27,16,voiceChanged?effects.valueInk(foreground,0xff92e4ff,elapsed)
   :foreground,brand,680,elapsed);
  label(c,voiceDetail,170,88,16,0xffbdcfdd,data,680);
 }
 // Dedicated, balanced Brent and USD/BRL panels sharing the full OLED band.
 // Always keep state and variation inside their own columns.
 // Diagramação simétrica (Helber, 2026-12-20: cards nao pareciam
 // diagramados): os dois ativos na MESMA grade -- rotulo+status
 // na linha de cima, preco+pilula na linha do meio, referencia+
 // grafico na linha de baixo. Antes o BRENT morava na linha do
 // preco e o DOLAR acima dele. A coluna do preco do Brent comeca
 // depois do icone (130) para a subcoluna preco->pilula ter a
 // mesma largura da do dolar (208 x 209): preco colado na borda
 // esquerda afastava a pilula do valor e quebrava a grade.
 static final float MARKET_LABEL_BASELINE=44f;
 static final float MARKET_BRENT_LABEL_X=52f;
 static final float MARKET_BRENT_PRICE_X=130f, MARKET_BRENT_STATUS_X=338f;
 static final float MARKET_DIVIDER_X=485f, MARKET_DOLLAR_X=502f, MARKET_DOLLAR_STATUS_X=711f;
 // Overlay (fora do L): o grafico NUNCA fica atras dos numeros
 // (Helber, 2026-12-18: "os graficos aparecem atras dos numeros
 // quando nao esta em L"). Cada serie real mora num painel
 // proprio sob a coluna status/pilula, entre a pilula (base 69,
 // fundo maximo 69+7+1,6 de balanco=77,6) e a linha de acento
 // (y=92): nenhum texto passa por cima nem por tras dele. A
 // referencia encolhe para a largura livre a esquerda do painel
 // (encolhe antes de elipsar, como sempre). No L nada muda: a
 // tarja so diz COTAÇÕES e os valores/graficos vao na lateral.
 static final float MARKET_PRICE_BASELINE=69f;
 static final float MARKET_CHART_TOP=78f, MARKET_CHART_BOTTOM=91f;
 static final float MARKET_BRENT_CHART_LEFT=338f,
  MARKET_BRENT_CHART_RIGHT=478f;
 static final float MARKET_DOLLAR_CHART_LEFT=711f,
  MARKET_DOLLAR_CHART_RIGHT=824f;
 static final float MARKET_REFERENCE_BASELINE=88f;
 static final float MARKET_BRENT_REFERENCE_MAX=200f,
  MARKET_DOLLAR_REFERENCE_MAX=200f;
 /** Painel proprio do grafico da serie real no overlay: vidro
  *  discreto na cor do sinal, area viva desenhando e ponta
  *  pulsando (TarjaViva), sem serie = nenhum painel (vazio
  *  honesto, nenhum ponto sintetizado). */
 private void marketChartPanel(Canvas c,double[] series,float left,
                               float right,int color,long elapsed){
  if(series==null||series.length<2)return;
  p.setShader(null);p.setStyle(Paint.Style.FILL);
  p.setColor(Color.argb(22,255,255,255));
  c.drawRoundRect(left,MARKET_CHART_TOP,right,MARKET_CHART_BOTTOM,
   4f,4f,p);
  p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(1f);
  p.setColor(Color.argb(80,Color.red(color),Color.green(color),
   Color.blue(color)));
  c.drawRoundRect(left,MARKET_CHART_TOP,right,MARKET_CHART_BOTTOM,
   4f,4f,p);
  p.setStyle(Paint.Style.FILL);
  TarjaViva.drawAreaChart(c,p,series,left+4f,MARKET_CHART_TOP+3f,
   right-4f,MARKET_CHART_BOTTOM-2.5f,color,elapsed,
   iconOpeningDelay,effects.mode());
 }
 /** Pilula de percentual: fundo de vidro na cor do sinal real,
  *  balancando na direcao real (FULL), valor contando ate o real.
  *  Sem percentual real, texto honesto sem pilula. */
 private void percentPill(Canvas c,String text,Double percent,float x,
                          float baseline,float maxWidth,long elapsed){
  int direction=percent==null?0:percent>0?1:percent<0?-1:0;
  int color=percent==null?0xffc5d6df:percent>=0?0xff75edb2:0xffff7687;
  String shown=counted(text,elapsed);
  if(percent==null){fitted(c,shown,x,baseline,25,16,color,brand,maxWidth);return;}
  float bob=TarjaViva.pillBob(elapsed,effects.mode(),direction);
  p.setTypeface(brand);p.setTextScaleX(1f);
  float size=25;p.setTextSize(size);
  while(size>16&&p.measureText(shown)>maxWidth-16){size-=.5f;p.setTextSize(size);}
  float width=Math.min(maxWidth,p.measureText(shown)+16);
  p.setShader(null);p.setStyle(Paint.Style.FILL);
  p.setColor(Color.argb(46,Color.red(color),Color.green(color),
   Color.blue(color)));
  c.drawRoundRect(x,baseline-size+2+bob,x+width,baseline+7+bob,9,9,p);
  p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(1.1f);
  p.setColor(Color.argb(170,Color.red(color),Color.green(color),
   Color.blue(color)));
  c.drawRoundRect(x,baseline-size+2+bob,x+width,baseline+7+bob,9,9,p);
  p.setStyle(Paint.Style.FILL);
  fitted(c,shown,x+8,baseline+bob,size,16,color,brand,maxWidth-16);
 }
 private void drawBrent(Canvas c,long elapsed){
  refreshMarket();
  int direction=brent==null||brent.percent==null?0
   :brent.percent>0?1:brent.percent<0?-1:0;
  if(marketHeadlineOnly){
   // So "COTAÇÕES" no corpo da tarja; valores/graficos na lateral
   // do L. Fundo limpo atras do titulo (Helber, 2026-12-18: o
   // grafico azul atras do COTACOES nao fica bom) -- letras
   // entrando e icone animado, nada atras competindo.
   stagger(c,"COTAÇÕES",20,73,40,24,Color.WHITE,brand,700,elapsed);
   BroadcastIcons.drawAnimated(c,BroadcastIcons.Icon.MARKET,262f,38f,34f,
    BroadcastIcons.TINT_MARKET,elapsed,iconOpeningDelay,effects.mode(),
    false,headlineDirection);
   return;
  }
  // Grafico de area vivo em painel proprio sob cada coluna
  // status/pilula, so com serie real da fonte (closes de 1 min);
  // cor pelo sinal real do percentual. Nunca atras de preco,
  // pilula, status ou referencia (ver constantes acima).
  if(brent!=null)marketChartPanel(c,brent.series,
   MARKET_BRENT_CHART_LEFT,MARKET_BRENT_CHART_RIGHT,
   direction<0?0xffff7687:0xff75edb2,elapsed);
  int dollarDirection=dollar==null||dollar.percent==null?0
   :dollar.percent>0?1:dollar.percent<0?-1:0;
  if(dollar!=null)marketChartPanel(c,dollar.series,
   MARKET_DOLLAR_CHART_LEFT,MARKET_DOLLAR_CHART_RIGHT,
   dollarDirection<0?0xffff7687:0xff75edb2,elapsed);
  // One animated market icon; its arrow follows the real Brent sign.
  BroadcastIcons.drawAnimated(c,BroadcastIcons.Icon.MARKET,22f,31f,20f,
   BroadcastIcons.TINT_MARKET,elapsed,iconOpeningDelay,effects.mode(),
   false,direction);
  final int ink=Color.WHITE, muted=0xffc5d6df;
  stagger(c,"BRENT",MARKET_BRENT_LABEL_X,MARKET_LABEL_BASELINE,18,15,0xffff7687,brand,100,elapsed);
  stagger(c,"DÓLAR USD/BRL",MARKET_DOLLAR_X,MARKET_LABEL_BASELINE,18,15,ink,brand,199,elapsed);
  // Red Brent / USD divider is drawn by the shared newsroom template.
  fitted(c,brent==null?"US$ —":counted("US$ "+amount(brent.price),elapsed),MARKET_BRENT_PRICE_X,MARKET_PRICE_BASELINE,32,19,brent==null||!brentChanged?ink:effects.valueInk(ink,0xff92e4ff,elapsed),brand,MARKET_BRENT_REFERENCE_MAX);
  fitted(c,marketPending?"CONSULTANDO":demo?"SIMULADO":marketHeaderStatus(brentSession),MARKET_BRENT_STATUS_X,44,16,12,demo?muted:brentStateChanged?effects.valueInk(sessionColor(brentSession),Color.WHITE,elapsed):sessionColor(brentSession),brand,135);
  String oil=brent==null||brent.percent==null?"VAR. —":(brent.percent>=0?"▲ +":"▼ ")+amount(brent.percent)+"%";
  percentPill(c,oil,brent==null?null:brent.percent,MARKET_BRENT_STATUS_X,MARKET_PRICE_BASELINE,135,elapsed);
  fitted(c,marketReference("NYMEX",brentSession,brent==null?null:brent.at),MARKET_BRENT_PRICE_X,MARKET_REFERENCE_BASELINE,14,12,muted,data,MARKET_BRENT_REFERENCE_MAX);
  fitted(c,dollar==null?"R$ —":counted("R$ "+fxAmount(dollar.price),elapsed),MARKET_DOLLAR_X,MARKET_PRICE_BASELINE,32,19,dollar==null||!dollarChanged?ink:effects.valueInk(ink,0xff92e4ff,elapsed),brand,199);
  fitted(c,marketPending?"CONSULTANDO":demo?"SIMULADO":marketHeaderStatus(dollarSession),MARKET_DOLLAR_STATUS_X,44,16,12,demo?muted:dollarStateChanged?effects.valueInk(sessionColor(dollarSession),Color.WHITE,elapsed):sessionColor(dollarSession),brand,113);
  Double change=dollar==null?null:dollar.percent;
  String fx=change==null?"VAR. —":(change>=0?"▲ +":"▼ ")+amount(change)+"%";
  percentPill(c,fx,change,MARKET_DOLLAR_STATUS_X,MARKET_PRICE_BASELINE,113,elapsed);
  fitted(c,marketReference("YAHOO",dollarSession,dollar==null?null:dollar.at),MARKET_DOLLAR_X,MARKET_REFERENCE_BASELINE,14,12,muted,data,MARKET_DOLLAR_REFERENCE_MAX);
 }
 private String marketReference(String source,MarketState session,Long at){
  if(at==null)return marketPending?"AGUARDANDO FONTE":"SEM COTAÇÃO CONFIRMADA";
  String reference=session.value==MarketState.OPEN?"REF. ":"ÚLTIMA COTAÇÃO ";
  return reference+BrentQuote.reference(at)+" · "+source;
 }
 private boolean mapLoading(){return weatherMapLoading.getAsBoolean()||kind==SATELLITE&&satelliteStatus.startsWith("Consultando");}
 private static String stormMovement(ArgosMapFrame frame){
  return frame.stormMovementText;
 }
 private static String stormHeadline(ArgosMapFrame frame){
  return frame.stormPeakDbz>=50?"NÚCLEO INTENSO OBSERVADO":"NÚCLEO DE CHUVA OBSERVADO";
 }
 static String stormTime(ArgosMapFrame frame){
  java.time.format.DateTimeFormatter time=java.time.format.DateTimeFormatter.ofPattern("HH:mm")
   .withZone(java.time.ZoneId.of("America/Sao_Paulo"));
  return time.format(java.time.Instant.ofEpochMilli(frame.stormPreviousAt))+" → "+
   time.format(java.time.Instant.ofEpochMilli(frame.at))+" BRT";
 }
 private void drawSatelliteNews(Canvas c,ArgosMapFrame frame,long elapsed){
  eventIcon(c,frame!=null&&frame.isStorm()?BroadcastIcons.Icon.STORM
   :BroadcastIcons.Icon.SATELLITE,frame!=null&&frame.isStorm()
   ?BroadcastIcons.TINT_STORM:BroadcastIcons.TINT_SATELLITE,
   121f,48f,18f,elapsed,effects.mode());
  if(frame!=null&&frame.isStorm()){
   eventCategory(c,"OBSERVADO",frame.radarSource());
   stagger(c,stormHeadline(frame)+" · "+frame.stormPlace.toUpperCase(java.util.Locale.ROOT),
    170f,52f,24f,18f,foreground,brand,650f,elapsed);
   String evidence=counted("Pico "+Math.round(frame.stormPeakDbz)+" dBZ",elapsed)
    +" · "+stormMovement(frame);
   if(frame.hasHailSignal())evidence+=" · Granizo possível";

   label(c,evidence,170,74,15,0xffb8d2df,data,650);
   if(severePotential.isEmpty())label(c,stormTime(frame),170,91,13,0xffb8d2df,data,650);
   else label(c,severePotential,170,91,13,0xffffd778,data,650);
   return;
  }
  if(frame!=null&&frame.isRadar()){eventCategory(c,frame.satelliteBase?"SATÉLITE + RADAR":"RADAR",frame.radarSource());stagger(c,(frame.satelliteBase?"SATÉLITE + RADAR · ":"RADAR OBSERVADO · ")+frame.scope.name,142,BroadcastVisuals.centeredBodyBaseline(p,brand,28),28,16,foreground,brand,705,elapsed);label(c,InfraredPlan.timing(frame.at,System.currentTimeMillis())+" · "+(frame.isRainViewer()?"COBERTURA VARIÁVEL":"dBZ, NÃO mm/h"),142,88,16,0xffb8d2df,data,705);return;}
  eventCategory(c,"SATÉLITE","GOES-EAST");
  stagger(c,frame==null?(mapLoading()?"CONSULTANDO FONTES":"IMAGEM INDISPONÍVEL"):"GOES-EAST · "+frame.scope.name,142,BroadcastVisuals.centeredBodyBaseline(p,brand,28),28,16,foreground,brand,705,elapsed);
  label(c,frame==null?(satellite==null?satelliteStatus:"Imagem indisponível"):InfraredPlan.timing(frame.at,System.currentTimeMillis())+
    " · IMAGEM INFRAVERMELHA · NÃO É RADAR DE CHUVA",142,88,16,0xffb8d2df,data,705);
 }
 static int weatherInsetDp(Context c){return BannerMapPlacement.insetDp(c);}
 static float portraitWidth(float physicalHeight,float xScale){return BannerMapPlacement.portraitWidth(physicalHeight,xScale);}
 /**
  * Frame do inset: WEATHER/RAIN leem o supplier vivo do overlay; sem
  * supplier (host Mosaico) ou supplier ainda sem frame real, vale o
  * frame fixo entregue na criacao/setMapFrame (placeholder ou imagem
  * tardia da chuva). Supplier vazio nunca apaga o frame bom.
  */
 static ArgosMapFrame frameFor(int kind,ArgosMapFrame supplied,
                               ArgosMapFrame fixed){
  if(kind==WEATHER||kind==RAIN||kind==CGE)
   return supplied!=null?supplied:fixed;
  return fixed;
 }
 private ArgosMapFrame currentFrame(){
  ArgosMapFrame frame=frameFor(kind,
      (kind==WEATHER||kind==RAIN||kind==CGE)&&weatherSatellite!=null
          ?weatherSatellite.get():null,satellite);
  long now=android.os.SystemClock.uptimeMillis();
  if(mapFrameRoot!=frame){if(mapFrameRoot==null||frame==null)mapFrameStart=now;mapFrameRoot=frame;}
  return ArgosMapFrame.displayFrame(frame,Math.max(0,now-mapFrameStart),System.currentTimeMillis());
 }
 private void drawMap(Canvas c,ArgosMapFrame anchor,long now){
  // Sequencia animada: o inset mostra o frame dominante da
  // timeline (crossfade entre vizinhos); cabecalho/ticker da tarja
  // continuam ancorados no mais novo (anchor). Sem sequencia, o
  // desenho e exatamente o de sempre.
  ArgosMapSequence.State sequence=mapSequence.size()>=2
   ?ArgosMapSequence.stateAt(mapSequence.size(),now-mapSequenceStart,
     effects.bodyMode()):null;
  ArgosMapFrame displayed=sequence==null?anchor
   :mapSequence.get(sequence.dominantIndex);
  if(mapSpace<=0||mapReveal<=0||!(kind==WEATHER||kind==RAIN||kind==SATELLITE||kind==STORM_FORECAST||kind==WEATHER_OBSERVATION||kind==CIVIL_ALERT||kind==POTENTIAL_FORECAST||kind==CGE))return;
  if((kind==WEATHER_OBSERVATION||kind==CIVIL_ALERT||kind==POTENTIAL_FORECAST)&&displayed==null)return;
  float sx=getWidth()/960f,sy=getHeight()/(126f+mapSpace);if(sx<=0||sy<=0)return;
  float fw=BannerMapPlacement.frameWidth(config.mapLeftEdge(),config.mapRightEdge());
  float fh=BannerMapPlacement.frameHeight(config.mapLeftEdge(),config.mapRightEdge(),mapSpace);
  float footerTop=fh-46f,textWidth=fw-16f;
  int placement=BannerMapPlacement.begin(c,sx,sy,mapSpace,126f,mapBelow,mapReveal,effects.full(),config.mapRightEdge(),config.mapLeftEdge());
  int save=mapReveal<1?c.saveLayerAlpha(0,0,fw,fh,Math.round(255*mapReveal)):c.save();
  rounded(c,0,0,fw,fh,Color.BLACK,5);
  boolean radar=displayed!=null&&displayed.isRadar();
  if(sequence==null){
   if(fadingFrame!=displayed){fadingFrame=displayed;imageReadyAt=now;}
   drawMapImage(c,displayed,fw,fh,effects.imageOpacity(now-imageReadyAt));
  }else{
   // Crossfade real: o anterior inteiro por baixo, o que entra por
   // cima com o alpha da timeline. Sem Ken Burns, sem interpolar
   // eco/raio -- so as duas imagens reais se cruzando.
   if(sequence.previousIndex>=0)
    drawMapImage(c,mapSequence.get(sequence.previousIndex),fw,fh,255);
   drawMapImage(c,mapSequence.get(sequence.index),fw,fh,
    sequence.incomingAlpha);
  }
  if(displayed==null)drawMapPlaceholder(c,fw,fh,now);
  if(forecastScope!=null)drawForecastPoint(c,displayed,fw,fh);
  fill(c,0,0,fw,23,Color.BLACK);fill(c,0,0,4,23,OledNewsChrome.RED_DARK);fill(c,0,22,fw,1,OledNewsChrome.RED_DARK);
  // Cabecalho do inset encolhe antes de elipsar (nunca clip mudo).
  fitted(c,displayed==null?(forecastScope==null?(kind==WEATHER||kind==CGE?"SATÉLITE + IR · SÃO PAULO":"MAPA METEOROLÓGICO"):"LOCAL DA PREVISÃO · "+forecastScope.name):radar?(displayed.satelliteBase?"SATÉLITE + RADAR · "+displayed.scope.name:displayed.isStorm()?"RADAR "+displayed.radarSource()+" · "+displayed.scope.name:displayed.isRainViewer()?"RADAR · "+displayed.scope.name:"RADAR · "+displayed.scope.name):"INFRAVERMELHO · "+displayed.scope.name,8,16,13,9.5f,Color.WHITE,brand,textWidth);
  fill(c,0,footerTop,fw,46,Color.BLACK);
  if(radar&&displayed.isStorm()){
   label(c,stormMovement(displayed)+" · "+Math.round(displayed.stormPeakDbz)+" dBZ",8,footerTop+13,10,Color.WHITE,data,textWidth);
   label(c,displayed.hasHailSignal()?"GRANIZO POSSÍVEL":displayed.satelliteBase?"ECO SOBRE SATÉLITE+RELEVO":"SEM DADO FORA DA COBERTURA",8,footerTop+28,8,0xffd3d7da,data,textWidth);
  }else if(forecastScope!=null){
   label(c,kind==WEATHER_OBSERVATION?(satelliteLightning?"CÍRCULO · RAIOS NA ÁREA":"CÍRCULO · ESTAÇÃO METAR"):"CÍRCULO · PONTO DA PREVISÃO",8,footerTop+13,9,0xffffd778,data,textWidth);
   label(c,radar?"RADAR OBSERVADO · RainViewer":"Sem imagem recente no ponto",8,footerTop+28,9,0xffd3d7da,data,textWidth);
  }else if(radar&&kind==CIVIL_ALERT){
   if(displayed.isRainViewer()){
    label(c,displayed.satelliteBase?"ECO SOBRE SATÉLITE+RELEVO":"ECO DE RADAR OBSERVADO",8,footerTop+13,9,Color.WHITE,data,textWidth);
    label(c,"RADAR REGIONAL · RainViewer",8,footerTop+28,9,0xffd3d7da,data,textWidth);
   }else{
    label(c,displayed.partialRadarCoverage?"COBERTURA PARCIAL DO RADAR":displayed.satelliteBase?"SATÉLITE + RADAR · dBZ":"REFLETIVIDADE · dBZ",8,footerTop+13,8,Color.WHITE,data,textWidth);
    label(c,"RainViewer · eco observado",8,footerTop+28,9,0xffd3d7da,data,textWidth);
   }
  }else if(radar&&displayed.isRainViewer()){
   label(c,"REFLETIVIDADE · UNIVERSAL BLUE",8,footerTop+13,10,Color.WHITE,data,textWidth);
   label(c,displayed.satelliteBase?"rainviewer.com · eco sobre satélite":"rainviewer.com · cobertura parcial",8,footerTop+28,9,0xffd3d7da,data,textWidth);
  }else if(radar){
   float legendStep=(fw-18f)/RadarIntensity.count();
   for(int i=0;i<RadarIntensity.count();i++){float x=9+i*legendStep;fill(c,x,footerTop+2,legendStep-1,5,RadarIntensity.color(i)|0xff000000);label(c,RadarIntensity.label(i).split("–")[0],x,footerTop+16,9,Color.WHITE,data,legendStep-1);}
   label(c,displayed.satelliteBase?"RainViewer · eco sobre satélite + IR":"RainViewer · dBZ · cobertura parcial",8,footerTop+28,9,0xffd3d7da,data,textWidth);
  }else if(displayed!=null){
   if(displayed.legend!=null&&!displayed.legend.isRecycled()){
    p.setColor(Color.WHITE);p.setStyle(Paint.Style.FILL);p.setAlpha(255);p.setFilterBitmap(true);
    float r=Math.min((fw-58f)/displayed.legend.getWidth(),20f/displayed.legend.getHeight());float w=displayed.legend.getWidth()*r,h=displayed.legend.getHeight()*r;
    float legendX=49+(fw-200f)/2;c.drawBitmap(displayed.legend,null,new RectF(legendX,footerTop+1,legendX+w,footerTop+1+h),p);
   }
   label(c,"IR · °C",8,footerTop+14,9,Color.WHITE,data,40);
   label(c,displayed.source==ArgosMapFrame.Source.REALEARTH?"RealEarth / NOAA":"NASA GIBS / NOAA",8,footerTop+28,10,0xffd3d7da,data,textWidth);
  }else label(c,kind==CGE?"Mapa satélite + IR · consultando…":mapLoading()?"Consultando fontes…":kind==WEATHER?"Radar recente indisponível":"Dados indisponíveis",8,footerTop+28,11,Color.WHITE,data,textWidth);
  if(sequence!=null){
   // Horario do footer avanca frame a frame (dominante), ticks
   // discretos no footer preto -- fundo limpo, nada sobre letras.
   float ticksWidth=mapSequence.size()*13f;
   fitted(c,sequenceTiming(displayed,System.currentTimeMillis()),8,fh-5,
    10,8,0xffd3d7da,brand,textWidth-ticksWidth);
   for(int i=0;i<mapSequence.size();i++){
    float x=fw-8f-ticksWidth+i*13f;
    fill(c,x,fh-9f,10f,3f,i==sequence.dominantIndex?0xffffd778:0xff3a3f45);
   }
   String phase=displayed.phaseLabel();
   if(!phase.isEmpty()){
    p.setTypeface(brand);p.setTextSize(9);
    float chipWidth=p.measureText(phase)+14f;
    rounded(c,fw-8f-chipWidth,27f,chipWidth,15f,0xd9000000,7f);
    p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(1);
    p.setColor(0xffffd778);
    c.drawRoundRect(fw-8f-chipWidth,27f,fw-8f,42f,7f,7f,p);
    p.setStyle(Paint.Style.FILL);
    label(c,phase,fw-8f-chipWidth+7f,38f,9,0xffffd778,brand,chipWidth);
   }
  }else if(displayed!=null)label(c,InfraredPlan.timing(displayed.at,System.currentTimeMillis()),8,fh-5,10,0xffd3d7da,brand,textWidth);
  p.setColor(0xff45484d);p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(1);c.drawRoundRect(0,0,fw,fh,5,5,p);p.setStyle(Paint.Style.FILL);
  c.restoreToCount(save);c.restoreToCount(placement);
 }
 /**
  * Retangulo de destino do bitmap na caixa de imagem
  * (fw-4 x fh-70, topo 24: cabecalho 23 + 1, rodape 46).
  * Coluna do L (quadro nao historico, ex.: 209x352 -> caixa
  * 205x282) e civil em qualquer quadro: cover -- preenche a caixa
  * inteira sem distorcer, recorte centrado do excedente (o frame
  * civil ja nasce portrait do produtor, entao no civil o recorte
  * e so o contexto expandido; na sequencia landscape e o centro
  * real do frame). Sem isso o fit-inside de um bitmap 1024x972
  * na caixa 205x282 desenhava 205x195 e sobravam ~44 unidades de
  * preto entre o cabecalho e o mapa (foto beta117, civil MG).
  * Overlay historico 200x250 dos demais eventos: fit-inside
  * exato de sempre, pixel-igual.
  */
 static float[] mapImageDest(float fw,float fh,int bmpW,int bmpH,
                             boolean civil){
  float boxW=fw-4f,boxH=fh-70f;
  boolean historical=fw==BannerMapPlacement.FRAME_WIDTH
   &&fh==BannerMapPlacement.FRAME_HEIGHT;
  float ratio=civil||!historical
   ?Math.max(boxW/bmpW,boxH/bmpH)
   :Math.min(boxW/bmpW,boxH/bmpH);
  float w=bmpW*ratio,h=bmpH*ratio;
  return new float[]{(fw-w)/2,24+(boxH-h)/2,(fw+w)/2,24+(boxH+h)/2};
 }
 /**
  * Placeholder premium do inset (foto Helber 2026-12-24 19:17:
  * lateral preta "Aguardando frame do radar..." no comeco de
  * quase todo alerta, mapa so depois). Enquanto o frame real
  * nao chega, o quadro nunca e preto vazio: vidro azul-noite em
  * gradiente, aneis de radar dourados expandindo, varredura
  * girando, pin dourado pulsando no centro e barra de consulta
  * viva -- tudo contido na caixa da imagem (entre cabecalho e
  * rodape, nada atras das letras) e sem fingir imagem, fonte
  * nem horario: o texto honesto continua no rodape. Reduced
  * motion congela na pose completa. O frame real substitui
  * isto inteiro ao chegar, sem re-entrada.
  */
 private void drawMapPlaceholder(Canvas c,float fw,float fh,long now){
  float top=24f,bottom=fh-46f;
  if(bottom<=top+8f)return;
  int clip=c.save();c.clipRect(2f,top,fw-2f,bottom);
  p.setStyle(Paint.Style.FILL);p.setAlpha(255);
  p.setShader(new LinearGradient(0f,top,0f,bottom,
   0xff10202f,0xff060b12,Shader.TileMode.CLAMP));
  c.drawRect(2f,top,fw-2f,bottom,p);
  p.setShader(null);
  float cx=fw/2f,cy=(top+bottom)/2f;
  float maxR=Math.min(fw,bottom-top)*0.42f;
  boolean motion=motionEnabled();
  // Aneis do radar expandindo e desvanecendo, defasados.
  p.setStyle(Paint.Style.STROKE);
  for(int i=0;i<3;i++){
   float phase=motion?((now%2400L)/2400f+i/3f)%1f:0.35f+i*0.3f;
   p.setStrokeWidth(1.4f);
   p.setColor(0xffc4a16a);
   p.setAlpha(Math.round(150f*(1f-phase)));
   c.drawCircle(cx,cy,Math.max(2f,maxR*phase),p);
  }
  // Grade fixa discreta do escopo (sem fingir mapa).
  p.setColor(0xff2a4258);p.setAlpha(120);p.setStrokeWidth(1f);
  for(int i=1;i<4;i++){
   float gx=2f+(fw-4f)*i/4f;
   c.drawLine(gx,top,gx,bottom,p);
   float gy=top+(bottom-top)*i/4f;
   c.drawLine(2f,gy,fw-2f,gy,p);
  }
  // Varredura girando a partir do pin.
  if(motion){
   double angle=(now%3600L)/3600.0*Math.PI*2-Math.PI/2;
   p.setColor(0xfff4cd8b);p.setAlpha(170);p.setStrokeWidth(2f);
   c.drawLine(cx,cy,cx+(float)(Math.cos(angle)*maxR),
    cy+(float)(Math.sin(angle)*maxR),p);
  }
  // Pin dourado pulsando no centro do escopo.
  float pulse=motion?0.5f+0.5f*(float)Math.sin(now/280.0):0.5f;
  p.setStyle(Paint.Style.FILL);p.setColor(0xfff4cd8b);p.setAlpha(255);
  c.drawCircle(cx,cy,3.2f+1.1f*pulse,p);
  p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(1.6f);
  p.setColor(0xffc4a16a);p.setAlpha(Math.round(120f+100f*pulse));
  c.drawCircle(cx,cy,7f+2.5f*pulse,p);
  // Barra de consulta viva no pe da caixa da imagem.
  float barTop=bottom-7f,barLeft=10f,barRight=fw-10f;
  p.setStyle(Paint.Style.FILL);p.setColor(0xff22384d);p.setAlpha(255);
  c.drawRoundRect(barLeft,barTop,barRight,barTop+3f,1.5f,1.5f,p);
  float sweep=motion?((now%1600L)/1600f):0.5f;
  float seg=(barRight-barLeft)*0.34f;
  float segLeft=barLeft+(barRight-barLeft-seg)*sweep;
  p.setColor(0xffc4a16a);
  c.drawRoundRect(segLeft,barTop,segLeft+seg,barTop+3f,1.5f,1.5f,p);
  p.setAlpha(255);
  c.restoreToCount(clip);
 }
 private void drawMapImage(Canvas c,ArgosMapFrame frame,float fw,float fh,
                           int alpha){
  if(frame==null||frame.image==null||frame.image.isRecycled()||alpha<=0)
   return;
  p.setColor(Color.WHITE);p.setStyle(Paint.Style.FILL);p.setShader(null);
  p.setFilterBitmap(true);p.setAlpha(alpha);
  float[] dest=mapImageDest(fw,fh,frame.image.getWidth(),
   frame.image.getHeight(),kind==CIVIL_ALERT);
  // Cover pode exceder a caixa: recorta na caixa de imagem para
  // nunca pintar sobre cabecalho/rodape nem vazar do quadro.
  int clip=c.save();c.clipRect(2f,24f,fw-2f,24f+(fh-70f));
  c.drawBitmap(frame.image,null,
   new RectF(dest[0],dest[1],dest[2],dest[3]),p);
  c.restoreToCount(clip);
  p.setAlpha(255);
 }
 /** Horario compacto do footer da sequencia: o instante real do
  *  frame dominante (e o da base GOES, quando difere do radar). */
 static String sequenceTiming(ArgosMapFrame frame,long now){
  String text=clockBrt(frame.at)+" BRT · há "
   +Math.max(0,(now-frame.at)/60000)+" min";
  if(frame.satelliteBase&&frame.satelliteAt>0
      &&frame.satelliteAt!=frame.at)
   text+=" · sat "+clockBrt(frame.satelliteAt);
  return text;
 }
 private static String clockBrt(long at){
  return java.time.format.DateTimeFormatter.ofPattern("HH:mm",
   Locale.forLanguageTag("pt-BR"))
   .withZone(java.time.ZoneId.of("America/Sao_Paulo"))
   .format(java.time.Instant.ofEpochMilli(at));
 }
 private void drawForecastPoint(Canvas c,ArgosMapFrame displayed,float fw,float fh){
  InfraredPlan.Scope scope=forecastScope;
  float ratio=Math.min((fw-4f)/InfraredPlan.WIDTH,(fh-70f)/scope.height);
  float left=(fw-InfraredPlan.WIDTH*ratio)/2,top=24+(fh-70f-scope.height*ratio)/2;
  float y=top+scope.y((scope.south+scope.north)/2)*ratio;
  if(displayed==null){
   if(forecastStateLines==null)forecastStateLines=new Path();
   c.save();c.clipRect(left,top,left+InfraredPlan.WIDTH*ratio,top+scope.height*ratio);
   c.translate(left,top);c.scale(ratio,ratio);
   p.setShader(null);p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(4);p.setColor(0xffa6b8c3);
   c.drawPath(forecastStateLines,p);c.restore();
  }
  p.setShader(null);p.setStyle(Paint.Style.STROKE);
  p.setColor(Color.BLACK);p.setStrokeWidth(4);c.drawCircle(fw/2,y,8,p);
  p.setColor(0xffffd778);p.setStrokeWidth(2);c.drawCircle(fw/2,y,8,p);
  p.setStyle(Paint.Style.FILL);
 }
 @Override protected void onDraw(Canvas canvas){
  super.onDraw(canvas);if(started==0)return;long drawStarted=SystemClock.elapsedRealtimeNanos();
  long now=SystemClock.uptimeMillis(),elapsed=now-started;
  canvas.save();canvas.scale(getWidth()/960f,getHeight()/(126f+mapSpace));
  canvas.save();canvas.translate(0,mapBelow?0:mapSpace);
  ArgosMapFrame frame=currentFrame();
  drawHeader(canvas,elapsed,frame);canvas.restore();
  drawMap(canvas,frame,now);canvas.restore();
  if(config.frameListener()!=null)config.frameListener().frame(drawStarted,SystemClock.elapsedRealtimeNanos()-drawStarted,motionEnabled());
  if(running&&isShown()){
   if(motionEnabled()||sequenceAnimating())postInvalidateOnAnimation();
   else if(kind==SATELLITE||kind==WEATHER||kind==RAIN||kind==CGE)postInvalidateDelayed(500);
   else postInvalidateDelayed(60000-Math.floorMod(System.currentTimeMillis(),60000));
  }
 }
 @Override protected void onAttachedToWindow(){
  super.onAttachedToWindow();running=true;

 }
 @Override protected void onDetachedFromWindow(){running=false;effects.stop();fadingFrame=null;imageReadyAt=-1;super.onDetachedFromWindow();}
}

