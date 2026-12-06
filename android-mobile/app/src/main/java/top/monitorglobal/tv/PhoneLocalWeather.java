package top.monitorglobal.tv;

import android.content.Context;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

final class PhoneLocalWeather {
 static final City DEFAULT=new City("3550308","São Paulo","SP",-46.635,-23.555);
 static final long FRESH_MS=60*60_000L;
 private PhoneLocalWeather(){}

 static final class City {
  final String id,name,uf,searchName;
  final double lon,lat;
  City(String id,String name,String uf,double lon,double lat){
   this.id=id;this.name=name;this.uf=uf;this.lon=lon;this.lat=lat;this.searchName=normalize(name);
  }
  String title(){return name+" · "+uf;}
  JSONArray encode(){return new JSONArray().put(id).put(name).put(uf).put((Object)lon).put((Object)lat);}
 }
 static City restore(String raw){
  try{return city(new JSONArray(raw));}catch(JSONException invalid){return DEFAULT;}
 }
 private static City city(JSONArray row)throws JSONException{
  String id=row.getString(0),name=row.getString(1),uf=row.getString(2);double lon=row.getDouble(3),lat=row.getDouble(4);
  if(!id.matches("[0-9]{7}")||name.isEmpty()||name.length()>100||!uf.matches("[A-Z]{2}")||
    !Double.isFinite(lon)||!Double.isFinite(lat)||lon< -75||lon> -28||lat< -35||lat>6)throw new JSONException("Município inválido");
  return new City(id,name,uf,lon,lat);
 }
 static List<City> catalog(Context context)throws IOException,JSONException{
  try(InputStream stream=context.getAssets().open("data/br-municipalities.json")){
   JSONArray rows=new JSONArray(read(stream,400_000));
   if(rows.length()<5000||rows.length()>6500)throw new IOException("Catálogo de municípios indisponível");
   List<City> cities=new ArrayList<>(rows.length());
   for(int i=0;i<rows.length();i++)cities.add(city(rows.getJSONArray(i)));
   return cities;
  }
 }
 static List<City> search(List<City> cities,String query){
  String[] parts=normalize(query).split(",",2);
  String name=parts[0].trim(),uf=parts.length==2?parts[1].trim():"";
  if(name.length()<2)return List.of();
  List<City> matches=new ArrayList<>();
  for(City city:cities){
   if(!uf.isEmpty()&&!city.uf.equalsIgnoreCase(uf))continue;
   if(city.searchName.startsWith(name)||city.searchName.contains(" "+name)){
    matches.add(city);
    if(matches.size()==12)break;
   }
  }
  return matches;
 }
 static boolean includesCity(String area,City city){
  for(String name:area.split("[,;]")){
   int slash=name.lastIndexOf('/');
   if(slash<0||!city.uf.equalsIgnoreCase(name.substring(slash+1).trim()))continue;
   if(city.searchName.equals(normalize(name.substring(0,slash))))return true;
  }
  return false;
 }
 private static String normalize(String text){
  return Normalizer.normalize(text,Normalizer.Form.NFD).replaceAll("\\p{M}+","").toLowerCase(Locale.ROOT).trim();
 }

 static final class Hour {
  final long at;
  final double temperature,probability;
  Hour(long at,double temperature,double probability){this.at=at;this.temperature=temperature;this.probability=probability;}
 }
 static final class Forecast {
  final long checkedAt;
  final List<Hour> hours;
  Forecast(long checkedAt,List<Hour> hours){this.checkedAt=checkedAt;this.hours=hours;}
  boolean fresh(long now){return now>=checkedAt&&now-checkedAt<=FRESH_MS&&hours.get(hours.size()-1).at>now;}
 }
 static Forecast forecast(City city)throws Exception{
  String url="https://api.open-meteo.com/v1/forecast?latitude="+city.lat+"&longitude="+city.lon+
   "&hourly=temperature_2m,precipitation_probability&temperature_unit=celsius&timeformat=unixtime&timezone=GMT&forecast_hours=6";
  HttpURLConnection connection=(HttpURLConnection)new URL(url).openConnection();
  connection.setConnectTimeout(4500);connection.setReadTimeout(7000);connection.setInstanceFollowRedirects(false);
  try{
   if(connection.getResponseCode()!=200)throw new IOException("Previsão local indisponível");
   try(InputStream stream=connection.getInputStream()){
    return parseForecast(new JSONObject(read(stream,20_000)),city,System.currentTimeMillis());
   }
  }finally{connection.disconnect();}
 }
 static Forecast parseForecast(JSONObject payload,City city,long now)throws JSONException{
  double lat=payload.optDouble("latitude",Double.NaN),lon=payload.optDouble("longitude",Double.NaN);
  if(!Double.isFinite(lat)||!Double.isFinite(lon)||Math.abs(city.lat-lat)>.75||Math.abs(city.lon-lon)>.75||
    payload.optInt("utc_offset_seconds",Integer.MIN_VALUE)!=0)throw new JSONException("Coordenadas de previsão inesperadas");
  JSONObject data=payload.getJSONObject("hourly"),units=payload.getJSONObject("hourly_units");
  if(!"°C".equals(units.optString("temperature_2m"))||!"%".equals(units.optString("precipitation_probability")))throw new JSONException("Unidades de previsão inválidas");
  JSONArray times=data.getJSONArray("time"),temps=data.getJSONArray("temperature_2m"),probabilities=data.getJSONArray("precipitation_probability");
  if(times.length()>12||temps.length()!=times.length()||probabilities.length()!=times.length())throw new JSONException("Série horária inválida");
  List<Hour> hours=new ArrayList<>();
  // Open-Meteo precipitation_probability refers to the preceding hour.
  long last=now-Math.floorMod(now,WeatherForecast.HOUR)+4*WeatherForecast.HOUR;
  for(int i=0;i<times.length();i++){
   long seconds=times.getLong(i);if(seconds<=now/1000||seconds>last/1000||seconds%3600!=0)continue;
   double t=bounded(temps.optDouble(i,Double.NaN),-90,65),p=bounded(probabilities.optDouble(i,Double.NaN),0,100);
   if(Double.isFinite(t)||Double.isFinite(p))hours.add(new Hour(seconds*1000,t,p));
  }
  if(hours.isEmpty())throw new JSONException("Sem previsão nas próximas horas");
  return new Forecast(now,List.copyOf(hours));
 }
 private static double bounded(double value,double min,double max){return value>=min&&value<=max?value:Double.NaN;}
 private static String read(InputStream stream,int max)throws IOException{
  ByteArrayOutputStream bytes=new ByteArrayOutputStream();
  byte[] chunk=new byte[8192];int size;
  while((size=stream.read(chunk))!=-1){
   if(bytes.size()+size>max)throw new IOException("Resposta acima do limite");
   bytes.write(chunk,0,size);
  }
  return bytes.toString(StandardCharsets.UTF_8.name());
 }
}
