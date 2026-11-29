package top.monitorglobal.tv;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.json.*;

/** Bounded public USGS CoverageJSON reader. No guessed cross-provider event IDs. */
final class ShakeMapGrid {
 final double west,east,south,north;
 final int nx,ny;
 final float[] values;
 final long updated;
 private static final String ROOT="https://earthquake.usgs.gov";
 private static final String[] ASSETS={"download/coverage_mmi_medium_res.covjson","download/coverage_mmi_low_res.covjson","download/coverage_mmi_high_res.covjson"};
 ShakeMapGrid(double w,double e,double s,double n,int nx,int ny,float[] v,long updated){
  west=w;east=e;south=s;north=n;this.nx=nx;this.ny=ny;values=v;this.updated=updated;
 }
 static String eventId(Alert a){
  if(a==null||!"earthquake".equals(a.kind)||a.id.toLowerCase(Locale.ROOT).startsWith("demo"))return "";
  Set<String> ids=new HashSet<>();
  for(String alias:a.aliases)if(alias.startsWith("USGS:")&&validId(alias.substring(5)))ids.add(alias.substring(5));
  if(("USGS".equalsIgnoreCase(a.provider)||"USGS".equalsIgnoreCase(a.source)||"USGS_BR".equalsIgnoreCase(a.catalog))&&validId(a.officialEventId))ids.add(a.officialEventId);
  if(a.id.startsWith("USGS:")&&validId(a.id.substring(5)))ids.add(a.id.substring(5));
  return ids.size()==1?ids.iterator().next():"";
 }
 private static boolean validId(String id){return id!=null&&id.matches("[A-Za-z0-9]{3,40}");}
 static boolean productUrl(String url,String name){
  return url!=null&&url.matches("https://earthquake\\.usgs\\.gov/product/shakemap/[A-Za-z0-9_-]+/[A-Za-z0-9_-]+/[0-9]+/"+java.util.regex.Pattern.quote(name));
 }
 static final class Client implements AutoCloseable {
 private volatile boolean closed;
 private volatile HttpURLConnection active;
 public void close(){closed=true;HttpURLConnection c=active;if(c!=null)c.disconnect();}
 ShakeMapGrid load(Alert a){
  String id=eventId(a);if(closed||id.isEmpty())return null;
  long deadline=android.os.SystemClock.elapsedRealtime()+10000;
  try{
   JSONObject detail=read(ROOT+"/fdsnws/event/1/query?format=geojson&eventid="+id,1800000,deadline);
   if(!id.equals(detail.optString("id"))&&!detail.getJSONObject("properties").optString("ids").contains(","+id+","))return null;
   JSONArray coords=detail.getJSONObject("geometry").getJSONArray("coordinates");
   JSONObject p=detail.getJSONObject("properties");
   long time=a.originTime>0?a.originTime:a.eventTime;
   if(time<=0||Math.abs(p.getLong("time")-time)>120000||distance(a.originLatitude,a.originLongitude,coords.getDouble(1),coords.getDouble(0))>100)return null;
   JSONArray maps=p.getJSONObject("products").optJSONArray("shakemap");if(maps==null)return null;
   for(int i=0;i<Math.min(8,maps.length());i++){
    JSONObject map=maps.getJSONObject(i);
    if("DELETE".equalsIgnoreCase(map.optString("status")))continue;
    JSONObject contents=map.optJSONObject("contents");if(contents==null)continue;
    for(String name:ASSETS){
     JSONObject asset=contents.optJSONObject(name);if(asset==null)continue;
     String url=asset.optString("url");if(!productUrl(url,name)||asset.optLong("length",0)>3000000)continue;
     try{
      ShakeMapGrid g=parse(read(url,3000000,deadline),map.optLong("updateTime"));
      double lon=g.longitude(a.originLongitude);
      if(lon>=g.west-1&&lon<=g.east+1&&a.originLatitude>=g.south-1&&a.originLatitude<=g.north+1)return g;
     }catch(Exception rejected){if(closed||Thread.currentThread().isInterrupted())return null;}
    }
   }
  }catch(Exception ignored){}
  return null;
 }
 private JSONObject read(String url,int limit,long deadline)throws Exception{
  long remaining=deadline-android.os.SystemClock.elapsedRealtime();if(closed||remaining<=0||Thread.currentThread().isInterrupted())throw new IOException("deadline");
  HttpURLConnection c=(HttpURLConnection)new URL(url).openConnection();active=c;c.setConnectTimeout((int)Math.min(2500,remaining));c.setReadTimeout((int)Math.min(3500,remaining));c.setInstanceFollowRedirects(false);
  try{
   if(closed||c.getResponseCode()!=200||c.getContentLengthLong()>limit)throw new IOException("source");
   try(InputStream in=c.getInputStream();ByteArrayOutputStream out=new ByteArrayOutputStream()){
    byte[] b=new byte[8192];int n;while((n=in.read(b))!=-1){if(closed||Thread.currentThread().isInterrupted()||android.os.SystemClock.elapsedRealtime()>deadline||out.size()+n>limit)throw new IOException("limit");out.write(b,0,n);}
    return new JSONObject(new String(out.toByteArray(),StandardCharsets.UTF_8));
   }
  }finally{if(active==c)active=null;c.disconnect();}
 }
 }
 static ShakeMapGrid parse(JSONObject d,long updated)throws JSONException{
  JSONObject domain=d.getJSONObject("domain"),axes=domain.getJSONObject("axes"),x=axes.getJSONObject("x"),y=axes.getJSONObject("y"),r=d.getJSONObject("ranges").getJSONObject("MMI");
  if(!"Coverage".equals(d.optString("type")))throw new JSONException("Coverage type");
  boolean crs=false;JSONArray refs=domain.getJSONArray("referencing");
  for(int i=0;i<refs.length();i++){JSONObject ref=refs.getJSONObject(i),system=ref.getJSONObject("system");JSONArray coordinates=ref.getJSONArray("coordinates");
   if(coordinates.length()==2&&"x".equals(coordinates.optString(0))&&"y".equals(coordinates.optString(1))&&"GeographicCRS".equals(system.optString("type"))&&system.optString("id").endsWith("/CRS84"))crs=true;
  }
  JSONArray order=r.getJSONArray("axisNames"),shape=r.getJSONArray("shape"),raw=r.getJSONArray("values");
  int nx=x.getInt("num"),ny=y.getInt("num");double w=x.getDouble("start"),e=x.getDouble("stop"),s=y.getDouble("start"),n=y.getDouble("stop");
  if(!crs||order.length()!=2||!"y".equals(order.optString(0))||!"x".equals(order.optString(1))||shape.length()!=2||shape.getInt(0)!=ny||shape.getInt(1)!=nx||nx<2||ny<2||(long)nx*ny>60000||raw.length()!=nx*ny||!Double.isFinite(w)||!Double.isFinite(e)||!Double.isFinite(s)||!Double.isFinite(n)||Math.abs(w)>360||Math.abs(e)>360||e<=w||e-w>60||s< -90||n>90||n<=s||n-s>60)throw new JSONException("Grid geometry");
  float[] values=new float[nx*ny];boolean any=false;
  for(int i=0;i<values.length;i++){if(raw.isNull(i)){values[i]=Float.NaN;continue;}Object value=raw.get(i);if(!(value instanceof Number))throw new JSONException("Grid value");double v=((Number)value).doubleValue();if(!Double.isFinite(v)||v<0||v>12)throw new JSONException("MMI");values[i]=(float)v;any=true;}
  if(!any)throw new JSONException("Empty grid");return new ShakeMapGrid(w,e,s,n,nx,ny,values,updated);
 }
 double longitude(double lon){return lon+360*Math.rint(((west+east)/2-lon)/360);}
 float sample(double lon,double lat){
  double x=(longitude(lon)-west)/(east-west)*(nx-1),y=(lat-south)/(north-south)*(ny-1);
  if(x<0||y<0||x>nx-1||y>ny-1)return Float.NaN;
  int i=Math.min(nx-2,(int)x),j=Math.min(ny-2,(int)y);double tx=x-i,ty=y-j;
  float a=values[j*nx+i],b=values[j*nx+i+1],c=values[(j+1)*nx+i],d=values[(j+1)*nx+i+1];
  if(!Float.isFinite(a)||!Float.isFinite(b)||!Float.isFinite(c)||!Float.isFinite(d))return Float.NaN;
  return (float)((a*(1-tx)+b*tx)*(1-ty)+(c*(1-tx)+d*tx)*ty);
 }
 static double distance(double lat,double lon,double lat2,double lon2){
  double dlat=Math.toRadians(lat2-lat),dlon=Math.toRadians(lon2-lon);
  double h=Math.pow(Math.sin(dlat/2),2)+Math.cos(Math.toRadians(lat))*Math.cos(Math.toRadians(lat2))*Math.pow(Math.sin(dlon/2),2);
  return 12742*Math.asin(Math.sqrt(Math.max(0,Math.min(1,h))));
 }
}
