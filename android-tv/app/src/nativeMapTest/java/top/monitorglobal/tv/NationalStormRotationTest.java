package top.monitorglobal.tv;
import java.util.*;
import org.junit.Test;
import static org.junit.Assert.*;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
@RunWith(RobolectricTestRunner.class) @Config(sdk=35)
public class NationalStormRotationTest {
 private NationalStormClient.Pair pair(String radar){return new NationalStormClient.Pair(radar,"decea",1200000,600000,new double[]{-50,-25,-44,-20});}
 @Test public void rotationWrapsWithoutRepeatingWithinBatch(){
  List<NationalStormClient.Pair> input=Arrays.asList(pair("c"),pair("a"),pair("b"),pair("d"));
  List<NationalStormClient.Pair> batch=NationalStormClient.rotation(input,"decea/c",3);
  assertEquals(3,batch.size());assertEquals("decea/d",batch.get(0).key());assertEquals("decea/a",batch.get(1).key());assertEquals("decea/b",batch.get(2).key());
  assertEquals(1,NationalStormClient.rotation(Collections.singletonList(pair("x")),"decea/x",3).size());
  assertTrue(NationalStormClient.rotation(Collections.emptyList(),"",3).isEmpty());
 }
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
