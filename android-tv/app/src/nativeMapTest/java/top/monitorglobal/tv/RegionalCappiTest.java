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

 private static JSONObject item(String owner,String radar,String time,String stamp,double[] bounds)throws Exception{
  String href="https://data.inpe.br/bdc/data/br-weather-radar-cappi/"+owner+"/"+radar+
   "/cappi/cappi3km_nc/2026/12/cappi3km_"+stamp+".nc";
  return new JSONObject().put("collection",RadarMapClient.COLLECTION).put("bbox",new JSONArray(bounds))
   .put("properties",new JSONObject().put("owner",owner).put("radar",radar).put("datetime",time))
   .put("assets",new JSONObject().put("cappi3km",new JSONObject().put("href",href)));
 }
}
