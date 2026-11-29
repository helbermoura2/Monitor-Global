package top.monitorglobal.tv;

/** Port of the site's GlobalQuake Gen2 estimate (MIT), not a measured ShakeMap.
 * Presentation progress is illustrative, not a measured wave arrival time. */
final class SeismicInsetModel {
 static final long SLIDE_MS=600,FINAL_HOLD_MS=3000;
 static final double[] THRESHOLDS={2.1,5,11,26,60,140,321.8,740,1702,3000};
 static final int[] COLORS={0x9966c0ef,0xaa82d6ff,0xaa55f20f,0xbaffff00,0xbaffc800,0xcaff7800,0xcaff0000,0xcabe0000,0xca820000,0xca410000};
 private static final double[] LEVELS={.5,1,2.1,5,11,26,60,140,321.8,740,1702,3000};
 private static final int[] RGB={0x2e76be,0x4a9adc,0x66c0ef,0x82d6ff,0x55f20f,0xffff00,0xffc800,0xff7800,0xff0000,0xbe0000,0x820000,0x410000};
 static boolean valid(Alert a){return a!=null&&"earthquake".equals(a.kind)&&Double.isFinite(a.magnitude)&&a.magnitude>=0&&a.magnitude<=10&&Double.isFinite(a.depth)&&a.depth>=0&&a.depth<=800&&MapFrame.located(a.originLongitude,a.originLatitude);}
 static boolean eligible(Alert a){return valid(a)&&a.companion==null;}
 static long tail(Alert a){if(!eligible(a))return 0;return a.magnitude>=8?45000:a.magnitude>=7?35000:a.magnitude>=6?25000:15000;}
 static double pga(double magnitude,double depth,double km){
  double h=Math.max(1,depth),correction=Math.log10(h+160)-Math.log10(160),adjusted=magnitude+.4*correction;
  double sin=Math.sin(km/(2*6379)),distance=Math.sqrt(h*h+4*6379*(6379-h)*sin*sin)/(1+.75*correction);
  return Math.pow(10,adjusted*.575)/(.36*Math.pow(distance,1.25+adjusted/22)+10);
 }
 static double extent(double mag,double depth,double threshold){
  if(pga(mag,depth,0)<threshold)return 0;
  double lo=0,hi=12000;for(int i=0;i<32;i++){double mid=(lo+hi)/2;if(pga(mag,depth,mid)>=threshold)lo=mid;else hi=mid;}return lo;
 }
 static float progress(long elapsed,long strip,long tail){
  long motion=Math.max(1,strip+tail-FINAL_HOLD_MS-2000);
  return Math.max(0,Math.min(1,(elapsed-2000)/(float)motion));
 }
 // Interpolate between the site's Gen2 intensity thresholds; no invented local soil corrections.
 static double estimatedMmi(double magnitude,double depth,double distance){
  double value=pga(magnitude,depth,distance);
  if(value<LEVELS[0])return 0;
  for(int i=0;i<LEVELS.length-1;i++)if(value<LEVELS[i+1])
   return i+1+Math.log(value/LEVELS[i])/Math.log(LEVELS[i+1]/LEVELS[i]);
  return 12;
 }
 static float zoom(float progress){
  float t=Math.max(0,Math.min(1,(progress-.08f)/.72f));t=t*t*(3-2*t);
  return 1+0.85f*(1-t);
 }
 static int mmiColor(double mmi){
  if(!Double.isFinite(mmi)||mmi<1.5)return 0;
  int index=Math.max(0,Math.min(11,(int)Math.floor(mmi)-1)),next=Math.min(11,index+1);
  double fraction=Math.max(0,Math.min(1,mmi-index-1));int rgb=0;
  for(int shift=0;shift<=16;shift+=8){int a=(RGB[index]>>shift)&255,b=(RGB[next]>>shift)&255;rgb|=((int)Math.round(a+(b-a)*fraction))<<shift;}
  int alpha=(int)Math.min(195,55+mmi*15);return alpha<<24|rgb;
 }
 static double[] destination(double lat,double lon,double km,double angle){
  double delta=km/6371,phi=Math.toRadians(lat),lambda=Math.toRadians(lon);
  double y=Math.asin(Math.max(-1,Math.min(1,Math.sin(phi)*Math.cos(delta)+Math.cos(phi)*Math.sin(delta)*Math.cos(angle))));
  double x=lambda+Math.atan2(Math.sin(angle)*Math.sin(delta)*Math.cos(phi),Math.cos(delta)-Math.sin(phi)*Math.sin(y));
  return new double[]{((Math.toDegrees(x)+540)%360)-180,Math.toDegrees(y)};
 }
}
