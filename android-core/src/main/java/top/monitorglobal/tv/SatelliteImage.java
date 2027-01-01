package top.monitorglobal.tv;
import android.graphics.*;import android.os.SystemClock;import java.io.*;import java.net.*;import java.util.*;
/** Mapa real novo em tudo (QGIS aprovado): satelite Esri +
 *  relevo sombreado a 32% + limites/lugares por cima.
 *  Fallback continua seguro sem rede. */
final class SatelliteImage {
 private static final String ROOT="https://server.arcgisonline.com/ArcGIS/rest/services/";
 static final String REFERENCE="Reference/World_Boundaries_and_Places";/* Supersample the Esri export 3x over the real drawn image box: the side column box is 205x282, so its export is 615x846, not the old fixed-frame 262x360. */static final int EXPORT_SUPERSAMPLE=3;static int exportWidth(float areaWidth){return Math.max(1,Math.round(areaWidth*EXPORT_SUPERSAMPLE));}static int exportHeight(float areaHeight){return Math.max(1,Math.round(areaHeight*EXPORT_SUPERSAMPLE));}
 private volatile boolean closed;private volatile HttpURLConnection active;
 void close(){closed=true;HttpURLConnection c=active;if(c!=null)c.disconnect();}
 Bitmap load(MapFrame f){return load(f,MapInset.FRAME_WIDTH,MapInset.FRAME_HEIGHT);}Bitmap load(MapFrame f,float frameWidth,float frameHeight){
  if(!f.valid()||closed)return null;
  long deadline=SystemClock.elapsedRealtime()+6500;
  // Telegram uses the Esri export basemap and the transparent city/boundary layer.
  // A single export keeps the same labels at 3x the real image box (615x846 in the side column), rather than stitching
  // low-resolution tiles that can land on different zoom or boundary edges.
  if(f.west>=-180&&f.east<=180&&f.south>-85&&f.north<85){
   Bitmap image=export(SatelliteMapBase.IMAGERY,f,false,deadline,frameWidth,frameHeight);
   if(image==null)image=export("World_Topo_Map",f,false,deadline,frameWidth,frameHeight);
   if(image!=null){
    Canvas c=new Canvas(image);Paint p=new Paint(Paint.FILTER_BITMAP_FLAG);
    Bitmap relief=export(SatelliteMapBase.RELIEF,f,false,deadline,frameWidth,frameHeight);
    if(relief!=null){p.setAlpha(SatelliteMapBase.RELIEF_ALPHA);p.setColorFilter(SatelliteMapBase.enhance());c.drawBitmap(relief,0,0,p);p.setAlpha(255);p.setColorFilter(null);relief.recycle();}
    Bitmap labels=export(REFERENCE,f,true,deadline,frameWidth,frameHeight);
    if(labels!=null){c.drawBitmap(labels,0,0,p);labels.recycle();}
    if(!closed)return image;image.recycle();return null;
   }
  }
  return tiles(f,deadline,frameWidth,frameHeight);
 }
 private Bitmap export(String layer,MapFrame f,boolean transparent,long deadline,float frameWidth,float frameHeight){
  String bbox=f.west+","+f.south+","+f.east+","+f.north;
  RectF area=MapInset.mapArea(f,frameWidth,frameHeight);int width=exportWidth(area.width()),height=exportHeight(area.height());
  String url=ROOT+layer+"/MapServer/export?bbox="+bbox
    +"&bboxSR=4326&imageSR=4326&size="+width+","+height+"&dpi=144&format="+(transparent?"png32":"png")
    +"&transparent="+transparent+"&f=image";
  return download(url,deadline,width,height,4000000);
 }
 private Bitmap download(String url,long deadline,int width,int height,int limit){
  if(closed||Thread.currentThread().isInterrupted())return null;
  long remain=deadline-SystemClock.elapsedRealtime();if(remain<=0)return null;
  HttpURLConnection connection=null;
  try{
   connection=(HttpURLConnection)new URL(url).openConnection();active=connection;connection.setInstanceFollowRedirects(false);
   int timeout=(int)Math.min(2200,remain);connection.setConnectTimeout(timeout);connection.setReadTimeout(timeout);
   connection.setRequestProperty("User-Agent","ArgosOrbisTV/1.0");
   if(connection.getResponseCode()!=200||connection.getContentLengthLong()>limit)return null;
   ByteArrayOutputStream bytes=new ByteArrayOutputStream();
   try(InputStream in=connection.getInputStream()){byte[] chunk=new byte[8192];int n;
    while((n=in.read(chunk))!=-1){if(closed||Thread.currentThread().isInterrupted()||SystemClock.elapsedRealtime()>deadline||bytes.size()+n>limit)return null;bytes.write(chunk,0,n);}}
   byte[] payload=bytes.toByteArray();BitmapFactory.Options o=new BitmapFactory.Options();o.inJustDecodeBounds=true;
   BitmapFactory.decodeByteArray(payload,0,payload.length,o);
   if(o.outWidth!=width||o.outHeight!=height)return null;
   BitmapFactory.Options mutable=new BitmapFactory.Options();mutable.inMutable=true;
   return BitmapFactory.decodeByteArray(payload,0,payload.length,mutable);
  }catch(IOException|RuntimeException e){return null;}finally{active=null;if(connection!=null)connection.disconnect();}
 }
 private Bitmap tiles(MapFrame f,long deadline,float frameWidth,float frameHeight){
  List<SatellitePlan.Tile> tiles=SatellitePlan.tiles(f);if(tiles.isEmpty()||closed)return null;
  RectF area=MapInset.mapArea(f,frameWidth,frameHeight);int width=exportWidth(area.width()),height=exportHeight(area.height());
  Bitmap result=Bitmap.createBitmap(width,height,Bitmap.Config.RGB_565);Canvas canvas=new Canvas(result);
  canvas.scale(width/310f,height/150f);Paint paint=new Paint(Paint.FILTER_BITMAP_FLAG);
  for(SatellitePlan.Tile tile:tiles){Bitmap b=fetch(SatelliteMapBase.IMAGERY,tile,deadline);if(b==null){result.recycle();return null;}project(canvas,b,tile,f,paint);b.recycle();}
  paint.setAlpha(SatelliteMapBase.RELIEF_ALPHA);paint.setColorFilter(SatelliteMapBase.enhance());
  for(SatellitePlan.Tile tile:tiles){Bitmap b=fetch(SatelliteMapBase.RELIEF,tile,deadline);if(b==null)break;project(canvas,b,tile,f,paint);b.recycle();}
  paint.setAlpha(255);paint.setColorFilter(null);
  for(SatellitePlan.Tile tile:tiles){Bitmap b=fetch(REFERENCE,tile,deadline);if(b==null)break;project(canvas,b,tile,f,paint);b.recycle();}
  if(closed){result.recycle();return null;}return result;
 }
 private Bitmap fetch(String layer,SatellitePlan.Tile t,long deadline){
  return download(ROOT+layer+"/MapServer/tile/"+t.z+"/"+t.y+"/"+t.x,deadline,256,256,524288);
 }
 private static void project(Canvas c,Bitmap b,SatellitePlan.Tile tile,MapFrame f,Paint p){
  // Existing equirectangular strip reprojection, including the date line.
  double n=1<<tile.z;float left=(float)((tile.west-f.west)/(f.east-f.west)*310),right=(float)((tile.east-f.west)/(f.east-f.west)*310);
  for(int j=0;j<16;j++){int y0=j*16,y1=y0+16;float top=f.y(SatellitePlan.latitude(tile.y+y0/256.0,(int)n)),bottom=f.y(SatellitePlan.latitude(tile.y+y1/256.0,(int)n));c.drawBitmap(b,new Rect(0,y0,256,y1),new RectF(left,top,right,bottom),p);}
 }
}
