package top.monitorglobal.tv;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.os.SystemClock;
import android.view.View;
import java.text.Normalizer;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.TimeZone;

/** National seismic bulletin on the shared Argos Orbis TV strip,
 * promoted whole to the android-core: Argos TV overlay and Mosaico TV
 * draw this exact strip. Host decisions (effects mode, map area/below,
 * backup model, frame diagnostics, map drawer) arrive injected via
 * {@link ArgosBannerConfig}; the core never reads host prefs. The
 * state outlines ship as the library asset maps/br-states-broadcast.json. */
final class BrazilNationalBannerView extends View implements BannerScene {
 static final int MODEL_BACKUP=1, MODEL_APPROVED=2;
 static final String PREF_MODEL="brazilBannerModel";
 static final float WIDTH=960f,HEIGHT=OledNewsChrome.FOOTER_END;
 private static final int WHITE=Color.WHITE;
 private final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG|Paint.FILTER_BITMAP_FLAG);
 private final Alert alert;
 private final boolean demo,replay;
 private final boolean backup;
 private final BrazilGeoStates geography;
 private final BrazilGeoStates.State state;
 private final String place,headline,magnitude,depth,time,source,intensity;private String ticker;
 private final Bitmap flag;
 private long bodySettle;
 @Override public void bodySettleMs(long settleMs){bodySettle=Math.max(0,settleMs);}
 private TvEffectsController.EffectsMode bodyMode(){return effects.bodyMode();}
 private final Typeface bold=OledNewsChrome.titleFont(null);
 private final Typeface regular=OledNewsChrome.regularFont();
 final TvEffectsController effects;
 final int mapSpace;
 private final boolean mapBelow;
 private final ArgosBannerConfig config;
 private final StripGeometry geo;
 private ArgosBannerMapHost detailMap;
 private final RectF stateArea=new RectF();
 private Bitmap mapArtwork;private float[] epicenter;

 private boolean running;private long started;private boolean animated;
 private long clockMinute=-1;private String clock="--:--";

 BrazilNationalBannerView(Context context,Alert event,boolean demonstration,boolean repeated,
                          ArgosBannerConfig config){
  super(context);
  this.config=config==null?ArgosBannerConfig.defaults(context):config;geo=this.config.stripGeometry();
  alert=event;demo=demonstration;replay=repeated;
  mapSpace=this.config.mapSpace();mapBelow=this.config.mapBelow();
  effects=new TvEffectsController(TvEffectsController.EffectsCategory.BRAZIL,replay,demo,
   TvEffectsController.fromConfig(this.config.effectsMode()),this.config.frameListener(),geo);
  if(!event.revision.isEmpty()||event.companion!=null)effects.disableOpening();
  backup=this.config.brazilBackupModel();
  geography=BrazilGeoStates.load(context);
  state=geography==null?null:geography.locate(event);
  prepareMapArtwork();
  place=place(event,state);
  headline=headline(state);
  magnitude=Double.isFinite(event.magnitude)
   ?String.format(Locale.forLanguageTag("pt-BR"),"%.1f",event.magnitude)
   :magnitudeFromTitle(event.title);
  depth=Double.isFinite(event.depth)&&event.depth>=0
   ?String.format(Locale.forLanguageTag("pt-BR"),"Profundidade: %.0f km",event.depth)
   :"Profundidade não informada";
  time=event.eventTime>0?eventTime(event.eventTime):"Horário indisponível";
  String given=event.source==null||event.source.trim().isEmpty()?event.provider:event.source;
  source=given==null||given.trim().isEmpty()?"Fonte não informada":given.trim();
  // Bandeira do Brasil ao lado do lugar: esta tarja e Brasil
  // por definicao, mesmo sem countryCode no feed.
  flag=CountryFlag.loadCode(context,"BR");
  double mmi=SeismicInsetModel.valid(event)
   ?SeismicInsetModel.estimatedMmi(event.magnitude,event.depth,0):0;
  intensity=mmi>0?String.format(Locale.forLanguageTag("pt-BR"),
   "MMI EST. %.1f",mmi):"";
  // Only complementary source facts in the moving footer; the main strip
  // already shows place, depth and event time.
  ticker=ArgosBannerConfig.appendTickerDetails(
   SeismicFooter.forEvent(event,demo,replay,false,"",false),
   this.config.footerTickerDetails());
  setContentDescription((demo?"Simulação, não é um alerta real. ":replay?
   "Replay histórico, não é um novo alerta. ":"Registro sísmico no Brasil. ")
   +headline+". "+place+". Magnitude "+magnitude+". "+depth+". "+time+". "+source+"."
   +(intensity.isEmpty()?"":" Intensidade estimada no epicentro: "
     +intensity+" (modelo Gen2, estimativa)."));
  setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
  OfficialArgosLogo.prepare(context);
 }
 /** Silent context refresh; see NewsBannerView.updateContext. */
 boolean updateContext(Alert update){
  if(!SeismicSummaryMerge.applyUpdate(alert,update))return false;
  ticker=ArgosBannerConfig.appendTickerDetails(
   SeismicFooter.forEvent(alert,demo,replay,false,"",false),
   config.footerTickerDetails());
  invalidate();return true;
 }
 static boolean isBrazilAlert(Alert event){
  if(event==null||!"earthquake".equals(event.kind)||event.compact)return false;
  if("BR".equalsIgnoreCase(event.countryCode))return true;
  if("USGS_BR".equalsIgnoreCase(event.catalog)||"USP".equalsIgnoreCase(event.catalog))return true;
  String title=event.title==null?"":event.title;
  if(title.matches("(?is).*\\b(?:Brasil|Brazil)\\b.*"))return true;
  BrazilGeoStates geo=null;
  // Coordinates are checked by the caller against the bundled real state polygons.
  return false;
 }
 static boolean isBrazilAlert(Context context,Alert event){
  if(isBrazilAlert(event))return true;
  if(event==null||!"earthquake".equals(event.kind)||event.compact)return false;
  BrazilGeoStates geo=BrazilGeoStates.load(context);
  return geo!=null&&geo.fromCoordinates(event.originLongitude,event.originLatitude)!=null;
 }
 static String eventTime(long when){
  SimpleDateFormat f=new SimpleDateFormat("HH'h'mm 'BRT'",Locale.forLanguageTag("pt-BR"));
  f.setTimeZone(TimeZone.getTimeZone("America/Sao_Paulo"));
  return f.format(new Date(when));
 }
 static String headline(BrazilGeoStates.State state){
  if(state==null)return "TREMOR REGISTRADO NO BRASIL";
  String uf=state.uf;
  String preposition;
  switch(uf){
   case "BA":case "PB":case "PE":case "AL":case "SE":case "CE":
   case "SC":case "AM":case "PA":case "RO":case "RR":case "AP":
    preposition=uf.equals("AM")||uf.equals("PA")||uf.equals("CE")||uf.equals("AP")?"NO ":"NA ";break;
   case "PR":case "MA":case "PI":case "AC":case "RS":case "RN":
   case "ES":case "RJ":case "MT":case "MS":case "TO":case "DF":
    preposition=uf.equals("PI")||uf.equals("RN")||uf.equals("RS")||uf.equals("RJ")||uf.equals("DF")
       ||uf.equals("PR")||uf.equals("MA")||uf.equals("ES")||uf.equals("TO")||uf.equals("AC")?"NO ":"EM ";break;
   default:preposition="EM ";
  }
  if(uf.equals("BA"))return "TREMOR REGISTRADO NA BAHIA";
  return "TREMOR REGISTRADO "+preposition+state.name.toUpperCase(Locale.forLanguageTag("pt-BR"));
 }
 private static String magnitudeFromTitle(String title){
  if(title!=null){
   java.util.regex.Matcher m=java.util.regex.Pattern.compile("M([0-9]+[,.][0-9]+)").matcher(title);
   if(m.find())return m.group(1).replace('.',',');
  }
  return "—";
 }
 static String place(Alert a,BrazilGeoStates.State s){
  if(a.title==null||a.title.trim().isEmpty())return s==null?"Brasil":"Localização · "+s.uf;
  String location=a.title.replaceFirst("(?i)^M[0-9]+[,.][0-9]+\\s*[·:-]\\s*","").trim();
  if(location.equals(a.title)&&location.startsWith("M"))return s==null?"Brasil":s.name+" ("+s.uf+")";
  location=location.replaceFirst("(?i)[,\\s·–-]+(?:Brasil|Brazil)\\s*$","").trim();
  if(s!=null){
   // Avoid repeating the full state after a municipality, e.g. Jacobina, Bahia.
   String normalized=Normalizer.normalize(location,Normalizer.Form.NFD)
    .replaceAll("\\p{M}","").toLowerCase(Locale.ROOT);
   String name=Normalizer.normalize(s.name,Normalizer.Form.NFD)
    .replaceAll("\\p{M}","").toLowerCase(Locale.ROOT);
   if(normalized.endsWith(", "+name))location=location.substring(0,location.lastIndexOf(',')).trim();
   if(!location.matches("(?is).*\\b"+s.uf+"\\b.*"))location+=" ("+s.uf+")";
  }
  return location.isEmpty()?(s==null?"Brasil":s.name+" ("+s.uf+")"):location;
 }
 void startPresentation(long when,boolean allowAnimation){
  started=when;effects.start(when);animated=allowAnimation&&effects.animated();invalidate();
 }
 boolean isBackup(){return backup;}
 private void fill(Canvas c,float l,float t,float r,float b,int color){
  p.setShader(null);p.setStyle(Paint.Style.FILL);p.setColor(color);c.drawRect(l,t,r,b,p);
 }
 private void ink(Canvas c,String text,float x,float baseline,float size,int color,Typeface face,float limit){
  if(text==null||text.isEmpty())return;
  p.setShader(null);p.setStyle(Paint.Style.FILL);p.setTypeface(face);
  float font=size;p.setTextSize(font);
  while(font>11f&&p.measureText(text)>limit){font-=.6f;p.setTextSize(font);}
  String shown=text;
  if(p.measureText(shown)>limit){
   while(shown.length()>1&&p.measureText(shown+"…")>limit)shown=shown.substring(0,shown.length()-1);
   shown+="…";
  }
  p.setColor(color);c.drawText(shown,x,baseline,p);
 }
 private void centered(Canvas c,String text,float center,float baseline,float size,int color,Typeface face,float width){
  p.setTypeface(face);p.setTextSize(size);
  while(size>11f&&p.measureText(text)>width){size-=.5f;p.setTextSize(size);}
  p.setColor(color);p.setShader(null);p.setStyle(Paint.Style.FILL);
  c.drawText(text,center-p.measureText(text)/2f,baseline,p);
 }
 private long seismicStripMs,seismicTailMs,tailStarted;
 private boolean seismicMapOnly;
 void configureSeismic(long strip,long tail){seismicStripMs=strip;seismicTailMs=tail;}
 @Override public boolean seismicMapOnly(){return seismicMapOnly;}
 @Override public int mapSpace(){return mapSpace;}
 @Override public float bodyHeight(){return HEIGHT;}
 boolean enterSeismicMapOnly(){
  if(seismicTailMs<=0||mapSpace<=0||mapBelow||detailMap==null||!detailMap.hasShaking(alert))return false;
  seismicMapOnly=true;tailStarted=SystemClock.uptimeMillis();mapReveal=1;invalidate();return true;
 }
 private float seismicProgress(long elapsed){return seismicStripMs>0&&animated?SeismicInsetModel.progress(elapsed,seismicStripMs,seismicTailMs):1f;}
 private void drawSeismicMapOnly(Canvas c){
  long now=SystemClock.uptimeMillis(),elapsed=Math.max(0,now-started),tailAge=Math.max(0,now-tailStarted);
  float slide=TvEffectsController.ease(Math.min(1,tailAge/(float)SeismicInsetModel.SLIDE_MS));
  float fade=Math.max(0,Math.min(1,(seismicTailMs-tailAge)/350f));
  int outer=c.save();c.scale(getWidth()/WIDTH,getHeight()/(HEIGHT+mapSpace));
  c.translate(0,HEIGHT*slide);
  float fw=BannerMapPlacement.frameWidth(config.mapLeftEdge(),config.mapRightEdge());
  float fh=BannerMapPlacement.frameHeight(config.mapLeftEdge(),config.mapRightEdge(),mapSpace);
  int placement=BannerMapPlacement.begin(c,getWidth()/WIDTH,getHeight()/(HEIGHT+mapSpace),mapSpace,HEIGHT,false,1f,false,config.mapRightEdge(),config.mapLeftEdge());
  int layer=c.saveLayerAlpha(0,0,fw,fh,Math.round(255*fade));
  detailMap.draw(c,alert,bold,0xff38bdf8,1f,seismicProgress(elapsed),demo?"TESTE":replay?"REPLAY":"AO VIVO",elapsed,ArgosBannerMapHost.motionCode(bodyMode()));
  c.restoreToCount(layer);c.restoreToCount(placement);c.restoreToCount(outer);
  if(running&&tailAge<seismicTailMs)postInvalidateDelayed(33);
 }
 @Override protected void onDraw(Canvas canvas){
  super.onDraw(canvas);if(started==0)return;if(seismicMapOnly){drawSeismicMapOnly(canvas);return;}animated=animated&&effects.animated();
  long drawStarted=SystemClock.elapsedRealtimeNanos();
  long elapsed=effects.elapsed(SystemClock.uptimeMillis());
  canvas.save();canvas.scale(getWidth()/WIDTH,getHeight()/(HEIGHT+mapSpace));
  canvas.save();canvas.translate(0,mapBelow?0:mapSpace);
  OledNewsChrome.base(canvas,p,geo);
  OledNewsChrome.tab(canvas,p,"SISMO NO BRASIL",true,geo);
  OledNewsChrome.tab(canvas,p,demo?"TESTE FICTÍCIO":replay?"REPLAY":"AO VIVO",false,geo);
  TarjaViva.drawLiveDot(canvas,p,demo?"TESTE FICTÍCIO":replay?"REPLAY":"AO VIVO",
   elapsed,bodyMode(),geo);
  drawBody(canvas,elapsed);
  TarjaViva.drawShineLine(canvas,p,TarjaViva.ACCENT_LEFT,geo.accentRight,TarjaViva.ACCENT_Y,elapsed,
   bodyMode(),false,bodySettle);
  // The state map begins at x124, safely after the shared source divider.
  BroadcastVisuals.newsroomDividers(canvas,p,BroadcastVisuals.SOURCE_DIVIDER_X,geo);
  BroadcastVisuals.radar(canvas,p,SystemClock.uptimeMillis(),animated,geo);
  drawFooter(canvas,elapsed);
  canvas.restore();drawDetailMap(canvas);
  canvas.restore();
  if(config.frameListener()!=null)config.frameListener().frame(drawStarted,SystemClock.elapsedRealtimeNanos()-drawStarted,animated);
  if(running){if(animated)postInvalidateOnAnimation();else postInvalidateDelayed(60000-Math.floorMod(System.currentTimeMillis(),60000));}
 }
 private float mapReveal=1;
 @Override public void mapReveal(float reveal){if(mapReveal!=reveal){mapReveal=reveal;invalidate();}}
 private void drawDetailMap(Canvas c){
  if(mapSpace<=0||detailMap==null||mapReveal<=0)return;
  float fw=BannerMapPlacement.frameWidth(config.mapLeftEdge(),config.mapRightEdge());
  float fh=BannerMapPlacement.frameHeight(config.mapLeftEdge(),config.mapRightEdge(),mapSpace);
  int placement=BannerMapPlacement.begin(c,getWidth()/WIDTH,getHeight()/(HEIGHT+mapSpace),mapSpace,HEIGHT,mapBelow,mapReveal,effects.full(),config.mapRightEdge(),config.mapLeftEdge());
  int layer=mapReveal<1?c.saveLayerAlpha(0,0,fw,fh,Math.round(255*mapReveal)):c.save();
  long elapsed=Math.max(0,SystemClock.uptimeMillis()-started);
  detailMap.draw(c,alert,bold,0xff38bdf8,1f,seismicProgress(elapsed),"",elapsed,ArgosBannerMapHost.motionCode(bodyMode()));
  c.restoreToCount(layer);c.restoreToCount(placement);
 }
 private void drawBody(Canvas c,long elapsed){
  float mapRight=backup?271:224;
  if(mapArtwork!=null&&mapReveal>0){
   c.save();c.clipRect(124,32,mapRight,92);
   int layer=mapReveal<1?c.saveLayerAlpha(124,32,mapRight,92,Math.round(255*mapReveal)):c.save();
   c.translate(0,(1-mapReveal)*(effects.full()?12:7));
   drawStateMap(c,stateArea(124,32,mapRight,92),elapsed);
   c.restoreToCount(layer);c.restore();
  }
  float textX=mapArtwork==null?124:mapRight+12;
  int alpha=animated?effects.opacity(elapsed):255;
  int layer=alpha==255?c.save():c.saveLayerAlpha(20,31,geo.contentRight,94,alpha);
  // Emblema animado ~18x18 no topo da placa (centro 68,41),
  // nunca 52x52 atras do numero (anel cruzando o digito, foto
  // Curilas); magnitude desce limpa e MAGNITUDE vira legenda
  // sob ela, como BOLETIM no tsunami. Piso de magnitude do
  // Brasil e 0, sem enquadramento "perto de voce".
  long bodyElapsed=Math.max(0,elapsed-bodySettle);
  BroadcastIcons.drawAnimated(c,BroadcastIcons.Icon.QUAKE,
   BroadcastVisuals.EVENT_EMBLEM_X,BroadcastVisuals.EVENT_EMBLEM_Y,
   BroadcastVisuals.EVENT_EMBLEM_SIZE,
   BroadcastIcons.TINT_QUAKE,elapsed,
   Math.max(effects.entranceMs(),bodySettle),bodyMode(),
   false,0);
  centered(c,magnitude.equals("—")?magnitude
   :TarjaViva.countText("M"+magnitude,elapsed,bodySettle,bodyMode()),
   68,BroadcastVisuals.SEISMIC_MAGNITUDE_BASELINE,32,0xffff7687,bold,99);
  centered(c,"MAGNITUDE",68,BroadcastVisuals.SEISMIC_CAPTION_BASELINE,
   10.5f,0xffecb8bf,bold,99);
  // Reserve a few pixels for the permanent red rule before the official logo.
  float storyWidth=geo.brandDividerX-8f-textX;
  // Fundo limpo atras do headline: movimento nas letras.
  TarjaViva.drawStaggerText(c,p,headline,textX,55,24,18,WHITE,bold,
   storyWidth,bodyElapsed,bodyMode(),false,true);
  float placeWidth=TarjaViva.drawStaggerText(c,p,place,textX,73,16,13,
   0xffd8e4ee,bold,flag==null?storyWidth:storyWidth-42,
   bodyElapsed,bodyMode(),false);
  if(flag!=null){
   float pulse=TarjaViva.breathPulse(elapsed,bodySettle,2800L,bodyMode());
   float bob=TarjaViva.loopPhase(elapsed,bodySettle,2800L,bodyMode())<0
    ?0:(pulse-.5f)*1.6f;
   float fx=textX+placeWidth+10;
   p.setShader(null);p.setStyle(Paint.Style.FILL);p.setColor(WHITE);
   p.setAlpha(255);
   c.drawBitmap(flag,null,new RectF(fx,58+bob,fx+32,82+bob),p);
   p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(1f);
   p.setColor(Color.argb(80+Math.round(110*pulse),245,206,107));
   c.drawRoundRect(fx-.5f,57.5f+bob,fx+32.5f,82.5f+bob,2f,2f,p);
   p.setStyle(Paint.Style.FILL);p.setAlpha(255);
  }
  // Linha completa: profundidade contando, hora, fonte que
  // assina e intensidade estimada -- nada resumido, mesma
  // estrutura da tarja pronta.
  String detail=TarjaViva.countText(depth,elapsed,bodySettle,bodyMode())
   +"  ·  "+time+"  ·  "+source
   +(intensity.isEmpty()?"":"  ·  "
     +TarjaViva.countText(intensity,elapsed,bodySettle,bodyMode()));
  TarjaViva.drawStaggerText(c,p,detail,textX,89,14,12,
   0xffd8e4ee,regular,storyWidth,bodyElapsed,bodyMode(),false);
  c.restoreToCount(layer);
 }
 private RectF stateArea(float l,float t,float r,float b){stateArea.set(l,t,r,b);return stateArea;}
 private void prepareMapArtwork(){
  if(geography==null||mapArtwork!=null)return;
  int w=backup?147:100,h=60;
  mapArtwork=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888);
  epicenter=geography.draw(new Canvas(mapArtwork),p,new RectF(0,0,w,h),state,alert,false);
 }
 private void drawStateMap(Canvas c,RectF area,long elapsed){
  if(mapArtwork==null||mapArtwork.isRecycled())return;
  p.setShader(null);p.setStyle(Paint.Style.FILL);p.setColor(WHITE);
  p.setAlpha(animated?effects.imageOpacity(elapsed):255);
  c.drawBitmap(mapArtwork,area.left,area.top,p);p.setAlpha(255);
  if(epicenter==null)return;
  float x=area.left+epicenter[0],y=area.top+epicenter[1];
  // Epicentro vivo no mapa do estado: aneis pulsando em volta
  // do ponto (gesto visual, nao raio de alcance medido).
  for(int i=0;i<3;i++){
   float phase=TarjaViva.loopPhase(elapsed-i*800L,bodySettle,2400L,bodyMode());
   if(phase<0)continue;
   p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(1.4f);
   p.setColor(Color.argb(Math.round(170*(1f-phase)),255,112,134));
   c.drawCircle(x,y,6f+20f*phase,p);
  }
  float halo=TarjaViva.breathPulse(elapsed,bodySettle,2000L,bodyMode());
  p.setStyle(Paint.Style.FILL);p.setColor(WHITE);p.setAlpha(255);
  c.drawCircle(x,y,6.5f+.7f*halo,p);
  p.setColor(0xffd91024);c.drawCircle(x,y,4.8f+.5f*halo,p);
  p.setColor(WHITE);c.drawCircle(x,y,1.6f,p);
 }
 private void drawFooter(Canvas c,long elapsed){
  long minute=System.currentTimeMillis()/60000;
  // OFF/reduced-motion: relogio congela no primeiro desenho do
  // quadro parado; FULL/SOFT seguem com a hora certa viva.
  if(minute!=clockMinute
   &&(effects.animated()||clockMinute==Long.MIN_VALUE)){
   clockMinute=minute;clock=NewsBannerView.formatClock(System.currentTimeMillis());
  }
  OledNewsChrome.clockPlate(c,p,clock,elapsed,bodyMode());
  OledNewsChrome.brandFooter(c,p,elapsed,animated&&effects.animated(),geo);
  float left=112,right=geo.brandPlateLeft-8;
  int layer=c.saveLayer(left,95,right,124,null);
  c.clipRect(left,95,right,124);
  p.setTypeface(OledNewsChrome.tickerFont());p.setTextSize(14);
  float length=p.measureText(ticker)+104;
  float offset=BroadcastVisuals.tickerOffset(
   Math.max(0,elapsed-bodySettle),length,animated);
  ink(c,ticker,left-offset,118.5f,14,WHITE,OledNewsChrome.tickerFont(),Float.MAX_VALUE);
  ink(c,ticker,left-offset+length,118.5f,14,WHITE,OledNewsChrome.tickerFont(),Float.MAX_VALUE);
  OledNewsChrome.fadeTickerEdges(c,left,right);
  c.restoreToCount(layer);
 }
 @Override protected void onAttachedToWindow(){super.onAttachedToWindow();prepareMapArtwork();if(mapSpace>0&&config.mapHostFactory()!=null){detailMap=config.mapHostFactory().create(getContext(),this::invalidate);detailMap.setFrameSize(BannerMapPlacement.frameWidth(config.mapLeftEdge(),config.mapRightEdge()),BannerMapPlacement.frameHeight(config.mapLeftEdge(),config.mapRightEdge(),mapSpace));detailMap.prepare(alert,true);}running=true;invalidate();}
 @Override protected void onDetachedFromWindow(){running=false;effects.stop();if(detailMap!=null){detailMap.close();detailMap=null;}if(mapArtwork!=null){mapArtwork.recycle();mapArtwork=null;}epicenter=null;super.onDetachedFromWindow();}
}
