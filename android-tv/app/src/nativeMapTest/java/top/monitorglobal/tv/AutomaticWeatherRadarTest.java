package top.monitorglobal.tv;
import android.content.Context;
import android.graphics.*;
import android.view.View;
import org.junit.Test;
import static org.junit.Assert.*;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.*;
import java.nio.file.*;
import java.util.*;
import java.time.Instant;
@RunWith(RobolectricTestRunner.class)
@Config(sdk=35,qualifiers="w960dp-h540dp-land-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class AutomaticWeatherRadarTest {
 @Test public void realCatalogAndRadarRenderAreNotLabelledSatellite()throws Exception{
  String catalog=System.getenv("ARGOS_AUTO_RADAR_CATALOG"),file=System.getenv("ARGOS_AUTO_RADAR_FILE");
  if("1".equals(System.getenv("ARGOS_REQUIRE_AUTO_RADAR"))){assertNotNull(catalog);assertNotNull(file);}
  org.junit.Assume.assumeTrue(catalog!=null&&file!=null);
  long at=Instant.parse("2026-11-25T22:10:00Z").toEpochMilli(),now=at+28*60000L;
  String json=new String(Files.readAllBytes(Paths.get(catalog)),java.nio.charset.StandardCharsets.UTF_8);
  NavigableMap<Long,List<RadarMapClient.Item>> parsed=RadarMapClient.parseHistory(json,now);
  assertFalse("Real INPE catalog must be usable by Android parser",parsed.isEmpty());
  assertTrue("Known observation must be found",parsed.containsKey(at));
  RadarCappi grid=RadarCappi.decode(Files.readAllBytes(Paths.get(file)));
  RadarMapClient.Frame observed=new RadarMapClient.Frame(at,Collections.singletonList("Pico do Couto"),Collections.singletonList(grid));
  Context c=RuntimeEnvironment.getApplication();WeatherSatelliteClient client=new WeatherSatelliteClient(c);
  WeatherSatelliteClient.Frame f=null;
  try{
   Bitmap b=RadarMapRender.render(c,client,WeatherSatelliteSequence.RADAR_REGION,observed);
   f=WeatherSatelliteClient.Frame.radar(b,observed,WeatherSatelliteSequence.RADAR_REGION);
   assertTrue(f.isRadar());assertTrue(f.credit().contains("Pico do Couto"));assertTrue(f.validAt(now));assertFalse(f.validAt(at+61*60000L));assertFalse(f.validAt(at-1));
   TvBroadcastInfoView v=TvBroadcastInfoView.satellite(c,f,"");
   assertTrue(v.getContentDescription().toString().contains("RADAR OBSERVADO"));assertTrue(v.getContentDescription().toString().contains("dBZ"));assertFalse(v.getContentDescription().toString().contains("GOES-EAST"));
   v.measure(View.MeasureSpec.makeMeasureSpec(960,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(306,View.MeasureSpec.EXACTLY));v.layout(0,0,960,306);
   v.startPresentation(Math.max(1,android.os.SystemClock.uptimeMillis()),false);
   Bitmap out=Bitmap.createBitmap(960,306,Bitmap.Config.ARGB_8888);
   try{v.draw(new Canvas(out));try(java.io.FileOutputStream o=new java.io.FileOutputStream("/tmp/argos-weather-layout-automatic-radar.png")){assertTrue(out.compress(Bitmap.CompressFormat.PNG,100,o));}}finally{out.recycle();}
  }finally{if(f!=null)f.close();client.close();}
 }
 @Test public void lateRadarGetsPriorityWithoutIndefiniteWaiting(){
  long now=System.currentTimeMillis();
  WeatherSatelliteClient.Frame ir=new WeatherSatelliteClient.Frame(Bitmap.createBitmap(16,16,Bitmap.Config.ARGB_8888),null,now-600000L,WeatherSatelliteSequence.RADAR_REGION,Collections.emptyList());
  WeatherSatelliteClient.Frame radar=WeatherSatelliteClient.Frame.radar(Bitmap.createBitmap(16,16,Bitmap.Config.ARGB_8888),new RadarMapClient.Frame(now-300000L,Collections.singletonList("São Roque"),Collections.emptyList()),WeatherSatelliteSequence.RADAR_REGION);
  try{
   assertTrue(WeatherSatelliteSequence.waitForRadar(ir,true,false,now));
   assertTrue(WeatherSatelliteSequence.waitForRadar(null,true,false,now));
   assertFalse(WeatherSatelliteSequence.waitForRadar(ir,false,false,now));
   assertFalse(WeatherSatelliteSequence.waitForRadar(ir,true,true,now));
   assertFalse(WeatherSatelliteSequence.waitForRadar(radar,true,false,now));
  }finally{ir.close();radar.close();}
 }
 @Test public void rainViewerFallbackUsesOnlyRecentObservedFramesAndOwnIdentity()throws Exception{
  long now=System.currentTimeMillis(),seconds=now/1000-600;
  org.json.JSONObject data=new org.json.JSONObject().put("host",RainViewerTvRadar.HOST);
  org.json.JSONArray past=new org.json.JSONArray().put(new org.json.JSONObject().put("time",seconds).put("path","/v2/radar/abc123")).put(new org.json.JSONObject().put("time",seconds+10000).put("path","/v2/radar/future")).put(new org.json.JSONObject().put("time",seconds+1).put("path","/v2/radar/../bad"));
  data.put("radar",new org.json.JSONObject().put("past",past));
  RainViewerTvRadar.Stamp stamp=RainViewerTvRadar.newest(data.toString(),now);assertNotNull(stamp);assertEquals(seconds*1000,stamp.at);assertEquals(RainViewerTvRadar.HOST+"/v2/radar/abc123/256/5/11/18/2/0_0.png",RainViewerTvRadar.tile(stamp,11,18));
  assertNull(RainViewerTvRadar.newest(data.toString(),now+70*60000L));
  assertEquals(Color.BLUE,RainViewerTvRadar.overlayPixel(Color.BLUE,Color.TRANSPARENT));
  assertEquals(RainViewerTvRadar.MISSING,RainViewerTvRadar.overlayPixel(Color.BLUE,Color.BLACK));
  WeatherSatelliteClient.Frame f=WeatherSatelliteClient.Frame.rainViewer(Bitmap.createBitmap(32,32,Bitmap.Config.ARGB_8888),stamp.at,WeatherSatelliteSequence.RADAR_REGION);
  try{assertTrue(f.isRadar());assertTrue(f.isRainViewer());assertTrue(f.validAt(now));assertEquals("RAINVIEWER",f.radarSource());assertTrue(f.credit().contains("rainviewer.com"));assertFalse(f.validAt(now+70*60000L));
   TvBroadcastInfoView v=TvBroadcastInfoView.satellite(RuntimeEnvironment.getApplication(),f,"");assertTrue(v.getContentDescription().toString().contains("RainViewer"));assertFalse(v.getContentDescription().toString().contains("INPE"));
  }finally{f.close();}
 }
 @Test public void infraredFallbackRetainsSeparateIdentity(){
  long now=System.currentTimeMillis();Bitmap b=Bitmap.createBitmap(32,32,Bitmap.Config.ARGB_8888);
  WeatherSatelliteClient.Frame f=new WeatherSatelliteClient.Frame(b,null,now-20*60000L,InfraredPlan.SOUTHEAST,Collections.emptyList(),WeatherSatelliteClient.Source.REALEARTH);
  try{assertFalse(f.isRadar());assertTrue(f.validAt(now));assertTrue(f.credit().contains("NOAA"));TvBroadcastInfoView v=TvBroadcastInfoView.satellite(RuntimeEnvironment.getApplication(),f,"");assertTrue(v.getContentDescription().toString().contains("GOES-EAST"));assertFalse(v.getContentDescription().toString().contains("RADAR OBSERVADO"));}finally{f.close();}
 }
}
