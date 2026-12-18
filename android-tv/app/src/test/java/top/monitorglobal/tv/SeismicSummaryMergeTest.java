package top.monitorglobal.tv;
import org.junit.Test;import static org.junit.Assert.*;import java.util.*;
public class SeismicSummaryMergeTest {
 private final long now=1800000000000L;
 private Alert kuril(String version,double mag,String population,String nearby,String contextVersion){
  Alert a=new Alert("USGS:kuril","earthquake",version,"M7,2 · Ilhas Curilas","Profundidade: 50 km · USGS","earthquake",now,now-60000,true);
  a.catalog="USGS";a.provider="USGS";a.magnitude=mag;a.depth=50;
  a.populationSummary=population;a.nearbySummary=nearby;a.contextVersion=contextVersion;
  return a;
 }
 @Test public void pendingContextRefreshesSilentlyWithoutNewNotification(){
  AlertTracker tracker=new AlertTracker();
  tracker.accept(List.of(),true,true,now);
  Alert first=kuril("v1",7.2,"Estimativa de população em consulta",
   "Cidades de referência em consulta","ctx-pending");
  assertEquals(1,tracker.accept(List.of(first),true,true,now).size());
  assertTrue(tracker.contextUpdates.isEmpty());
  // Same version, enrichment finished: no new alert, one silent update.
  Alert enriched=kuril("v1",7.2,"ESTIMATIVA · População potencialmente exposta: ~12.000",
   "Cidades de referência próximas · USGS/GeoNames: Nemuro — 280 km","ctx-ready");
  assertTrue(tracker.accept(List.of(enriched),true,true,now+30000).isEmpty());
  assertEquals(1,tracker.contextUpdates.size());
  assertTrue(tracker.contextUpdates.get(0).nearbySummary.contains("Nemuro"));
  // Repeating the same snapshot does not refresh again.
  assertTrue(tracker.accept(List.of(enriched),true,true,now+60000).isEmpty());
  assertTrue(tracker.contextUpdates.isEmpty());
 }
 @Test public void revisionBornPendingKeepsLastRealSummaries(){
  AlertTracker tracker=new AlertTracker();
  tracker.accept(List.of(),true,true,now);
  Alert ready=kuril("v1",7.2,"ESTIMATIVA · População: ~12.000",
   "Cidades de referência próximas: Nemuro — 280 km","ctx-ready");
  assertEquals(1,tracker.accept(List.of(ready),true,true,now).size());
  Alert revision=kuril("v2",7.0,"Estimativa de população em consulta",
   "Cidades de referência em consulta","ctx-pending");
  List<Alert> notices=tracker.accept(List.of(revision),true,true,now+30000);
  assertEquals(1,notices.size());
  assertTrue(notices.get(0).populationSummary.contains("12.000"));
  assertTrue(notices.get(0).nearbySummary.contains("Nemuro"));
 }
 @Test public void honestUnavailableAfterPendingStillRefreshesOnce(){
  AlertTracker tracker=new AlertTracker();
  tracker.accept(List.of(),true,true,now);
  tracker.accept(List.of(kuril("v1",7.2,"Estimativa de população em consulta",
   "Cidades de referência em consulta","ctx-pending")),true,true,now);
  Alert unavailable=kuril("v1",7.2,"Estimativa de população indisponível",
   "Cidades de referência indisponíveis","ctx-unavailable");
  assertTrue(tracker.accept(List.of(unavailable),true,true,now+30000).isEmpty());
  assertEquals(1,tracker.contextUpdates.size());
  assertTrue(tracker.contextUpdates.get(0).populationSummary.endsWith("indisponível"));
 }
 @Test public void applyUpdateNeverDowngradesRealData(){
  Alert shown=kuril("v1",7.2,"ESTIMATIVA · População: ~12.000",
   "Cidades de referência próximas: Nemuro — 280 km","ctx-ready");
  Alert worse=kuril("v1",7.2,"Estimativa de população indisponível",
   "Cidades de referência em consulta","ctx-worse");
  assertFalse(SeismicSummaryMerge.applyUpdate(shown,worse));
  assertTrue(shown.populationSummary.contains("12.000"));
  assertTrue(shown.nearbySummary.contains("Nemuro"));
 }
}
