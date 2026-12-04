package top.monitorglobal.tv;
import java.util.*;
import org.json.*;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class) @Config(sdk=35)
public class NationalStormPriorityTest {
 private static final long NOW=1800000000000L;
 private NationalStormClient.Pair pair(String name,double west){
  return new NationalStormClient.Pair(name,"decea",NOW-600000,NOW-1200000,new double[]{west,-25,west+3,-20});
 }
 private JSONObject sample(double lat,double lon,int code,long at,String agreement)throws Exception{
  return new JSONObject().put("lat",lat).put("lon",lon).put("validHours",6)
    .put("signals",new JSONArray().put(new JSONObject().put("at",at).put("code",code).put("agreement",agreement)
     .put("hailModels",new JSONArray().put("icon_seamless"))));
 }
 private JSONObject root(long at,JSONArray samples)throws Exception{
  return new JSONObject().put("forecast",new JSONObject().put("at",at).put("status","partial").put("total",70).put("samples",samples));
 }
 @Test public void forecastScoresOnlyFreshGeographicSignals()throws Exception{
  JSONArray samples=new JSONArray().put(sample(-22,-48,96,NOW+3600000,"both"))
    .put(sample(-22,-55,95,NOW+3600000,"single")).put(sample(-22,-65,99,NOW+8*3600000L,"both"));
  NationalStormClient.Forecast f=NationalStormClient.forecast(root(NOW-60000,samples),NOW);
  assertEquals(3,f.valid);assertEquals(70,f.total);
  assertTrue(f.coverage().contains("2 com sinal de trovoada, 1 com possibilidade de granizo"));
  assertTrue(NationalStormClient.riskScore(pair("a",-50),f)>NationalStormClient.riskScore(pair("b",-56),f));
  assertEquals(0,NationalStormClient.riskScore(pair("c",-66),f));
  assertTrue(NationalStormClient.forecast(root(NOW-5*3600000L,samples),NOW).risks.isEmpty());
 }
 @Test public void scanReportsForecastWhenRadarIsUnavailable()throws Exception{
  JSONObject data=root(NOW-60000,new JSONArray().put(sample(-22,-48,96,NOW+3600000,"both")))
   .put("policy","national-meteo-v1").put("tracking","catalogue-only")
   .put("radar",new JSONObject().put("status","unavailable"));
  try(NationalStormClient client=new NationalStormClient(null,(url,limit,deadline)->data.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8))){
   NationalStormClient.Scan scan=client.scan(NOW,"");
   assertNull(scan.frame);
   assertEquals("ICON",scan.forecast.risks.get(0).models);
   assertEquals(NOW+3600000,scan.forecast.risks.get(0).at);
   assertTrue(scan.status.contains("1 com possibilidade de granizo"));
   assertTrue(scan.status.contains("catálogo de radar indisponível"));
  }
 }
 @Test public void priorityNeverStarvesOrdinaryRadarRotation()throws Exception{
  List<NationalStormClient.Pair> pairs=new ArrayList<>();
  for(int i=0;i<16;i++)pairs.add(pair(String.format(Locale.ROOT,"%02d",i),-72+i*2));
  NationalStormClient.Forecast forecast=NationalStormClient.forecast(root(NOW-60000,new JSONArray().put(sample(-22,-48,99,NOW+3600000,"both")).put(sample(-22,-44,96,NOW+3600000,"both"))),NOW);
  String cursor="";Set<String> seen=new HashSet<>();boolean priority=false;
  for(int round=0;round<3;round++){
   List<NationalStormClient.Candidate> plan=NationalStormClient.plan(pairs,cursor,forecast);
   assertTrue(plan.size()<=8);Set<String> batch=new HashSet<>();int regular=0;
   for(NationalStormClient.Candidate c:plan){assertTrue(batch.add(c.pair.key()));if(c.regular){cursor=c.pair.key();regular++;seen.add(cursor);}else{priority=true;assertTrue(NationalStormClient.riskScore(c.pair,forecast)>0);}}
   assertEquals(6,regular);
  }
  assertTrue(priority);assertEquals(pairs.size(),seen.size());
 }
}
