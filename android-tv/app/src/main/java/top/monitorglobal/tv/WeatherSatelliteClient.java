package top.monitorglobal.tv;
import android.content.Context;import android.graphics.*;import android.os.SystemClock;import java.net.*;import java.io.*;import java.nio.charset.StandardCharsets;import java.util.*;import org.json.*;
/** Bounded native snapshots. No WebView, background polling or retained decoded history. */
final class WeatherSatelliteClient implements AutoCloseable {
 interface Reader {byte[] read(String url,int limit,long deadline)throws Exception;default void close(){}}
 enum Source {NASA,REALEARTH,RADAR,RAINVIEWER,STORM}
 static final class Frame implements AutoCloseable {
  final Bitmap image,legend;final long at;final InfraredPlan.Scope scope;final List<Long> times;final Source source;final String radarCredit;final boolean partialRadarCoverage;SatelliteMotion.Result motion;StormTrack storm;String stormPlace="";Frame alternate,previousObserved;
  /** Composto: base satelite sob o eco; satelliteAt = horario da base (at = radar). */
  boolean satelliteBase;long satelliteAt;boolean imageryBase;boolean reliefBase;
  /** Base so satelite+relevo Esri (sem infravermelho GOES):
   *  o mapa novo nao pode depender da busca do GOES caber
   *  no orcamento curto do alerta civil (foto Cerro Negro
   *  SC 2027-01-01 02:52: eco sobre fundo escuro/cinza,
   *  rotulo ECO DE RADAR OBSERVADO, porque o satelite
   *  voltou null e o radar nasceu sem base). */
  boolean imageryOnly;
  /** Rotulo honesto da fase (raios/janela) anexado ao credito. */
  String sequenceLabel="";
  Frame(Bitmap image,Bitmap legend,long at,InfraredPlan.Scope scope,List<Long> times){this(image,legend,at,scope,times,Source.NASA);}
  Frame(Bitmap image,Bitmap legend,long at,InfraredPlan.Scope scope,List<Long> times,Source source){this(image,legend,at,scope,times,source,"");}
  private Frame(Bitmap image,Bitmap legend,long at,InfraredPlan.Scope scope,List<Long> times,Source source,String radarCredit){
   this(image,legend,at,scope,times,source,radarCredit,false);
  }
  private Frame(Bitmap image,Bitmap legend,long at,InfraredPlan.Scope scope,List<Long> times,Source source,String radarCredit,boolean partialRadarCoverage){this.partialRadarCoverage=partialRadarCoverage;this.image=image;this.legend=legend;this.at=at;this.scope=scope;this.times=new ArrayList<>(times);this.source=source;this.radarCredit=radarCredit;}
  /** Credito honesto do composto: nomeia satelite (com horario) E
   *  radar; sem base, so o radar. Nunca rotula eco como satelite
   *  nem satelite puro como radar. */
  static String compositeCredit(Frame satellite,String radarCredit){
   if(satellite==null)return radarCredit;
   if(satellite.imageryOnly)
    return (satellite.reliefBase?"Satélite+relevo Esri + radar "
     :"Satélite Esri + radar ")+radarCredit;
   String provider=satellite.source==Source.REALEARTH
    ?"GOES-East · SSEC RealEarth / NOAA":"GOES-East · NASA GIBS / NOAA";
   if(satellite.imageryBase)
    provider=(satellite.reliefBase
     ?"Satélite+relevo Esri + topos frios "
     :"Satélite Esri + topos frios ")+provider;
   return provider+" (satélite "+clock(satellite.at)+" BRT) + radar "+radarCredit;
  }
  static String clock(long at){
   return java.time.format.DateTimeFormatter.ofPattern("HH:mm",Locale.ROOT)
    .withZone(java.time.ZoneId.of("America/Sao_Paulo"))
    .format(java.time.Instant.ofEpochMilli(at));
  }
  private Frame markSatellite(Frame satellite){
   if(satellite!=null){satelliteBase=true;satelliteAt=satellite.at;}
   return this;
  }
  static Frame rainViewer(Bitmap image,long at,InfraredPlan.Scope scope){
   return rainViewer(image,at,scope,null);
  }
  static Frame rainViewer(Bitmap image,long at,InfraredPlan.Scope scope,Frame satellite){
   return new Frame(image,null,at,scope,Collections.singletonList(at),Source.RAINVIEWER,
    compositeCredit(satellite,"RainViewer · rainviewer.com · cobertura parcial possível")).markSatellite(satellite);
  }
  static Frame rainViewerStorm(Bitmap image,StormTrack track,InfraredPlan.Scope scope,String state){
   return rainViewerStorm(image,track,scope,state,null);
  }
  static Frame rainViewerStorm(Bitmap image,StormTrack track,InfraredPlan.Scope scope,String state,Frame satellite){
   Frame f=new Frame(image,null,track.at,scope,Arrays.asList(track.previousAt,track.at),Source.RAINVIEWER,
    compositeCredit(satellite,"RainViewer · mosaico de radar observado · cobertura parcial")).markSatellite(satellite);
   f.storm=track;f.stormPlace=state;return f;
  }
  /** Pins das cidades do aviso sobre o satelite puro (sem eco).
   *  O bitmap do frame e exclusivo; desenha uma vez, na producao. */
  Frame withPins(java.util.List<StormLocation> pins){
   RadarMapRender.drawPinsOn(image,scope,pins);return this;
  }
  /** Composto generico da sequencia: eco do instante sobre a base
   *  GOES do mesmo slot; at=eco, satelliteAt=base, credito nomeia
   *  os dois relogios. */
  static Frame composite(Bitmap image,long at,InfraredPlan.Scope scope,
      Source source,String credit,boolean partial,Frame satellite){
   return new Frame(image,null,at,scope,Collections.singletonList(at),
    source,credit,partial).markSatellite(satellite);
  }
  /** Fase raios: celulas GLM da janela sobre a base mais nova
   *  reaproveitada; at=fim da janela, satelliteAt=base. */
  static Frame lightning(Bitmap image,long windowEnd,
      InfraredPlan.Scope scope,Frame base,String label){
   Frame f=new Frame(image,null,windowEnd,scope,
    Collections.singletonList(windowEnd),
    base==null?Source.NASA:base.source,
    base==null?"NOAA GOES-19 GLM":base.credit()).markSatellite(base);
   f.sequenceLabel=label==null?"":label;return f;
  }
  boolean isStorm(){return storm!=null;}
  boolean hasHailSignal(){return source==Source.STORM&&storm!=null&&storm.hailPossible();}
  boolean isRadar(){return source==Source.RADAR||source==Source.RAINVIEWER||isStorm();}
  boolean isRainViewer(){return source==Source.RAINVIEWER;}
  String radarSource(){return "RAINVIEWER";}
  String radarUnits(){return isRainViewer()?"Refletividade · escala RainViewer · cobertura variável":"Refletividade dBZ, não mm/h";}
  boolean validAt(long now){if(satelliteBase&&(satelliteAt<=0||satelliteAt>now||now-satelliteAt>InfraredPlan.MAX_AGE))return false;if(isStorm())return storm.fresh(now);return at>0&&at<=now&&now-at<=(isRadar()?60*60000L:InfraredPlan.MAX_AGE);}
  String credit(){String base=isRadar()?radarCredit:(imageryBase?(reliefBase?"Satélite+relevo Esri + topos frios infravermelhos GOES-East · ":"Satélite Esri + topos frios infravermelhos GOES-East · "):"GOES-East · ")+(source==Source.REALEARTH?"SSEC RealEarth / NOAA":"NASA GIBS / NOAA");return sequenceLabel==null||sequenceLabel.isEmpty()||base.contains(sequenceLabel)?base:base+" · "+sequenceLabel;}
  String legendDescription(){return source==Source.REALEARTH?"Legenda original infravermelha SSEC RealEarth":"Legenda original de temperatura infravermelha NASA";}
  public void close(){if(alternate!=null){alternate.close();alternate=null;}if(previousObserved!=null){previousObserved.close();previousObserved=null;}if(!image.isRecycled())image.recycle();if(legend!=null&&!legend.isRecycled())legend.recycle();}
 }
 private final Context context;private final Reader reader;private volatile boolean closed;private final LinkedHashMap<String,byte[]> cache=new LinkedHashMap<>();private int cacheBytes;private final Map<Source,byte[]> legends=new EnumMap<>(Source.class);private static final Map<String,byte[]> imageryCache=new HashMap<>();private List<Long> times=new ArrayList<>(),nasaTimes=new ArrayList<>(),realTimes=new ArrayList<>();private long queried;private final Set<String> rejected=new HashSet<>();
 WeatherSatelliteClient(Context c){this(c,new Network());}WeatherSatelliteClient(Context c,Reader r){context=c.getApplicationContext();reader=r;}
 List<Long> available(long now,boolean force)throws Exception{
  return available(now,force,SystemClock.elapsedRealtime()+8000);
 }
 List<Long> available(long now,boolean force,long deadline)throws Exception{
  if(closed)return Collections.emptyList();
  if(force||times.isEmpty()||now-queried>60000){
   // A slow provider cannot prevent consulting the alternative. No polling outside a presentation.
   // O deadline do chamador vale tambem nos metadados: orcamento
   // civil curto nao pode estourar em duas leituras de 4 s.
   long start=SystemClock.elapsedRealtime();List<Long> real=new ArrayList<>(),nasa=new ArrayList<>();
   try{real=RealEarthPlan.frames(new String(reader.read(RealEarthPlan.METADATA,131072,Math.min(deadline,start+4000)),StandardCharsets.UTF_8),now);}catch(Exception ignored){}
   if(!closed&&!Thread.currentThread().isInterrupted()&&SystemClock.elapsedRealtime()<deadline)try{nasa=InfraredPlan.frames(new String(reader.read(InfraredPlan.domains(now),131072,Math.min(deadline,SystemClock.elapsedRealtime()+4000)),StandardCharsets.UTF_8),now);}catch(Exception ignored){}
   if(closed)return Collections.emptyList();realTimes=real;nasaTimes=nasa;times=new ArrayList<>(newest(real)>=newest(nasa)?real:nasa);queried=now;rejected.clear();
  }
  return new ArrayList<>(times);
 }
 private long newest(List<Long> list){return list.isEmpty()?Long.MIN_VALUE:list.get(list.size()-1);}
 Frame latest(InfraredPlan.Scope scope,long now)throws Exception{
  return latest(scope,now,20000);
 }
 /** latest com orcamento proprio (fallback civil nao segura o alerta). */
 Frame latest(InfraredPlan.Scope scope,long now,long budgetMs)throws Exception{
  long deadline=SystemClock.elapsedRealtime()+Math.max(1000,budgetMs);available(now,false,deadline);TreeSet<Long> candidates=new TreeSet<>(nasaTimes);candidates.addAll(realTimes);int tried=0;
  for(Iterator<Long> it=candidates.descendingIterator();it.hasNext()&&!closed&&tried<6&&SystemClock.elapsedRealtime()<deadline;tried++){
   long at=it.next();try{Frame f=frame(scope,at,now,deadline);if(f!=null){int index=f.times.indexOf(f.at);if(budgetMs>=8000&&index>0&&SystemClock.elapsedRealtime()<deadline){Frame previous=null;try{previous=frame(scope,f.times.get(index-1),now,Math.min(deadline,SystemClock.elapsedRealtime()+4500));if(previous!=null&&previous.source==f.source)f.motion=rawMotion(previous,f,scope,Math.min(deadline,SystemClock.elapsedRealtime()+4500));}catch(Exception ignored){}finally{if(previous!=null)previous.close();}}return f;}}catch(IOException error){if(closed||Thread.currentThread().isInterrupted()||SystemClock.elapsedRealtime()>=deadline)break;rejected.add(key(scope,at));}
  }return null;
 }
 /** Eco de um instante para o composto da sequencia (RainViewer
  *  past do RainViewer; nunca download pesado novo). */
 static final class Echo {
  final long at;final Source source;final String credit;
  final boolean partial;
  interface Renderer {Bitmap render(WeatherSatelliteClient geography,
   InfraredPlan.Scope scope,Bitmap base,List<StormLocation> pins,
   long deadline)throws Exception;}
  final Renderer renderer;
  Echo(long at,Source source,String credit,boolean partial,
       Renderer renderer){
   this.at=at;this.source=source;this.credit=credit;
   this.partial=partial;this.renderer=renderer;
  }
 }
 interface EchoSource {
  List<Long> echoTimes(long now,long deadline)throws Exception;
  Echo echo(long echoAt)throws Exception;
 }
 List<Frame> latestSequence(InfraredPlan.Scope scope,int maxFrames)
     throws Exception{
  return latestSequence(scope,maxFrames,System.currentTimeMillis(),
   20000,Collections.emptyList(),null,false,Collections.emptyList());
 }
 /**
  * Sequencia do mapa animado (item 3): ate 6 frames 512px em
  * ordem cronologica, composto GOES+eco+pins por timestamp (com
  * eco no evento, timestamp sem eco pareado cai -- nunca animar
  * so a base) e fase raios GLM no fim (evolucao 3x5 quando ha
  * windows5, senao janela unica de 15 min rotulada). Cada frame
  * carrega at + satelliteAt reais; o mais novo respeita o gate
  * de 35 min. Tardia/opcional por contrato: quem chama roda fora
  * da main depois da tarja; vazio = fica o frame unico de hoje.
  * Posse dos bitmaps e do chamador (close em cada frame).
  */
 List<Frame> latestSequence(InfraredPlan.Scope scope,int maxFrames,
     long now,long budgetMs,List<StormLocation> pins,
     EchoSource echoSource,boolean echoExpected,
     List<MapSequencePlan.LightningWindow> lightning)throws Exception{
  int cap=Math.max(0,Math.min(MapSequencePlan.MAX_FRAMES,maxFrames));
  if(cap<2||closed)return Collections.emptyList();
  long deadline=SystemClock.elapsedRealtime()+Math.max(1000,budgetMs);
  available(now,false,deadline);
  // Um provedor so na sequencia (misturar NASA/RealEarth pula o
  // visual); times ja e o provedor do frame mais novo, <=6 tempos.
  List<Long> satelliteTimes=new ArrayList<>(times);
  if(satelliteTimes.size()>cap)
   satelliteTimes=new ArrayList<>(satelliteTimes.subList(
    satelliteTimes.size()-cap,satelliteTimes.size()));
  List<Long> echoTimes=Collections.emptyList();
  if(echoSource!=null){
   try{echoTimes=echoSource.echoTimes(now,deadline);}
   catch(Exception unavailable){echoTimes=Collections.emptyList();}
  }
  // Eco disponivel na fonte tambem exige pareamento total: frame
  // composto e frame so-base misturados mentiriam o relogio.
  boolean requireEcho=echoExpected||!echoTimes.isEmpty();
  List<MapSequencePlan.Slot> slots=MapSequencePlan.pair(
   satelliteTimes,echoTimes,requireEcho);
  if(!MapSequencePlan.freshEnough(slots,now))
   return Collections.emptyList();
  // Fase raios: so janelas frescas com celula real no escopo.
  List<MapSequencePlan.LightningWindow> windows=new ArrayList<>();
  if(lightning!=null)for(MapSequencePlan.LightningWindow window:lightning){
   if(MapSequencePlan.lightningFresh(window,now)
     &&!MapSequencePlan.cellsInScope(window,scope.west,scope.south,
       scope.east,scope.north).isEmpty())windows.add(window);
  }
  boolean evolution=windows.size()>=3
   &&windows.get(0).evolutionSlice()
   &&windows.get(windows.size()-1).evolutionSlice();
  int lightningFrames=evolution?3:windows.isEmpty()?0:1;
  if(!evolution&&windows.size()>1)
   windows=new ArrayList<>(windows.subList(windows.size()-1,windows.size()));
  if(evolution&&windows.size()>3)
   windows=new ArrayList<>(windows.subList(windows.size()-3,windows.size()));
  int compositeBudget=Math.min(cap-lightningFrames,
   MapSequencePlan.compositeBudget(lightningFrames));
  if(compositeBudget<1){lightningFrames=0;windows.clear();
   compositeBudget=cap;}
  slots=MapSequencePlan.thin(slots,compositeBudget);
  if(slots.size()+lightningFrames<2)return Collections.emptyList();
  List<Frame> out=new ArrayList<>();
  Bitmap newestBase=null;Frame newestBaseFrame=null;
  try{
   for(MapSequencePlan.Slot slot:slots){
    if(closed||SystemClock.elapsedRealtime()>=deadline)break;
    Frame base=frame(scope,slot.satelliteAt,now,deadline,
     MapSequencePlan.WIDTH);
    if(base==null)continue;
    // Eco da sequencia nunca sem base satelite+relevo: slot
    // com infravermelho puro (Esri falhou) cai, nao vira
    // composto cinza (foto PR 2027-01-01 15:29).
    if(slot.composite()&&!base.imageryBase){base.close();continue;}
    if(slot.composite()){
     Echo echo=null;
     try{echo=echoSource==null?null:echoSource.echo(slot.echoAt);}
     catch(Exception unavailable){echo=null;}
     Bitmap image=null;
     if(echo!=null)try{image=echo.renderer.render(this,scope,
       base.image,pins,deadline);}catch(Exception unavailable){
       image=null;}
     if(image==null){base.close();continue;}
     out.add(Frame.composite(image,echo.at,scope,echo.source,
      Frame.compositeCredit(base,echo.credit),echo.partial,base));
     if(newestBase!=null)newestBase.recycle();
     newestBase=base.image.copy(Bitmap.Config.ARGB_8888,false);
     newestBaseFrame=base;
     base.close();
    }else{
     base.satelliteBase=true;base.satelliteAt=base.at;
     base.withPins(pins);
     out.add(base);
     if(newestBase!=null)newestBase.recycle();
     newestBase=base.image.copy(Bitmap.Config.ARGB_8888,false);
     newestBaseFrame=base;
    }
   }
   // Fase raios sobre copia da base mais nova (sem novo decode):
   // celulas por janela, rotulo com a janela real no credito.
   if(lightningFrames>0&&newestBase!=null&&!out.isEmpty()){
    for(MapSequencePlan.LightningWindow window:windows){
     if(out.size()>=cap
       ||SystemClock.elapsedRealtime()>=deadline)break;
     Bitmap image=newestBase.copy(Bitmap.Config.ARGB_8888,true);
     if(image==null)continue;
     RadarMapRender.drawLightningCells(image,scope,
      MapSequencePlan.cellsInScope(window,scope.west,scope.south,
       scope.east,scope.north));
     RadarMapRender.drawPinsOn(image,scope,pins);
     out.add(Frame.lightning(image,window.end,scope,
      newestBaseFrame,window.label()));
    }
   }
  }catch(Exception|OutOfMemoryError failure){
   for(Frame frame:out)frame.close();
   throw failure;
  }finally{
   if(newestBase!=null&&!newestBase.isRecycled())newestBase.recycle();
  }
  if(out.size()<2){
   for(Frame frame:out)frame.close();
   return Collections.emptyList();
  }
  return out;
 }
 private SatelliteMotion.Result rawMotion(Frame older,Frame newer,InfraredPlan.Scope scope,long deadline)throws Exception{
  if(older.source!=newer.source)return null;
  // Use the cached original NASA tiles, before borders, labels or background.
  // RealEarth can embed a fixed watermark and provider cartography; don't estimate from that product.
  if(newer.source!=Source.NASA)return null;
  byte[] a,b;synchronized(cache){a=cache.get(key(scope,older.at));b=cache.get(key(scope,newer.at));}
  if(a==null||b==null||SystemClock.elapsedRealtime()>deadline)return null;
  Bitmap first=null,second=null;
  try{first=BitmapFactory.decodeByteArray(a,0,a.length);second=BitmapFactory.decodeByteArray(b,0,b.length);
   return SatelliteMotion.analyze(first,second,older.at,newer.at,scope);
  }finally{if(first!=null)first.recycle();if(second!=null)second.recycle();}
 }
 private Source source(long at){return realTimes.contains(at)?Source.REALEARTH:Source.NASA;}
 private String key(InfraredPlan.Scope scope,long at){return source(at)+":"+scope.name+"@"+at;}
 Frame frame(InfraredPlan.Scope scope,long at,long now)throws Exception{return frame(scope,at,now,SystemClock.elapsedRealtime()+15000);}
 Frame previousForBroadcast(Frame latest,long now)throws Exception{int i=latest.times.indexOf(latest.at);if(i<1)return null;long at=latest.times.get(i-1);Frame prior=frame(latest.scope,at,now,SystemClock.elapsedRealtime()+3000);if(prior!=null&&prior.source!=latest.source){prior.close();return null;}return prior;}
 private Frame frame(InfraredPlan.Scope scope,long at,long now,long deadline)throws Exception{
  return frame(scope,at,now,deadline,InfraredPlan.WIDTH);
 }
 /** Frame com largura alvo: sequencia decodifica reduzido (512px,
  *  inSampleSize) e desenha na geometria 1024 escalada -- contorno,
  *  cidades e pins caem no mesmo lugar, memoria 1/4 por frame. */
 private Frame frame(InfraredPlan.Scope scope,long at,long now,long deadline,int targetWidth)throws Exception{
  if(closed||!(nasaTimes.contains(at)||realTimes.contains(at))||now-at>InfraredPlan.MAX_AGE||at>now)return null;Source provider=source(at);String key=key(scope,at);if(rejected.contains(key))return null;byte[] bytes;synchronized(cache){bytes=cache.get(key);}boolean fresh=bytes==null;Bitmap decoded=null,output=null;
  try{if(fresh)bytes=reader.read(provider==Source.REALEARTH?RealEarthPlan.image(scope,at):InfraredPlan.image(scope,at),1800000,deadline);if(closed)return null;BitmapFactory.Options bounds=new BitmapFactory.Options();bounds.inJustDecodeBounds=true;BitmapFactory.decodeByteArray(bytes,0,bytes.length,bounds);if(bounds.outWidth!=InfraredPlan.WIDTH||bounds.outHeight!=scope.height)return null;BitmapFactory.Options decode=new BitmapFactory.Options();decode.inSampleSize=Math.max(1,InfraredPlan.WIDTH/Math.max(1,targetWidth));decoded=BitmapFactory.decodeByteArray(bytes,0,bytes.length,decode);if(decoded==null)return null;
   Path outline=outline(scope);int outWidth=Math.min(InfraredPlan.WIDTH,Math.max(1,targetWidth)),outHeight=Math.max(1,(int)Math.round((double)scope.height*outWidth/InfraredPlan.WIDTH));output=Bitmap.createBitmap(outWidth,outHeight,Bitmap.Config.ARGB_8888);Canvas canvas=new Canvas(output);canvas.scale((float)outWidth/InfraredPlan.WIDTH,(float)outWidth/InfraredPlan.WIDTH);Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG|Paint.FILTER_BITMAP_FLAG);canvas.save();canvas.clipPath(outline);canvas.drawColor(Color.WHITE);canvas.restore();int[] pixels=new int[output.getWidth()*output.getHeight()];output.getPixels(pixels,0,output.getWidth(),0,0,output.getWidth(),output.getHeight());int expected=0;for(int i=0;i<pixels.length;i+=97)if(Color.alpha(pixels[i])>0)expected++;
   canvas.drawColor(Color.TRANSPARENT,PorterDuff.Mode.CLEAR);canvas.save();canvas.clipPath(outline);canvas.drawBitmap(decoded,null,new RectF(0,0,InfraredPlan.WIDTH,scope.height),paint);canvas.restore();output.getPixels(pixels,0,output.getWidth(),0,0,output.getWidth(),output.getHeight());int covered=0;for(int i=0;i<pixels.length;i+=97)if(Color.alpha(pixels[i])>0)covered++;if(expected<20||covered<expected*.98){rejected.add(key);output.recycle();output=null;return null;}
   // Mapa real novo em tudo (QGIS aprovado, 2027-01-01):
   // satelite Esri + relevo sombreado a 32% por baixo e o
   // infravermelho GOES RECORTADO por cima. O PNG IR e 100%
   // opaco e cinza acima de -20 C (provado na imagem real);
   // com alfa fixo ele lavava a base e o mapa da chuva
   // ficava cinza. O recorte (SatelliteMapBase) mantem so
   // topo frio colorido/branco; sem base, IR puro honesto.
   Bitmap imagery=imagery(scope,deadline,SatelliteMapBase.IMAGERY);
   Bitmap relief=imagery==null?null:imagery(scope,deadline,SatelliteMapBase.RELIEF);
   boolean blended=imagery!=null;boolean reliefOk=relief!=null;
   canvas.drawColor(Color.TRANSPARENT,PorterDuff.Mode.CLEAR);
   RectF box=new RectF(0,0,InfraredPlan.WIDTH,scope.height);
   if(imagery!=null)SatelliteMapBase.drawBase(canvas,imagery,relief,box,paint);
   canvas.save();canvas.clipPath(outline);
   if(imagery!=null){
    Bitmap keyed=SatelliteMapBase.keyedInfrared(decoded);
    if(keyed!=null){canvas.drawBitmap(keyed,null,box,paint);keyed.recycle();}
   }else canvas.drawBitmap(decoded,null,box,paint);
   canvas.restore();
   if(imagery!=null)imagery.recycle();
   if(relief!=null)relief.recycle();
   canvas.drawColor(0xff0a2438,PorterDuff.Mode.DST_OVER);paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(1.1f*InfraredPlan.WIDTH/512f);paint.setColor(0xaae7f5ff);canvas.drawPath(outline,paint);if(scope==WeatherSatelliteSequence.RADAR_REGION)WeatherBroadcastCartography.states(context,canvas,scope);paint.setStyle(Paint.Style.FILL);paint.setTypeface(Typeface.DEFAULT_BOLD);paint.setTextSize((scope==InfraredPlan.SOUTHEAST?18:15)*InfraredPlan.WIDTH/512f);paint.setShadowLayer(3,0,1,Color.BLACK);city(canvas,paint,scope,-46.63,-23.55,"São Paulo");if(scope!=InfraredPlan.BRAZIL){city(canvas,paint,scope,-43.20,-22.90,"Rio de Janeiro");city(canvas,paint,scope,-43.94,-19.92,"Belo Horizonte");}
   if(fresh){synchronized(cache){if(!closed){cache.put(key,bytes);cacheBytes+=bytes.length;while(cache.size()>6||cacheBytes>4194304){String oldest=cache.keySet().iterator().next();cacheBytes-=cache.remove(oldest).length;}}}}
   String legendUrl=provider==Source.REALEARTH?RealEarthPlan.LEGEND:InfraredPlan.LEGEND;
   if(targetWidth>=InfraredPlan.WIDTH&&!legends.containsKey(provider)&&!closed)try{byte[] fetched=reader.read(legendUrl,150000,deadline);if(!closed)legends.put(provider,fetched);}catch(Exception ignored){}
   Bitmap scale=null;byte[] scaleBytes=targetWidth>=InfraredPlan.WIDTH?legends.get(provider):null;if(scaleBytes!=null){BitmapFactory.Options b=new BitmapFactory.Options();b.inJustDecodeBounds=true;BitmapFactory.decodeByteArray(scaleBytes,0,scaleBytes.length,b);boolean valid=provider==Source.REALEARTH?b.outWidth==320&&b.outHeight>0&&b.outHeight<=200:b.outWidth==420&&b.outHeight==95;if(valid)scale=BitmapFactory.decodeByteArray(scaleBytes,0,scaleBytes.length);}
   if(closed){if(scale!=null)scale.recycle();output.recycle();output=null;return null;}List<Long> usable=new ArrayList<>();for(long time:provider==Source.REALEARTH?realTimes:nasaTimes)if(!rejected.contains(key(scope,time)))usable.add(time);Frame result=new Frame(output,scale,at,scope,usable,provider);result.imageryBase=blended;result.reliefBase=reliefOk;output=null;return result;
  }finally{if(decoded!=null)decoded.recycle();if(output!=null&&!output.isRecycled())output.recycle();}
 }
 /** GOES fresco se couber; senao base satelite+relevo
  *  Esri. Eco nunca nasce sobre fundo escuro/cinza so
  *  porque o infravermelho falhou, venceu ou nao coube
  *  no orcamento (foto Cerro Negro SC 2027-01-01). */
 Frame latestOrImageryBase(InfraredPlan.Scope scope,long now,
     long budgetMs){
  return latestOrImageryBase(scope,now,budgetMs,0);
 }
 /** Base primeiro, GOES depois (foto Defesa Civil PR
  *  2027-01-01 15:29): a ordem antiga gastava 4,5 s no GOES
  *  e deixava so ~3,5 s para a base Esri de um escopo civil
  *  unico (sem cache), que nao coube/falhou; o eco nasceu
  *  sobre fundo azul escuro e foi aceito. A base e atemporal
  *  e cacheada: busca-la primeiro aquece o cache que o frame
  *  GOES reusa, e ela fica de reserva se o GOES vencer
  *  (maxSatelliteAgeMs, 0 = sem teto extra), falhar ou vier
  *  sem a camada satelite+relevo. null so sem base e sem
  *  GOES; quem chama nao compoe eco sem base. */
 Frame latestOrImageryBase(InfraredPlan.Scope scope,long now,
     long budgetMs,long maxSatelliteAgeMs){
  long start=SystemClock.elapsedRealtime();
  long deadline=start+Math.max(1000,budgetMs);
  long baseDeadline=Math.min(deadline,
   start+Math.min(4000,Math.max(1500,budgetMs-3000)));
  Frame base=imageryBase(scope,baseDeadline);
  Frame satellite=null;
  long remaining=deadline-SystemClock.elapsedRealtime();
  if(remaining>=1000){
   try{satellite=latest(scope,now,remaining);}
   catch(Exception|OutOfMemoryError unavailable){satellite=null;}
  }
  if(satellite!=null&&(maxSatelliteAgeMs>0
      &&System.currentTimeMillis()-satellite.at>maxSatelliteAgeMs
      ||base!=null&&!satellite.imageryBase)){
   satellite.close();satellite=null;
  }
  if(satellite!=null){
   if(base!=null)base.close();
   return satellite;
  }
  return base;
 }
 /** Base do mapa novo sem depender do GOES: satelite Esri
  *  + relevo sombreado do escopo, contorno e cidades, para
  *  o eco RainViewer compor por cima quando o infravermelho
  *  nao coube no orcamento, falhou ou passou do teto de
  *  frescor civil. null so sem rede para a propria base;
  *  credito nomeia Esri, nunca finge GOES. */
 Frame imageryBase(InfraredPlan.Scope scope,long deadline){
  if(closed)return null;
  Bitmap imagery=imagery(scope,deadline,SatelliteMapBase.IMAGERY);
  if(imagery==null)return null;
  Bitmap relief=imagery(scope,deadline,SatelliteMapBase.RELIEF);
  Bitmap output=Bitmap.createBitmap(InfraredPlan.WIDTH,scope.height,
   Bitmap.Config.ARGB_8888);
  try{
   Canvas canvas=new Canvas(output);
   Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG
    |Paint.FILTER_BITMAP_FLAG);
   RectF box=new RectF(0,0,InfraredPlan.WIDTH,scope.height);
   SatelliteMapBase.drawBase(canvas,imagery,relief,box,paint);
   canvas.drawColor(0xff0a2438,PorterDuff.Mode.DST_OVER);
   Path outline=outline(scope);
   paint.setStyle(Paint.Style.STROKE);
   paint.setStrokeWidth(1.1f*InfraredPlan.WIDTH/512f);
   paint.setColor(0xaae7f5ff);canvas.drawPath(outline,paint);
   if(scope==WeatherSatelliteSequence.RADAR_REGION)
    WeatherBroadcastCartography.states(context,canvas,scope);
   paint.setStyle(Paint.Style.FILL);
   paint.setTypeface(Typeface.DEFAULT_BOLD);
   paint.setTextSize((scope==InfraredPlan.SOUTHEAST?18:15)
    *InfraredPlan.WIDTH/512f);
   paint.setShadowLayer(3,0,1,Color.BLACK);
   city(canvas,paint,scope,-46.63,-23.55,"São Paulo");
   if(scope!=InfraredPlan.BRAZIL){
    city(canvas,paint,scope,-43.20,-22.90,"Rio de Janeiro");
    city(canvas,paint,scope,-43.94,-19.92,"Belo Horizonte");
   }
   long now=System.currentTimeMillis();
   Frame result=new Frame(output,null,now,scope,
    Collections.singletonList(now),Source.NASA);
   result.imageryBase=true;result.reliefBase=relief!=null;result.imageryOnly=true;
   result.satelliteBase=true;result.satelliteAt=now;
   output=null;return result;
  }catch(Exception|OutOfMemoryError unavailable){
   return null;
  }finally{
   imagery.recycle();if(relief!=null)relief.recycle();
   if(output!=null&&!output.isRecycled())output.recycle();
  }
 }
 /** Camada Esri do escopo (satelite ou relevo), cacheada;
  *  null = sem base, o IR segue puro e rotulado como tal. */
 private Bitmap imagery(InfraredPlan.Scope scope,long deadline,String layer){
  String key=layer+"@"+scope.name+"@"+scope.west+","+scope.south+","+scope.east+","+scope.north;
  // Cache compartilhado so na rede real: leitor de teste
  // nao pode herdar base de outro caso.
  boolean shared=reader instanceof Network;
  byte[] bytes=null;
  if(shared)synchronized(imageryCache){bytes=imageryCache.get(key);}
  try{
   if(bytes==null){
    if(SystemClock.elapsedRealtime()>=deadline)return null;
    double r=6378137;
    String url="https://server.arcgisonline.com/ArcGIS/rest/services/"+layer+"/MapServer/export?bbox="
     +String.format(Locale.US,"%.2f,%.2f,%.2f,%.2f",r*Math.toRadians(scope.west),
      r*InfraredPlan.merc(scope.south),r*Math.toRadians(scope.east),r*InfraredPlan.merc(scope.north))
     +"&bboxSR=3857&imageSR=3857&size="+InfraredPlan.WIDTH+","+scope.height
     +"&format=png&transparent=false&f=image";
    bytes=reader.read(url,2500000,deadline);
    if(shared)synchronized(imageryCache){if(imageryCache.size()>8)imageryCache.clear();imageryCache.put(key,bytes);}
   }
   BitmapFactory.Options b=new BitmapFactory.Options();b.inJustDecodeBounds=true;
   BitmapFactory.decodeByteArray(bytes,0,bytes.length,b);
   if(b.outWidth!=InfraredPlan.WIDTH||b.outHeight!=scope.height)return null;
   return BitmapFactory.decodeByteArray(bytes,0,bytes.length);
  }catch(Exception unavailable){return null;}
 }
 void city(Canvas canvas,Paint p,InfraredPlan.Scope scope,double lon,double lat,String name){float x=scope.x(lon),y=scope.y(lat);float scale=InfraredPlan.WIDTH/512f;if(x<8*scale||y<8*scale||x>InfraredPlan.WIDTH-8*scale||y>scope.height-8*scale)return;p.setColor(Color.WHITE);canvas.drawCircle(x,y,3*scale,p);float text=Math.min(InfraredPlan.WIDTH-p.measureText(name)-5*scale,x+7*scale);canvas.drawText(name,Math.max(5*scale,text),y-7*scale,p);}
 Context contextForMap(){return context;}
 Path outline(InfraredPlan.Scope scope)throws Exception{byte[] data;try(InputStream in=context.getAssets().open("data/brazil-satellite-border.json")){ByteArrayOutputStream out=new ByteArrayOutputStream();byte[] b=new byte[4096];int n;while((n=in.read(b))!=-1){if(out.size()+n>100000)throw new IOException("Contorno inválido");out.write(b,0,n);}data=out.toByteArray();}JSONObject root=new JSONObject(new String(data,StandardCharsets.UTF_8));if(!root.optString("type").equals("MultiPolygon"))throw new IOException("Contorno ausente");JSONArray polys=root.getJSONArray("coordinates");Path path=new Path();path.setFillType(Path.FillType.EVEN_ODD);int count=0;for(int p=0;p<polys.length();p++){JSONArray rings=polys.getJSONArray(p);for(int r=0;r<rings.length();r++){JSONArray ring=rings.getJSONArray(r);for(int i=0;i<ring.length();i++){JSONArray point=ring.getJSONArray(i);double lon=point.getDouble(0),lat=point.getDouble(1);if(!Double.isFinite(lon)||!Double.isFinite(lat)||Math.abs(lon)>180||Math.abs(lat)>85||++count>15000)throw new IOException("Contorno inválido");float x=scope.x(lon),y=scope.y(lat);if(i==0)path.moveTo(x,y);else path.lineTo(x,y);}path.close();}}if(count<4)throw new IOException("Contorno vazio");return path;}
 int cacheBytes(){synchronized(cache){return cacheBytes;}}
 public void close(){closed=true;reader.close();synchronized(cache){cache.clear();cacheBytes=0;}legends.clear();}
 private static final class Network implements Reader {private volatile boolean closed;private volatile HttpURLConnection active;public byte[] read(String address,int limit,long deadline)throws Exception{if(closed||Thread.currentThread().isInterrupted())throw new IOException("Cancelado");URL url=new URL(address);if(!url.getProtocol().equals("https")||!(url.getHost().equals("gibs.earthdata.nasa.gov")||url.getHost().equals("realearth.ssec.wisc.edu")||url.getHost().equals("server.arcgisonline.com")))throw new IOException("Fonte inválida");long remaining=deadline-SystemClock.elapsedRealtime();if(remaining<=0)throw new IOException("Tempo esgotado");HttpURLConnection c=(HttpURLConnection)url.openConnection();active=c;c.setInstanceFollowRedirects(false);c.setConnectTimeout((int)Math.min(4000,remaining));c.setReadTimeout((int)Math.min(8000,remaining));c.setUseCaches(false);c.setRequestProperty("User-Agent","MonitorGlobalTV/"+BuildConfig.VERSION_NAME);try{if(closed||c.getResponseCode()!=200||c.getContentLengthLong()>limit)throw new IOException("Fonte indisponível");ByteArrayOutputStream out=new ByteArrayOutputStream();try(InputStream in=c.getInputStream()){byte[] buffer=new byte[8192];int n;while((n=in.read(buffer))!=-1){if(closed||Thread.currentThread().isInterrupted()||SystemClock.elapsedRealtime()>deadline||out.size()+n>limit)throw new IOException("Limite da fonte");out.write(buffer,0,n);}}return out.toByteArray();}finally{if(active==c)active=null;c.disconnect();}}public void close(){closed=true;HttpURLConnection c=active;if(c!=null)c.disconnect();}}
}
