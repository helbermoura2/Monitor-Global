package top.monitorglobal.tv;

/** Generic sampled reflectivity grid (RainViewer tiles today).
 *  No provider format lives here: producers sample into this grid. */
final class RadarGrid {
 final double[] lat,lon;
 private final float[] dbz;
 private RadarGrid(double[] lat,double[] lon,float[] dbz){this.lat=lat;this.lon=lon;this.dbz=dbz;}
 static RadarGrid sampledGrid(double[] lat,double[] lon,float[] dbz){
  if(lat.length<2||lon.length<2||lat.length>512||lon.length>512||dbz.length!=lat.length*lon.length)
   throw new IllegalArgumentException("Grade radar inválida");
  return new RadarGrid(lat,lon,dbz);
 }
 float at(int y,int x){return dbz[y*lon.length+x];}
 float sample(double latitude,double longitude){
  int y=nearest(lat,latitude),x=nearest(lon,longitude);
  return x<0||y<0?Float.NaN:at(y,x);
 }
 boolean hasLocalReturns(InfraredPlan.Scope scope){
  for(int y=0;y<lat.length;y++){
   if(lat[y]<scope.south||lat[y]>scope.north)continue;
   for(int x=0;x<lon.length;x++){
    if(lon[x]>=scope.west&&lon[x]<=scope.east&&Float.isFinite(at(y,x)))return true;
   }
  }
  return false;
 }
 boolean hasEcho(InfraredPlan.Scope scope){
  for(int y=0;y<lat.length;y++){
   if(lat[y]<scope.south||lat[y]>scope.north)continue;
   for(int x=0;x<lon.length;x++){
    if(lon[x]>=scope.west&&lon[x]<=scope.east&&at(y,x)>=5)return true;
   }
  }
  return false;
 }
 static int nearest(double[] a,double v){
  if(!Double.isFinite(v)||v<Math.min(a[0],a[a.length-1])||v>Math.max(a[0],a[a.length-1]))return -1;
  boolean ascending=a[0]<a[a.length-1];int lo=0,hi=a.length-1;
  while(hi-lo>1){int mid=(lo+hi)/2;if((a[mid]<v)==ascending)lo=mid;else hi=mid;}
  return Math.abs(a[lo]-v)<=Math.abs(a[hi]-v)?lo:hi;
 }
}
