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
 static byte[] read(String url,int limit)throws IOException{
  HttpURLConnection connection=(HttpURLConnection)new URL(url).openConnection();
  connection.setConnectTimeout(5000);connection.setReadTimeout(5000);connection.setInstanceFollowRedirects(false);connection.setRequestProperty("User-Agent","MonitorGlobalMobile");connection.setRequestProperty("Accept","application/json,text/plain");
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
    String place=c[12].trim().isEmpty()?"Brasil":c[12].trim();
    Alert event=new Alert("USP-"+id,"earthquake",Long.toString(time),
     String.format(Locale.forLanguageTag("pt-BR"),"M%.1f · %s",mag,place),"","earthquake",time,time,false);
    event.source="USP/RSBR";event.provider="USP";event.catalog="RSBR";event.officialEventId=id;
    event.aliases.add("USP:"+id);event.countryCode="BR";event.originTime=time;
    event.originLongitude=lon;event.originLatitude=lat;event.depth=depth;event.magnitude=mag;
    events.add(event);
   }catch(RuntimeException ignored){/* linha inválida não derruba o catálogo */}
  }
  return events;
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
  return Math.abs(a.eventTime-b.eventTime)<=10000L&&Math.abs(a.magnitude-b.magnitude)<=.3&&distance(a.originLatitude,a.originLongitude,b.originLatitude,b.originLongitude)<=8;
 }
 // ShakeMap rupture files encode depth in kilometres, positive down.
 static List<List<double[]>> rupture(Alert origin,List<Alert> matches)throws IOException,JSONException{
  String id=origin.officialEventId;
  if(!id.matches("[a-zA-Z0-9]{3,40}")||!"USGS".equalsIgnoreCase(origin.source)){
   id=matches.stream().filter(a->Math.abs(a.eventTime-origin.eventTime)<90000L&&
    Math.abs(a.magnitude-origin.magnitude)<.6&&distance(origin.originLatitude,origin.originLongitude,a.originLatitude,a.originLongitude)<80)
    .min(Comparator.comparingLong(a->Math.abs(a.eventTime-origin.eventTime))).map(a->a.id).orElse("");
  }
  if(id.isEmpty())return Collections.emptyList();
  JSONObject detail=json(USGS+"/fdsnws/event/1/query?format=geojson&eventid="+id);
  JSONArray point=detail.getJSONObject("geometry").getJSONArray("coordinates");
  JSONObject properties=detail.getJSONObject("properties");
  if(!detail.getString("id").equals(id)||Math.abs(properties.getLong("time")-origin.eventTime)>90000L||
    distance(origin.originLatitude,origin.originLongitude,point.getDouble(1),point.getDouble(0))>=80)return Collections.emptyList();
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
 static Bitmap terrain(MapFrame frame)throws IOException{
  byte[] bytes=read("https://server.arcgisonline.com/ArcGIS/rest/services/World_Physical_Map/MapServer/export?bbox="+
   frame.west+","+frame.south+","+frame.east+","+frame.north+"&bboxSR=4326&imageSR=4326&size=512,512&format=jpg&f=image",900_000);
  return BitmapFactory.decodeByteArray(bytes,0,bytes.length);
 }
}
