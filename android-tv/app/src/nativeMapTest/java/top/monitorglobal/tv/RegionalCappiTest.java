package top.monitorglobal.tv;

import java.time.Instant;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=35)
public class RegionalCappiTest {
 private static final InfraredPlan.Scope PORTO_ALEGRE=new InfraredPlan.Scope("RS",-52,-31,-50,-29);
 private static final long NOW=Instant.parse("2026-12-14T04:20:00Z").toEpochMilli();

 @Test public void findsRecentCappiFromDifferentOperatorsInTheAlertArea()throws Exception{
  JSONArray features=new JSONArray()
   .put(item("sdcsc","ararangua","2026-12-14T04:10:00Z","202612140410",new double[]{-52,-31,-50,-29}))
   .put(item("decea","cangucu","2026-12-14T03:30:00Z","202612140330",new double[]{-55,-34,-50,-29}))
   .put(item("decea","cangucu","2026-12-14T03:10:00Z","202612140310",new double[]{-55,-34,-50,-29}))
   .put(item("decea","gama","2026-12-14T04:15:00Z","202612140415",new double[]{-50,-18,-45,-13}))
   .put(item("decea","cangucu","2026-12-14T04:19:00Z","202612140415",new double[]{-55,-34,-50,-29}));
  String json=new JSONObject().put("type","FeatureCollection").put("features",features).toString();
  List<RadarMapClient.RegionalItem> frames=RadarMapClient.regionalItems(json,PORTO_ALEGRE,NOW);
  assertEquals(2,frames.size());
  assertEquals("ararangua",frames.get(0).radar);
  assertEquals("cangucu",frames.get(1).radar);
 }

 @Test public void coverageUsesActualCellsAndRejectsHolesInTheAlertArea(){
  assertEquals(25,RadarMapClient.regionalCoverage(PORTO_ALEGRE,(lat,lon)->0));
  assertEquals(0,RadarMapClient.regionalCoverage(PORTO_ALEGRE,(lat,lon)->lon>-51?25:Float.NaN));
  assertEquals(1,RadarMapClient.regionalCoverage(PORTO_ALEGRE,(lat,lon)->lon==-51&&lat==-30?25:Float.NaN));
  assertEquals(15,RadarMapClient.regionalCoverage(PORTO_ALEGRE,(lat,lon)->lon>=-51?25:Float.NaN));
 }

 @Test public void acceptsPartialPicoDoCoutoCoverageForItauna()throws Exception{
  InfraredPlan.Scope itauna=new InfraredPlan.Scope("MG",-45.22,-20.66,-43.92,-19.49);
  long at=Instant.parse("2026-12-14T23:04:00Z").toEpochMilli();
  JSONArray frames=new JSONArray().put(item("decea","picocouto","2026-12-14T22:40:00Z","202612142240",
   new double[]{-45.7681642,-24.6830012,-40.8459284,-20.1923006}));
  assertEquals(1,RadarMapClient.regionalItems(new JSONObject().put("type","FeatureCollection")
   .put("features",frames).toString(),itauna,at).size());
  RadarCappi grid=RadarCappi.sampledGrid(new double[]{-20.9,-20.3},new double[]{-44.8,-43.5},
   new float[]{30,35,25,Float.NaN});
  assertTrue(grid.hasLocalReturns(itauna));
  assertFalse(grid.hasLocalReturns(new InfraredPlan.Scope("MG",-45.22,-20.1,-43.92,-19.49)));
 }

 private static JSONObject item(String owner,String radar,String time,String stamp,double[] bounds)throws Exception{
  String href="https://data.inpe.br/bdc/data/br-weather-radar-cappi/"+owner+"/"+radar+
   "/cappi/cappi3km_nc/2026/12/cappi3km_"+stamp+".nc";
  return new JSONObject().put("collection",RadarMapClient.COLLECTION).put("bbox",new JSONArray(bounds))
   .put("properties",new JSONObject().put("owner",owner).put("radar",radar).put("datetime",time))
   .put("assets",new JSONObject().put("cappi3km",new JSONObject().put("href",href)));
 }
}
