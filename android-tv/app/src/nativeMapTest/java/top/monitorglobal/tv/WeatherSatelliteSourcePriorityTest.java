package top.monitorglobal.tv;
import android.graphics.Bitmap;
import java.util.*;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;
@RunWith(RobolectricTestRunner.class) @Config(sdk=35)
public class WeatherSatelliteSourcePriorityTest {
 private static final long NOW=1800000000000L;
 private WeatherSatelliteClient.Frame frame(WeatherSatelliteClient.Source source,long at){
  Bitmap image=Bitmap.createBitmap(2,2,Bitmap.Config.ARGB_8888);
  return new WeatherSatelliteClient.Frame(image,null,at,WeatherSatelliteSequence.RADAR_REGION,Collections.singletonList(at),source);
 }
 @Test public void primaryReplacesFallbackOnlyWhenComparable(){
  WeatherSatelliteClient.Frame fallback=frame(WeatherSatelliteClient.Source.RAINVIEWER,NOW-60000);
  WeatherSatelliteClient.Frame primary=frame(WeatherSatelliteClient.Source.RADAR,NOW-120000);
  WeatherSatelliteClient.Frame older=frame(WeatherSatelliteClient.Source.RADAR,NOW-20*60000L);
  try{assertTrue(WeatherSatelliteSequence.preferPrimary(fallback,primary));assertFalse(WeatherSatelliteSequence.preferPrimary(fallback,older));assertFalse(WeatherSatelliteSequence.preferPrimary(primary,fallback));}
  finally{fallback.close();primary.close();older.close();}
 }
 @Test public void recentSatelliteSurvivesExpiredRadar(){
  WeatherSatelliteClient.Frame radar=frame(WeatherSatelliteClient.Source.RADAR,NOW-61*60000L),satellite=frame(WeatherSatelliteClient.Source.NASA,NOW-60000);
  radar.alternate=satellite;
  try{assertTrue(WeatherSatelliteSequence.hasValidFrame(radar,NOW));assertSame(satellite,WeatherSatelliteSequence.displayFrame(radar,0,NOW));}
  finally{radar.close();}
 }
 @Test public void validFallbackDoesNotWaitForPrimary(){
  WeatherSatelliteClient.Frame fallback=frame(WeatherSatelliteClient.Source.RAINVIEWER,NOW-60000);
  try{assertFalse(WeatherSatelliteSequence.waitForRadar(fallback,true,false,NOW));}
  finally{fallback.close();}
 }
}
