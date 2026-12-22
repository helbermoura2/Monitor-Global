package top.monitorglobal.tv;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Alarme de chuva da Liberdade no Argos TV: mesmo modelo e mesma
 * fonte do alarme mobile 0.1.115 (quadros observados RainViewer,
 * grade de eco em dBZ, movimento por correlacao conservadora).
 * Ponto fixo da Liberdade (-23,555; -46,635), sem GPS e sem
 * rastreamento. Sem eco nunca vira "sem chuva": o resultado diz
 * apenas que nenhum eco foi detectado no raio, com a ressalva de
 * cobertura no status. Falha de rede/quadro velho = indisponivel,
 * nunca alarme inventado.
 */
final class TvRainAlarm {
 private static final long MAX_FRAME_AGE_MS=35*60000L;
 private static final int ZOOM=7,TILE=256,SAMPLE_STEP=4;
 private static final String METADATA_URL="https://api.rainviewer.com/public/weather-maps.json";
 private static final String TILE_ORIGIN="https://tilecache.rainviewer.com";
 // RainViewer Universal Blue (scheme 2), mesma ordem publicada do
 // alarme mobile. Indice e dBZ + 32; duplicados ficam com o menor.
 private static final String[] COLORS={"","","","","","","","","","","","","","","","","","","","","","","","","","","","","","","","","","","","","","","","","","","","","","","","","","","88ddee","6cd1eb","51c5e8","36bae5","1baee2","00a3e0","009ad5","0091ca","0088bf","007fb4","0077aa","0070a3","00699c","006295","005b8e","005588","005180","004e78","004a70","004768","ffee00","ffe000","ffd200","ffc500","ffb700","ffaa00","ff9f00","ff9500","ff8b00","ff8100","ff4400","f23600","e62800","d91b00","cd0d00","c10000","a80000","8f0000","760000","5d0000","ffaaff","ff9fff","ff95ff","ff8bff","ff81ff","ff77ff","ff6cff","ff62ff","ff58ff","ff4eff","ffffff","ffffff","ffffff","ffffff","ffffff","ffffff","ffffff","ffffff","ffffff","ffffff","00ff00","00ff00","00ff00","00ff00","00ff00","00ff00","00ff00","00ff00","00ff00","00ff00","00ff00","00ff00","00ff00","00ff00","00ff00","00ff00","00ff00","00ff00","00ff00","00ff00","00ff00"};
 private static final Map<Integer,Integer> COLOR_DBZ=colorDbz();
 private volatile HttpURLConnection connection;

 private static Map<Integer,Integer> colorDbz(){
  Map<Integer,Integer> out=new HashMap<>();
  for(int i=0;i<COLORS.length;i++){
   if(COLORS[i].isEmpty())continue;
   int rgb=Integer.parseInt(COLORS[i],16);
   if(!out.containsKey(rgb))out.put(rgb,i-32);
  }
  return out;
 }

 static final class Reading {
  final RainAlarmModel.Result result;final long frameAt;
  Reading(RainAlarmModel.Result result,long frameAt){
   this.result=result;this.frameAt=frameAt;
  }
  /** Status honesto para a tela de configuracao/diagnostico. */
  String status(){
   String frame=new java.text.SimpleDateFormat("HH:mm",
    java.util.Locale.forLanguageTag("pt-BR"))
    .format(new java.util.Date(frameAt));
   if(!result.echoFound)return "Liberdade: nenhum eco de chuva detectado "
    +"num raio de 60 km no radar das "+frame
    +". Sem eco nao confirma ausencia de chuva nem de cobertura.";
   return "Liberdade: "+(result.rainNow?"chuva sobre o bairro"
    :"eco "+RainAlarmModel.distanceText(result.nearestKm)
     +" a "+RainAlarmModel.bearingTo(result.nearestXKm,result.nearestYKm))
    +" · intensidade "+result.intensityScore+"/10 · area "
    +result.areaScore+"/10 · radar das "+frame+".";
  }
 }

 void cancel(){
  HttpURLConnection current=connection;
  if(current!=null)current.disconnect();
 }

 Reading check(long now)throws Exception{
  List<Frame> frames=frames(now);
  if(frames.isEmpty())throw new IOException("Sem quadro de radar recente");
  Frame latest=frames.get(frames.size()-1);
  Frame older=null;
  for(int i=frames.size()-2;i>=0;i--){
   long interval=latest.timeMs-frames.get(i).timeMs;
   if(interval>=15*60000L&&interval<=40*60000L){older=frames.get(i);break;}
  }
  GridBuild current=grid(latest);
  RainAlarmModel.Grid olderGrid=null;
  double intervalMinutes=0;
  boolean partial=current.partial;
  if(older!=null){
   try{
    GridBuild previous=grid(older);
    olderGrid=previous.grid;partial=partial||previous.partial;
    intervalMinutes=(latest.timeMs-older.timeMs)/60000.0;
   }catch(Exception ignored){
    // Distancia/intensidade/area seguem reais; movimento some.
    partial=true;
   }
  }
  return new Reading(RainAlarmModel.analyze(
   current.grid,olderGrid,intervalMinutes,partial),latest.timeMs);
 }

 private static final class Frame{
  final long timeMs;final String path;
  Frame(long timeMs,String path){this.timeMs=timeMs;this.path=path;}
 }

 private List<Frame> frames(long now)throws Exception{
  JSONObject data=new JSONObject(new String(get(METADATA_URL,30000),StandardCharsets.UTF_8));
  if(!TILE_ORIGIN.equals(data.optString("host")))throw new IOException("Origem do radar inesperada");
  JSONArray past=data.optJSONObject("radar")==null?null:data.getJSONObject("radar").optJSONArray("past");
  if(past==null||past.length()>40)throw new IOException("Quadros do radar inválidos");
  List<Frame> out=new ArrayList<>();
  for(int i=0;i<past.length();i++){
   JSONObject row=past.optJSONObject(i);
   if(row==null)continue;
   long seconds=row.optLong("time",0);
   String path=row.optString("path","");
   long at=seconds*1000L;
   if(seconds<=0||at>now+60000L||now-at>MAX_FRAME_AGE_MS)continue;
   if(!path.matches("/v2/radar/[A-Za-z0-9_-]{1,64}"))continue;
   out.add(new Frame(at,path));
  }
  out.sort(Comparator.comparingLong(frame->frame.timeMs));
  return out;
 }

 private static final class GridBuild{
  final RainAlarmModel.Grid grid;final boolean partial;
  GridBuild(RainAlarmModel.Grid grid,boolean partial){this.grid=grid;this.partial=partial;}
 }

 private static double asinh(double value){return Math.log(value+Math.sqrt(value*value+1));}

 private GridBuild grid(Frame frame)throws Exception{
  double lat=RainForecast.LATITUDE,lon=RainForecast.LONGITUDE;
  double scale=TILE*Math.pow(2,ZOOM);
  double centerX=(lon+180)/360.0*scale;
  double centerY=(1-asinh(Math.tan(Math.toRadians(lat)))/Math.PI)/2*scale;
  double kmPerPixel=40075.016686*Math.cos(Math.toRadians(lat))/scale;
  int radiusPixels=(int)Math.ceil(RainAlarmModel.MOTION_RADIUS_KM/kmPerPixel);
  int minX=(int)Math.floor(centerX-radiusPixels),maxX=(int)Math.ceil(centerX+radiusPixels);
  int minY=(int)Math.floor(centerY-radiusPixels),maxY=(int)Math.ceil(centerY+radiusPixels);
  int tileMinX=Math.floorDiv(minX,TILE),tileMaxX=Math.floorDiv(maxX,TILE);
  int tileMinY=Math.floorDiv(minY,TILE),tileMaxY=Math.floorDiv(maxY,TILE);
  Map<String,Bitmap> tiles=new HashMap<>();
  boolean partial=false;
  try{
   for(int ty=tileMinY;ty<=tileMaxY;ty++)for(int tx=tileMinX;tx<=tileMaxX;tx++){
    String url=TILE_ORIGIN+frame.path+"/"+TILE+"/"+ZOOM+"/"+tx+"/"+ty+"/2/1_1.png";
    try{
     byte[] bytes=get(url,600000);
     Bitmap bitmap=BitmapFactory.decodeByteArray(bytes,0,bytes.length);
     if(bitmap==null||bitmap.getWidth()!=TILE||bitmap.getHeight()!=TILE)throw new IOException("Tile inválido");
     tiles.put(tx+"/"+ty,bitmap);
    }catch(Exception error){
     partial=true;
     // O tile da Liberdade e indispensavel; tile externo faltando
     // so torna o resultado explicitamente parcial.
     if(tx==Math.floorDiv((int)centerX,TILE)&&ty==Math.floorDiv((int)centerY,TILE))throw error;
    }
   }
   int width=(maxX-minX)/SAMPLE_STEP+1,height=(maxY-minY)/SAMPLE_STEP+1;
   int[] dbz=new int[width*height];
   java.util.Arrays.fill(dbz,RainAlarmModel.MISSING);
   for(int row=0;row<height;row++)for(int col=0;col<width;col++){
    int gx=minX+col*SAMPLE_STEP,gy=minY+row*SAMPLE_STEP;
    int best=RainAlarmModel.MISSING,support=0;
    for(int dy=0;dy<SAMPLE_STEP;dy++)for(int dx=0;dx<SAMPLE_STEP;dx++){
     Integer value=pixelDbz(tiles,gx+dx,gy+dy);
     if(value==null)continue;
     best=Math.max(best,value);
     if(value>=RainAlarmModel.WET_DBZ)support++;
    }
    // Pixel colorido isolado nao e alarme; eco fraco pede apoio.
    if(best>=25||(best>=RainAlarmModel.WET_DBZ&&support>=2))dbz[row*width+col]=best;
   }
   double originX=(minX-centerX)*kmPerPixel;
   double originY=(centerY-minY)*kmPerPixel;
   return new GridBuild(new RainAlarmModel.Grid(
    width,height,SAMPLE_STEP*kmPerPixel,originX,originY,dbz),partial);
  }finally{
   for(Bitmap bitmap:tiles.values())bitmap.recycle();
  }
 }

 private Integer pixelDbz(Map<String,Bitmap> tiles,int gx,int gy){
  Bitmap bitmap=tiles.get(Math.floorDiv(gx,TILE)+"/"+Math.floorDiv(gy,TILE));
  if(bitmap==null)return null;
  int pixel=bitmap.getPixel(Math.floorMod(gx,TILE),Math.floorMod(gy,TILE));
  if(((pixel>>>24)&0xff)<245)return null;
  return COLOR_DBZ.get(pixel&0xffffff);
 }

 private byte[] get(String url,int limit)throws IOException{
  HttpURLConnection request=(HttpURLConnection)new URL(url).openConnection();
  connection=request;
  request.setConnectTimeout(8000);request.setReadTimeout(12000);
  request.setInstanceFollowRedirects(false);
  request.setRequestProperty("Accept",url.endsWith(".png")?"image/png":"application/json");
  request.setRequestProperty("User-Agent","ArgosOrbisTV");
  try{
   if(Thread.currentThread().isInterrupted())throw new IOException("Cancelado");
   if(request.getResponseCode()!=200)throw new IOException("Fonte indisponível");
   long declared=request.getContentLengthLong();
   if(declared>limit)throw new IOException("Resposta acima do limite");
   ByteArrayOutputStream out=new ByteArrayOutputStream();
   try(InputStream input=request.getInputStream()){
    byte[] chunk=new byte[8192];int read;
    while((read=input.read(chunk))!=-1){
     if(Thread.currentThread().isInterrupted())throw new IOException("Cancelado");
     if(out.size()+read>limit)throw new IOException("Resposta acima do limite");
     out.write(chunk,0,read);
    }
   }
   return out.toByteArray();
  }finally{
   request.disconnect();
   if(connection==request)connection=null;
  }
 }
}
