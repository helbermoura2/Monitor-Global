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
import java.util.*;
@RunWith(RobolectricTestRunner.class)
@Config(sdk=35,qualifiers="w960dp-h540dp-land-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class AutomaticWeatherRadarTest {
 @Test public void sampledRadarRenderIsNotLabelledSatellite()throws Exception{
  // Catalogo/arquivo do radar antigo sairam do sistema (Helber,
  // 2026-12-22): o eco amostrado RainViewer renderiza e se rotula
  // radar observado, nunca satelite/GOES.
  long at=System.currentTimeMillis()-28*60000L,now=at+28*60000L;
  int n=21;double[] lat=new double[n],lon=new double[n];
  float[] dbz=new float[n*n];
  for(int i=0;i<n;i++){lat[i]=-27+i*.45;lon[i]=-50+i*.5;}
  for(int y=0;y<n;y++)for(int x=0;x<n;x++)
   dbz[y*n+x]=(x>=7&&x<=13&&y>=7&&y<=13)?45f:0f;
  RadarGrid grid=RadarGrid.sampledGrid(lat,lon,dbz);
  Context c=RuntimeEnvironment.getApplication();
  WeatherSatelliteClient client=new WeatherSatelliteClient(c);
  WeatherSatelliteClient.Frame f=null;
  try{
   Bitmap b=RadarMapRender.render(client,
    WeatherSatelliteSequence.RADAR_REGION,grid::sample,Bitmap.createBitmap(1024,WeatherSatelliteSequence.RADAR_REGION.height,Bitmap.Config.ARGB_8888),Collections.emptyList());
   f=WeatherSatelliteClient.Frame.rainViewer(b,at,
    WeatherSatelliteSequence.RADAR_REGION);
   assertTrue(f.isRadar());assertTrue(f.credit().contains("RainViewer"));
   assertTrue(f.validAt(now));assertFalse(f.validAt(at+61*60000L));
   assertFalse(f.validAt(at-1));
   TvBroadcastInfoView v=TvBroadcastInfoView.satellite(c,ArgosMapFrames.from(f),"");
   assertTrue(v.getContentDescription().toString().contains("RADAR OBSERVADO"));
   assertTrue(v.getContentDescription().toString().contains("RainViewer"));
   assertFalse(v.getContentDescription().toString().contains("GOES-EAST"));
   v.measure(View.MeasureSpec.makeMeasureSpec(960,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(306,View.MeasureSpec.EXACTLY));v.layout(0,0,960,306);
   v.startPresentation(Math.max(1,android.os.SystemClock.uptimeMillis()),false);
   Bitmap out=Bitmap.createBitmap(960,306,Bitmap.Config.ARGB_8888);
   try{v.draw(new Canvas(out));try(java.io.FileOutputStream o=new java.io.FileOutputStream("/tmp/argos-weather-layout-automatic-radar.png")){assertTrue(out.compress(Bitmap.CompressFormat.PNG,100,o));}}finally{out.recycle();}
  }finally{if(f!=null)f.close();client.close();}
 }
 @Test public void lateRadarGetsPriorityWithoutIndefiniteWaiting(){
  long now=System.currentTimeMillis();
  WeatherSatelliteClient.Frame ir=new WeatherSatelliteClient.Frame(Bitmap.createBitmap(16,16,Bitmap.Config.ARGB_8888),null,now-600000L,WeatherSatelliteSequence.RADAR_REGION,Collections.emptyList());
  WeatherSatelliteClient.Frame radar=WeatherSatelliteClient.Frame.rainViewer(Bitmap.createBitmap(16,16,Bitmap.Config.ARGB_8888),now-300000L,WeatherSatelliteSequence.RADAR_REGION);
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
   TvBroadcastInfoView v=TvBroadcastInfoView.satellite(RuntimeEnvironment.getApplication(),ArgosMapFrames.from(f),"");assertTrue(v.getContentDescription().toString().contains("RainViewer"));assertFalse(v.getContentDescription().toString().contains("INPE"));
  }finally{f.close();}
 }
 private static WeatherSatelliteClient.Frame base(InfraredPlan.Scope scope,long at){WeatherSatelliteClient.Frame f=new WeatherSatelliteClient.Frame(Bitmap.createBitmap(1024,scope.height,Bitmap.Config.ARGB_8888),null,at,scope,Collections.singletonList(at));f.imageryBase=true;return f;}
  // Render le tile 512 em zoom nativo; a fixture acompanha o
  // tamanho real da fonte (asserts de cobertura/cor intactos).
  private static byte[] tilePng(int color)throws Exception{Bitmap b=Bitmap.createBitmap(RainViewerTvRadar.TILE,RainViewerTvRadar.TILE,Bitmap.Config.ARGB_8888);b.eraseColor(color);
  try(java.io.ByteArrayOutputStream out=new java.io.ByteArrayOutputStream()){assertTrue(b.compress(Bitmap.CompressFormat.PNG,100,out));return out.toByteArray();}finally{b.recycle();}
 }
 @Test public void rainViewerRenderRequiresCoverageAndPreservesScope()throws Exception{
  Context c=RuntimeEnvironment.getApplication();WeatherSatelliteClient geography=new WeatherSatelliteClient(c);
  InfraredPlan.Scope scope=WeatherSatelliteSequence.RADAR_REGION;long now=System.currentTimeMillis();
  RainViewerTvRadar.Stamp stamp=new RainViewerTvRadar.Stamp(now-600000,"/v2/radar/test");
  byte[] empty=tilePng(Color.TRANSPARENT),echo=tilePng(0xff3388ff),opaque=tilePng(Color.BLACK);
  RainViewerTvRadar available=new RainViewerTvRadar((url,limit,deadline)->url.contains("/coverage/")?empty:echo);
  RainViewerTvRadar uncovered=new RainViewerTvRadar((url,limit,deadline)->url.contains("/coverage/")?opaque:echo);
  try{
   Bitmap map=available.frameAt(geography,scope,stamp,android.os.SystemClock.elapsedRealtime()+30000,base(scope,stamp.at),Collections.emptyList()).image;
   try{assertEquals(InfraredPlan.WIDTH,map.getWidth());assertEquals(scope.height,map.getHeight());int colored=0;for(int y=20;y<map.getHeight();y+=20)for(int x=20;x<map.getWidth();x+=20)if(map.getPixel(x,y)==0xff3388ff)colored++;assertTrue("Observed color survives cartography",colored>100);}finally{map.recycle();}
   try{uncovered.frameAt(geography,scope,stamp,android.os.SystemClock.elapsedRealtime()+30000,base(scope,stamp.at),Collections.emptyList()).image;fail("Uncovered radar must not appear as observed rain");}catch(java.io.IOException expected){assertTrue(expected.getMessage().contains("Cobertura"));}
  }finally{available.close();uncovered.close();geography.close();}
 }
 @Test public void infraredFallbackRetainsSeparateIdentity(){
  long now=System.currentTimeMillis();Bitmap b=Bitmap.createBitmap(32,32,Bitmap.Config.ARGB_8888);
  WeatherSatelliteClient.Frame f=new WeatherSatelliteClient.Frame(b,null,now-20*60000L,InfraredPlan.SOUTHEAST,Collections.emptyList(),WeatherSatelliteClient.Source.REALEARTH);
  try{assertFalse(f.isRadar());assertTrue(f.validAt(now));assertTrue(f.credit().contains("NOAA"));TvBroadcastInfoView v=TvBroadcastInfoView.satellite(RuntimeEnvironment.getApplication(),ArgosMapFrames.from(f),"");assertTrue(v.getContentDescription().toString().contains("GOES-EAST"));assertFalse(v.getContentDescription().toString().contains("RADAR OBSERVADO"));}finally{f.close();}
 }
 @Test public void forecastInsetUsesRadarOnlyWhenTargetIsCovered()throws Exception{
  Context c=RuntimeEnvironment.getApplication();
  InfraredPlan.Scope scope=new InfraredPlan.Scope("PR",-49.92,-26.08,-48.62,-24.78);
  long at=System.currentTimeMillis()/1000-300;
  byte[] metadata=("{\"host\":\""+RainViewerTvRadar.HOST+"\",\"radar\":{\"past\":[{\"time\":"+at+",\"path\":\"/v2/radar/test\"}]}}").getBytes(java.nio.charset.StandardCharsets.UTF_8);
  byte[] transparent=tilePng(Color.TRANSPARENT),echo=tilePng(Color.BLUE),missing=tilePng(Color.BLACK);
  try(WeatherSatelliteClient geography=new WeatherSatelliteClient(c);
      RainViewerTvRadar available=new RainViewerTvRadar((url,limit,deadline)->url.equals(RainViewerTvRadar.META)?metadata:url.contains("/coverage/")?transparent:echo);
      RainViewerTvRadar unavailable=new RainViewerTvRadar((url,limit,deadline)->url.equals(RainViewerTvRadar.META)?metadata:url.contains("/coverage/")?missing:echo)){
   try(WeatherSatelliteClient.Frame radar=available.local(geography,scope,30000,base(scope,at*1000),Collections.emptyList())){
    assertNotNull(radar);assertSame(scope,radar.scope);assertEquals(at*1000,radar.at);
    TvBroadcastInfoView observed=TvBroadcastInfoView.stormForecast(c,"GRANIZO POSSÍVEL","Previsão ICON",scope,ArgosMapFrames.from(radar),ArgosBannerConfig.defaults(c));
    TvBroadcastInfoView forecastOnly=TvBroadcastInfoView.stormForecast(c,"GRANIZO POSSÍVEL","Previsão ICON",scope,null,ArgosBannerConfig.defaults(c));
    assertEquals(observed.mapSpace,forecastOnly.mapSpace);
    assertTrue(observed.getContentDescription().toString().contains("Radar observado RainViewer"));
    assertTrue(forecastOnly.getContentDescription().toString().contains("Sem imagem recente no ponto"));
   }
   try{unavailable.local(geography,scope,30000,base(scope,at*1000),Collections.emptyList());fail("Radar sem cobertura do ponto");}
   catch(java.io.IOException expected){assertTrue(expected.getMessage().contains("Ponto fora da cobertura"));}
  }
 }
}
