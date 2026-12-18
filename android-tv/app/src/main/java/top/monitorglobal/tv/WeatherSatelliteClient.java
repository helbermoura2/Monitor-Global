package top.monitorglobal.tv;
import android.content.Context;import android.graphics.*;import android.os.SystemClock;import java.net.*;import java.io.*;import java.nio.charset.StandardCharsets;import java.util.*;import org.json.*;
/** Bounded native snapshots. No WebView, background polling or retained decoded history. */
final class WeatherSatelliteClient implements AutoCloseable {
 interface Reader {byte[] read(String url,int limit,long deadline)throws Exception;default void close(){}}
 enum Source {NASA,REALEARTH,RADAR,RAINVIEWER,STORM}
 static final class Frame implements AutoCloseable {
  final Bitmap image,legend;final long at;final InfraredPlan.Scope scope;final List<Long> times;final Source source;final String radarCredit;final boolean partialRadarCoverage;SatelliteMotion.Result motion;StormTrack storm;String stormPlace="";Frame alternate,previousObserved;
  /** Composto: base satelite sob o eco; satelliteAt = horario da base (at = radar). */
  boolean satelliteBase;long satelliteAt;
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
   String provider=satellite.source==Source.REALEARTH
    ?"GOES-East · SSEC RealEarth / NOAA":"GOES-East · NASA GIBS / NOAA";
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
  static Frame radar(Bitmap image,RadarMapClient.Frame radar,InfraredPlan.Scope scope){
   return radar(image,radar,scope,null);
  }
  static Frame radar(Bitmap image,RadarMapClient.Frame radar,InfraredPlan.Scope scope,Frame satellite){
   return new Frame(image,null,radar.at,scope,Collections.singletonList(radar.at),Source.RADAR,
    compositeCredit(satellite,radar.credit())).markSatellite(satellite);
  }
  static Frame cappi(Bitmap image,long at,InfraredPlan.Scope scope,String owner,String radar,boolean partialCoverage){
   return cappi(image,at,scope,owner,radar,partialCoverage,null);
  }
  static Frame cappi(Bitmap image,long at,InfraredPlan.Scope scope,String owner,String radar,boolean partialCoverage,Frame satellite){
   return new Frame(image,null,at,scope,Collections.singletonList(at),Source.RADAR,
    compositeCredit(satellite,"INPE / "+owner.toUpperCase(Locale.ROOT)+" · "+radar+" · CAPPI 3 km"),partialCoverage).markSatellite(satellite);
  }
  static Frame rainViewer(Bitmap image,long at,InfraredPlan.Scope scope){
   return rainViewer(image,at,scope,null);
  }
  static Frame rainViewer(Bitmap image,long at,InfraredPlan.Scope scope,Frame satellite){
   return new Frame(image,null,at,scope,Collections.singletonList(at),Source.RAINVIEWER,
    compositeCredit(satellite,"RainViewer · rainviewer.com · cobertura parcial possível")).markSatellite(satellite);
  }
  static Frame storm(Bitmap image,StormTrack t,InfraredPlan.Scope scope,String owner,String radar,String state){
   return storm(image,t,scope,owner,radar,state,null);
  }
  static Frame storm(Bitmap image,StormTrack t,InfraredPlan.Scope scope,String owner,String radar,String state,Frame satellite){
   Frame f=new Frame(image,null,t.at,scope,Arrays.asList(t.previousAt,t.at),Source.STORM,
    compositeCredit(satellite,"INPE / "+owner.toUpperCase(Locale.ROOT)+" · "+radar+" · CAPPI 3 km")).markSatellite(satellite);
   f.storm=t;f.stormPlace=state;return f;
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
  boolean isStorm(){return storm!=null;}
  boolean hasHailSignal(){return source==Source.STORM&&storm!=null&&storm.hailPossible();}
  boolean isRadar(){return source==Source.RADAR||source==Source.RAINVIEWER||isStorm();}
  boolean isRainViewer(){return source==Source.RAINVIEWER;}
  String radarSource(){return isRainViewer()?"RAINVIEWER":isStorm()?"INPE / CAPPI":"INPE / DECEA";}
  String radarUnits(){return isRainViewer()?"Refletividade · escala RainViewer · cobertura variável":"Refletividade dBZ, não mm/h";}
  boolean validAt(long now){if(satelliteBase&&(satelliteAt<=0||satelliteAt>now||now-satelliteAt>InfraredPlan.MAX_AGE))return false;if(isStorm())return storm.fresh(now);return at>0&&at<=now&&now-at<=(isRadar()?60*60000L:InfraredPlan.MAX_AGE);}
  String credit(){if(isRadar())return radarCredit;return source==Source.REALEARTH?"GOES-East · SSEC RealEarth / NOAA":"GOES-East · NASA GIBS / NOAA";}
  String legendDescription(){return source==Source.REALEARTH?"Legenda original infravermelha SSEC RealEarth":"Legenda original de temperatura infravermelha NASA";}
  public void close(){if(alternate!=null){alternate.close();alternate=null;}if(previousObserved!=null){previousObserved.close();previousObserved=null;}if(!image.isRecycled())image.recycle();if(legend!=null&&!legend.isRecycled())legend.recycle();}
 }
 private final Context context;private final Reader reader;private volatile boolean closed;private final LinkedHashMap<String,byte[]> cache=new LinkedHashMap<>();private int cacheBytes;private final Map<Source,byte[]> legends=new EnumMap<>(Source.class);private List<Long> times=new ArrayList<>(),nasaTimes=new ArrayList<>(),realTimes=new ArrayList<>();private long queried;private final Set<String> rejected=new HashSet<>();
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
   long at=it.next();try{Frame f=frame(scope,at,now,deadline);if(f!=null){int index=f.times.indexOf(f.at);if(index>0&&SystemClock.elapsedRealtime()<deadline){Frame previous=null;try{previous=frame(scope,f.times.get(index-1),now,Math.min(deadline,SystemClock.elapsedRealtime()+4500));if(previous!=null&&previous.source==f.source)f.motion=rawMotion(previous,f,scope,Math.min(deadline,SystemClock.elapsedRealtime()+4500));}catch(Exception ignored){}finally{if(previous!=null)previous.close();}}return f;}}catch(IOException error){if(closed||Thread.currentThread().isInterrupted()||SystemClock.elapsedRealtime()>=deadline)break;rejected.add(key(scope,at));}
  }return null;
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
  if(closed||!(nasaTimes.contains(at)||realTimes.contains(at))||now-at>InfraredPlan.MAX_AGE||at>now)return null;Source provider=source(at);String key=key(scope,at);if(rejected.contains(key))return null;byte[] bytes;synchronized(cache){bytes=cache.get(key);}boolean fresh=bytes==null;Bitmap decoded=null,output=null;
  try{if(fresh)bytes=reader.read(provider==Source.REALEARTH?RealEarthPlan.image(scope,at):InfraredPlan.image(scope,at),1800000,deadline);if(closed)return null;BitmapFactory.Options bounds=new BitmapFactory.Options();bounds.inJustDecodeBounds=true;BitmapFactory.decodeByteArray(bytes,0,bytes.length,bounds);if(bounds.outWidth!=InfraredPlan.WIDTH||bounds.outHeight!=scope.height)return null;decoded=BitmapFactory.decodeByteArray(bytes,0,bytes.length);if(decoded==null)return null;
   Path outline=outline(scope);output=Bitmap.createBitmap(InfraredPlan.WIDTH,scope.height,Bitmap.Config.ARGB_8888);Canvas canvas=new Canvas(output);Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG|Paint.FILTER_BITMAP_FLAG);canvas.save();canvas.clipPath(outline);canvas.drawColor(Color.WHITE);canvas.restore();int[] pixels=new int[output.getWidth()*output.getHeight()];output.getPixels(pixels,0,output.getWidth(),0,0,output.getWidth(),output.getHeight());int expected=0;for(int i=0;i<pixels.length;i+=97)if(Color.alpha(pixels[i])>0)expected++;
   canvas.drawColor(Color.TRANSPARENT,PorterDuff.Mode.CLEAR);canvas.save();canvas.clipPath(outline);canvas.drawBitmap(decoded,0,0,paint);canvas.restore();output.getPixels(pixels,0,output.getWidth(),0,0,output.getWidth(),output.getHeight());int covered=0;for(int i=0;i<pixels.length;i+=97)if(Color.alpha(pixels[i])>0)covered++;if(expected<20||covered<expected*.98){rejected.add(key);output.recycle();output=null;return null;}
   // Keep the entire RealEarth product, including its attribution watermark, after coverage validation.
   if(provider==Source.REALEARTH){canvas.drawColor(Color.TRANSPARENT,PorterDuff.Mode.CLEAR);canvas.drawBitmap(decoded,0,0,paint);}
   canvas.drawColor(0xff0a2438,PorterDuff.Mode.DST_OVER);paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(1.1f*InfraredPlan.WIDTH/512f);paint.setColor(0xaae7f5ff);canvas.drawPath(outline,paint);if(scope==WeatherSatelliteSequence.RADAR_REGION)WeatherBroadcastCartography.states(context,canvas,scope);paint.setStyle(Paint.Style.FILL);paint.setTypeface(Typeface.DEFAULT_BOLD);paint.setTextSize((scope==InfraredPlan.SOUTHEAST?18:15)*InfraredPlan.WIDTH/512f);paint.setShadowLayer(3,0,1,Color.BLACK);city(canvas,paint,scope,-46.63,-23.55,"São Paulo");if(scope!=InfraredPlan.BRAZIL){city(canvas,paint,scope,-43.20,-22.90,"Rio de Janeiro");city(canvas,paint,scope,-43.94,-19.92,"Belo Horizonte");}
   if(fresh){synchronized(cache){if(!closed){cache.put(key,bytes);cacheBytes+=bytes.length;while(cache.size()>6||cacheBytes>4194304){String oldest=cache.keySet().iterator().next();cacheBytes-=cache.remove(oldest).length;}}}}
   String legendUrl=provider==Source.REALEARTH?RealEarthPlan.LEGEND:InfraredPlan.LEGEND;
   if(!legends.containsKey(provider)&&!closed)try{byte[] fetched=reader.read(legendUrl,150000,deadline);if(!closed)legends.put(provider,fetched);}catch(Exception ignored){}
   Bitmap scale=null;byte[] scaleBytes=legends.get(provider);if(scaleBytes!=null){BitmapFactory.Options b=new BitmapFactory.Options();b.inJustDecodeBounds=true;BitmapFactory.decodeByteArray(scaleBytes,0,scaleBytes.length,b);boolean valid=provider==Source.REALEARTH?b.outWidth==320&&b.outHeight>0&&b.outHeight<=200:b.outWidth==420&&b.outHeight==95;if(valid)scale=BitmapFactory.decodeByteArray(scaleBytes,0,scaleBytes.length);}
   if(closed){if(scale!=null)scale.recycle();output.recycle();output=null;return null;}List<Long> usable=new ArrayList<>();for(long time:provider==Source.REALEARTH?realTimes:nasaTimes)if(!rejected.contains(key(scope,time)))usable.add(time);Frame result=new Frame(output,scale,at,scope,usable,provider);output=null;return result;
  }finally{if(decoded!=null)decoded.recycle();if(output!=null&&!output.isRecycled())output.recycle();}
 }
 void city(Canvas canvas,Paint p,InfraredPlan.Scope scope,double lon,double lat,String name){float x=scope.x(lon),y=scope.y(lat);float scale=InfraredPlan.WIDTH/512f;if(x<8*scale||y<8*scale||x>InfraredPlan.WIDTH-8*scale||y>scope.height-8*scale)return;p.setColor(Color.WHITE);canvas.drawCircle(x,y,3*scale,p);float text=Math.min(InfraredPlan.WIDTH-p.measureText(name)-5*scale,x+7*scale);canvas.drawText(name,Math.max(5*scale,text),y-7*scale,p);}
 Context contextForMap(){return context;}
 Path outline(InfraredPlan.Scope scope)throws Exception{byte[] data;try(InputStream in=context.getAssets().open("data/brazil-satellite-border.json")){ByteArrayOutputStream out=new ByteArrayOutputStream();byte[] b=new byte[4096];int n;while((n=in.read(b))!=-1){if(out.size()+n>100000)throw new IOException("Contorno inválido");out.write(b,0,n);}data=out.toByteArray();}JSONObject root=new JSONObject(new String(data,StandardCharsets.UTF_8));if(!root.optString("type").equals("MultiPolygon"))throw new IOException("Contorno ausente");JSONArray polys=root.getJSONArray("coordinates");Path path=new Path();path.setFillType(Path.FillType.EVEN_ODD);int count=0;for(int p=0;p<polys.length();p++){JSONArray rings=polys.getJSONArray(p);for(int r=0;r<rings.length();r++){JSONArray ring=rings.getJSONArray(r);for(int i=0;i<ring.length();i++){JSONArray point=ring.getJSONArray(i);double lon=point.getDouble(0),lat=point.getDouble(1);if(!Double.isFinite(lon)||!Double.isFinite(lat)||Math.abs(lon)>180||Math.abs(lat)>85||++count>15000)throw new IOException("Contorno inválido");float x=scope.x(lon),y=scope.y(lat);if(i==0)path.moveTo(x,y);else path.lineTo(x,y);}path.close();}}if(count<4)throw new IOException("Contorno vazio");return path;}
 int cacheBytes(){synchronized(cache){return cacheBytes;}}
 public void close(){closed=true;reader.close();synchronized(cache){cache.clear();cacheBytes=0;}legends.clear();}
 private static final class Network implements Reader {private volatile boolean closed;private volatile HttpURLConnection active;public byte[] read(String address,int limit,long deadline)throws Exception{if(closed||Thread.currentThread().isInterrupted())throw new IOException("Cancelado");URL url=new URL(address);if(!url.getProtocol().equals("https")||!(url.getHost().equals("gibs.earthdata.nasa.gov")||url.getHost().equals("realearth.ssec.wisc.edu")))throw new IOException("Fonte inválida");long remaining=deadline-SystemClock.elapsedRealtime();if(remaining<=0)throw new IOException("Tempo esgotado");HttpURLConnection c=(HttpURLConnection)url.openConnection();active=c;c.setInstanceFollowRedirects(false);c.setConnectTimeout((int)Math.min(4000,remaining));c.setReadTimeout((int)Math.min(8000,remaining));c.setUseCaches(false);c.setRequestProperty("User-Agent","MonitorGlobalTV/"+BuildConfig.VERSION_NAME);try{if(closed||c.getResponseCode()!=200||c.getContentLengthLong()>limit)throw new IOException("Fonte indisponível");ByteArrayOutputStream out=new ByteArrayOutputStream();try(InputStream in=c.getInputStream()){byte[] buffer=new byte[8192];int n;while((n=in.read(buffer))!=-1){if(closed||Thread.currentThread().isInterrupted()||SystemClock.elapsedRealtime()>deadline||out.size()+n>limit)throw new IOException("Limite da fonte");out.write(buffer,0,n);}}return out.toByteArray();}finally{if(active==c)active=null;c.disconnect();}}public void close(){closed=true;HttpURLConnection c=active;if(c!=null)c.disconnect();}}
}
