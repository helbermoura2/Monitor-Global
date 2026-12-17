package top.monitorglobal.tv;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.json.*;

/** Public catalog and cartographic assets. Requests contain no saved places. */
final class PhoneQuakeData {
 static final String USGS="https://earthquake.usgs.gov";
 static double distance(double lat,double lon,double otherLat,double otherLon){
  double a=Math.pow(Math.sin(Math.toRadians(otherLat-lat)/2),2)+Math.cos(Math.toRadians(lat))*
   Math.cos(Math.toRadians(otherLat))*Math.pow(Math.sin(Math.toRadians(otherLon-lon)/2),2);
  return 12742*Math.asin(Math.sqrt(Math.min(1,a)));
 }
 static byte[] read(String url,int limit)throws IOException{return read(url,limit,5000);}
 static byte[] read(String url,int limit,int timeoutMs)throws IOException{
  HttpURLConnection connection=(HttpURLConnection)new URL(url).openConnection();
  connection.setConnectTimeout(timeoutMs);connection.setReadTimeout(timeoutMs);connection.setInstanceFollowRedirects(false);connection.setRequestProperty("User-Agent","MonitorGlobalMobile");connection.setRequestProperty("Accept","application/json,text/plain");
  try{
   if(connection.getResponseCode()!=200||connection.getContentLength()>limit)throw new IOException("Fonte indisponível");
   try(InputStream input=connection.getInputStream();ByteArrayOutputStream output=new ByteArrayOutputStream()){
    byte[] buffer=new byte[8192];int count;
    while((count=input.read(buffer))!=-1){
     if(Thread.currentThread().isInterrupted()||output.size()+count>limit)throw new IOException("Consulta interrompida");
     output.write(buffer,0,count);
    }
    return output.toByteArray();
   }
  }finally{connection.disconnect();}
 }
 static JSONObject json(String url)throws IOException,JSONException{
  return new JSONObject(new String(read(url,1_500_000),StandardCharsets.UTF_8));
 }
 static List<Alert> catalog(String url)throws IOException,JSONException{
  return parseCatalog(json(url));
 }
 static List<Alert> parseCatalog(JSONObject root)throws JSONException{
  if(!"FeatureCollection".equals(root.optString("type")))throw new JSONException("Catálogo inválido");
  JSONArray features=root.getJSONArray("features");if(features.length()>2000)throw new JSONException("Catálogo extenso");List<Alert> events=new ArrayList<>();
  for(int i=0;i<features.length();i++){
   JSONObject feature=features.optJSONObject(i);
   if(feature==null)continue;
   JSONObject properties=feature.optJSONObject("properties"),geometry=feature.optJSONObject("geometry");
   if(properties==null||geometry==null||!"earthquake".equals(properties.optString("type")))continue;
   JSONArray coords=geometry.optJSONArray("coordinates");
   if(coords==null)continue;
   double lon=coords.optDouble(0),lat=coords.optDouble(1),mag=properties.optDouble("mag");
   long time=properties.optLong("time");
   String id=feature.optString("id");
   if(!id.matches("[a-zA-Z0-9]{3,40}")||!MapFrame.located(lon,lat)||!Double.isFinite(mag)||mag< -3||mag>10||time<=0)continue;
   String place=properties.isNull("place")?"Localização do catálogo USGS":properties.optString("place");
   Alert event=new Alert(id,"earthquake",Long.toString(properties.optLong("updated",time)),String.format(Locale.forLanguageTag("pt-BR"),"M%.1f · %s",mag,place),"","earthquake",time,time,false);
   event.source="USGS";event.provider="USGS";event.officialEventId=id;event.aliases.add("USGS:"+id);event.originTime=time;event.originLongitude=lon;event.originLatitude=lat;
   event.depth=coords.optDouble(2);event.magnitude=mag;
   if(place.toLowerCase(Locale.ROOT).contains("brazil")||place.toLowerCase(Locale.ROOT).contains("brasil"))event.countryCode="BR";
   event.feltSummary=feltSummary(properties);
   events.add(event);
  }
  return events;
 }
 /** Relatos/intensidade publicados pelo USGS; vazio quando a fonte não traz. */
 static String feltSummary(JSONObject properties){
  int felt=properties.optInt("felt",0);double cdi=properties.optDouble("cdi",Double.NaN),mmi=properties.optDouble("mmi",Double.NaN);
  java.util.List<String> parts=new ArrayList<>();
  if(felt>0)parts.add(felt+(felt==1?" relato de percepção (USGS DYFI)":" relatos de percepção (USGS DYFI)"));
  if(Double.isFinite(cdi)&&cdi>0)parts.add(String.format(Locale.forLanguageTag("pt-BR"),"intensidade relatada até %.1f",cdi));
  if(Double.isFinite(mmi)&&mmi>0)parts.add(String.format(Locale.forLanguageTag("pt-BR"),"MMI instrumental %.1f",mmi));
  return String.join(" · ",parts);
 }
 /** USP/RSBR (FDSN texto), caixa do Brasil, 72 h e sem piso de magnitude. */
 static String uspUrl(long now){
  java.time.Instant end=java.time.Instant.ofEpochMilli(now+5*60000L),start=java.time.Instant.ofEpochMilli(now-72*3600000L);
  return "https://moho.iag.usp.br/fdsnws/event/1/query?format=text&starttime="+start+"&endtime="+end
   +"&minlatitude=-34&maxlatitude=6&minlongitude=-74&maxlongitude=-28&limit=200&orderby=time";
 }
 static List<Alert> catalogBrazil(long now)throws IOException{
  return parseUsp(new String(read(uspUrl(now),512_000),StandardCharsets.UTF_8));
 }
 static List<Alert> parseUsp(String text){
  List<Alert> events=new ArrayList<>();
  if(text==null)return events;
  for(String line:text.split("\\n")){
   line=line.trim();if(line.isEmpty()||line.startsWith("#"))continue;
   String[] c=line.split("\\|",-1);if(c.length<14)continue;
   if(!c[13].trim().isEmpty()&&!c[13].trim().equalsIgnoreCase("earthquake"))continue;
   try{
    String id=c[0].trim();if(!id.matches("[A-Za-z0-9_-]{1,60}"))continue;
    long time=parseUspTime(c[1].trim());
    double lat=Double.parseDouble(c[2].trim()),lon=Double.parseDouble(c[3].trim());
    double depth=Double.parseDouble(c[4].trim()),mag=Double.parseDouble(c[10].trim());
    if(time<=0||!MapFrame.located(lon,lat)||!Double.isFinite(mag)||mag<-3||mag>10)continue;
    String place=c[12].trim().isEmpty()?"Local do catálogo USP/RSBR":c[12].trim();
    Alert event=new Alert("USP-"+id,"earthquake",Long.toString(time),
     String.format(Locale.forLanguageTag("pt-BR"),"M%.1f · %s",mag,place),"","earthquake",time,time,false);
    event.source="USP/RSBR";event.provider="USP";event.catalog="RSBR";event.officialEventId=id;
    event.aliases.add("USP:"+id);event.countryCode=countryCode(lat,lon,place);event.originTime=time;
    event.originLongitude=lon;event.originLatitude=lat;event.depth=depth;event.magnitude=mag;
    events.add(event);
   }catch(RuntimeException ignored){/* linha inválida não derruba o catálogo */}
  }
  return events;
 }

 // Simplified IBGE national outline (same source as worker/brazil-boundary.mjs).
 // The USP/RSBR query box covers South America, so source alone never means Brazil.
 private static final double[] BRAZIL_OUTLINE={-62.42,-13.12,-60.47,-13.79,-60.24,-15.10,-60.58,-15.10,-60.17,-16.27,-58.32,-16.27,-58.40,-17.18,-57.45,-18.23,-58.13,-19.76,-57.86,-19.97,-58.17,-20.17,-57.83,-20.94,-58.00,-22.09,-55.84,-22.29,-55.40,-23.97,-54.29,-24.07,-54.59,-25.59,-53.85,-25.69,-53.67,-26.94,-55.77,-28.24,-57.59,-30.18,-56.85,-30.09,-56.01,-31.08,-55.58,-30.83,-53.18,-32.66,-52.62,-32.15,-52.72,-32.83,-53.47,-33.26,-53.37,-33.74,-52.62,-33.10,-51.92,-31.31,-51.44,-31.09,-51.30,-30.05,-50.58,-30.49,-52.08,-32.14,-50.77,-31.11,-49.71,-29.33,-48.75,-28.51,-48.37,-27.45,-48.60,-25.98,-47.73,-24.88,-44.58,-23.36,-44.67,-23.05,-43.29,-23.02,-43.04,-22.69,-43.01,-22.98,-42.04,-22.93,-41.00,-22.02,-41.07,-21.50,-39.81,-19.65,-39.64,-18.23,-39.14,-17.68,-38.92,-13.21,-38.30,-12.91,-35.15,-8.91,-34.83,-7.96,-34.97,-6.49,-35.49,-5.16,-37.14,-4.95,-39.94,-2.87,-41.44,-2.91,-43.70,-2.51,-43.59,-2.28,-44.15,-2.77,-44.03,-2.41,-44.30,-2.49,-44.59,-3.04,-44.36,-2.34,-44.68,-2.28,-44.48,-1.99,-44.86,-1.41,-45.32,-1.60,-45.85,-1.05,-47.39,-0.60,-48.47,-0.87,-48.43,-0.23,-49.38,-0.19,-49.57,0.42,-50.17,0.34,-49.92,1.69,-50.68,2.14,-51.08,3.88,-51.64,4.51,-52.90,2.19,-55.93,2.53,-56.00,1.83,-57.30,2.00,-58.83,1.17,-59.75,1.85,-59.98,2.93,-59.53,3.92,-60.16,4.52,-60.14,5.25,-60.70,5.23,-61.00,4.52,-62.74,4.04,-62.99,3.61,-64.78,4.29,-64.20,3.58,-64.06,2.50,-63.37,2.21,-65.44,0.69,-65.59,1.01,-66.32,0.74,-67.09,1.17,-67.39,2.24,-68.16,1.73,-69.85,1.71,-69.85,1.08,-69.25,1.05,-69.12,0.64,-70.05,0.56,-70.06,-0.19,-69.40,-1.14,-69.95,-4.27,-70.76,-4.16,-72.89,-5.16,-73.11,-6.41,-73.98,-7.57,-72.99,-8.92,-73.21,-9.41,-72.34,-9.51,-72.18,-10.00,-71.21,-9.97,-70.51,-9.42,-70.62,-11.00,-68.54,-11.11,-66.63,-9.90,-65.44,-9.67,-65.03,-12.00,-62.42,-13.12};
 static boolean inBrazil(double lat,double lon){
  if(!MapFrame.located(lon,lat))return false;
  boolean inside=false;
  for(int i=0,j=BRAZIL_OUTLINE.length-2;i<BRAZIL_OUTLINE.length;j=i,i+=2){
   double xi=BRAZIL_OUTLINE[i],yi=BRAZIL_OUTLINE[i+1],xj=BRAZIL_OUTLINE[j],yj=BRAZIL_OUTLINE[j+1];
   if((yi>lat)!=(yj>lat)&&lon<(xj-xi)*(lat-yi)/(yj-yi)+xi)inside=!inside;
  }
  return inside;
 }
 static boolean brazilianPlace(String place){
  String p=place==null?"":place;
  return p.matches("(?is).*\\b(Brasil|Brazil)\\b.*")
   ||p.matches("(?is).*[-/]\\s*(AC|AL|AP|AM|BA|CE|DF|ES|GO|MA|MT|MS|MG|PA|PB|PR|PE|PI|RJ|RN|RS|RO|RR|SC|SP|SE|TO)\\b.*");
 }
 static boolean inBrazil(Alert a){
  return inBrazil(a.originLatitude,a.originLongitude)||brazilianPlace(a.title);
 }
 /** Country from the event location/name, never from the catalog source. */
 static String countryCode(double lat,double lon,String place){
  if(inBrazil(lat,lon)||brazilianPlace(place))return "BR";
  String p=(place==null?"":place).toLowerCase(Locale.ROOT);
  String[][] names={{"peru","PE"},{"chile","CL"},{"bolivia","BO"},{"argentina","AR"},
   {"paraguay","PY"},{"paraguai","PY"},{"uruguay","UY"},{"uruguai","UY"},
   {"colombia","CO"},{"venezuela","VE"},{"ecuador","EC"},{"equador","EC"},
   {"guyana","GY"},{"guiana francesa","GF"},{"french guiana","GF"},{"suriname","SR"}};
  for(String[] n:names)if(p.contains(n[0]))return n[1];
  return "";
 }
 static long parseUspTime(String value){
  java.util.regex.Matcher m=java.util.regex.Pattern.compile("^(\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}:\\d{2})(?:\\.(\\d+))?").matcher(value==null?"":value);
  if(!m.find())return 0;
  String fraction=(m.group(2)==null?"000":m.group(2)+"000").substring(0,3);
  try{return java.time.Instant.parse(m.group(1)+"."+fraction+"Z").toEpochMilli();}
  catch(RuntimeException e){return 0;}
 }
 static String usgsId(Alert a){
  for(String alias:a.aliases)if(alias.startsWith("USGS:")&&alias.substring(5).matches("[A-Za-z0-9]{3,40}"))return alias.substring(5);
  if(("USGS".equalsIgnoreCase(a.provider)||"USGS".equalsIgnoreCase(a.source))&&a.officialEventId.matches("[A-Za-z0-9]{3,40}"))return a.officialEventId;
  if(a.id.startsWith("USGS:")&&a.id.substring(5).matches("[A-Za-z0-9]{3,40}"))return a.id.substring(5);
  return "";
 }
 static boolean sameEvent(Alert a,Alert b){
  if(!a.kind.equals(b.kind))return false;
  if(a.id.equals(b.id))return true;
  String x=usgsId(a),y=usgsId(b);
  if(!x.isEmpty()&&!y.isEmpty())return x.equals(y);
  for(String id:a.aliases)if(!id.isEmpty()&&b.aliases.contains(id))return true;
  if(!MapFrame.located(a.originLongitude,a.originLatitude)||!MapFrame.located(b.originLongitude,b.originLatitude)||!Double.isFinite(a.magnitude)||!Double.isFinite(b.magnitude))return false;
  if(!a.provider.isEmpty()&&a.provider.equalsIgnoreCase(b.provider))return false;
  return Math.abs(a.eventTime-b.eventTime)<=30000L&&Math.abs(a.magnitude-b.magnitude)<=.6&&distance(a.originLatitude,a.originLongitude,b.originLatitude,b.originLongitude)<=50;
 }
 private static String resolveUsgsId(Alert origin,List<Alert> matches){
  String id=origin.officialEventId;
  if(id==null||!id.matches("[a-zA-Z0-9]{3,40}")||!"USGS".equalsIgnoreCase(origin.source)){
   id=matches.stream().filter(a->Math.abs(a.eventTime-origin.eventTime)<90000L&&
    Math.abs(a.magnitude-origin.magnitude)<.6&&distance(origin.originLatitude,origin.originLongitude,a.originLatitude,a.originLongitude)<80)
    .min(Comparator.comparingLong(a->Math.abs(a.eventTime-origin.eventTime))).map(a->a.id).orElse("");
  }
  return id==null?"":id;
 }
 private static JSONObject usgsDetail(Alert origin,String id)throws IOException,JSONException{
  JSONObject detail=json(USGS+"/fdsnws/event/1/query?format=geojson&eventid="+id);
  JSONArray point=detail.getJSONObject("geometry").getJSONArray("coordinates");
  JSONObject properties=detail.getJSONObject("properties");
  if(!detail.getString("id").equals(id)||Math.abs(properties.getLong("time")-origin.eventTime)>90000L||
    distance(origin.originLatitude,origin.originLongitude,point.getDouble(1),point.getDouble(0))>=80)return null;
  return detail;
 }
 // ShakeMap rupture files encode depth in kilometres, positive down.
 static List<List<double[]>> rupture(Alert origin,List<Alert> matches)throws IOException,JSONException{
  String id=resolveUsgsId(origin,matches);
  if(id.isEmpty())return Collections.emptyList();
  JSONObject detail=usgsDetail(origin,id);
  if(detail==null)return Collections.emptyList();
  JSONObject properties=detail.getJSONObject("properties");
  JSONArray maps=properties.getJSONObject("products").optJSONArray("shakemap");
  if(maps==null)return Collections.emptyList();
  for(int i=0;i<maps.length();i++){
   JSONObject map=maps.getJSONObject(i);
   if("DELETE".equals(map.optString("status"))||!"us".equals(map.optString("source")))continue;
   JSONObject asset=map.getJSONObject("contents").optJSONObject("download/rupture.json");
   if(asset==null)continue;
   String url=asset.optString("url");
   if(!url.matches("https://earthquake\\.usgs\\.gov/product/shakemap/[a-zA-Z0-9_-]+/us/[0-9]+/download/rupture\\.json"))continue;
   List<List<double[]>> rings=new ArrayList<>();
   JSONArray features=json(url).getJSONArray("features");
   int vertices=0;
   for(int j=0;j<features.length();j++){
    JSONObject geometry=features.getJSONObject(j).getJSONObject("geometry");
    JSONArray polygons=geometry.getJSONArray("coordinates");
    if("Polygon".equals(geometry.optString("type")))polygons=new JSONArray().put(polygons);
    else if(!"MultiPolygon".equals(geometry.optString("type")))continue;
    for(int k=0;k<polygons.length();k++){
     JSONArray shell=polygons.getJSONArray(k).getJSONArray(0);
     List<double[]> points=new ArrayList<>();
     for(int n=0;n<shell.length();n++){
      JSONArray vertex=shell.getJSONArray(n);
      double lon=vertex.optDouble(0),lat=vertex.optDouble(1),depth=vertex.optDouble(2);
      if(++vertices>5000||!MapFrame.located(lon,lat)||!Double.isFinite(depth)||depth<0||depth>780||
       distance(origin.originLatitude,origin.originLongitude,lat,lon)>1100)return Collections.emptyList();
      points.add(new double[]{lon,lat,depth});
     }
     if(points.size()>=4&&points.stream().mapToDouble(v->v[2]).max().orElse(0)>points.stream().mapToDouble(v->v[2]).min().orElse(0))rings.add(points);
    }
   }
   return rings;
  }
  return Collections.emptyList();
 }
 // Finite-fault models are large and slow to publish; cache per event so
 // reopening the share never refetches, and never block sharing on it: the
 // caller loads it in background and any failure keeps the honest fallback.
 private static final java.util.concurrent.ConcurrentHashMap<String,Object[]> FINITE_CACHE=new java.util.concurrent.ConcurrentHashMap<>();
 static PhoneFiniteFault finiteFault(Alert origin,List<Alert> matches){
  String id=resolveUsgsId(origin,matches);
  if(id.isEmpty())return null;
  long now=System.currentTimeMillis();
  Object[] cached=FINITE_CACHE.get(id);
  if(cached!=null&&now-(Long)cached[1]<(cached[0]==null?600_000L:1_800_000L))return (PhoneFiniteFault)cached[0];
  PhoneFiniteFault model=null;
  try{
   JSONObject detail=usgsDetail(origin,id);
   JSONArray products=detail==null?null:detail.getJSONObject("properties").getJSONObject("products").optJSONArray("finite-fault");
   JSONObject best=null;
   if(products!=null)for(int i=0;i<products.length();i++){
    JSONObject product=products.optJSONObject(i);
    if(product==null||"DELETE".equals(product.optString("status"))||!"us".equals(product.optString("source")))continue;
    if(best==null||product.optLong("updateTime")>best.optLong("updateTime"))best=product;
   }
   JSONObject asset=best==null?null:best.getJSONObject("contents").optJSONObject("FFM.geojson");
   String url=asset==null?"":asset.optString("url");
   if(url.matches("https://earthquake\\.usgs\\.gov/(archive/)?product/finite-fault/[a-zA-Z0-9_-]+/us/[0-9]+/FFM\\.geojson")){
    JSONObject root=new JSONObject(new String(read(url,4_000_000,6000),StandardCharsets.UTF_8));
    model=PhoneFiniteFault.parse(root,origin.originLatitude,origin.originLongitude);
   }
  }catch(Exception ignored){model=null;}
  FINITE_CACHE.put(id,new Object[]{model,now});
  return model;
 }
 static Bitmap terrain(MapFrame frame)throws IOException{
  byte[] bytes=read("https://server.arcgisonline.com/ArcGIS/rest/services/World_Physical_Map/MapServer/export?bbox="+
   frame.west+","+frame.south+","+frame.east+","+frame.north+"&bboxSR=4326&imageSR=4326&size=512,512&format=jpg&f=image",900_000);
  return BitmapFactory.decodeByteArray(bytes,0,bytes.length);
 }
}
