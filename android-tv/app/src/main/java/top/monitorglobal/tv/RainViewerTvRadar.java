package top.monitorglobal.tv;

import android.content.Context;
import android.graphics.*;
import android.os.SystemClock;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.json.*;

/** Personal-use observed radar fallback. No synthetic rain, predictions or unstamped images. */
final class RainViewerTvRadar implements AutoCloseable {
 static final String META="https://api.rainviewer.com/public/weather-maps.json",HOST="https://tilecache.rainviewer.com";
 static final long MAX_AGE=60*60000L,CACHE_TTL=10*60000L;
 static final int Z=5,SIZE=256,WORLD=SIZE*(1<<Z);
 /** Sem cobertura = transparente sobre a base (satelite/fundo
  *  escuro); o cinza opaco que apagava o mapa saiu. */
 static final int MISSING=0x00000000;
 interface Reader {byte[] read(String url,int limit,long deadline)throws Exception;default void close(){}}
 static final class Stamp {final long at;final String path;Stamp(long at,String path){this.at=at;this.path=path;}}
 private final Reader reader;
 private volatile boolean closed;
 private static Bitmap cached;private static long cachedAt,cachedQuery,lastAttempt;private static final Object LOCK=new Object();
 RainViewerTvRadar(Context ignored){this(new Network());}
 RainViewerTvRadar(Reader reader){this.reader=reader;}
 static Stamp newest(String json,long now)throws JSONException{
  List<Stamp> frames=observations(json,now,MAX_AGE);
  return frames.isEmpty()?null:frames.get(0);
 }
 static List<Stamp> observations(String json,long now,long maxAge)throws JSONException{
  if(json==null||json.length()>30000)return Collections.emptyList();
  JSONObject root=new JSONObject(json);
  if(!HOST.equals(root.optString("host")))return Collections.emptyList();
  JSONArray past=root.getJSONObject("radar").getJSONArray("past");
  if(past.length()>40)return Collections.emptyList();
  List<Stamp> frames=new ArrayList<>();
  for(int i=0;i<past.length();i++){
   JSONObject f=past.optJSONObject(i);if(f==null)continue;
   long seconds=f.optLong("time",-1);String path=f.optString("path");
   if(seconds<=0||seconds>now/1000||now-seconds*1000>maxAge||!path.matches("/v2/radar/[A-Za-z0-9_-]{1,64}"))continue;
   frames.add(new Stamp(seconds*1000,path));
  }
  frames.sort(Comparator.comparingLong((Stamp frame)->frame.at).reversed());
  return frames;
 }
 static String trackingTile(Stamp frame,int x,int y){return HOST+frame.path+"/256/"+Z+"/"+x+"/"+y+"/2/0_1.png";}
 /** Contrato padrao 256/z5 sem suavizar: quem le grade (tracking,
  *  testes) espera SIZE; o render usa a versao com zoom explicito. */
 static String tile(Stamp frame,int x,int y){return HOST+frame.path+"/256/"+Z+"/"+x+"/"+y+"/2/0_0.png";}
 /** Tile de render: 512px, zoom adaptativo e suavizado (1_0) --
  *  zoom 5 fixo sem suavizar esticava ~70px de eco num escopo
  *  civil pequeno e o mapa nascia pixelado (foto SC 21/12). */
 static final int TILE=512,MAX_ZOOM=7;
 static String tile(Stamp frame,int x,int y,int z){return HOST+frame.path+"/"+TILE+"/"+z+"/"+x+"/"+y+"/2/1_0.png";}
 static String mask(int x,int y){return HOST+"/v2/coverage/0/256/"+Z+"/"+x+"/"+y+"/0/0_0.png";}
 static String mask(int x,int y,int z){return HOST+"/v2/coverage/0/"+TILE+"/"+z+"/"+x+"/"+y+"/0/0_0.png";}
 static double worldX(double lon,int z){return (lon+180)/360*TILE*(1<<z);}
 static double worldY(double lat,int z){return (1-InfraredPlan.merc(lat)/Math.PI)*TILE*(1<<z)/2;}
 /** Maior zoom nativo (<=7) que cobre o escopo com <=6 tiles. */
 static int zoomFor(InfraredPlan.Scope scope){
  for(int z=MAX_ZOOM;z>Z;z--){
   int cols=(int)Math.floor(worldX(scope.east,z)/TILE)
     -(int)Math.floor(worldX(scope.west,z)/TILE)+1;
   int rows=(int)Math.floor(worldY(scope.south,z)/TILE)
     -(int)Math.floor(worldY(scope.north,z)/TILE)+1;
   if(cols>=1&&rows>=1&&cols*rows<=6)return z;
  }
  return Z;
 }
 static double worldX(double lon){return (lon+180)/360*WORLD;}
 static double worldY(double lat){return (1-InfraredPlan.merc(lat)/Math.PI)*WORLD/2;}
 static boolean covered(int maskPixel){return Color.alpha(maskPixel)<32;}
 static int overlayPixel(int radarPixel,int maskPixel){return covered(maskPixel)?radarPixel:MISSING;}
 String metadata(long deadline)throws Exception{
  return new String(reader.read(META,30000,deadline),StandardCharsets.UTF_8);
 }
 void check(long deadline)throws IOException{if(closed||Thread.currentThread().isInterrupted()||SystemClock.elapsedRealtime()>=deadline)throw new IOException("Tempo de radar esgotado");}
 Bitmap png(String url,long deadline)throws Exception{return png(url,deadline,SIZE);}
 Bitmap png(String url,long deadline,int size)throws Exception{
  check(deadline);byte[] bytes=reader.read(url,512*1024,deadline);
  if(bytes.length<24||(bytes[0]&255)!=137||bytes[1]!=80||bytes[2]!=78||bytes[3]!=71)throw new IOException("Radar não é PNG");
  BitmapFactory.Options opts=new BitmapFactory.Options();opts.inJustDecodeBounds=true;BitmapFactory.decodeByteArray(bytes,0,bytes.length,opts);
  if(opts.outWidth!=size||opts.outHeight!=size)throw new IOException("Dimensão de radar inválida");
  Bitmap b=BitmapFactory.decodeByteArray(bytes,0,bytes.length);if(b==null)throw new IOException("Radar inválido");return b;
 }
 private static WeatherSatelliteClient.Frame cached(long now,InfraredPlan.Scope scope,boolean recentOnly){
  synchronized(LOCK){if(cached==null||cached.isRecycled()||cachedAt>now||now-cachedAt>MAX_AGE){if(cached!=null)cached.recycle();cached=null;return null;}
   if(recentOnly&&now-cachedQuery>CACHE_TTL)return null;
   Bitmap copy=cached.copy(Bitmap.Config.ARGB_8888,false);return copy==null?null:WeatherSatelliteClient.Frame.rainViewer(copy,cachedAt,scope);}
 }
 WeatherSatelliteClient.Frame latest(WeatherSatelliteClient geography,InfraredPlan.Scope scope,long budget,
                                     WeatherSatelliteClient.Frame satellite,java.util.List<StormLocation> pins)throws Exception{
  if(scope!=WeatherSatelliteSequence.RADAR_REGION)throw new IOException("Região alternativa não validada");
  long now=System.currentTimeMillis(),deadline=SystemClock.elapsedRealtime()+budget;check(deadline);
  Stamp stamp=newest(new String(reader.read(META,30000,deadline),StandardCharsets.UTF_8),now);
  if(stamp==null)return null;
  Bitmap image=render(geography,scope,stamp,deadline,false,satellite,pins);
  if(image==null)return null; // sem eco: satelite puro + pins de quem chama
  if(closed||System.currentTimeMillis()-stamp.at>MAX_AGE){image.recycle();return null;}
  return WeatherSatelliteClient.Frame.rainViewer(image,stamp.at,scope,satellite);
 }
 WeatherSatelliteClient.Frame latest(WeatherSatelliteClient geography,InfraredPlan.Scope scope,long budget)throws Exception{
  if(scope!=WeatherSatelliteSequence.RADAR_REGION)throw new IOException("Região alternativa não validada");
  long now=System.currentTimeMillis(),deadline=SystemClock.elapsedRealtime()+budget;check(deadline);
  WeatherSatelliteClient.Frame recent=cached(now,scope,true);if(recent!=null)return recent;
  synchronized(LOCK){if(now-lastAttempt<120000)return cached(now,scope,false);lastAttempt=now;}
  try{
   Stamp stamp=newest(new String(reader.read(META,30000,deadline),StandardCharsets.UTF_8),now);if(stamp==null)throw new IOException("Sem quadros recentes RainViewer");
   Bitmap image=render(geography,scope,stamp,deadline);
   if(closed){image.recycle();return null;}
   if(System.currentTimeMillis()-stamp.at>MAX_AGE){image.recycle();return null;}
   synchronized(LOCK){if(cached!=null)cached.recycle();cached=image.copy(Bitmap.Config.ARGB_8888,false);cachedAt=stamp.at;cachedQuery=System.currentTimeMillis();}
   return WeatherSatelliteClient.Frame.rainViewer(image,stamp.at,scope);
  }catch(Exception failure){if(closed||Thread.currentThread().isInterrupted())throw failure;WeatherSatelliteClient.Frame prior=cached(System.currentTimeMillis(),scope,false);if(prior!=null)return prior;throw failure;}
 }
 Bitmap render(WeatherSatelliteClient geography,InfraredPlan.Scope scope,Stamp stamp,long deadline)throws Exception{
  return render(geography,scope,stamp,deadline,false,null,java.util.Collections.emptyList());
 }
 WeatherSatelliteClient.Frame local(WeatherSatelliteClient geography,InfraredPlan.Scope scope,long budget)throws Exception{
  return regional(geography,scope,budget,true,null,java.util.Collections.emptyList());
 }
 /** Local sobre a base satelite+relevo: granizo/potencial/
  *  observacao nasciam sem base sempre (2027-01-01). */
 WeatherSatelliteClient.Frame local(WeatherSatelliteClient geography,InfraredPlan.Scope scope,long budget,
                                    WeatherSatelliteClient.Frame satellite,java.util.List<StormLocation> pins)throws Exception{
  return regional(geography,scope,budget,true,satellite,pins);
 }
 WeatherSatelliteClient.Frame regional(WeatherSatelliteClient geography,InfraredPlan.Scope scope,long budget)throws Exception{
  return regional(geography,scope,budget,false,null,java.util.Collections.emptyList());
 }
 /** Composto sobre satelite: null = sem eco real (satelite puro
  *  + pins de quem chama) ou sem quadro fresco. */
 WeatherSatelliteClient.Frame regional(WeatherSatelliteClient geography,InfraredPlan.Scope scope,long budget,
                                       WeatherSatelliteClient.Frame satellite,java.util.List<StormLocation> pins)throws Exception{
  return regional(geography,scope,budget,false,satellite,pins);
 }
 private WeatherSatelliteClient.Frame regional(WeatherSatelliteClient geography,InfraredPlan.Scope scope,long budget,boolean local,
                                               WeatherSatelliteClient.Frame satellite,java.util.List<StormLocation> pins)throws Exception{
  long now=System.currentTimeMillis(),deadline=SystemClock.elapsedRealtime()+budget;
  check(deadline);
  Stamp stamp=newest(new String(reader.read(META,30000,deadline),StandardCharsets.UTF_8),now);
  if(stamp==null)return null;
  Bitmap image=render(geography,scope,stamp,deadline,local,satellite,pins);
  if(image==null)return null;
  if(closed||System.currentTimeMillis()-stamp.at>MAX_AGE){image.recycle();return null;}
  return WeatherSatelliteClient.Frame.rainViewer(image,stamp.at,scope,satellite);
 }
 /**
  * Fonte de eco da sequencia: past inteiro do RainViewer (tempos
  * reais de 10 em 10 min), composto por timestamp sobre a base
  * GOES do slot em 512px. Tiles por frame sao os mesmos do frame
  * unico; sem eco real no slot, render devolve null e o slot cai
  * (nunca animar so a base com eco no evento).
  */
 WeatherSatelliteClient.EchoSource echoSource(){
  return new WeatherSatelliteClient.EchoSource(){
   private List<Stamp> stamps=Collections.emptyList();
   public List<Long> echoTimes(long now,long deadline)throws Exception{
    stamps=observations(new String(reader.read(META,30000,deadline),
     StandardCharsets.UTF_8),now,MAX_AGE);
    List<Long> times=new ArrayList<>();
    for(Stamp stamp:stamps)times.add(stamp.at);
    Collections.sort(times);
    return times;
   }
   public WeatherSatelliteClient.Echo echo(long echoAt){
    for(Stamp stamp:stamps)if(stamp.at==echoAt)
     return new WeatherSatelliteClient.Echo(stamp.at,
      WeatherSatelliteClient.Source.RAINVIEWER,
      "RainViewer · rainviewer.com · cobertura parcial possível",
      true,(geography,scope,base,pins,deadline)->{
       WeatherSatelliteClient.Frame satelliteFrame=base==null?null
        :new WeatherSatelliteClient.Frame(base,null,echoAt,scope,
          Collections.singletonList(echoAt));
       Bitmap image=render(geography,scope,stamp,deadline,false,
        satelliteFrame,pins,MapSequencePlan.WIDTH,base);
       return image;
      });
    return null;
   }
  };
 }
 private Bitmap render(WeatherSatelliteClient geography,InfraredPlan.Scope scope,Stamp stamp,long deadline,boolean local,
                       WeatherSatelliteClient.Frame satellite,java.util.List<StormLocation> pins)throws Exception{
  return render(geography,scope,stamp,deadline,local,satellite,pins,
   InfraredPlan.WIDTH,satellite==null?null:satellite.image);
 }
 private Bitmap render(WeatherSatelliteClient geography,InfraredPlan.Scope scope,Stamp stamp,long deadline,boolean local,
                       WeatherSatelliteClient.Frame satellite,java.util.List<StormLocation> pins,
                       int targetWidth,Bitmap baseImage)throws Exception{
  int z=zoomFor(scope);
  int left=(int)Math.floor(worldX(scope.west,z)/TILE),right=(int)Math.floor(worldX(scope.east,z)/TILE);
  int top=(int)Math.floor(worldY(scope.north,z)/TILE),bottom=(int)Math.floor(worldY(scope.south,z)/TILE);
  int cols=right-left+1,rows=bottom-top+1;if(cols<1||rows<1||cols*rows>6)throw new IOException("Região radar extensa");
  int[][] radar=new int[cols*rows][],masks=new int[cols*rows][];
  for(int y=top;y<=bottom;y++)for(int x=left;x<=right;x++){int index=(y-top)*cols+x-left;
   Bitmap coverage=png(mask(x,y,z),deadline,TILE);try{masks[index]=new int[TILE*TILE];coverage.getPixels(masks[index],0,TILE,0,0,TILE,TILE);}finally{coverage.recycle();}
   Bitmap echo=png(tile(stamp,x,y,z),deadline,TILE);try{radar[index]=new int[TILE*TILE];echo.getPixels(radar[index],0,TILE,0,0,TILE,TILE);}finally{echo.recycle();}
  }
  int w=Math.min(InfraredPlan.WIDTH,Math.max(1,targetWidth));
  int h=Math.max(1,(int)Math.round((double)scope.height*w/InfraredPlan.WIDTH));
  int count=0,echo=0;int[] pixels=new int[w*h];double x0=worldX(scope.west,z),x1=worldX(scope.east,z),y0=worldY(scope.north,z),y1=worldY(scope.south,z);
  if(local){
   int x=(int)worldX((scope.west+scope.east)/2,z),y=(int)worldY((scope.south+scope.north)/2,z);
   int index=(y/TILE-top)*cols+x/TILE-left;
   if(!covered(masks[index][(y%TILE)*TILE+x%TILE]))throw new IOException("Ponto fora da cobertura do radar");
  }
  for(int y=0;y<h;y++){if((y&63)==0)check(deadline);int gy=(int)(y0+(y+.5)*(y1-y0)/h);
   for(int x=0;x<w;x++){int gx=(int)(x0+(x+.5)*(x1-x0)/w),idx=(gy/TILE-top)*cols+gx/TILE-left,offset=(gy%TILE)*TILE+gx%TILE;
    int coverage=masks[idx][offset];if(covered(coverage))count++;
    int pixel=overlayPixel(radar[idx][offset],coverage);
    if(Color.alpha(pixel)>16)echo++;
    pixels[y*w+x]=pixel;
   }}
  if(count<w*h/20)throw new IOException("Cobertura insuficiente na região");
  // Sem eco real e com satelite: quem chama mostra satelite + pins.
  if(echo==0&&satellite!=null)return null;
  Bitmap out=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888);
  try{Canvas canvas=new Canvas(out);Path outline=geography.outline(scope);
   float scale=(float)w/InfraredPlan.WIDTH;canvas.scale(scale,scale);
   Paint p=new Paint(Paint.ANTI_ALIAS_FLAG|Paint.FILTER_BITMAP_FLAG);
   if(baseImage!=null&&!baseImage.isRecycled()){
    canvas.drawBitmap(baseImage,null,
     new RectF(0,0,InfraredPlan.WIDTH,scope.height),p);
   }else{
    p.setShader(new LinearGradient(0,0,0,scope.height,0xff07131f,0xff03080f,Shader.TileMode.CLAMP));
    canvas.drawRect(0,0,InfraredPlan.WIDTH,scope.height,p);p.setShader(null);
    p.setColor(0xff0e2233);canvas.drawPath(outline,p);
   }
   Bitmap layer=Bitmap.createBitmap(pixels,w,h,Bitmap.Config.ARGB_8888);try{p.setShader(null);canvas.drawBitmap(layer,null,new RectF(0,0,InfraredPlan.WIDTH,scope.height),p);}finally{layer.recycle();}
   p.setStyle(Paint.Style.STROKE);p.setColor(0xccf2d492);p.setStrokeWidth(2);canvas.drawPath(outline,p);WeatherBroadcastCartography.states(geography.contextForMap(),canvas,scope);
   p.setStyle(Paint.Style.FILL);p.setTypeface(Typeface.DEFAULT_BOLD);p.setTextSize(36);p.setShadowLayer(3,0,1,Color.BLACK);
   boolean spPin=false,rioPin=false,bhPin=false;
   if(pins!=null)for(StormLocation pin:pins){
    if("São Paulo".equals(pin.pinName()))spPin=true;
    if("Rio de Janeiro".equals(pin.pinName()))rioPin=true;
    if("Belo Horizonte".equals(pin.pinName()))bhPin=true;
   }
   if(!spPin)geography.city(canvas,p,scope,-46.63,-23.55,"São Paulo");
   if(!rioPin)geography.city(canvas,p,scope,-43.20,-22.90,"Rio de Janeiro");
   if(!bhPin)geography.city(canvas,p,scope,-43.94,-19.92,"Belo Horizonte");
   RadarMapRender.drawPins(canvas,scope,pins);
   return out;
  }catch(Exception|OutOfMemoryError error){out.recycle();throw error;}
 }

 /** Quadro de um instante publicado (timeline do mapa manual):
  *  mesmo render do latest, eco sobre satelite + IR. */
 WeatherSatelliteClient.Frame frameAt(WeatherSatelliteClient geography,InfraredPlan.Scope scope,Stamp stamp,long budget,
                                     WeatherSatelliteClient.Frame satellite,java.util.List<StormLocation> pins)throws Exception{
  long deadline=SystemClock.elapsedRealtime()+budget;check(deadline);
  Bitmap image=render(geography,scope,stamp,deadline,false,satellite,pins);
  if(image==null)return null;
  if(closed||System.currentTimeMillis()-stamp.at>MAX_AGE){image.recycle();return null;}
  return WeatherSatelliteClient.Frame.rainViewer(image,stamp.at,scope,satellite);
 }
 /** Grade dBZ do tile da Liberdade num instante (nowcast/regiao). */
 RadarGrid gridAt(Stamp stamp,long budget)throws Exception{
  long deadline=SystemClock.elapsedRealtime()+budget;check(deadline);
  int x=RainViewerStormTrack.tileX(StormMonitor.LIBERDADE_LON);
  int y=RainViewerStormTrack.tileY(StormMonitor.LIBERDADE_LAT);
  int[] mask=RainViewerStormTrack.readTile(this,mask(x,y),deadline);
  return RainViewerStormTrack.grid(readTilePng(trackingTile(stamp,x,y),deadline),mask,x,y);
 }
 int[] readTilePng(String url,long deadline)throws Exception{
  Bitmap b=png(url,deadline);try{int[] px=new int[SIZE*SIZE];b.getPixels(px,0,SIZE,0,0,SIZE,SIZE);return px;}finally{b.recycle();}
 }
 public void close(){closed=true;reader.close();}
 private static final class Network implements Reader {
  private volatile boolean closed;private volatile HttpURLConnection active;
  public byte[] read(String address,int limit,long deadline)throws Exception{
   if(closed||Thread.currentThread().isInterrupted())throw new IOException("Cancelado");
   URI uri=URI.create(address);if(!META.equals(address)&&!("https".equals(uri.getScheme())&&"tilecache.rainviewer.com".equals(uri.getHost())&&uri.getUserInfo()==null&&uri.getPort()==-1&&uri.getQuery()==null&&uri.getFragment()==null&&uri.getPath().matches("/v2/(?:radar/[A-Za-z0-9_-]{1,64}/(?:256/5/[0-9]{1,2}/[0-9]{1,2}/2/0_[01]|512/[567]/[0-9]{1,3}/[0-9]{1,3}/2/1_0)|coverage/0/(?:256/5/[0-9]{1,2}/[0-9]{1,2}|512/[567]/[0-9]{1,3}/[0-9]{1,3})/0/0_0)[.]png")))throw new IOException("Fonte inválida");
   long left=deadline-SystemClock.elapsedRealtime();if(left<=0)throw new IOException("Tempo esgotado");
   HttpURLConnection c=(HttpURLConnection)uri.toURL().openConnection();active=c;c.setInstanceFollowRedirects(false);c.setConnectTimeout((int)Math.min(3000,left));c.setReadTimeout((int)Math.min(4000,left));c.setRequestProperty("User-Agent","ArgosOrbisTV/"+BuildConfig.VERSION_NAME);
   try{if(closed||c.getResponseCode()!=200||c.getContentLengthLong()>limit)throw new IOException("Fonte indisponível");ByteArrayOutputStream out=new ByteArrayOutputStream();
    try(InputStream in=c.getInputStream()){byte[] buffer=new byte[8192];int n;while((n=in.read(buffer))!=-1){if(closed||Thread.currentThread().isInterrupted()||SystemClock.elapsedRealtime()>deadline||out.size()+n>limit)throw new IOException("Limite de leitura");out.write(buffer,0,n);}}return out.toByteArray();
   }finally{if(active==c)active=null;c.disconnect();}
  }
  public void close(){closed=true;HttpURLConnection c=active;if(c!=null)c.disconnect();}
 }
}
