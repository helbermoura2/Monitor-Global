package top.monitorglobal.tv;

import org.json.*;
import org.junit.Test;
import static org.junit.Assert.*;

/** Finite-fault parsing and honesty gates: no onset, no propagation. */
public class PhoneFiniteFaultTest {
 private JSONObject patch(double lon,double lat,double depth,double slip,Double trup,Double rise)throws Exception{
  JSONArray ring=new JSONArray()
   .put(new JSONArray().put(lon).put(lat).put(depth))
   .put(new JSONArray().put(lon+.2).put(lat).put(depth))
   .put(new JSONArray().put(lon+.2).put(lat-.2).put(depth+5000))
   .put(new JSONArray().put(lon).put(lat-.2).put(depth+5000))
   .put(new JSONArray().put(lon).put(lat).put(depth));
  JSONObject properties=new JSONObject().put("slip",slip);
  if(trup!=null)properties.put("trup",trup);
  if(rise!=null)properties.put("rise",rise);
  return new JSONObject().put("type","Feature").put("properties",properties)
   .put("geometry",new JSONObject().put("type","Polygon")
    .put("coordinates",new JSONArray().put(ring)));
 }
 private JSONObject model(JSONObject... features)throws Exception{
  JSONArray array=new JSONArray();
  for(JSONObject feature:features)array.put(feature);
  return new JSONObject().put("type","FeatureCollection").put("features",array);
 }
 @Test public void parsesSlipOnsetAndMetreDepths()throws Exception{
  // Web-product FFM: depth in metres, negative down; slip in metres.
  PhoneFiniteFault fault=PhoneFiniteFault.parse(model(
   patch(-72.6,-32.6,-8000,1.4,0.0,1.2),
   patch(-72.4,-32.6,-18000,2.8,4.0,1.2),
   patch(-72.2,-32.6,-28000,0.7,7.2,1.2)),-32.5,-72.4);
  assertNotNull(fault);
  assertEquals(3,fault.patches.size());
  assertEquals(2.8,fault.maxSlip,1e-9);
  assertEquals(8.4,fault.duration,1e-9);
  assertEquals(28.0,fault.maxDepth(),1e-9);
  assertTrue(fault.hasPropagation());
 }
 @Test public void propagationFollowsPublishedOnsetsOnly()throws Exception{
  PhoneFiniteFault fault=PhoneFiniteFault.parse(model(
   patch(-72.6,-32.6,-8000,1.4,0.0,2.0),
   patch(-72.2,-32.6,-28000,2.8,6.0,2.0)),-32.5,-72.4);
  assertNotNull(fault);
  assertEquals(-1,fault.eventTimeAt(.2f),1e-9);
  assertEquals(0,fault.eventTimeAt(.4f),1e-9);
  assertEquals(4.0,fault.eventTimeAt(.625f),1e-6);
  assertEquals(8.0,fault.eventTimeAt(.9f),1e-9);
  assertEquals(8.0,fault.eventTimeAt(1f),1e-9);
  // A patch lights only when its own onset arrives, never before.
  assertEquals(0,PhoneFiniteFault.growth(fault.patches.get(1),5.9),1e-9);
  assertEquals(.5,PhoneFiniteFault.growth(fault.patches.get(1),7.0),1e-9);
  assertEquals(1,PhoneFiniteFault.growth(fault.patches.get(1),8.0),1e-9);
 }
 @Test public void withoutOnsetThereIsSlipButNoInventedPropagation()throws Exception{
  PhoneFiniteFault fault=PhoneFiniteFault.parse(model(
   patch(-72.6,-32.6,-8000,1.4,null,null),
   patch(-72.2,-32.6,-28000,2.8,null,null)),-32.5,-72.4);
  assertNotNull(fault);
  assertEquals(2.8,fault.maxSlip,1e-9);
  assertFalse(fault.hasPropagation());
  assertEquals(-1,fault.eventTimeAt(.6f),1e-9);
  assertEquals(-1,fault.eventTimeAt(1f),1e-9);
 }
 @Test public void partialOnsetAlsoBlocksPropagation()throws Exception{
  PhoneFiniteFault fault=PhoneFiniteFault.parse(model(
   patch(-72.6,-32.6,-8000,1.4,0.0,1.0),
   patch(-72.2,-32.6,-28000,2.8,null,null)),-32.5,-72.4);
  assertNotNull(fault);
  assertFalse(fault.hasPropagation());
 }
 @Test public void missingOrEmptyModelFallsBackHonestly()throws Exception{
  assertNull(PhoneFiniteFault.parse(null,-32.5,-72.4));
  assertNull(PhoneFiniteFault.parse(model(),-32.5,-72.4));
  // No slip published: no slip colour can be drawn from this.
  JSONObject noSlip=patch(-72.6,-32.6,-8000,1.4,0.0,1.0);
  noSlip.getJSONObject("properties").remove("slip");
  assertNull(PhoneFiniteFault.parse(model(noSlip),-32.5,-72.4));
  // Zero slip everywhere is not a rupture model.
  assertNull(PhoneFiniteFault.parse(model(patch(-72.6,-32.6,-8000,0,0.0,1.0)),-32.5,-72.4));
  // A model far from the event is a different event, never borrowed.
  assertNull(PhoneFiniteFault.parse(model(patch(140,38,-8000,2.0,0.0,1.0)),-32.5,-72.4));
 }
 @Test public void kilometreDepthsAreAcceptedAsKilometres()throws Exception{
  JSONObject shallow=patch(-72.6,-32.6,8,1.4,0.0,1.0);
  JSONArray ring=shallow.getJSONObject("geometry").getJSONArray("coordinates").getJSONArray(0);
  ring.getJSONArray(2).put(2,13);ring.getJSONArray(3).put(2,13);
  PhoneFiniteFault fault=PhoneFiniteFault.parse(model(shallow),-32.5,-72.4);
  assertNotNull(fault);
  assertEquals(13,fault.maxDepth(),1e-9);
 }
 @Test public void slipRampMatchesApprovedScale()throws Exception{
  int zero=PhoneFiniteFault.slipColor(0,2.8),peak=PhoneFiniteFault.slipColor(2.8,2.8);
  assertEquals(66,zero>>>24);
  assertEquals(216,peak>>>24);
  assertEquals(0xffd882,zero&0xffffff);
  assertEquals(0xde341a,peak&0xffffff);
  assertEquals(peak,PhoneFiniteFault.slipColor(9,2.8));
 }
}
