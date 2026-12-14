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
 private JSONObject metar(String station,double lon,double lat,long age,String weather)throws Exception{
  return new JSONObject().put("icaoId",station).put("lon",lon).put("lat",lat)
   .put("obsTime",(NOW-age)/1000).put("wxString",weather);
 }
 @Test public void observationsKeepCoverageAndEvidenceDistinct()throws Exception{
  BrazilGeoStates states=BrazilGeoStates.load(org.robolectric.RuntimeEnvironment.getApplication());
  assertNotNull(states);
  List<NationalStormClient.Observation> observations=NationalStormClient.metar(new JSONArray()
   .put(metar("SBCT",-49.17,-25.53,60000,"+TSRAGR"))
   .put(metar("SBMQ",-51.07,.05,60000,"-RA VCTS"))
   .put(metar("SBPJ",-48.36,-10.29,60000,"TS VCSH"))
   .put(metar("SBSP",-46.66,-23.63,60000,"SHGS"))
   .put(metar("SBRJ",-43.16,-22.91,61*60000,"TSGR"))
   .put(metar("SBCY",-56.12,-15.65,10*60000,"TS"))
   .put(metar("SBCY",-56.12,-15.65,60000,"RA")),NOW,states);
  Map<String,NationalStormClient.Phenomenon> byState=new HashMap<>();
  for(NationalStormClient.Observation item:observations)byState.put(item.state.uf,item.kind);
  assertEquals(Map.of("PR",NationalStormClient.Phenomenon.HAIL,"AP",NationalStormClient.Phenomenon.VICINITY_THUNDER,
   "TO",NationalStormClient.Phenomenon.THUNDER),byState);
  JSONObject glm=new JSONObject().put("version",1).put("source","NOAA GOES-19 GLM")
   .put("resolution",.25).put("files",44).put("expected",45).put("start",NOW-16*60000).put("end",NOW-60000)
   .put("cells",new JSONArray().put(new JSONArray().put(-49.125).put(-25.625).put(4))
    .put(new JSONArray().put(-49.125).put(-25.375).put(11)));
  List<NationalStormClient.Observation> lightning=NationalStormClient.lightning(glm,NOW,states);
  assertEquals(1,lightning.size());
  assertEquals(11,lightning.get(0).count);
  assertEquals(NationalStormClient.Phenomenon.LIGHTNING,lightning.get(0).kind);
  assertTrue(NationalStormClient.lightning(glm,NOW+60*60000,states).isEmpty());
 }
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
 @Test public void modeledPotentialRequiresARecentNearbyPoint()throws Exception{
  JSONObject profile=new JSONObject().put("model","icon_seamless").put("cape",1400).put("shear850500",19);
  JSONObject hour=new JSONObject().put("at",NOW+3600000).put("profiles",new JSONArray().put(profile));
  JSONObject point=sample(-25.5,-49.2,95,NOW+3600000,"single").put("potential",new JSONArray().put(hour));
  NationalStormClient.Forecast forecast=NationalStormClient.forecast(root(NOW-1000,new JSONArray().put(point)),NOW);
  NationalStormClient.Potential close=forecast.nearbyPotential(-25.4,-49.1,NOW);
  assertNotNull(close);
  assertEquals("ICON",close.models);
  assertTrue(close.label().contains("POTENCIAL SEVERO · MODELO ICON"));
  assertNull(forecast.nearbyPotential(-23.5,-46.6,NOW));
  assertNull(forecast.nearbyPotential(-25.4,-49.1,NOW+2*3600000L));
  profile.put("shear850500",14);
  NationalStormClient.Forecast weak=NationalStormClient.forecast(root(NOW-1000,new JSONArray().put(point)),NOW);
  assertNull(weak.nearbyPotential(-25.4,-49.1,NOW));
 }
 @Test public void imminentHailBeatsLaterOrThunderOnlyForecasts()throws Exception{
  JSONObject point=sample(-25.5,-49.2,96,NOW+3600000,"single");
  point.getJSONArray("signals").put(new JSONObject().put("at",NOW+2*3600000).put("code",99).put("agreement","both"));
  NationalStormClient.Forecast result=NationalStormClient.forecast(root(NOW-1000,new JSONArray().put(point)),NOW);
  assertTrue(result.risks.get(0).hailInNextHour(NOW));
  assertEquals(NOW+3600000,result.risks.get(0).at);
  assertFalse(new NationalStormClient.Risk(-25.5,-49.2,4,false,NOW+3600000,"ICON").hailInNextHour(NOW));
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
 @Test public void scanReportsOnlyLiberdadeForecastWhenRadarIsUnavailable()throws Exception{
  JSONObject data=root(NOW-60000,new JSONArray()
   .put(sample(-22,-48,99,NOW+3600000,"both"))
   .put(sample(-23.555,-46.635,96,NOW+3600000,"single")))
   .put("policy","national-meteo-v1").put("tracking","catalogue-only")
   .put("radar",new JSONObject().put("status","unavailable"));
  try(NationalStormClient client=new NationalStormClient(null,(url,limit,deadline)->data.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8))){
   NationalStormClient.Scan scan=client.scan(NOW,"");
   assertNull(scan.frame);
   assertEquals("ICON",scan.forecast.risks.get(0).models);
   assertEquals(NOW+3600000,scan.forecast.risks.get(0).at);
   assertEquals(1,scan.forecast.risks.size());
   assertEquals(-23.555,scan.forecast.risks.get(0).lat,0.00001);
   assertTrue(scan.status.contains("Liberdade"));
   assertTrue(scan.status.contains("catálogo de radar indisponível"));
  }
 }
 @Test public void environmentReadsNationalModelPointsWithoutRadarAndRejectsExpiredData()throws Exception{
  JSONObject profile=new JSONObject().put("model","ncep_gfs_seamless").put("cape",1400).put("shear850500",19);
  JSONObject hour=new JSONObject().put("at",NOW+3600000).put("profiles",new JSONArray().put(profile));
  JSONObject point=sample(-25.5,-49.2,95,NOW+3600000,"single").put("potential",new JSONArray().put(hour));
  JSONObject data=root(NOW-1000,new JSONArray().put(point)).put("policy","national-meteo-v1");
  JSONObject forecast=data.getJSONObject("forecast").put("environmentValid",1).put("validUntil",NOW+3600000);
  try(NationalStormClient client=new NationalStormClient(null,(url,limit,deadline)->{
   assertEquals(NationalStormClient.CATALOG,url);
   return data.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8);
  })){
   assertEquals("GFS",client.environment(NOW).potential.get(0).models);
   forecast.put("validUntil",NOW);
   try{
    client.environment(NOW);
    fail("Expired model data must not populate the map");
   }catch(java.io.IOException expected){}
  }
 }
 @Test public void experimentalMatchRequiresNearbyContemporaneousModelAndPersistentCore(){
  StormTrack.Cell old=new StormTrack.Cell(),current=new StormTrack.Cell();
  old.lat=current.lat=-29;old.lon=current.lon=-54;old.peak=52;current.peak=55;
  StormTrack observed=new StormTrack(old,current,NOW-600000,NOW);
  NationalStormClient.Potential local=new NationalStormClient.Potential(-29,-54,NOW,"GFS");
  NationalStormClient.Potential distant=new NationalStormClient.Potential(-29,-50,NOW,"GFS");
  NationalStormClient.Potential later=new NationalStormClient.Potential(-29,-54,NOW+7200000,"GFS");
  assertTrue(NationalStormClient.matchesEnvironment(observed,
   new NationalStormClient.Forecast(List.of(),List.of(local),1,1,NOW)));
  assertFalse(NationalStormClient.matchesEnvironment(observed,
   new NationalStormClient.Forecast(List.of(),List.of(distant,later),2,2,NOW)));
  old.peak=49;
  assertFalse(NationalStormClient.matchesEnvironment(new StormTrack(old,current,NOW-600000,NOW),
   new NationalStormClient.Forecast(List.of(),List.of(local),1,1,NOW)));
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
