package top.monitorglobal.tv;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.os.SystemClock;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Fallback using observed RainViewer mosaics around Liberdade. */
final class RainViewerStormTrack {
 private static final int FIRST_X=9,LAST_X=12,FIRST_Y=15,LAST_Y=19;
 private static final int ROWS=LAST_Y-FIRST_Y+1,COUNT=(LAST_X-FIRST_X+1)*ROWS;
 private static final int SIZE=RainViewerTvRadar.SIZE,WORLD=RainViewerTvRadar.WORLD,TILE_COLUMNS=WORLD/SIZE;
 // Universal Blue, using the same exact palette entries as the phone tracker.
 private static final int FIRST_DBZ=15;
 private static final int[] PALETTE={
  0x88ddee,0x6cd1eb,0x51c5e8,0x36bae5,0x1baee2,0x00a3e0,0x009ad5,0x0091ca,0x0088bf,0x007fb4,
  0x0077aa,0x0070a3,0x00699c,0x006295,0x005b8e,0x005588,0x005180,0x004e78,0x004a70,0x004768,
  0xffee00,0xffe000,0xffd200,0xffc500,0xffb700,0xffaa00,0xff9f00,0xff9500,0xff8b00,0xff8100,
  0xff4400,0xf23600,0xe62800,0xd91b00,0xcd0d00,0xc10000,0xa80000,0x8f0000,0x760000,0x5d0000,
  0xffaaff,0xff9fff,0xff95ff,0xff8bff,0xff81ff,0xff77ff,0xff6cff,0xff62ff,0xff58ff,0xff4eff,
  0xffffff,0xffffff,0xffffff,0xffffff,0xffffff,0xffffff,0xffffff,0xffffff,0xffffff,0xffffff,
  0x00ff00,0x00ff00,0x00ff00,0x00ff00,0x00ff00,0x00ff00,0x00ff00,0x00ff00,0x00ff00,0x00ff00,
  0x00ff00,0x00ff00,0x00ff00,0x00ff00,0x00ff00,0x00ff00,0x00ff00,0x00ff00,0x00ff00,0x00ff00,
  0x00ff00
 };
 static final class Result {
  final int cursor,compared;
  final String key;
  final WeatherSatelliteClient.Frame frame;
  Result(int cursor,int compared,String key,WeatherSatelliteClient.Frame frame){
   this.cursor=cursor;this.compared=compared;this.key=key;this.frame=frame;
  }
 }
 private RainViewerStormTrack(){}
 static RainViewerTvRadar.Stamp previous(List<RainViewerTvRadar.Stamp> frames){
  if(frames.isEmpty())return null;
  RainViewerTvRadar.Stamp latest=frames.get(0);
  for(int i=1;i<frames.size();i++){
   RainViewerTvRadar.Stamp frame=frames.get(i);long gap=latest.at-frame.at;
   if(gap>=StormTrack.MIN_INTERVAL&&gap<=StormTrack.MAX_INTERVAL&&!latest.path.equals(frame.path))return frame;
  }
  return null;
 }
 static Result scan(Context context,RainViewerTvRadar radar,int start,Map<String,Long> cooldowns)throws Exception{
  long now=System.currentTimeMillis(),deadline=SystemClock.elapsedRealtime()+24000;
  List<RainViewerTvRadar.Stamp> frames=RainViewerTvRadar.observations(radar.metadata(deadline),now,StormTrack.MAX_AGE);
  RainViewerTvRadar.Stamp old=previous(frames);
  if(old==null)return new Result(start,0,"",null);
  RainViewerTvRadar.Stamp latest=frames.get(0);
  BrazilGeoStates states=BrazilGeoStates.load(context);
  if(states==null)return new Result(start,0,"",null);
  int cursor=Math.floorMod(start,COUNT),compared=0;
  for(int i=0;i<COUNT&&SystemClock.elapsedRealtime()<deadline;i++){
   int tile=cursor;cursor=(cursor+1)%COUNT;
   int x=FIRST_X+tile/ROWS,y=FIRST_Y+tile%ROWS;
   if(x!=tileX(StormMonitor.LIBERDADE_LON)||y!=tileY(StormMonitor.LIBERDADE_LAT))continue;
   String key="RainViewer/"+x+"/"+y;
   long shown=cooldowns.getOrDefault(key,0L);
   if(!StormMonitor.canNotify(now,0,shown))continue;
   try{
    int[] mask=readTile(radar,RainViewerTvRadar.mask(x,y),deadline);
    if(!hasCoverage(mask))continue;
    RadarGrid a=grid(readTile(radar,RainViewerTvRadar.trackingTile(old,x,y),deadline),mask,x,y);
    RadarGrid b=grid(readTile(radar,RainViewerTvRadar.trackingTile(latest,x,y),deadline),mask,x,y);
    compared++;
    for(StormTrack track:StormTrack.match(a,b,old.at,latest.at,System.currentTimeMillis(),45)){
     if(!StormMonitor.inLiberdade(track.lat,track.lon))continue;
     BrazilGeoStates.State state=states.fromCoordinates(track.lon,track.lat);
     if(state==null)continue;
     InfraredPlan.Scope scope=new InfraredPlan.Scope(state.uf,track.lon-1.15,track.lat-1,track.lon+1.15,track.lat+1);
     try(WeatherSatelliteClient geography=new WeatherSatelliteClient(context)){
      // Base satelite do mesmo escopo sob o eco; sem GOES
      // fresco, base satelite+relevo Esri -- nunca fundo
      // escuro/cinza (foto Cerro Negro SC 2027-01-01).
      WeatherSatelliteClient.Frame satellite=null;
      long left=deadline-SystemClock.elapsedRealtime();
      if(left>1500){
       try{satellite=geography.latestOrImageryBase(scope,
        System.currentTimeMillis(),Math.min(6000,left-1000));}
       catch(Exception|OutOfMemoryError unavailable){satellite=null;}
      }
      Bitmap image;
      try{
       image=RadarMapRender.render(geography,scope,
        mosaic(radar,latest,scope,x,y,b,deadline),
        satellite==null?null:satellite.image,java.util.Collections.emptyList());
      }catch(Exception|OutOfMemoryError failure){
       if(satellite!=null)satellite.close();throw failure;
      }
      try{
       Canvas canvas=new Canvas(image);
       WeatherBroadcastCartography.states(context,canvas,scope);
       track.projection=StormLocation.project(context,track);
       NationalStormClient.drawTrack(canvas,scope,track);
       StormLocation location=StormLocation.near(context,state,track);
       if(location!=null)location.draw(canvas,geography,scope);
       radar.check(deadline);
       WeatherSatelliteClient.Frame frame=
        WeatherSatelliteClient.Frame.rainViewerStorm(
         image,track,scope,"Liberdade · São Paulo – SP",satellite);
       if(satellite!=null)satellite.close();
       return new Result(cursor,compared,key,frame);
      }catch(Exception|OutOfMemoryError failure){
       image.recycle();if(satellite!=null)satellite.close();throw failure;
      }
     }
    }
   }catch(java.io.IOException unavailable){
    if(SystemClock.elapsedRealtime()>=deadline)break;
    radar.check(deadline);
   }
  }
  return new Result(cursor,compared,"",null);
 }
 private static RadarMapRender.Sampler mosaic(RainViewerTvRadar radar,RainViewerTvRadar.Stamp stamp,
     InfraredPlan.Scope scope,int centerX,int centerY,RadarGrid center,long deadline)throws Exception{
  Map<Integer,RadarGrid> tiles=new HashMap<>();
  tiles.put(centerY*TILE_COLUMNS+centerX,center);
  long imageDeadline=Math.min(deadline-1000,SystemClock.elapsedRealtime()+3500);
  for(int y=tileY(scope.north);y<=tileY(scope.south);y++){
   for(int x=tileX(scope.west);x<=tileX(scope.east);x++){
    if(x==centerX&&y==centerY||SystemClock.elapsedRealtime()>=imageDeadline)continue;
    try{
     int[] mask=readTile(radar,RainViewerTvRadar.mask(x,y),imageDeadline);
     if(hasCoverage(mask)){
      int[] image=readTile(radar,RainViewerTvRadar.trackingTile(stamp,x,y),imageDeadline);
      tiles.put(y*TILE_COLUMNS+x,grid(image,mask,x,y));
     }
    }catch(java.io.IOException unavailable){
     radar.check(deadline);
    }
   }
  }
  return (lat,lon)->{
   RadarGrid tile=tiles.get(tileY(lat)*TILE_COLUMNS+tileX(lon));
   return tile==null?Float.NaN:tile.sample(lat,lon);
  };
 }
 static int tileX(double lon){return (int)(RainViewerTvRadar.worldX(lon)/SIZE);}
 static int tileY(double lat){return (int)(RainViewerTvRadar.worldY(lat)/SIZE);}
 static int[] readTile(RainViewerTvRadar radar,String url,long deadline)throws Exception{
  Bitmap bitmap=radar.png(url,deadline);
  try{
   int[] pixels=new int[SIZE*SIZE];
   bitmap.getPixels(pixels,0,SIZE,0,0,SIZE,SIZE);
   return pixels;
  }finally{bitmap.recycle();}
 }
 private static boolean hasCoverage(int[] mask){
  for(int pixel:mask)if(RainViewerTvRadar.covered(pixel))return true;
  return false;
 }
 private static double latitude(double y){return Math.toDegrees(Math.atan(Math.sinh(Math.PI*(1-2*y/WORLD))));}
 static RadarGrid grid(int[] image,int[] mask,int x,int y){
  double[] lat=new double[SIZE],lon=new double[SIZE];float[] values=new float[SIZE*SIZE];
  double north=latitude(y*SIZE),south=latitude((y+1)*SIZE);
  for(int i=0;i<SIZE;i++){
   lon[i]=(x*SIZE+i+.5)*360/WORLD-180;
   lat[i]=north+(south-north)*(i+.5)/SIZE;
   int row=Math.max(0,Math.min(SIZE-1,(int)Math.floor(RainViewerTvRadar.worldY(lat[i])-y*SIZE)));
   for(int col=0;col<SIZE;col++){
    int pixel=row*SIZE+col;
    values[i*SIZE+col]=RainViewerTvRadar.covered(mask[pixel])?dbz(image[pixel]):Float.NaN;
   }
  }
  return RadarGrid.sampledGrid(lat,lon,values);
 }
 private static float dbz(int pixel){
  if(Color.alpha(pixel)==0)return -30;
  int rgb=pixel&0xffffff;
  for(int i=0;i<PALETTE.length;i++)if(PALETTE[i]==rgb)return FIRST_DBZ+i;
  return Float.NaN;
 }
}
