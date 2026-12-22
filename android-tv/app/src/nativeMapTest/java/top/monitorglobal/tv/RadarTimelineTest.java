package top.monitorglobal.tv;
import org.junit.Test;
import static org.junit.Assert.*;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import java.time.*;
import java.util.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=35)
public class RadarTimelineTest {
 private static final long NOW=Instant.parse("2026-11-25T22:45:00Z").toEpochMilli();
 @Test public void actualTimesSortedDeduplicatedAndBounded(){
  RadarTimeline t=new RadarTimeline();
  long a=NOW-42*60000L,b=NOW-27*60000L,c=NOW-12*60000L;
  t.set(Arrays.asList(c,a,b,a,NOW+1,NOW-181*60000L),NOW);
  assertEquals(3,t.size());assertEquals(c,t.current());
  assertEquals(a,t.oldest());assertEquals(a,t.previous());
  assertEquals(b,t.next());assertEquals(c,t.next());assertTrue(t.atEnd());assertEquals(c,t.next());
  assertEquals(b,t.previous());assertEquals(c,t.newest());
  assertFalse(t.select(a+60000L));assertTrue(t.select(a));assertEquals(a,t.current());
  t.clear();assertEquals(0,t.current());
 }
 // O catalogo STAC do radar antigo saiu do sistema (ordem do
 // Helber, 2026-12-22): sem agrupamento de assets para testar.
 // O que fica e a honestidade regional sobre a grade amostrada.
 @Test public void regionalUnknownDoesNotBecomeZeroRain(){
  // Grade cobrindo a Liberdade so com celulas sem dado (NaN):
  // desconhecido nunca vira chuva zero.
  RadarGrid unknown=RadarGrid.sampledGrid(
   new double[]{-24,-23},new double[]{-47,-46},
   new float[]{Float.NaN,Float.NaN,Float.NaN,Float.NaN});
  String result=RadarRegion.describe(unknown,NOW-60000L,
   "RainViewer · rainviewer.com · cobertura parcial possível",
   RadarRegion.POINTS[1],NOW);
  assertTrue(result.contains("Liberdade"));assertTrue(result.contains("Refletividade indisponível"));
  assertTrue(result.contains("mm/h indisponível"));assertTrue(result.contains("RainViewer"));assertTrue(result.contains("há 1 min"));
  assertTrue(RadarRegion.describe(null,NOW,"RainViewer",
   RadarRegion.POINTS[0],NOW).contains("Radar indisponível"));
 }
 @Test public void regionalEchoReportsReflectivityNotRainRate(){
  RadarGrid echo=RadarGrid.sampledGrid(
   new double[]{-24,-23},new double[]{-47,-46},
   new float[]{40f,40f,40f,40f});
  String result=RadarRegion.describe(echo,NOW-60000L,
   "RainViewer · mosaico de radar observado · cobertura parcial",
   RadarRegion.POINTS[1],NOW);
  assertTrue(result.contains("40,0 dBZ"));
  assertTrue(result.contains("não chuva medida"));
  assertTrue(result.contains("mm/h indisponível"));
 }
}
