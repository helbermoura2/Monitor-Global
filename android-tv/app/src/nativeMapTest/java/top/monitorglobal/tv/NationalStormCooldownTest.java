package top.monitorglobal.tv;
import org.junit.Test;
import static org.junit.Assert.*;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
@RunWith(RobolectricTestRunner.class) @Config(sdk=35)
public class NationalStormCooldownTest {
 @Test public void radarCooldownDoesNotBlockOtherRegions(){
  long now=1800000000000L;
  assertTrue(StormMonitor.canNotify(now,now-10*60000L,0));
  assertFalse(StormMonitor.canNotify(now,now-10*60000L,now-10*60000L));
  assertFalse(StormMonitor.canNotify(now,now-60000L,0));
  assertTrue(StormMonitor.canNotify(now,now-3600000L,now-3600000L));
 }
 @Test public void hailIndicatorRequiresTwoHighReflectivityObservations(){
  StormTrack.Cell a=new StormTrack.Cell(),b=new StormTrack.Cell();a.lat=-23;a.lon=-46;b.lat=-23.01;b.lon=-46.01;a.peak=59;b.peak=65;
  assertFalse(new StormTrack(a,b,600000,1200000).hailPossible());
  a.peak=60;assertTrue(new StormTrack(a,b,600000,1200000).hailPossible());
  b.peak=59;assertFalse(new StormTrack(a,b,600000,1200000).hailPossible());
 }
}
