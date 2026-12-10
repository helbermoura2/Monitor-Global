package top.monitorglobal.tv;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.text.Normalizer;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import org.json.JSONArray;
import org.json.JSONException;

final class StormLocation {
 private static JSONArray municipalities;
 private final String name;
 private final double lon,lat;

 private StormLocation(String name,double lon,double lat){
  this.name=name;this.lon=lon;this.lat=lat;
 }

 private static synchronized JSONArray catalogue(Context context)throws IOException,JSONException{
  if(municipalities==null){
   try(InputStream input=context.getAssets().open("data/br-municipalities.json");
       ByteArrayOutputStream output=new ByteArrayOutputStream()){
    byte[] buffer=new byte[8192];
    for(int n;(n=input.read(buffer))!=-1;)output.write(buffer,0,n);
    municipalities=new JSONArray(output.toString("UTF-8"));
   }
  }
  return municipalities;
 }

 /** Straight-line projection ahead of the tracked cell, using the full
  * municipality catalogue (the corridor may cross a state border). */
 static StormProjection project(Context context,StormTrack track){
  try{
   JSONArray catalogue=catalogue(context);
   java.util.List<StormProjection.City> cities=new java.util.ArrayList<>(catalogue.length());
   for(int i=0;i<catalogue.length();i++){
    JSONArray city=catalogue.optJSONArray(i);
    if(city==null)continue;
    cities.add(new StormProjection.City(city.optString(1),city.optString(2),city.optDouble(3),city.optDouble(4)));
   }
   return StormProjection.of(track,cities);
  }catch(IOException|JSONException unavailable){return StormProjection.of(track,null);}
 }

 /** Nearest municipality name (no UF) within the same radius as near(). */
 static String nearestName(Context context,BrazilGeoStates.State state,double lat,double lon){
  try{
   StormLocation location=nearest(catalogue(context),state.uf,lat,lon);
   if(location==null)return null;
   String name=location.name;
   int slash=name.lastIndexOf(" / ");
   return slash>0?name.substring(0,slash):name;
  }catch(IOException|JSONException unavailable){return null;}
 }

 static StormLocation near(Context context,BrazilGeoStates.State state,StormTrack track){
  try{return nearest(catalogue(context),state.uf,track.lat,track.lon);}
  catch(IOException|JSONException unavailable){return null;}
 }

 static StormLocation nearest(JSONArray cities,String uf,double lat,double lon){
  double best=80;StormLocation result=null;
  for(int i=0;i<cities.length();i++){
   JSONArray city=cities.optJSONArray(i);
   if(city==null||!uf.equals(city.optString(2)))continue;
   double x=city.optDouble(3),y=city.optDouble(4);
   double distance=StormTrack.distance(lat,lon,y,x);
   if(distance<best){best=distance;result=new StormLocation(city.optString(1)+" / "+uf,x,y);}
  }
  return result;
 }

 static InfraredPlan.Scope civilScope(Context context,String area){
  if(area.isEmpty())return null;
  String names=area.replace("Sedes na área CAP: ","");
  Map<String,JSONArray> cities=new HashMap<>();
  try{
   JSONArray catalogue=catalogue(context);
   for(int i=0;i<catalogue.length();i++){
    JSONArray city=catalogue.getJSONArray(i);
    cities.put(placeKey(city.getString(1)+"/"+city.getString(2)),city);
   }
  }catch(IOException|JSONException unavailable){return null;}
  double west=180,east=-180,south=90,north=-90;
  String uf=null;
  for(String name:names.split("[,;]")){
   JSONArray city=cities.get(placeKey(name.trim()));
   if(city==null||uf!=null&&!uf.equals(city.optString(2)))return null;
   uf=city.optString(2);
   double lon=city.optDouble(3),lat=city.optDouble(4);
   west=Math.min(west,lon);east=Math.max(east,lon);
   south=Math.min(south,lat);north=Math.max(north,lat);
  }
  if(uf==null||east-west>5||north-south>5)return null;
  return new InfraredPlan.Scope(uf,west-.65,south-.58,east+.65,north+.58);
 }

 private static String placeKey(String name){
  return Normalizer.normalize(name.toLowerCase(Locale.ROOT),Normalizer.Form.NFD).replaceAll("\\p{M}","");
 }

 static String label(StormLocation location,BrazilGeoStates.State state){
  return location==null?state.name:"Perto de "+location.name;
 }

 void draw(Canvas canvas,WeatherSatelliteClient geography,InfraredPlan.Scope scope){
  Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
  paint.setTypeface(Typeface.DEFAULT_BOLD);paint.setTextSize(38);
  paint.setShadowLayer(5,0,1,0xff000000);
  geography.city(canvas,paint,scope,lon,lat,name);
 }
}
