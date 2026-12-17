package top.monitorglobal.tv;

import java.util.*;
import org.json.*;

/**
 * USGS finite-fault model (FFM.geojson): slip per subfault patch in metres,
 * rupture onset (trup) and rise time in seconds. This is the published
 * inversion model, never an observation: every surface that draws it labels
 * it "visualização do modelo". Without onset times there is no propagation
 * animation and without slip there is no slip colour; nothing is invented.
 */
final class PhoneFiniteFault {
 static final class Patch {
  final List<double[]> ring; // lon, lat, depth km (positive down)
  final double slip, onset, rise; // metres, seconds, seconds (NaN onset = not published)
  Patch(List<double[]> ring,double slip,double onset,double rise){
   this.ring=ring;this.slip=slip;this.onset=onset;this.rise=rise;
  }
 }
 final List<Patch> patches;
 final double maxSlip, duration; // metres; seconds (NaN when onset is not published)
 private PhoneFiniteFault(List<Patch> patches){
  this.patches=Collections.unmodifiableList(patches);
  double slip=0,end=Double.NaN;
  for(Patch p:patches){
   slip=Math.max(slip,p.slip);
   if(Double.isFinite(p.onset))end=Double.isNaN(end)?p.onset+p.rise:Math.max(end,p.onset+p.rise);
  }
  maxSlip=slip;duration=end;
 }
 /** Propagation is only honest when every patch carries a published onset. */
 boolean hasPropagation(){
  if(patches.isEmpty()||!Double.isFinite(duration)||duration<=0)return false;
  for(Patch p:patches)if(!Double.isFinite(p.onset)||p.onset<0)return false;
  return true;
 }
 double maxDepth(){
  double depth=0;
  for(Patch p:patches)for(double[] v:p.ring)depth=Math.max(depth,v[2]);
  return depth;
 }
 /**
  * Event-clock seconds for a tour progress, or -1 before the rupture chapter.
  * Tour 0,38-0,45 holds t=0 under the label, 0,45-0,80 propagates through the
  * model duration, then holds the completed plane to the final pose.
  */
 double eventTimeAt(float tourProgress){
  if(!hasPropagation())return -1;
  if(tourProgress>=1)return duration;
  if(tourProgress<.38f)return -1;
  if(tourProgress<.45f)return 0;
  double t=(tourProgress-.45)/.35;
  return duration*Math.max(0,Math.min(1,t));
 }
 /** Fraction of a patch's slip already released at event time t. */
 static double growth(Patch patch,double t){
  if(!Double.isFinite(patch.onset))return 1;
  if(t<patch.onset)return 0;
  if(patch.rise<=0)return 1;
  double g=Math.max(0,Math.min(1,(t-patch.onset)/patch.rise));
  return g*g*(3-2*g);
 }
 /** Approved slip ramp: pale gold to orange to red, alpha grows with slip. */
 static int slipColor(double slip,double maxSlip){
  double t=maxSlip>0?Math.max(0,Math.min(1,slip/maxSlip)):0;
  int[] from=t<.5?new int[]{255,216,130}:new int[]{255,140,50};
  int[] to=t<.5?new int[]{255,140,50}:new int[]{222,52,26};
  double f=t<.5?t*2:(t-.5)*2;
  int alpha=(int)Math.round(66+150*t);
  return alpha<<24|channel(from[0],to[0],f)<<16|channel(from[1],to[1],f)<<8|channel(from[2],to[2],f);
 }
 private static int channel(int a,int b,double f){return (int)Math.round(a+(b-a)*f);}

 /**
  * Parse FFM.geojson around the origin event. Depths arrive in metres
  * (often negative) in the web product and in kilometres in some exports;
  * the magnitude of the values decides, never a guess per patch. Returns
  * null when there is no usable slip model, so callers keep the honest
  * rupture-contour / geographic-grid fallback.
  */
 static PhoneFiniteFault parse(JSONObject root,double originLat,double originLon){
  if(root==null||!"FeatureCollection".equals(root.optString("type")))return null;
  JSONArray features=root.optJSONArray("features");
  if(features==null||features.length()==0||features.length()>2000)return null;
  List<Patch> patches=new ArrayList<>();
  List<double[]> rawDepths=new ArrayList<>();
  int vertices=0;
  for(int i=0;i<features.length();i++){
   JSONObject feature=features.optJSONObject(i);
   if(feature==null)continue;
   JSONObject properties=feature.optJSONObject("properties"),geometry=feature.optJSONObject("geometry");
   if(properties==null||geometry==null)continue;
   double slip=properties.optDouble("slip",Double.NaN);
   if(!Double.isFinite(slip)||slip<0||slip>100)continue;
   double onset=firstFinite(properties,"trup","t_rup","onset");
   double rise=firstFinite(properties,"rise","t_ris","rise_time");
   if(!Double.isFinite(rise)||rise<0||rise>600)rise=0;
   if(Double.isFinite(onset)&&(onset<0||onset>3600))onset=Double.NaN;
   JSONArray polygons=geometry.optJSONArray("coordinates");
   if(polygons==null)continue;
   if("Polygon".equals(geometry.optString("type")))polygons=new JSONArray().put(polygons);
   else if(!"MultiPolygon".equals(geometry.optString("type")))continue;
   for(int k=0;k<polygons.length();k++){
    JSONArray polygon=polygons.optJSONArray(k);
    JSONArray shell=polygon==null?null:polygon.optJSONArray(0);
    if(shell==null||shell.length()<4)continue;
    List<double[]> ring=new ArrayList<>();
    boolean valid=true;
    for(int n=0;n<shell.length();n++){
     JSONArray vertex=shell.optJSONArray(n);
     if(vertex==null||vertex.length()<2){valid=false;break;}
     double lon=vertex.optDouble(0),lat=vertex.optDouble(1),depth=vertex.optDouble(2,0);
     if(++vertices>40000||!MapFrame.located(lon,lat)||!Double.isFinite(depth)
      ||PhoneQuakeData.distance(originLat,originLon,lat,lon)>1100){valid=false;break;}
     double[] point={lon,lat,depth};ring.add(point);rawDepths.add(point);
    }
    if(valid&&ring.size()>=4)patches.add(new Patch(ring,slip,onset,rise));
   }
  }
  if(patches.isEmpty())return null;
  double maxAbs=0;
  for(double[] point:rawDepths)maxAbs=Math.max(maxAbs,Math.abs(point[2]));
  double factor=maxAbs>780?0.001:1; // metres in the web product, km elsewhere
  for(double[] point:rawDepths){
   point[2]=Math.abs(point[2])*factor;
   if(point[2]>780)return null;
  }
  PhoneFiniteFault model=new PhoneFiniteFault(patches);
  return model.maxSlip>0?model:null;
 }
 private static double firstFinite(JSONObject properties,String... keys){
  for(String key:keys){
   double value=properties.optDouble(key,Double.NaN);
   if(Double.isFinite(value))return value;
  }
  return Double.NaN;
 }
}
