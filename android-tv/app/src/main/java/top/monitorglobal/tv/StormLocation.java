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
 /** Teto de pins no mapa: aviso com dezenas de municipios nao
  *  polui a lateral; os primeiros da lista estruturada entram e
  *  a lista completa continua no texto/detalhes do L. */
 static final int MAX_PINS=6;

 private StormLocation(String name,double lon,double lat){
  this.name=name;this.lon=lon;this.lat=lat;
 }

 /** Pin avulso (ex.: Sao Paulo no hourly, nucleo da tempestade). */
 static StormLocation pin(String name,double lon,double lat){
  return new StormLocation(name,lon,lat);
 }
 String pinName(){return name;}
 double pinLon(){return lon;}
 double pinLat(){return lat;}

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

 /** Escopo pelos municipios completos do CAP (lista estruturada),
  *  nao so pelas sedes truncadas do texto da area. */
 static InfraredPlan.Scope civilScope(Context context,
                                      java.util.List<String> municipalities,
                                      String area){
  if(municipalities!=null&&!municipalities.isEmpty()){
   InfraredPlan.Scope scope=civilScope(context,String.join(", ",municipalities));
   if(scope!=null)return scope;
  }
  return civilScope(context,area);
 }
 static InfraredPlan.Scope civilScope(Context context,String area){
  if(area==null||area.isEmpty())return null;
  try{return civilScope(catalogue(context),area);}
  catch(IOException|JSONException unavailable){return null;}
 }

 /**
  * Escopo do radar civil a partir das sedes nomeadas na area do CAP.
  * O updater trunca a lista em 4 sedes + " +N" (ex.: "Sedes na area
  * CAP: A/SP, B/SP, C/SP, D/SP +3") e junta descricoes com "; ", as
  * vezes cortando em 350 chars: token desconhecido (sufixo +N, texto
  * livre, corte) nao pode derrubar o escopo inteiro -- era isso que
  * deixava alerta EXTREMO real sem frame na lateral do L. So token
  * exato "Nome/UF" do catalogo conta; o escopo sai das sedes
  * conhecidas, mesma aproximacao da lista truncada. UF mista entre
  * sedes conhecidas ou extensao absurda continua sem escopo: rotulo
  * de um estado so nao representa area de dois.
  */
 static InfraredPlan.Scope civilScope(JSONArray catalogue,String area){
  java.util.List<JSONArray> known=resolve(catalogue,area);
  if(known.isEmpty())return null;
  double west=180,east=-180,south=90,north=-90;
  String uf=null;
  for(JSONArray city:known){
   if(uf!=null&&!uf.equals(city.optString(2)))return null;
   uf=city.optString(2);
   double lon=city.optDouble(3),lat=city.optDouble(4);
   west=Math.min(west,lon);east=Math.max(east,lon);
   south=Math.min(south,lat);north=Math.max(north,lat);
  }
  if(uf==null||east-west>5||north-south>5)return null;
  return new InfraredPlan.Scope(uf,west-.65,south-.58,east+.65,north+.58).portraitColumn();
 }

 /** Tokens exatos "Nome/UF" do catalogo, na ordem recebida e sem
  *  repetir municipio. Token desconhecido (sufixo +N, texto livre,
  *  corte de 350 chars) e ignorado, nunca derruba o conjunto. */
 static java.util.List<JSONArray> resolve(JSONArray catalogue,String area){
  java.util.List<JSONArray> out=new java.util.ArrayList<>();
  if(catalogue==null||area==null||area.isEmpty())return out;
  Map<String,JSONArray> cities=new HashMap<>();
  try{
   for(int i=0;i<catalogue.length();i++){
    JSONArray city=catalogue.getJSONArray(i);
    cities.put(placeKey(city.getString(1)+"/"+city.getString(2)),city);
   }
  }catch(JSONException unavailable){return out;}
  java.util.Set<String> seen=new java.util.HashSet<>();
  for(String name:area.split("[,;]")){
   String token=name.trim()
    .replace("Sedes na \u00e1rea CAP: ","")
    .replaceAll("\\s+\\+\\d+$","").trim();
   JSONArray city=token.isEmpty()?null:cities.get(placeKey(token));
   if(city==null||!seen.add(placeKey(token)))continue;
   out.add(city);
  }
  return out;
 }

 /** Pins das cidades/areas do aviso: municipios estruturados do
  *  CAP primeiro, area textual como reserva. Nome sem UF quando
  *  todos sao do mesmo estado; com UF quando mistura estados. */
 static java.util.List<StormLocation> pins(Context context,
                                           java.util.List<String> municipalities,
                                           String area){
  try{
   JSONArray catalogue=catalogue(context);
   java.util.List<JSONArray> known=java.util.Collections.emptyList();
   if(municipalities!=null&&!municipalities.isEmpty())
    known=resolve(catalogue,String.join(", ",municipalities));
   if(known.isEmpty())known=resolve(catalogue,area);
   return pins(known);
  }catch(IOException|JSONException unavailable){
   return java.util.Collections.emptyList();
  }
 }

 static java.util.List<StormLocation> pins(java.util.List<JSONArray> known){
  java.util.List<StormLocation> out=new java.util.ArrayList<>();
  if(known==null||known.isEmpty())return out;
  String uf=known.get(0).optString(2);
  boolean mixed=false;
  for(JSONArray city:known)if(!uf.equals(city.optString(2)))mixed=true;
  for(JSONArray city:known){
   if(out.size()>=MAX_PINS)break;
   String label=mixed?city.optString(1)+"/"+city.optString(2)
                     :city.optString(1);
   out.add(new StormLocation(label,city.optDouble(3),city.optDouble(4)));
  }
  return out;
 }

 private static String placeKey(String name){
  return Normalizer.normalize(name.toLowerCase(Locale.ROOT),Normalizer.Form.NFD).replaceAll("\\p{M}","");
 }

 static String label(StormLocation location,BrazilGeoStates.State state){
  return location==null?state.name:"Perto de "+location.name;
 }

 void draw(Canvas canvas,WeatherSatelliteClient geography,InfraredPlan.Scope scope){
  RadarMapRender.drawPin(canvas,scope,this,RadarMapRender.PIN_TEXT_SIZE);
 }
}
