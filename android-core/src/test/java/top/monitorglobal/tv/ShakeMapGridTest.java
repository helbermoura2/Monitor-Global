package top.monitorglobal.tv;
import org.json.*;
import org.junit.Test;
import static org.junit.Assert.*;
public class ShakeMapGridTest {
 private JSONObject fixture()throws JSONException{
  JSONObject x=new JSONObject().put("start",179).put("stop",181).put("num",2),y=new JSONObject().put("start",-2).put("stop",0).put("num",2);
  JSONObject crs=new JSONObject().put("coordinates",new JSONArray().put("x").put("y")).put("system",new JSONObject().put("type","GeographicCRS").put("id","http://www.opengis.net/def/crs/OGC/1.3/CRS84"));
  JSONObject domain=new JSONObject().put("axes",new JSONObject().put("x",x).put("y",y)).put("referencing",new JSONArray().put(crs));
  JSONObject range=new JSONObject().put("axisNames",new JSONArray().put("y").put("x")).put("shape",new JSONArray().put(2).put(2)).put("values",new JSONArray().put(2).put(4).put(6).put(8));
  return new JSONObject().put("type","Coverage").put("domain",domain).put("ranges",new JSONObject().put("MMI",range));
 }
 @Test public void samplesCorrectOrientationAndDateLine()throws Exception{
  ShakeMapGrid g=ShakeMapGrid.parse(fixture(),123);
  assertEquals(2,g.sample(179,-2),0);assertEquals(8,g.sample(-179,0),0);assertEquals(5,g.sample(180,-1),.001);
  assertTrue(Float.isNaN(g.sample(170,-1)));assertEquals(123,g.updated);
 }
 @Test public void missingCellsAreNeverInvented()throws Exception{
  JSONObject d=fixture();d.getJSONObject("ranges").getJSONObject("MMI").getJSONArray("values").put(0,JSONObject.NULL);
  assertTrue(Float.isNaN(ShakeMapGrid.parse(d,123).sample(180,-1)));
 }
 @Test public void eventIdsMustBeVerifiedAndUnambiguous(){
  Alert a=new Alert("real","earthquake","v1","M6","", "earthquake",1,1,true);
  a.officialEventId="us123456";a.provider="EMSC";assertEquals("",ShakeMapGrid.eventId(a));
  a.aliases.add("USGS:us123456");assertEquals("us123456",ShakeMapGrid.eventId(a));
  a.aliases.add("USGS:us654321");assertEquals("",ShakeMapGrid.eventId(a));
  Alert demo=new Alert("DEMO-TARGET","earthquake","v1","M6","","earthquake",1,1,false);demo.aliases.add("USGS:us123456");assertEquals("",ShakeMapGrid.eventId(demo));
 }
 @Test public void strictUsGsAssetUrl(){
  String name="download/coverage_mmi_low_res.covjson";
  assertTrue(ShakeMapGrid.productUrl("https://earthquake.usgs.gov/product/shakemap/us123/us/1234/"+name,name));
  assertFalse(ShakeMapGrid.productUrl("https://earthquake.usgs.gov.evil.example/product/shakemap/us123/us/1234/"+name,name));
 }
 @Test public void continuousEstimateAndZoom(){
  double near=SeismicInsetModel.estimatedMmi(6.7,191,0),far=SeismicInsetModel.estimatedMmi(6.7,191,300);
  assertTrue(near>far);assertTrue(SeismicInsetModel.zoom(0)>SeismicInsetModel.zoom(.5f));assertEquals(1,SeismicInsetModel.zoom(1),0);
  assertEquals(0,SeismicInsetModel.mmiColor(Double.NaN));
 }
}
