package top.monitorglobal.tv;

import android.graphics.Bitmap;
import org.junit.Test;
import static org.junit.Assert.*;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.*;
import java.nio.file.*;
import java.util.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=35)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class WeatherPredictionMapTest {
 private void requireFixtures(String... keys){
  for(String key:keys){String v=System.getenv(key);if("1".equals(System.getenv("ARGOS_REQUIRE_WEATHER_FIXTURES")))assertNotNull(key,v);org.junit.Assume.assumeTrue("External fixture not supplied: "+key,v!=null);}
 }
 /**
  * Par amostrado com translacao conhecida dx=6, dy=-3 (mesmos
  * eixos, como os tiles RainViewer de dois instantes). Os
  * fixtures NetCDF do radar antigo sairam com o cliente apagado
  * (ordem do Helber, 2026-12-22); os asserts sao os mesmos.
  */
 private static RadarGrid[] translatedPair(){
  int n=500;double[] lat=new double[n],lon=new double[n];
  for(int i=0;i<n;i++){lat[i]=-27+i*.02;lon[i]=-54+i*.032;}
  float[] older=new float[n*n],newer=new float[n*n];
  Random random=new Random(20261222L);
  for(int i=0;i<older.length;i++)older[i]=20f+random.nextInt(41);
  for(int y=0;y<n;y++)for(int x=0;x<n;x++){
   int sy=y+3,sx=x-6;
   newer[y*n+x]=(sy<n&&sx>=0)?older[sy*n+sx]:20f+random.nextInt(41);
  }
  return new RadarGrid[]{
   RadarGrid.sampledGrid(lat,lon,older),
   RadarGrid.sampledGrid(lat.clone(),lon.clone(),newer)};
 }
 @Test public void knownTranslationAndDerivedEcho(){
  long now=1800000000000L,a=now-20*60000L,b=now-10*60000L;
  RadarGrid[] pair=translatedPair();
  RadarGrid old=pair[0],latest=pair[1];
  RadarNowcast.Motion m=RadarNowcast.estimate(old,latest,a,b);
  assertNotNull("Known translated sampled pair",m);assertEquals(6,m.dx);assertEquals(-3,m.dy);
  assertEquals(latest.at(159,132),RadarNowcast.extrapolate(latest,m,150,150,30,now),0.0001f);
  assertTrue(Float.isNaN(RadarNowcast.extrapolate(latest,m,0,0,30,now)));
  List<WeatherPredictionMap.Echo> result=WeatherPredictionMap.derive(old,latest,a,b);
  assertFalse("Par coerente deriva eco previsto",result.isEmpty());
  assertEquals("RainViewer",result.get(0).radar);
  assertTrue(result.get(0).motion.matched>=4);
  assertTrue(Float.isNaN(WeatherPredictionMap.sample(result,90,180,30,now)));
  assertTrue(Float.isNaN(WeatherPredictionMap.sample(result,-22,-43,30,b+31*60000L)));
  // Eixos diferentes nao sao o mesmo radar: sem deriva inventada
  // (antes a guarda era o nome da estacao do radar antigo).
  int n=500;double[] lat=new double[n],lon=new double[n];
  float[] values=new float[n*n];Arrays.fill(values,40f);
  for(int i=0;i<n;i++){lat[i]=-27+i*.02;lon[i]=-53+i*.032;}
  RadarGrid other=RadarGrid.sampledGrid(lat,lon,values);
  assertTrue(WeatherPredictionMap.derive(old,other,a,b).isEmpty());
  assertTrue(WeatherPredictionMap.derive(null,latest,a,b).isEmpty());
  assertTrue(WeatherPredictionMap.derive(old,null,a,b).isEmpty());
 }
 @Test public void forecastDrawsOnlyPublishedPointSamples()throws Exception{
  requireFixtures("ARGOS_FORECAST_TIME","ARGOS_FORECAST_FIXTURE");
  long fetched=Long.parseLong(System.getenv("ARGOS_FORECAST_TIME"));
  RegionalForecast.Data data=RegionalForecast.parse(new String(Files.readAllBytes(Paths.get(System.getenv("ARGOS_FORECAST_FIXTURE"))),java.nio.charset.StandardCharsets.UTF_8),fetched);
  WeatherSatelliteClient geo=new WeatherSatelliteClient(RuntimeEnvironment.getApplication());
  Bitmap bitmap=null;
  try{
   bitmap=WeatherPredictionMap.numerical(geo,InfraredPlan.SOUTHEAST,data,6);
   assertEquals(1024,bitmap.getWidth());assertEquals(InfraredPlan.SOUTHEAST.height,bitmap.getHeight());
   for(RegionalForecast.Point p:data.points){int x=Math.round(InfraredPlan.SOUTHEAST.x(p.lon)),y=Math.round(InfraredPlan.SOUTHEAST.y(p.lat));assertNotEquals(0xff101719,bitmap.getPixel(x,y));}
  }finally{if(bitmap!=null)bitmap.recycle();geo.close();}
 }
}
