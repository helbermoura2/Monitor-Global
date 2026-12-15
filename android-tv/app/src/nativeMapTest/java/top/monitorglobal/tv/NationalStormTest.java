package top.monitorglobal.tv;
import android.graphics.*;
import java.lang.reflect.Constructor;
import java.time.Instant;
import java.util.*;
import org.json.*;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
public class NationalStormTest {
 private static final long NOW=Instant.parse("2026-11-28T23:00:00Z").toEpochMilli(),A=NOW-20*60000,B=NOW-10*60000;
 private RadarCappi grid(int dx,boolean missing,boolean two)throws Exception{
  double[] lat=new double[500],lon=new double[500];float[] values=new float[250000];Arrays.fill(values,0);
  for(int i=0;i<500;i++){lat[i]=-26+i*.01;lon[i]=-56+i*.01;}
  for(int y=200;y<206;y++)for(int x=200+dx;x<206+dx;x++)values[y*500+x]=55;
  if(missing)values[199*500+200+dx]=Float.NaN;
  if(two)for(int y=200;y<206;y++)for(int x=211+dx;x<217+dx;x++)values[y*500+x]=55;
  Constructor<RadarCappi> c=RadarCappi.class.getDeclaredConstructor(double[].class,double[].class,float[].class);c.setAccessible(true);return c.newInstance(lat,lon,values);
 }
 @Test public void sameGridObservedTrackAndInvalidPairs()throws Exception{
  List<StormTrack> tracks=StormTrack.match(grid(0,false,false),grid(5,false,false),A,B,NOW);
  assertEquals(1,tracks.size());StormTrack t=tracks.get(0);assertEquals("L",t.direction());assertTrue(t.speed>20&&t.speed<45);assertEquals(55,t.peak,.01);
  assertTrue(StormTrack.match(grid(0,false,false),grid(5,true,false),A,B,NOW).isEmpty());
  assertTrue(StormTrack.match(grid(0,false,false),grid(5,false,true),A,B,NOW).isEmpty());
  assertTrue(StormTrack.match(grid(0,false,false),grid(5,false,false),A,B,NOW+StormTrack.MAX_AGE).isEmpty());
 }
 @Test public void rainViewerTracksOnlySupportedEchoesInsideCoverage(){
  int[] earlier=new int[256*256],latest=earlier.clone(),mask=earlier.clone();
  for(int y=110;y<116;y++)for(int x=110;x<116;x++){
   earlier[y*256+x]=0xffffaaff;latest[y*256+x+2]=0xffffaaff;
  }
  RadarCappi a=RainViewerStormTrack.grid(earlier,mask,11,18);
  RadarCappi b=RainViewerStormTrack.grid(latest,mask,11,18);
  List<StormTrack> motion=StormTrack.match(a,b,A,B,NOW);
  assertEquals(1,motion.size());
  assertEquals("L",motion.get(0).direction());
  Arrays.fill(mask,0xff000000);
  assertTrue(StormTrack.match(a,RainViewerStormTrack.grid(latest,mask,11,18),A,B,NOW).isEmpty());
  List<RainViewerTvRadar.Stamp> stamps=List.of(new RainViewerTvRadar.Stamp(B,"latest"),new RainViewerTvRadar.Stamp(A,"earlier"));
  assertEquals(A,RainViewerStormTrack.previous(stamps).at);
  assertNull(RainViewerStormTrack.previous(stamps.subList(0,1)));
  try(WeatherSatelliteClient.Frame frame=WeatherSatelliteClient.Frame.rainViewerStorm(
     Bitmap.createBitmap(16,16,Bitmap.Config.ARGB_8888),motion.get(0),InfraredPlan.SOUTHEAST,"São Paulo")){
   assertTrue(frame.isRadar());
   assertTrue(frame.isStorm());
   assertFalse(frame.hasHailSignal());
   assertEquals("RAINVIEWER",frame.radarSource());
   assertEquals("19:40 → 19:50 BRT",TvBroadcastInfoView.stormTime(ArgosMapFrames.from(frame)));
  }
 }
 @Test public void catalogueOnlyNeverBecomesAnAlertAndAssetsAreStrict()throws Exception{
  JSONObject row=new JSONObject().put("kind","radar_pair").put("owner","decea").put("radar","teste").put("at",B).put("previousAt",A).put("bounds",new JSONArray(Arrays.asList(-56,-26,-51,-21)));
  JSONObject json=new JSONObject().put("policy","national-meteo-v1").put("tracking","catalogue-only").put("radar",new JSONObject().put("status","partial").put("pairs",new JSONArray().put(row)));
  List<NationalStormClient.Pair> pairs=NationalStormClient.parse(json.toString(),NOW);assertEquals(1,pairs.size());NationalStormClient.Pair p=NationalStormClient.choose(pairs,"");
  String path="https://data.inpe.br/bdc/data/br-weather-radar-cappi/decea/teste/cappi/cappi3km_nc/2026/11/cappi3km_202611282250.nc";
  assertEquals(path,NationalStormClient.allowedAsset(path,p,B));assertNull(NationalStormClient.allowedAsset(path,p,A));assertNull(NationalStormClient.allowedAsset(path.replace("teste","other"),p,B));assertNull(NationalStormClient.allowedAsset(path+"?x=1",p,B));
  assertTrue(NationalStormClient.parse(json.toString(),NOW+StormTrack.MAX_AGE).isEmpty());
 }
 @Test public void observedStormKeepsExistingPortraitFrame()throws Exception{
  StormTrack t=StormTrack.match(grid(0,false,false),grid(5,false,false),A,B,NOW).get(0);
  Bitmap image=Bitmap.createBitmap(100,120,Bitmap.Config.ARGB_8888);WeatherSatelliteClient.Frame f=WeatherSatelliteClient.Frame.storm(image,t,new InfraredPlan.Scope("PR",-56,-26,-51,-21),"decea","teste","Paraná");
  try{assertTrue(f.isStorm());assertTrue(f.isRadar());assertTrue(f.validAt(NOW));assertFalse(f.validAt(NOW+StormTrack.MAX_AGE));TvBroadcastInfoView v=TvBroadcastInfoView.satellite(RuntimeEnvironment.getApplication(),ArgosMapFrames.from(f),"");assertTrue(v.mapSpace>0);assertTrue(v.getContentDescription().toString().contains("NÚCLEO INTENSO OBSERVADO"));assertTrue(v.getContentDescription().toString().contains("Paraná"));}finally{f.close();}
 }
}
