package top.monitorglobal.tv;

import android.content.Context;
import android.graphics.*;
import android.os.SystemClock;
import android.view.View;
import java.util.regex.*;

/** One overlay: stable brand/footer, softly changing event content. No focus required. */
final class NewsBannerView extends View implements BannerScene {
 private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
 static final float HEADLINE_X=124,HEADLINE_Y=72,HEADLINE_TOP=48,HEADLINE_BOTTOM=77,HEADLINE_WIDTH=672,FLAG_RESERVE=44;
 private final Path breakingClip=new Path();private final float breakingWidth,badgeWidth;private final Path bannerClip=new Path(),telegramPlane=new Path();private final float[] identityWidths=new float[2],identityTextWidths=new float[2];
 private long clockMinute=Long.MIN_VALUE;private String clockText="--:--";
 private final Matrix shineMatrix=new Matrix();
 private final LinearGradient shine=new LinearGradient(0,0,70,0,new int[]{Color.TRANSPARENT,0x50ffffff,Color.TRANSPARENT},null,Shader.TileMode.CLAMP);
 private final Typeface brand,data;
 private final Alert root;
 private final Page[] pages;
 private final boolean demo,replay,regional,globalM6Intro;
 private static final long SUMMARY_COUNT_UP_MS=500;
 private final boolean summary,completedSummary;private final String summaryDay;private final long pageMillis;private final DailySeismicTotals summaryTotals;
 private long started;private boolean presentationAnimated;
 void startPresentation(long when,boolean animated){started=when;effects.start(when);presentationAnimated=animated&&BannerAnimators.enabled();invalidate();}
 /**
  * Silent seismic-context refresh: background enrichment finished
  * after this page was already on screen. Only the ticker text of
  * the matching page changes -- no sound, no re-entry, no restart
  * of the presentation clock or the page timing.
  */
 boolean updateContext(Alert update){
  boolean changed=false;
  for(int i=0;i<pages.length;i++){
   if(!SeismicSummaryMerge.applyUpdate(pages[i].alert,update))continue;
   // Contexto real chegou depois da abertura: o titulo troca a
   // regiao generica da fonte pela cidade real, sem re-entrada,
   // sem som e sem reiniciar o relogio da pagina.
   pages[i].refreshLocation();
   String footer=ArgosBannerConfig.appendTickerDetails(
    SeismicFooter.forEvent(pages[i].alert,demo,replay,summary,summaryDay,completedSummary),
    config.footerTickerDetails());
   pageTickerDisplays[i]=OledNewsChrome.tickerDisplay(footer);
   changed=true;
  }
  if(changed)invalidate();
  return changed;
 }
 private final String ticker,tickerDisplay;
 private final String[] pageTickerDisplays;
 private final int accent,foreground,background;
 private final boolean animate;
 private boolean motionEnabled(){return animate&&effects.animated();}
 final TvEffectsController effects;
 private boolean running;private ArgosBannerMapHost mapInset;private float mapReveal=1;
 private final ArgosBannerConfig config;
 private final StripGeometry geo;
 private final boolean mapBelow;private final int mapSpace;
 @Override public void mapReveal(float p){if(mapReveal!=p){mapReveal=p;invalidate();}}
 @Override public int mapSpace(){return mapSpace;}
 private long bodySettle;
 @Override public void bodySettleMs(long settleMs){bodySettle=Math.max(0,settleMs);}
 /** Modo do corpo: continuo tambem no replay (abertura intacta). */
 private TvEffectsController.EffectsMode bodyMode(){return effects.bodyMode();}
 /** Settle das animacoes do corpo no relogio desta view:
  *  resumo ja comeca depois da abertura (relogio do conteudo);
  *  sismo comeca junto com ela, entao espera o fim da abertura. */
 private long bodySettle(){return summary?0:bodySettle;}
 private final class Page {
  String caption;final Alert alert;final String magnitude,oldMagnitude,heading,time,first,source,intensity,dateText;String location,headline;final Bitmap flag;
  Page(Alert a){
   alert=a;Matcher m=Pattern.compile("^(M[0-9]+[,.][0-9]+)\\s*·\\s*(.*)$").matcher(a.displayTitle());
   boolean quake=m.matches();magnitude=quake?m.group(1):"TSUNAMI";location=quake?m.group(2):a.title.replaceFirst("^Sem ameaça segundo o boletim · ","");
   headline=headlineFor(a,location);
   time=formatTime(a.kind.equals("tsunami")?a.issuedAt:a.eventTime);flag=CountryFlag.load(getContext(),a);
   String details=a.detail.replaceFirst("^Revisão · ","");int split=details.indexOf(" · ");
   first=a.kind.equals("tsunami")?tsunamiLabel(a.state):split<0?details:details.substring(0,split);
   source=!a.source.isEmpty()?a.source:split<0?"Fonte não informada":details.substring(split+3);
   oldMagnitude=BannerTimeline.magnitudeChanged(a)?String.format(java.util.Locale.forLanguageTag("pt-BR"),"M%.1f",a.previousMagnitude):"";
   // Miolo vivo com fato real: intensidade estimada no epicentro
   // (modelo Gen2, rotulada EST.) e data do evento. Sem dado
   // valido, ausencia -- nada inventado para preencher.
   double mmi=SeismicInsetModel.valid(a)
    ?SeismicInsetModel.estimatedMmi(a.magnitude,a.depth,0):0;
   intensity=mmi>0?String.format(java.util.Locale.forLanguageTag("pt-BR"),
    "MMI EST. %.1f",mmi):"";
   long when=a.kind.equals("tsunami")?a.issuedAt:a.eventTime;
   dateText=when>0?date(when,"dd/MM/yyyy"):"";
   String stateLabel=stateLabel(a,summary,a!=root,replay,demo);
   heading=headingText(demo,replay,summary,summaryDay,a.issuedAt,stateLabel);
   caption=heading;
  }
  private static String headlineFor(Alert a,String location){
   return BannerTimeline.magnitudeChanged(a)?a.revision+" · "+location
    :!a.revision.isEmpty()?(a.revision.startsWith("Nova estimativa")
     ?"NOVA ESTIMATIVA · ":"DADOS REVISADOS · ")+location:location;
  }
  void refreshLocation(){
   Matcher m=Pattern.compile("^(M[0-9]+[,.][0-9]+)\\s*·\\s*(.*)$")
    .matcher(alert.displayTitle());
   if(!m.matches())return;
   location=m.group(2);headline=headlineFor(alert,location);
  }
 }
 /**
  * Rotulo de estado da pagina. Replay/demo nunca dizem
  * "NOVO SISMO": registro historico/ficticio nao e sismo novo.
  */
 static String stateLabel(Alert a,boolean summary,boolean associated,
                          boolean replay,boolean demo){
  if(a.kind.equals("tsunami"))return "BOLETIM REGIONAL · COSTAS CITADAS";
  if(a.compact)return "SISMO REGIONAL · ÁREA MONITORADA";
  if(!a.revision.isEmpty())return a.revision.startsWith("Nova estimativa")
   ?"NOVA ESTIMATIVA DE OUTRA FONTE":"ATUALIZAÇÃO DO SISMO";
  if(!summary&&associated)return "SISMO ASSOCIADO AO BOLETIM";
  if(!a.tsunamiSummary.isEmpty())return "SISMO COM BOLETIM DE TSUNAMI";
  if(summary)return "MAIORES MAGNITUDES DO DIA";
  if(replay)return "SISMO REGISTRADO";
  if(demo)return "SISMO FICTÍCIO";
  return "NOVO SISMO";
 }
 /**
  * Cabecalho da pagina: REPLAY uma vez so na tarja (quem diz e
  * o selo/aba); aqui vai registro historico + data/hora reais
  * do registro, sem repetir a palavra nem chamar de novo.
  */
 static String headingText(boolean demo,boolean replay,boolean summary,
                           String summaryDay,long issuedAt,String stateLabel){
  if(summary)return (demo?"SIMULAÇÃO FICTÍCIA · ":"")
   +(replay?"RESUMO HISTÓRICO · ":"RESUMO · ")+summaryDay+" · "+stateLabel;
  if(demo)return "TESTE FICTÍCIO · NÃO É ALERTA REAL · "+stateLabel;
  if(replay)return "REGISTRO HISTÓRICO · "+formatRecordTime(issuedAt)
   +" · "+stateLabel;
  return stateLabel;
 }
 /** Cabecalho regional: idem, REPLAY so no selo. */
 static String regionalHeading(boolean demo,boolean replay,String area){
  return (demo?"TESTE FICTÍCIO · ":replay?"REGISTRO HISTÓRICO · ":"")
   +"ÁREA MONITORADA · "+area;
 }
 NewsBannerView(Context context,Alert a,boolean demonstration,boolean repeated,ArgosBannerConfig config){
  this(context,a,demonstration,repeated,false,config);
 }
 /** Regional M5.x events keep the original seismic map, clock and official ticker. */
 NewsBannerView(Context context,Alert a,boolean demonstration,boolean repeated,boolean isRegional,ArgosBannerConfig config){
  this(context,a,demonstration,repeated,null,"",false,null,isRegional,config);
 }
 NewsBannerView(Context context,java.util.List<Alert> alerts,String day,boolean repeated,boolean complete,ArgosBannerConfig config){this(context,alerts,day,repeated,complete,null,config);}
  NewsBannerView(Context context,java.util.List<Alert> alerts,String day,boolean repeated,boolean complete,DailySeismicTotals totals,ArgosBannerConfig config){this(context,alerts.get(0),false,repeated,alerts,day,complete,totals,false,config);}
 static NewsBannerView simulationSummary(Context c,java.util.List<Alert> alerts,ArgosBannerConfig config){return new NewsBannerView(c,alerts.get(0),true,false,alerts,"SIMULAÇÃO",true,null,false,config);}
 /** Laboratorio: resumo ficticio COM totais do dia (rotulados
  *  SIMULAÇÃO no cabecalho), p/ julgar contagem e bandas vivas. */
 static NewsBannerView simulationSummaryTotals(Context c,
   java.util.List<Alert> alerts,String day,DailySeismicTotals totals,
   ArgosBannerConfig config){
  return new NewsBannerView(c,alerts.get(0),true,false,alerts,day,true,
   totals,false,config);
 }
 private NewsBannerView(Context context,Alert a,boolean demonstration,boolean repeated,java.util.List<Alert> daily,String day,boolean complete,DailySeismicTotals totals,boolean isRegional,ArgosBannerConfig config){
  super(context);this.config=config==null?ArgosBannerConfig.defaults(context):config;geo=this.config.stripGeometry();OfficialArgosLogo.prepare(context);mapSpace=this.config.mapSpace();mapBelow=this.config.mapBelow();summary=daily!=null;completedSummary=summary&&complete;summaryTotals=summary&&totals!=null&&!totals.partial&&totals.day.equals(day)?totals:null;summaryDay=BrDates.day(day);pageMillis=summary?BannerTimeline.SUMMARY_PAGE_MS:BannerTimeline.PAGE_MS;root=a;demo=demonstration;replay=repeated;regional=isRegional&&!summary;globalM6Intro=GlobalM6Intro.eligible(a,demo,replay,summary,regional,this.config.cinemaModeEnabled(),this.config.globalM6IntroEnabled(),this.config.brazilAlert());
  effects=new TvEffectsController(summary?TvEffectsController.EffectsCategory.SUMMARY:regional?TvEffectsController.EffectsCategory.REGIONAL:"tsunami".equals(a.kind)||a.companion!=null?TvEffectsController.EffectsCategory.TSUNAMI:TvEffectsController.EffectsCategory.GLOBAL_M6,replay||!a.revision.isEmpty(),demo,TvEffectsController.fromConfig(this.config.effectsMode()),this.config.frameListener(),geo);
  if(!summary&&(!a.revision.isEmpty()||a.companion!=null||urgentTsunami(a)||effects.category==TvEffectsController.EffectsCategory.GLOBAL_M6&&!globalM6Intro))effects.disableOpening();
  animate=effects.animated();
  brand=OledNewsChrome.titleFont(null);data=OledNewsChrome.regularFont();
  paint.setTypeface(brand);paint.setTextSize(15);breakingWidth=BroadcastVisuals.BREAKING_WIDTH;breakingClip.addRoundRect(0,0,breakingWidth,30,7,7,Path.Direction.CW);badgeWidth=BroadcastVisuals.statusWidth(paint,brand,badgeLabel());bannerClip.addRoundRect(0,24,960,126,new float[]{0,0,0,0,8,8,8,8},Path.Direction.CW);
  identityTextWidths[0]=paint.measureText("argosorbis.com.br");identityTextWidths[1]=paint.measureText("@argosorbis");identityWidths[0]=(float)Math.ceil(identityTextWidths[0])+12;identityWidths[1]=(float)Math.ceil(identityTextWidths[1])+34;
  telegramPlane.moveTo(-5.5f,-.5f);telegramPlane.lineTo(5,-4.5f);telegramPlane.lineTo(3,5);telegramPlane.lineTo(-.5f,2);telegramPlane.lineTo(2.5f,-1.5f);telegramPlane.lineTo(-2,1);telegramPlane.close();
  accent=this.config.accentColor();
  foreground=OledNewsChrome.INK;background=OledNewsChrome.OLED;
  if(summary){pages=new Page[daily.size()];for(int i=0;i<pages.length;i++){pages[i]=new Page(daily.get(i));pages[i].caption=(i+1)+" DE "+pages.length+" · "+pages[i].heading;}}
  else pages=AlertPairing.isPair(a,a.companion)?(a.kind.equals("earthquake")&&a.companion.kind.equals("tsunami")?new Page[]{new Page(a.companion),new Page(a)}:new Page[]{new Page(a),new Page(a.companion)}):new Page[]{new Page(a)};
  // The footer follows the CURRENT page rather than repeating the main text.
  pageTickerDisplays=new String[pages.length];
  StringBuilder description=new StringBuilder();
  String firstTicker="";
  for(int i=0;i<pages.length;i++){
   Page page=pages[i];
   String footer=ArgosBannerConfig.appendTickerDetails(
    SeismicFooter.forEvent(page.alert,demo,replay,summary,summaryDay,complete),
    this.config.footerTickerDetails());
   pageTickerDisplays[i]=OledNewsChrome.tickerDisplay(footer);
   if(i==0)firstTicker=footer;
   if(i>0)description.append(" · PRÓXIMO REGISTRO · ");
   // Keep the full regional/status labels in accessibility, independent of
   // the shorter visual ticker; no information is lost for spoken output.
   if(regional)description.append("AVISO REGIONAL · ÁREA MONITORADA · ");
   description.append(page.heading).append(" · ");
   if(!page.alert.targetArea.isEmpty())description.append("ÁREA MONITORADA · ")
    .append(page.alert.targetArea).append(" · ");
   description.append(page.alert.displayTitle()).append(" · ").append(page.alert.detail);
   if(!page.intensity.isEmpty())
    description.append(" · Intensidade estimada no epicentro · ")
     .append(page.intensity).append(" (modelo Gen2, estimativa)");
   if(page.alert.feltSummary!=null&&!page.alert.feltSummary.isEmpty())
    description.append(" · ").append(page.alert.feltSummary);
   if(!page.alert.tsunamiSummary.isEmpty())
    description.append(" · ").append(page.alert.tsunamiSummary);
  }
  ticker=firstTicker;
  tickerDisplay=pageTickerDisplays[0];
  setContentDescription((demo?"Demonstração, não é alerta real. ":replay?"REPLAY, registro histórico, não é novo alerta. ":"")
   +(summaryTotals!=null?summaryTotals.accessibilityText()+" ":"")+description+" · "+ticker);
  setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
 }
 private void rect(Canvas c,float l,float t,float r,float b,int color){paint.setColor(color);paint.setStyle(Paint.Style.FILL);c.drawRect(l,t,r,b,paint);}
 private void rounded(Canvas c,float l,float t,float r,float b,float radius,int color){paint.setColor(color);paint.setStyle(Paint.Style.FILL);c.drawRoundRect(l,t,r,b,radius,radius,paint);}
 private void text(Canvas c,String value,float x,float y,float size,int color,Typeface font,float max){
  paint.setColor(color);paint.setStyle(Paint.Style.FILL);paint.setTextSize(size);paint.setTypeface(font);
  while(value.length()>0&&paint.measureText(value)>max)value=value.substring(0,value.offsetByCodePoints(value.length(),-1));c.drawText(value,x,y,paint);
 }
 private void centerText(Canvas c,String value,float center,float y,float size,int color,Typeface font,float max){
  paint.setTypeface(font);paint.setTextSize(size);while(paint.measureText(value)>max&&size>8){size-=.5f;paint.setTextSize(size);}text(c,value,center-paint.measureText(value)/2,y,size,color,font,max);
 }
 private int eventInk(Alert a){
  if(!a.kind.equals("tsunami")||a.state.equals("warning"))return Color.rgb(255,90,107);
  if(a.state.equals("ended")||a.state.equals("information"))return Color.rgb(183,199,216);
  return a.state.equals("noThreat")?Color.rgb(102,217,189):Color.rgb(255,214,119);
 }
 private void fitText(Canvas c,String value,float x,float y,float size,int color,Typeface font,float max){
  paint.setTextSize(size);paint.setTypeface(font);String shown=value;
  if(paint.measureText(value)>max){while(shown.length()>0&&paint.measureText(shown+"…")>max)shown=shown.substring(0,shown.offsetByCodePoints(shown.length(),-1));shown+="…";}
  text(c,shown,x,y,size,color,font,max);
 }
 private long seismicStripMs,seismicTailMs,tailStarted;
 private boolean seismicMapOnly;
 void configureSeismic(long strip,long tail){seismicStripMs=strip;seismicTailMs=tail;}
 @Override public boolean seismicMapOnly(){return seismicMapOnly;}
 boolean enterSeismicMapOnly(){
  if(seismicTailMs<=0||mapSpace<=0||mapBelow||mapInset==null||!mapInset.hasShaking(root))return false;
  seismicMapOnly=true;tailStarted=SystemClock.uptimeMillis();mapReveal=1;invalidate();return true;
 }
 private float seismicProgress(long elapsed){return seismicStripMs>0&&motionEnabled()?SeismicInsetModel.progress(elapsed,seismicStripMs,seismicTailMs):1f;}
 private void drawSeismicMapOnly(Canvas c){
  long now=SystemClock.uptimeMillis(),elapsed=Math.max(0,now-started),tailAge=Math.max(0,now-tailStarted);
  float slide=TvEffectsController.ease(Math.min(1,tailAge/(float)SeismicInsetModel.SLIDE_MS));
  float fade=Math.max(0,Math.min(1,(seismicTailMs-tailAge)/350f));
  int outer=c.save();c.scale(getWidth()/960f,getHeight()/(126f+mapSpace));
  c.translate(0,126f*slide);
  float fw=BannerMapPlacement.frameWidth(config.mapLeftEdge(),config.mapRightEdge());
  float fh=BannerMapPlacement.frameHeight(config.mapLeftEdge(),config.mapRightEdge(),mapSpace);
  int placement=BannerMapPlacement.begin(c,getWidth()/960f,getHeight()/(126f+mapSpace),mapSpace,126f,false,1f,false,config.mapRightEdge(),config.mapLeftEdge());
  int layer=c.saveLayerAlpha(0,0,fw,fh,Math.round(255*fade));
  mapInset.draw(c,root,brand,accent,1f,seismicProgress(elapsed),demo?"TESTE":replay?"REPLAY":"AO VIVO",elapsed,ArgosBannerMapHost.motionCode(bodyMode()));
  c.restoreToCount(layer);c.restoreToCount(placement);c.restoreToCount(outer);
  if(running&&tailAge<seismicTailMs)postInvalidateDelayed(33);
 }
 @Override protected void onDraw(Canvas c){
  super.onDraw(c);if(started==0)return;if(seismicMapOnly){drawSeismicMapOnly(c);return;}long drawStarted=SystemClock.elapsedRealtimeNanos();long elapsed=SystemClock.uptimeMillis()-started;c.save();c.scale(getWidth()/960f,getHeight()/(126f+mapSpace));
  c.save();c.translate(0,mapBelow?0:mapSpace);
  OledNewsChrome.base(c,paint,geo);
  breaking(c,elapsed);
  OledNewsChrome.tab(c,paint,badgeLabel(),false,geo);
  // Corpo vivo tambem no Breaking (a ENTRADA Breaking segue
  // intocada na abertura; isto e o corpo depois dela).
  TarjaViva.drawLiveDot(c,paint,badgeLabel(),elapsed,bodyMode(),geo);
  BroadcastVisuals.radar(c,paint,SystemClock.uptimeMillis(),motionEnabled(),geo);
  drawClock(c);
  drawIdentity(c,elapsed);
  long contentElapsed=summary?BannerTimeline.summaryElapsed(elapsed,presentationAnimated):elapsed;
  int index=summary?BannerTimeline.summaryPage(contentElapsed,pages.length,presentationAnimated):BannerTimeline.page(elapsed,pages.length);long within=elapsed%pageMillis;
  long fadeElapsed=summary?BannerTimeline.summaryFadeElapsed(contentElapsed,index):within;
  int alpha=effects.opacity(elapsed);
  int effectLayer=alpha==255?c.save():c.saveLayerAlpha(8,31,geo.contentRight,94,alpha);
  if(root.companion==null&&effects.animated()&&(summary?presentationAnimated:motionEnabled())&&pages.length>1&&(summary?index>0:elapsed>=pageMillis)&&fadeElapsed>=0&&fadeElapsed<BannerTimeline.PAGE_FADE_MS){
   float t=effects.pageProgress(fadeElapsed);drawPage(c,pages[(index+pages.length-1)%pages.length],elapsed,(int)(255*(1-t)),-18*t);drawPage(c,pages[index],elapsed,(int)(255*t),18*(1-t));
  }else drawPage(c,pages[index],elapsed,255,0);
  c.restoreToCount(effectLayer);effects.draw(c,elapsed,false,false);
  // Permanent newsroom structure, outside the page fade: source | story | logo.
  BroadcastVisuals.newsroomDividers(c,paint,BroadcastVisuals.SOURCE_DIVIDER_X,geo);
  TarjaViva.drawShineLine(c,paint,TarjaViva.ACCENT_LEFT,geo.accentRight,TarjaViva.ACCENT_Y,elapsed,
   bodyMode(),false,bodySettle());
  if(summary&&summaryTotals!=null)drawSummaryTotals(c,contentElapsed);
  else{
  float tickerLeft=112f,tickerRight=identityLeft(elapsed)-8f;
  c.save();c.clipRect(tickerLeft,BroadcastVisuals.FOOTER_TOP+1,tickerRight,124);
  int tickerLayer=c.saveLayer(tickerLeft,95,tickerRight,124,null);
  String display=pageTickerDisplays[index];
  Typeface tickerFace=OledNewsChrome.tickerFont();
  paint.setTypeface(tickerFace);paint.setTextSize(14);float length=paint.measureText(display)+104;
  // Ticker comeca do inicio quando o corpo revela, nao no meio
  // da rolagem escondida atras da abertura.
  float offset=BroadcastVisuals.tickerOffset(
   Math.max(0,elapsed-bodySettle()),length,motionEnabled());
  text(c,display,tickerLeft-offset,118.5f,14,Color.WHITE,tickerFace,Float.MAX_VALUE);
  text(c,display,tickerLeft-offset+length,118.5f,14,Color.WHITE,tickerFace,Float.MAX_VALUE);
  OledNewsChrome.fadeTickerEdges(c,tickerLeft,tickerRight);
  c.restoreToCount(tickerLayer);c.restore();
  }
  c.restore();
  drawMap(c,index,elapsed,fadeElapsed);
  c.restore();
  if(config.frameListener()!=null)config.frameListener().frame(drawStarted,SystemClock.elapsedRealtimeNanos()-drawStarted,motionEnabled());
  if(running&&isShown()){if(motionEnabled())postInvalidateOnAnimation();else postInvalidateDelayed(Math.min(pageMillis-within,60000-Math.floorMod(System.currentTimeMillis(),60000)));}
 }
 /** Five magnitude bands from the full-day catalog, not the five ranked quake cards. */
 private void drawSummaryTotals(Canvas c,long contentElapsed){
  final float left=112f,right=identityLeft(1000)-8f;
  final float width=(right-left)/5f;
  final String[] labels={"EVENTOS","M6,0+","M5,0–5,9","M4,0–4,9","ABAIXO M4,0"};
  final int[] colors={0xff29d4f2,0xffff5c68,0xffffa04b,0xffffda54,0xff46df9b};
  boolean counting=completedSummary&&summaryTotals.total>0&&presentationAnimated&&motionEnabled()
    &&contentElapsed<SUMMARY_COUNT_UP_MS;
  float progress=counting?TvEffectsController.ease(TvEffectsController.phase(contentElapsed,SUMMARY_COUNT_UP_MS)):1f;
  final int[] values=summaryTotals.countUpValues(progress);
  if(counting)labels[0]="CONTAGEM";
  c.save();c.clipRect(left,BroadcastVisuals.FOOTER_TOP+1,right,125);
  // Fundo limpo atras dos numeros (Helber, 2026-12-18).
  for(int i=0;i<5;i++){
   float x=left+i*width,center=x+width/2f;
   if(i>0){paint.setStyle(Paint.Style.STROKE);paint.setColor(0xff315169);paint.setStrokeWidth(.75f);c.drawLine(x,105,x,123,paint);}
   // Bandas vivas: respiro sequencial na regua sob o numero e
   // brilho viajando; o numero em si fica sempre na cor cheia
   // da banda (dado nao apaga para animar).
   float pulse=TarjaViva.breathPulse(contentElapsed-i*260L,0,2600L,bodyMode());
   centerText(c,Integer.toString(values[i]),center,114,14,colors[i],brand,width-7f);
   centerText(c,labels[i],center,122.7f,8.5f,Color.WHITE,data,width-6f);
   if(pulse>0){
    paint.setStyle(Paint.Style.FILL);
    paint.setColor(Color.argb(Math.round(120*pulse),
     Color.red(colors[i]),Color.green(colors[i]),Color.blue(colors[i])));
    c.drawRect(x+6,123.6f,x+width-6,124.6f,paint);
   }
  }
  c.restore();
 }
 private void drawMap(Canvas c,int index,long elapsed,long fadeElapsed){
  if(mapInset==null||mapReveal<=0||mapSpace==0)return;
  float fw=BannerMapPlacement.frameWidth(config.mapLeftEdge(),config.mapRightEdge());
  float fh=BannerMapPlacement.frameHeight(config.mapLeftEdge(),config.mapRightEdge(),mapSpace);
  int placement=BannerMapPlacement.begin(c,getWidth()/960f,getHeight()/(126f+mapSpace),mapSpace,126f,mapBelow,mapReveal,effects.full(),config.mapRightEdge(),config.mapLeftEdge());
  int mapLayer=mapReveal<1?c.saveLayerAlpha(0,0,fw,fh,Math.round(255*mapReveal)):c.save();
  boolean fading=root.companion==null&&effects.animated()&&(summary?presentationAnimated:motionEnabled())&&pages.length>1&&(summary?index>0:elapsed>=pageMillis)&&fadeElapsed>=0&&fadeElapsed<BannerTimeline.PAGE_FADE_MS;
  int motion=ArgosBannerMapHost.motionCode(bodyMode());
  if(fading){float t=effects.pageProgress(fadeElapsed);int layer=c.saveLayerAlpha(0,0,fw,fh,(int)(255*(1-t)));mapInset.draw(c,pages[(index+pages.length-1)%pages.length].alert,brand,accent,1f,summary?1f:seismicProgress(elapsed),"",elapsed,motion);c.restoreToCount(layer);layer=c.saveLayerAlpha(0,0,fw,fh,(int)(255*t));mapInset.draw(c,pages[index].alert,brand,accent,1f,summary?1f:seismicProgress(elapsed),"",elapsed,motion);c.restoreToCount(layer);}
  else{
   long markerElapsed=Math.max(0,elapsed-(regional?1650:0));
   float marker=regional&&motionEnabled()&&elapsed>=1650?TvEffectsController.phase(markerElapsed,550):1f;
   // Pareado/resumo: intensidade completa na pagina do sismo
   // (antes ia -1 e a pagina do sismo ficava sem faixas MMI);
   // pagina de tsunami nao tem shaking e desenha as costas.
   float progress=(summary||root.companion!=null)?1f:seismicProgress(elapsed);
   mapInset.draw(c,pages[index].alert,brand,accent,marker,progress,"",elapsed,motion);
  }
  c.restoreToCount(mapLayer);c.restoreToCount(placement);
 }
 String badgeLabel(){return demo?"TESTE":replay?"REPLAY":"AO VIVO";}
 /** Breaking News (M6+): a ENTRADA segue intocada; o corpo,
  *  depois que a abertura assenta (bodySettle), e vivo como
  *  os demais -- magnitude contando ate o valor real, icone
  *  pulsando, letras em stagger, brilho viajando. Era a
  *  exclusao do corpo Breaking + o SOFT do replay que faziam
  *  a cena parecer parada na foto do L. */
 private String countedMagnitude(Page page,long elapsed){
  return TarjaViva.countText(page.magnitude,elapsed,bodySettle(),bodyMode());
 }
 static String formatClock(long at){return date(at,"HH:mm");}
 private void drawClock(Canvas c){
  long now=System.currentTimeMillis(),minute=now/60000;
  // OFF/reduced-motion: relogio congela no primeiro desenho do
  // quadro parado (virada de minuto nao mexe no quadro); FULL/
  // SOFT seguem com a hora certa viva.
  if(minute!=clockMinute
   &&(effects.animated()||clockMinute==Long.MIN_VALUE)){
   clockMinute=minute;clockText=formatClock(now);
  }
  c.save();c.clipRect(OledNewsChrome.LEFT,94,106,126);
  OledNewsChrome.clockPlate(c,paint,clockText,
   Math.max(0,SystemClock.uptimeMillis()-started),bodyMode());
  c.restore();
 }
 static boolean urgentTsunami(Alert alert){
  return "tsunami".equals(alert.kind)&&!("noThreat".equals(alert.state)||"ended".equals(alert.state));
 }
 private String leftTitle(){
  if(summary)return "RESUMO DIÁRIO";
  if(regional)return "SISMO REGIONAL";
  if("tsunami".equals(root.kind))return "TSUNAMI";
  return "earthquake".equals(root.kind)&&Double.isFinite(root.magnitude)&&root.magnitude>=6
      ?"BREAKING NEWS":"SISMO";
 }
 private void breaking(Canvas c,long elapsed){
  long contentElapsed=summary?BannerTimeline.summaryElapsed(elapsed,presentationAnimated):elapsed;
  int index=summary?BannerTimeline.summaryPage(contentElapsed,pages.length,presentationAnimated):BannerTimeline.page(elapsed,pages.length);
  Alert active=pages[index].alert;
  if("tsunami".equals(active.kind)){
   String label;int color;
   switch(active.state){
    case "warning":label="TSUNAMI - ALERTA VERMELHO";color=0xffc90020;break;
    case "advisory":label="TSUNAMI - ALERTA LARANJA";color=0xffea580c;break;
    case "watch":label="TSUNAMI - ALERTA AMARELO";color=0xfffacc15;break;
    case "noThreat":label="TSUNAMI - SEM AMEAÇA";color=0xff15803d;break;
    case "ended":label="TSUNAMI - AVISO ENCERRADO";color=0xff6b7280;break;
    case "information":label="TSUNAMI - INFORMATIVO";color=0xff2563eb;break;
    default:label="TSUNAMI - NÃO CONFIRMADO";color=0xff6b7280;break;
   }
   // Mesma aba abraçando o texto do tab() (estilo CNN), na cor do
   // estado do tsunami; rotulo longo encolhe a fonte no teto antigo.
   float max=OledNewsChrome.LEFT_TAB_RIGHT-OledNewsChrome.LEFT;
   float w=OledNewsChrome.tabWidth(paint,label,18f,max,0f,10f);
   float l=OledNewsChrome.LEFT,r=l+w;
   if(paint.measureText(label)>w-2*OledNewsChrome.TAB_PAD)
    paint.setTextScaleX((w-2*OledNewsChrome.TAB_PAD)/paint.measureText(label));
   paint.setShader(null);paint.setStyle(Paint.Style.FILL);paint.setColor(color);
   OledNewsChrome.tabShape(c,paint,l,r);
   paint.setColor("watch".equals(active.state)?Color.BLACK:Color.WHITE);
   c.save();c.clipRect(l,0,r,OledNewsChrome.TAB_BOTTOM);c.drawText(label,l+OledNewsChrome.TAB_PAD,20.4f,paint);c.restore();paint.setTextScaleX(1f);
   return;
  }
  OledNewsChrome.tab(c,paint,leftTitle(),true,geo);
  // Keep the native breaking-news shine, clipped to the approved left red label.
  if(effects.full()&&!replay&&!summary){
   float phase=(elapsed%3200)/3200f;
   if(phase<.7f){
    float left=OledNewsChrome.LEFT;
    float right=left+OledNewsChrome.tabWidth(paint,leftTitle(),true),width=right-left;
    shineMatrix.setTranslate(left-70+phase/.7f*(width+70),0);
    shine.setLocalMatrix(shineMatrix);
    c.save();c.clipRect(left,0,right,OledNewsChrome.TAB_BOTTOM);paint.setShader(shine);
    c.drawRect(left,0,right,OledNewsChrome.TAB_BOTTOM,paint);paint.setShader(null);c.restore();
   }
  }
 }
 float identityLeft(long elapsed){return geo.brandPlateLeft;}
 private void drawIdentity(Canvas c,long elapsed){
  OledNewsChrome.brandFooter(c,paint,elapsed,motionEnabled(),geo);
 }
 // Emblema animado premium ~18x18 no TOPO da placa (centro
 // 68,41), nunca atras do dado: era 52x52 centrado em (68,60),
 // com o anel cruzando o "7", o ponto atras da virgula e as
 // ondas atravessando "TSUNAMI" (foto Curilas M7,2). O icone
 // continua premium e sempre animado; so mudou de lugar, como
 // a Defesa Civil ja fazia. Breaking News (M6+) ganha o mesmo
 // emblema vivo no CORPO, depois que a abertura assenta: a
 // entrada, a cor e o tempo dela nao mudam. Tsunami critico
 // nasce legivel ate a abertura assentar. bodyMode mantem o
 // ciclo no replay em vez de parar apos um gesto SOFT.
 private void eventIcon(Canvas c,Alert a,long elapsed){
  float x=BroadcastVisuals.EVENT_EMBLEM_X,y=BroadcastVisuals.EVENT_EMBLEM_Y;
  float size=BroadcastVisuals.EVENT_EMBLEM_SIZE;
  if(summary){
   BroadcastIcons.drawAnimated(c,BroadcastIcons.Icon.SUMMARY,x,y,size,
    BroadcastIcons.TINT_SUMMARY,elapsed,0,bodyMode(),false,0);
  }else if("tsunami".equals(a.kind)){
   BroadcastIcons.drawAnimated(c,BroadcastIcons.Icon.TSUNAMI,x,y,size,
    BroadcastIcons.TINT_TSUNAMI,elapsed,
    Math.max(Math.max(900,effects.entranceMs()),bodySettle()),
    bodyMode(),false,0);
  }else{
   BroadcastIcons.drawAnimated(c,BroadcastIcons.Icon.QUAKE,x,y,size,
    regional?0xffeb8656:BroadcastIcons.TINT_QUAKE,elapsed,
    Math.max(effects.entranceMs(),bodySettle()),bodyMode(),false,0);
  }
 }
 /** Bandeira viva ao lado do lugar: respiro discreto e moldura
  *  dourada pulsando, sem distorcer a bandeira. */
 private void drawFlag(Canvas c,Bitmap flag,float x,float y,float w,float h,
                       long elapsed){
  float pulse=TarjaViva.breathPulse(elapsed,bodySettle(),2800L,bodyMode());
  float bob=TarjaViva.loopPhase(elapsed,bodySettle(),2800L,bodyMode())<0
   ?0:(pulse-.5f)*1.6f;
  paint.setShader(null);paint.setStyle(Paint.Style.FILL);
  paint.setColor(Color.WHITE);paint.setAlpha(255);
  c.drawBitmap(flag,null,new RectF(x,y+bob,x+w,y+h+bob),paint);
  paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(1f);
  paint.setColor(Color.argb(80+Math.round(110*pulse),245,206,107));
  c.drawRoundRect(x-.5f,y+bob-.5f,x+w+.5f,y+h+bob+.5f,2f,2f,paint);
  paint.setStyle(Paint.Style.FILL);paint.setAlpha(255);
 }
 /** Regua dourada respirando SOB a magnitude. O halo circular
  *  r30-37 atras do dado saiu (cruzava numero e letras); o
  *  movimento da placa e o emblema no topo. Numero limpo. */
 private void magnitudeUnderline(Canvas c,long elapsed){
  float pulse=TarjaViva.breathPulse(elapsed,bodySettle(),2400L,bodyMode());
  if(pulse<=0)return;
  paint.setShader(null);paint.setStyle(Paint.Style.FILL);
  paint.setColor(Color.argb(Math.round(70+90*pulse),245,206,107));
  float half=26f+6f*pulse;
  c.drawRect(BroadcastVisuals.EVENT_CENTER_X-half,86.5f,
   BroadcastVisuals.EVENT_CENTER_X+half,87.7f,paint);
  paint.setAlpha(255);
 }
 private void drawPage(Canvas c,Page p,long elapsed,int opacity,float shift){
  if(opacity<=0)return; int layer=opacity<255?c.saveLayerAlpha(0,31,geo.contentRight,BroadcastVisuals.FOOTER_TOP,opacity):c.save();c.clipRect(0,31,geo.contentRight,BroadcastVisuals.FOOTER_TOP);c.translate(0,shift);
  Alert a=p.alert;
  eventIcon(c,a,elapsed);
  if(regional){
   drawRegionalPage(c,p,elapsed);
   c.restoreToCount(layer);
   return;
  }
  // Relogio do corpo: revisao/contagem/stagger contam da
  // revelacao do corpo, nao de tras da abertura.
  long bodyElapsed=Math.max(0,elapsed-bodySettle());
  if(BannerTimeline.magnitudeChanged(a)){
   if(!motionEnabled()||bodyElapsed>=BannerTimeline.REVISION_AT_MS+BannerTimeline.FADE_MS)magnitude(c,p.magnitude,"ATUAL",255,bodyElapsed-BannerTimeline.REVISION_AT_MS);
   else if(bodyElapsed<BannerTimeline.REVISION_AT_MS)magnitude(c,p.oldMagnitude,"ANTERIOR",255,-1);
   else{float t=BannerTimeline.progress(bodyElapsed-BannerTimeline.REVISION_AT_MS);magnitude(c,p.oldMagnitude,"ANTERIOR",(int)(255*(1-t)),-1);magnitude(c,p.magnitude,"ATUAL",(int)(255*t),bodyElapsed-BannerTimeline.REVISION_AT_MS);}
  }else if(a.kind.equals("tsunami")){
   BroadcastVisuals.eventCategory(c,paint,brand,"TSUNAMI","BOLETIM",eventInk(a),
    BroadcastVisuals.SEISMIC_CATEGORY_BASELINE,
    BroadcastVisuals.SEISMIC_CAPTION_BASELINE);
  }else{
   magnitudeUnderline(c,elapsed);
   centerText(c,countedMagnitude(p,elapsed),BroadcastVisuals.EVENT_CENTER_X,BroadcastVisuals.SEISMIC_MAGNITUDE_BASELINE,36,eventInk(a),brand,85);
  }
  TarjaViva.drawStaggerText(c,paint,p.caption,HEADLINE_X,45,13,11.5f,
   demo?Color.rgb(255,214,119):foreground,brand,HEADLINE_WIDTH,
   bodyElapsed,bodyMode(),false);
  float width=p.flag==null?HEADLINE_WIDTH:HEADLINE_WIDTH-FLAG_RESERVE,size=BannerTimeline.magnitudeChanged(a)?26:31;
  // Fundo limpo atras do headline: movimento nas letras.
  float headlineWidth=drawHeadline(c,p,elapsed,width,size);
  if(p.flag!=null){float x=HEADLINE_X+Math.min(headlineWidth,width)+10;drawFlag(c,p.flag,x,50,32,24,elapsed);}
  // Linha de baixo viva e completa: profundidade/situacao
  // contando, fonte, intensidade estimada e data/hora reais
  // nos vaos que ja existiam -- mesma estrutura, sem resumir.
  String first=TarjaViva.countText(p.first,elapsed,bodySettle(),bodyMode());
  TarjaViva.drawStaggerText(c,paint,first,HEADLINE_X,89,
   a.kind.equals("tsunami")?16:15,12.5f,foreground,brand,315,
   bodyElapsed,bodyMode(),false);
  TarjaViva.drawStaggerText(c,paint,p.source,449,89,14,12,
   foreground,brand,166,bodyElapsed,bodyMode(),false);
  drawIntensitySegment(c,p,elapsed,449,166,622);
  TarjaViva.drawStaggerText(c,paint,p.time,630,89,13,11.5f,
   foreground,data,180,bodyElapsed,bodyMode(),false);
  drawDateSegment(c,p,630,89,13);
  c.restoreToCount(layer);
 }
 /**
  * Intensidade estimada no vao depois da fonte, so se couber
  * sem apertar a coluna seguinte: numero contando ate o valor
  * real do modelo, rotulo EST. sempre junto (estimativa, nao
  * medicao). Sem intensidade valida, vao fica vazio honesto.
  */
 private void drawIntensitySegment(Canvas c,Page p,long elapsed,
                                   float sourceX,float sourceMax,float limitX){
  if(p.intensity.isEmpty())return;
  paint.setTypeface(brand);paint.setTextSize(14);
  float sourceWidth=Math.min(paint.measureText(p.source),sourceMax);
  String shown=TarjaViva.countText(p.intensity,elapsed,bodySettle(),bodyMode());
  paint.setTypeface(data);paint.setTextSize(13.5f);
  float x=sourceX+sourceWidth+18f;
  if(x+paint.measureText(shown)>limitX)return;
  paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(.7f);
  paint.setColor(0xff80313b);c.drawLine(x-9,78,x-9,90,paint);
  paint.setStyle(Paint.Style.FILL);
  float pulse=TarjaViva.breathPulse(elapsed,bodySettle(),2200L,bodyMode());
  paint.setColor(Color.argb(150+Math.round(105*pulse),245,206,107));
  c.drawCircle(x-3,85.5f,2.2f+.8f*pulse,paint);
  fitText(c,shown,x+4,89,13.5f,0xffffd677,data,limitX-x-4);
  paint.setAlpha(255);
 }
 /** Data real do evento depois da hora, so se couber. */
 private void drawDateSegment(Canvas c,Page p,float timeX,float baseline,
                              float size){
  if(p.dateText.isEmpty())return;
  paint.setTypeface(data);paint.setTextSize(size);
  float x=timeX+paint.measureText(p.time)+18f;
  if(x+paint.measureText(p.dateText)>geo.accentRight)return;
  paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(.7f);
  paint.setColor(0xff80313b);
  c.drawLine(x-9,baseline-11,x-9,baseline+1,paint);
  paint.setStyle(Paint.Style.FILL);
  fitText(c,p.dateText,x,baseline,size,0xffdbe5ed,data,geo.accentRight-x);
 }
 /** M5.0–5.9 is an informational notice for a selected target area,
  * not a second global Breaking News event. Keep the magnitude's exact M6
  * optical center and leave the map/footer/official logo untouched.
  */
 private void drawRegionalPage(Canvas c,Page page,long elapsed){
  Alert a=page.alert;
  long bodyElapsed=Math.max(0,elapsed-bodySettle());
  if(BannerTimeline.magnitudeChanged(a)){
   if(!motionEnabled()||bodyElapsed>=BannerTimeline.REVISION_AT_MS+BannerTimeline.FADE_MS)
    magnitude(c,page.magnitude,"ATUAL",255,bodyElapsed-BannerTimeline.REVISION_AT_MS);
   else if(bodyElapsed<BannerTimeline.REVISION_AT_MS)
    magnitude(c,page.oldMagnitude,"ANTERIOR",255,-1);
   else{
    float t=BannerTimeline.progress(bodyElapsed-BannerTimeline.REVISION_AT_MS);
    magnitude(c,page.oldMagnitude,"ANTERIOR",(int)(255*(1-t)),-1);
    magnitude(c,page.magnitude,"ATUAL",(int)(255*t),bodyElapsed-BannerTimeline.REVISION_AT_MS);
   }
  }else{
   magnitudeUnderline(c,elapsed);
   centerText(c,countedMagnitude(page,elapsed),BroadcastVisuals.EVENT_CENTER_X,
    BroadcastVisuals.SEISMIC_MAGNITUDE_BASELINE,36,eventInk(a),brand,85);
  }
  String area=a.targetArea==null||a.targetArea.trim().isEmpty()
    ?"REGIÃO SELECIONADA":a.targetArea.trim();
  TarjaViva.drawStaggerText(c,paint,regionalHeading(demo,replay,area),
   HEADLINE_X,45,13,11.5f,demo?0xffffd677:Color.WHITE,brand,HEADLINE_WIDTH,
   bodyElapsed,bodyMode(),false);
  float locationX=HEADLINE_X;
  if(page.flag!=null){
   drawFlag(c,page.flag,HEADLINE_X,52,30,22,elapsed);
   locationX+=42;
  }
  float available=geo.contentRight-locationX-10f;
  // Fundo limpo atras do headline regional.
  // Mesmo encaixe do headline global: encolhe (27 -> piso 22),
  // depois duas linhas (19, piso 16), so entao reticencias.
  HeadlineFit.Plan plan=HeadlineFit.plan(page.headline,27,
   HeadlineFit.HEADLINE_FLOOR,available,headlineMeasure());
  if(plan.mode==HeadlineFit.ONE_LINE){
   TarjaViva.drawStaggerText(c,paint,plan.line1,locationX,72,
    plan.size,plan.size,Color.WHITE,brand,available,
    bodyElapsed,bodyMode(),false,true);
  }else{
   TarjaViva.drawStaggerText(c,paint,plan.line1,locationX,61,
    plan.size,plan.size,Color.WHITE,brand,available,
    bodyElapsed,bodyMode(),false,true);
   TarjaViva.drawStaggerText(c,paint,plan.line2,locationX,76,
    plan.size,plan.size,Color.WHITE,brand,available,
    Math.max(0,bodyElapsed-160),bodyMode(),false,true);
  }
  String depth=Double.isFinite(a.depth)&&a.depth>=0
    ?String.format(java.util.Locale.forLanguageTag("pt-BR"),"PROF. %.0f KM",a.depth)
    :"PROF. NÃO INFORMADA";
  depth=TarjaViva.countText(depth,elapsed,bodySettle(),bodyMode());
  TarjaViva.drawStaggerText(c,paint,depth,HEADLINE_X,89,13.5f,12,
   0xffdbe5ed,data,124,bodyElapsed,bodyMode(),false);
  // Area is a verified selected target, not an inferred epicentral distance.
  TarjaViva.drawStaggerText(c,paint,"REGIÃO · "+area,269,89,13.5f,12,
   0xffdbe5ed,brand,280,bodyElapsed,bodyMode(),false);
  TarjaViva.drawStaggerText(c,paint,page.source,560,89,13.5f,12,
   0xffdbe5ed,data,91,bodyElapsed,bodyMode(),false);
  drawIntensitySegment(c,page,elapsed,560,91,655);
  TarjaViva.drawStaggerText(c,paint,page.time,662,89,13,11.5f,
   Color.WHITE,data,151,bodyElapsed,bodyMode(),false);
  drawDateSegment(c,page,662,89,13);
  paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(.7f);paint.setColor(0xff80313b);
  for(float x:new float[]{260,551,655})c.drawLine(x,78,x,90,paint);
  paint.setStyle(Paint.Style.FILL);
 }
 /**
  * Titulo longo sem corte mudo (foto Curilas: marquee cortava
  * dos dois lados -- "TIMATIVA · 78 km a leste de Shikotan",
  * "eaça internacional de tsunami · Regiões não det..."):
  * encolhe primeiro (31 -> piso 22; os titulos da foto cabem
  * ~29 e ~25,5), depois duas linhas como o regional, so
  * entao reticencias avisadas. Letras vivas no corpo de
  * todas as paginas (Breaking e tsunami inclusos), contando
  * da revelacao do corpo: a entrada/abertura nao muda.
  * Devolve a largura desenhada (bandeira encosta nela).
  */
 private float drawHeadline(Canvas c,Page p,long elapsed,float width,float size){
  long bodyElapsed=Math.max(0,elapsed-bodySettle());
  HeadlineFit.Plan plan=HeadlineFit.plan(p.headline,size,
   HeadlineFit.HEADLINE_FLOOR,width,headlineMeasure());
  if(plan.mode==HeadlineFit.ONE_LINE){
   return TarjaViva.drawStaggerText(c,paint,plan.line1,HEADLINE_X,
    HEADLINE_Y,plan.size,plan.size,foreground,brand,width,
    bodyElapsed,bodyMode(),false,true);
  }
  float first=TarjaViva.drawStaggerText(c,paint,plan.line1,HEADLINE_X,62,
   plan.size,plan.size,foreground,brand,width,
   bodyElapsed,bodyMode(),false,true);
  float second=TarjaViva.drawStaggerText(c,paint,plan.line2,HEADLINE_X,77,
   plan.size,plan.size,foreground,brand,width,
   Math.max(0,bodyElapsed-160),bodyMode(),false,true);
  return Math.max(first,second);
 }
 private HeadlineFit.Measure headlineMeasure(){
  return (text,size)->{
   paint.setTypeface(brand);paint.setTextScaleX(1f);paint.setTextSize(size);
   return paint.measureText(text);
  };
 }
 private void magnitude(Canvas c,String value,String label,int opacity,long elapsed){
  if(opacity<=0)return;
  int layer=c.saveLayerAlpha(8,28,108,94,opacity);
  // Revisao: ANTERIOR exata, ATUAL contando ate o valor real.
  String shown="ATUAL".equals(label)&&elapsed>=0
   ?TarjaViva.countText(value,elapsed,0,bodyMode()):value;
  centerText(c,shown,BroadcastVisuals.EVENT_CENTER_X,BroadcastVisuals.SEISMIC_CATEGORY_BASELINE,35,effects.valueInk(Color.rgb(255,90,107),0xffffafba,elapsed),brand,85);
  centerText(c,label,BroadcastVisuals.EVENT_CENTER_X,BroadcastVisuals.SEISMIC_CAPTION_BASELINE,10,Color.WHITE,brand,85);
  c.restoreToCount(layer);
 }


 static String formatTime(long at){return date(at,"HH:mm 'BRT'");}
 private static String formatRecordTime(long at){return date(at,"dd/MM/yyyy HH:mm 'BRT'");}
 private static String date(long at,String pattern){java.text.SimpleDateFormat f=new java.text.SimpleDateFormat(pattern,java.util.Locale.forLanguageTag("pt-BR"));f.setTimeZone(java.util.TimeZone.getTimeZone("America/Sao_Paulo"));return f.format(new java.util.Date(at));}
 static String tsunamiLabel(String state){switch(state){case "warning":return "AVISO DE TSUNAMI";case "watch":return "VIGILÂNCIA DE TSUNAMI";case "advisory":return "ATENÇÃO PARA TSUNAMI";case "ended":return "AVISO ENCERRADO · COSTAS CITADAS";case "noThreat":return "SEM AMEAÇA · COSTAS CITADAS";case "unknown":return "SITUAÇÃO DE TSUNAMI NÃO CONFIRMADA";default:return "BOLETIM INFORMATIVO DE TSUNAMI";}}
 @Override protected void onAttachedToWindow(){super.onAttachedToWindow();if(config.frameListener()!=null)config.frameListener().resetFrameClock();running=true;if(mapSpace>0&&config.mapHostFactory()!=null){mapInset=config.mapHostFactory().create(getContext(),this::invalidate);mapInset.setFrameSize(BannerMapPlacement.frameWidth(config.mapLeftEdge(),config.mapRightEdge()),BannerMapPlacement.frameHeight(config.mapLeftEdge(),config.mapRightEdge(),mapSpace));for(Page p:pages)mapInset.prepare(p.alert,!summary);}invalidate();}
 @Override protected void onDetachedFromWindow(){if(config.frameListener()!=null)config.frameListener().resetFrameClock();running=false;effects.stop();if(mapInset!=null){mapInset.close();mapInset=null;}super.onDetachedFromWindow();}
}
