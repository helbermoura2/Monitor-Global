package top.monitorglobal.tv;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.HashMap;
import java.util.Map;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * Detailed municipal forecast for the climate page. Open-Meteo is queried
 * directly from the phone, as in PhoneLocalWeather; values are model
 * estimates for the selected municipality, never official warnings.
 */
final class PhoneClimateForecast {
 static final long HOUR=3_600_000L;
 static final long FRESH_MS=60*60_000L;
 static final long CACHE_MS=6*60*60_000L;
 private PhoneClimateForecast(){}

 static final class Current {
  final long at;
  final double temperature,feels,humidity,wind,precipitation,cloudCover;
  final int code;
  Current(long at,double temperature,double feels,double humidity,double wind,int code,double precipitation,double cloudCover){
   this.at=at;this.temperature=temperature;this.feels=feels;this.humidity=humidity;this.wind=wind;this.code=code;this.precipitation=precipitation;this.cloudCover=cloudCover;
  }
 }
 static final class Hour {
  final long at;
  final double temperature,feels,rainChance,rainAmount,humidity,wind,uv;
  Hour(long at,double temperature,double feels,double rainChance,double humidity,double wind,double uv){
   this(at,temperature,feels,rainChance,Double.NaN,humidity,wind,uv);
  }
  Hour(long at,double temperature,double feels,double rainChance,double rainAmount,double humidity,double wind,double uv){
   this.at=at;this.temperature=temperature;this.feels=feels;this.rainChance=rainChance;
   this.rainAmount=rainAmount;this.humidity=humidity;this.wind=wind;this.uv=uv;
  }
 }
 static final class Day {
  final long at;
  final int code;
  final double max,min,rainChance,windMax;
  Day(long at,int code,double max,double min,double rainChance,double windMax){
   this.at=at;this.code=code;this.max=max;this.min=min;this.rainChance=rainChance;this.windMax=windMax;
  }
 }
 static final class Forecast {
  final String cityId,raw;
  final long checkedAt;
  final Current current;
  final List<Hour> hours;
  final List<Day> days;
  final boolean metFeels;
  Forecast(String cityId,long checkedAt,Current current,List<Hour> hours,List<Day> days,String raw){
   this(cityId,checkedAt,current,hours,days,raw,false);
  }
  Forecast(String cityId,long checkedAt,Current current,List<Hour> hours,List<Day> days,String raw,boolean metFeels){
   this.cityId=cityId;this.checkedAt=checkedAt;this.current=current;this.hours=hours;this.days=days;this.raw=raw;this.metFeels=metFeels;
  }
  boolean fresh(long now){return checkedAt<=now+5*60_000L&&now-checkedAt<=FRESH_MS;}
  boolean cacheUsable(long now){return checkedAt<=now+5*60_000L&&now-checkedAt<=CACHE_MS;}
 }

 static Forecast fetch(PhoneLocalWeather.City city)throws Exception{
  String url="https://api.open-meteo.com/v1/forecast?latitude="+city.lat+"&longitude="+city.lon+
   "&current=temperature_2m,relative_humidity_2m,apparent_temperature,weather_code,wind_speed_10m,precipitation,cloud_cover"+
   "&hourly=temperature_2m,apparent_temperature,precipitation_probability,precipitation,relative_humidity_2m,wind_speed_10m,uv_index"+
   "&daily=weather_code,temperature_2m_max,temperature_2m_min,precipitation_probability_max,wind_speed_10m_max"+
   "&timezone=auto&timeformat=unixtime&forecast_days=16";
  HttpURLConnection connection=(HttpURLConnection)new URL(url).openConnection();
  connection.setConnectTimeout(5000);connection.setReadTimeout(9000);connection.setInstanceFollowRedirects(false);
  try{
   if(connection.getResponseCode()!=200)throw new IOException("Previsão detalhada indisponível");
   try(InputStream stream=connection.getInputStream()){
    String raw=read(stream,240_000);
    long now=System.currentTimeMillis();
    Forecast forecast=parse(new JSONObject(raw),city,now,now,raw);
    try{return withMetFeels(forecast,city);}catch(Exception unavailable){return forecast;}
   }
  }finally{connection.disconnect();}
 }

 static Forecast parse(JSONObject payload,PhoneLocalWeather.City city,long now,long checkedAt,String raw)throws JSONException{
  double lat=payload.optDouble("latitude",Double.NaN),lon=payload.optDouble("longitude",Double.NaN);
  int offset=payload.optInt("utc_offset_seconds",Integer.MIN_VALUE);
  if(!Double.isFinite(lat)||!Double.isFinite(lon)||Math.abs(city.lat-lat)>.75||Math.abs(city.lon-lon)>.75||
    offset<-5*3600||offset>-2*3600||offset%3600!=0)throw new JSONException("Coordenadas de previsão inesperadas");
  JSONObject currentData=payload.getJSONObject("current"),currentUnits=payload.getJSONObject("current_units");
  if(!"°C".equals(currentUnits.optString("temperature_2m"))||!"°C".equals(currentUnits.optString("apparent_temperature"))||
    !"%".equals(currentUnits.optString("relative_humidity_2m"))||!"km/h".equals(currentUnits.optString("wind_speed_10m")))
   throw new JSONException("Unidades atuais inválidas");
  long currentAt=currentData.getLong("time")*1000L;
  if(currentAt<now-48*HOUR||currentAt>now+HOUR)throw new JSONException("Horário atual inesperado");
  Current current=new Current(currentAt,
   bounded(currentData.optDouble("temperature_2m",Double.NaN),-90,65),
   bounded(currentData.optDouble("apparent_temperature",Double.NaN),-90,75),
   bounded(currentData.optDouble("relative_humidity_2m",Double.NaN),0,100),
   bounded(currentData.optDouble("wind_speed_10m",Double.NaN),0,300),
   currentData.optInt("weather_code",-1),
   bounded(currentData.optDouble("precipitation",Double.NaN),0,500),
   bounded(currentData.optDouble("cloud_cover",Double.NaN),0,100));
  if(!Double.isFinite(current.temperature))throw new JSONException("Temperatura atual ausente");
  current=new Current(current.at,current.temperature,
   preciseFeels(current.temperature,current.humidity,current.wind),
   current.humidity,current.wind,current.code,current.precipitation,current.cloudCover);

  JSONObject hourly=payload.getJSONObject("hourly"),hourlyUnits=payload.getJSONObject("hourly_units");
  if(!"°C".equals(hourlyUnits.optString("temperature_2m"))||!"%".equals(hourlyUnits.optString("precipitation_probability"))||
    !"km/h".equals(hourlyUnits.optString("wind_speed_10m")))throw new JSONException("Unidades horárias inválidas");
  JSONArray times=hourly.getJSONArray("time");
  JSONArray temperature=hourly.getJSONArray("temperature_2m"),feels=hourly.getJSONArray("apparent_temperature");
  JSONArray rain=hourly.getJSONArray("precipitation_probability"),humidity=hourly.getJSONArray("relative_humidity_2m");
  // Optional for cached payloads from before the volume existed: an
  // absent, short or wrong-unit series stays NaN, never invented.
  JSONArray rainAmount=hourly.optJSONArray("precipitation");
  JSONArray wind=hourly.getJSONArray("wind_speed_10m"),uv=hourly.getJSONArray("uv_index");
  int length=times.length();
  boolean rainAmountValid=rainAmount!=null&&rainAmount.length()==length&&
   "mm".equals(hourlyUnits.optString("precipitation"));
  if(length<24||length>400||temperature.length()!=length||feels.length()!=length||rain.length()!=length||
    humidity.length()!=length||wind.length()!=length||uv.length()!=length)
   throw new JSONException("Série horária inválida");
  long start=now-Math.floorMod(now,HOUR);
  List<Hour> hours=new ArrayList<>(24);
  for(int i=0;i<length&&hours.size()<24;i++){
   long at=times.getLong(i)*1000L;
   if(at<start)continue;
   if(at!=start+hours.size()*HOUR)throw new JSONException("Série horária descontínua");
   hours.add(new Hour(at,
    bounded(temperature.optDouble(i,Double.NaN),-90,65),
    preciseFeels(bounded(temperature.optDouble(i,Double.NaN),-90,65),
     bounded(humidity.optDouble(i,Double.NaN),0,100),
     bounded(wind.optDouble(i,Double.NaN),0,300)),
    bounded(rain.optDouble(i,Double.NaN),0,100),
    bounded(rainAmountValid?rainAmount.optDouble(i,Double.NaN):Double.NaN,0,500),
    bounded(humidity.optDouble(i,Double.NaN),0,100),
    bounded(wind.optDouble(i,Double.NaN),0,300),
    bounded(uv.optDouble(i,Double.NaN),0,25)));
  }
  if(hours.size()!=24)throw new JSONException("Sem as próximas 24 horas");

  JSONObject daily=payload.getJSONObject("daily"),dailyUnits=payload.getJSONObject("daily_units");
  if(!"°C".equals(dailyUnits.optString("temperature_2m_max"))||!"%".equals(dailyUnits.optString("precipitation_probability_max"))||
    !"km/h".equals(dailyUnits.optString("wind_speed_10m_max")))throw new JSONException("Unidades diárias inválidas");
  JSONArray dayTimes=daily.getJSONArray("time"),codes=daily.getJSONArray("weather_code");
  JSONArray max=daily.getJSONArray("temperature_2m_max"),min=daily.getJSONArray("temperature_2m_min");
  JSONArray dayRain=daily.getJSONArray("precipitation_probability_max"),dayWind=daily.getJSONArray("wind_speed_10m_max");
  int dayLength=dayTimes.length();
  if(dayLength<15||dayLength>16||codes.length()!=dayLength||max.length()!=dayLength||min.length()!=dayLength||
    dayRain.length()!=dayLength||dayWind.length()!=dayLength)throw new JSONException("Série diária inválida");
  List<Day> days=new ArrayList<>(15);
  for(int i=0;i<dayLength&&days.size()<15;i++){
   long at=dayTimes.getLong(i)*1000L;
   if(at+24*HOUR<=now)continue;
   if(days.isEmpty()&&at>now)throw new JSONException("Primeiro dia inesperado");
   if(!days.isEmpty()&&at-days.get(days.size()-1).at!=24*HOUR)throw new JSONException("Série diária descontínua");
   days.add(new Day(at,codes.optInt(i,-1),
    bounded(max.optDouble(i,Double.NaN),-90,65),bounded(min.optDouble(i,Double.NaN),-90,65),
    bounded(dayRain.optDouble(i,Double.NaN),0,100),bounded(dayWind.optDouble(i,Double.NaN),0,300)));
  }
  if(days.size()!=15)throw new JSONException("Sem os próximos 15 dias");
  return new Forecast(city.id,checkedAt,current,List.copyOf(hours),List.copyOf(days),raw);
 }

 // A municipal model code alone must never assert drizzle/rain now:
 // Helber saw "Garoa" under strong sun. Precipitation is only shown as
 // happening when the same payload reports amount > 0; otherwise the sky
 // is described from cloud cover, and an old cached payload without
 // amount is worded as a possibility, never a fact.
 static int displayCode(Current current){
  if(current.code<51||current.precipitation>0.05)return current.code;
  if(!Double.isFinite(current.cloudCover))return current.code;
  if(current.cloudCover<=10)return 0;
  if(current.cloudCover<=35)return 1;
  if(current.cloudCover<=70)return 2;
  return 3;
 }
 static String currentLabel(Current current){
  int shown=displayCode(current);
  if(shown>=51&&!Double.isFinite(current.precipitation))
   return "Possibilidade de "+label(shown).toLowerCase(java.util.Locale.ROOT);
  return label(shown);
 }
 static String label(int code){
  switch(code){
   case 0:return "Céu limpo";
   case 1:return "Poucas nuvens";
   case 2:return "Parcialmente nublado";
   case 3:return "Encoberto";
   case 45:case 48:return "Neblina";
   case 51:case 53:case 55:return "Garoa";
   case 56:case 57:return "Garoa congelante";
   case 61:return "Chuva fraca";
   case 63:return "Chuva";
   case 65:return "Chuva forte";
   case 66:case 67:return "Chuva congelante";
   case 71:case 73:case 75:case 77:return "Neve";
   case 80:return "Pancadas fracas";
   case 81:return "Pancadas de chuva";
   case 82:return "Pancadas fortes";
   case 85:case 86:return "Pancadas de neve";
   case 95:return "Trovoadas";
   case 96:case 99:return "Trovoadas com granizo";
   default:return "Condição indisponível";
  }
 }
 static int icon(int code,long at){
  // WMO codes keep their own glyph: storm and hail never fall back to
  // plain rain, fog never falls back to a generic cloud.
  if(code==95)return PhoneIcons.STORM;
  if(code==96||code==99)return PhoneIcons.HAIL;
  if(code==45||code==48)return PhoneIcons.FOG;
  if(code==0)return PhoneDaylight.isDay(at)?PhoneIcons.SUN:PhoneIcons.MOON;
  if(code==1||code==2)return PhoneDaylight.isDay(at)?PhoneIcons.PARTLY:PhoneIcons.PARTLY_NIGHT;
  if(code>=71&&code<=77||code==85||code==86)return PhoneIcons.SNOW;
  if(code>=51&&code<=82)return PhoneIcons.RAIN;
  if(code>=0)return PhoneIcons.CLOUD;
  return PhoneIcons.UNKNOWN;
 }
 // Precise sensation, from another source than the Open-Meteo
 // apparent_temperature that kept misleading Helber (27 degrees
 // showing 30 at night; 35 showing 40 at 33% humidity, 25/12):
 // that field adds a solar-radiation term on top of humidity, so
 // dry midday heat inflates by five degrees. The displayed value
 // now comes from MET Norway Locationforecast apparent_air_
 // temperature (see withMetFeels), applied as its delta over its
 // own air temperature so it stays consistent with the displayed
 // temperature. When MET is unavailable (or for a cached payload),
 // the fallback is the standard shade indices computed from the
 // displayed readings themselves: NWS heat index (Rothfusz) for
 // heat, Environment Canada wind chill for cold, air temperature
 // in between. 35/33% therefore reads about 35, 27/64% about 28.
 static double displayFeels(Current current){return current.feels;}
 static double displayFeels(Hour hour){return hour.feels;}
 static double preciseFeels(double temperature,double humidity,double wind){
  if(!Double.isFinite(temperature))return Double.NaN;
  if(temperature<=10&&Double.isFinite(wind)&&wind>4.8){
   double v=Math.pow(wind,0.16);
   return 13.12+0.6215*temperature-11.37*v+0.3965*temperature*v;
  }
  if(!Double.isFinite(humidity))return temperature;
  double t=temperature*9/5+32,rh=Math.max(0,Math.min(100,humidity));
  double simple=0.5*(t+61+(t-68)*1.2+rh*0.094);
  double heat=(simple+t)/2;
  if(heat>=80){
   heat=-42.379+2.04901523*t+10.14333127*rh-0.22475541*t*rh
    -0.00683783*t*t-0.05481717*rh*rh+0.00122874*t*t*rh
    +0.00085282*t*rh*rh-0.00000199*t*t*rh*rh;
   if(rh<13&&t<=112)heat-=((13-rh)/4)*Math.sqrt((17-Math.abs(t-95))/17);
   else if(rh>85&&t<=87)heat+=((rh-85)/10)*((87-t)/5);
  }
  return Math.max(temperature,(heat-32)*5/9);
 }
 // MET Norway is free, keyless and global; its terms require an
 // identifying User-Agent and attribution (CC BY 4.0), shown on
 // the shared card. Coordinates are rounded to four decimals.
 private static Forecast withMetFeels(Forecast forecast,PhoneLocalWeather.City city)throws Exception{
  String url=String.format(Locale.US,
   "https://api.met.no/weatherapi/locationforecast/2.0/complete?lat=%.4f&lon=%.4f",
   city.lat,city.lon);
  HttpURLConnection connection=(HttpURLConnection)new URL(url).openConnection();
  connection.setConnectTimeout(5000);connection.setReadTimeout(9000);
  connection.setInstanceFollowRedirects(false);
  connection.setRequestProperty("User-Agent","ArgosOrbis/0.1.126 (+https://argosorbis.com.br)");
  Map<Long,Double> deltaByHour=new HashMap<>();
  try{
   if(connection.getResponseCode()!=200)throw new IOException("MET Norway indisponível");
   JSONObject payload;
   try(InputStream stream=connection.getInputStream()){
    payload=new JSONObject(read(stream,240_000));
   }
   JSONArray series=payload.getJSONObject("properties").getJSONArray("timeseries");
   for(int i=0;i<series.length();i++){
    JSONObject entry=series.getJSONObject(i);
    long at=java.time.Instant.parse(entry.getString("time")).toEpochMilli();
    JSONObject details=entry.getJSONObject("data").getJSONObject("instant")
     .getJSONObject("details");
    double air=details.optDouble("air_temperature",Double.NaN);
    double apparent=details.optDouble("apparent_air_temperature",Double.NaN);
    if(Double.isFinite(air)&&Double.isFinite(apparent))
     deltaByHour.put(at,apparent-air);
   }
  }finally{connection.disconnect();}
  if(deltaByHour.isEmpty())throw new IOException("MET Norway sem sensação");
  Current c=forecast.current;
  Double currentDelta=null;long best=Long.MAX_VALUE;
  for(Map.Entry<Long,Double> e:deltaByHour.entrySet()){
   long distance=Math.abs(e.getKey()-c.at);
   if(distance<best){best=distance;currentDelta=e.getValue();}
  }
  Current current=c;
  boolean applied=false;
  if(currentDelta!=null&&best<=90*60_000L){
   current=new Current(c.at,c.temperature,bounded(c.temperature+currentDelta,-90,75),
    c.humidity,c.wind,c.code,c.precipitation,c.cloudCover);
   applied=Double.isFinite(current.feels);
  }
  List<Hour> hours=new ArrayList<>(forecast.hours.size());
  for(Hour h:forecast.hours){
   Double delta=deltaByHour.get(h.at);
   if(delta!=null&&Double.isFinite(h.temperature)){
    double feels=bounded(h.temperature+delta,-90,75);
    hours.add(new Hour(h.at,h.temperature,feels,h.rainChance,h.rainAmount,h.humidity,h.wind,h.uv));
    applied|=Double.isFinite(feels);
   }else hours.add(h);
  }
  if(!applied)throw new IOException("MET Norway sem hora correspondente");
  return new Forecast(forecast.cityId,forecast.checkedAt,current,
   List.copyOf(hours),forecast.days,forecast.raw,true);
 }
 // Estimated rain volume of the displayed 24 hours, summed from the
 // same Open-Meteo hourly precipitation. Any missing hour makes the
 // total unavailable instead of inventing the rest.
 static double rainVolume24h(List<Hour> hours){
  if(hours==null||hours.size()!=24)return Double.NaN;
  double total=0;
  for(Hour hour:hours){
   if(!Double.isFinite(hour.rainAmount))return Double.NaN;
   total+=hour.rainAmount;
  }
  return total;
 }
 static String number(double value){
  if(!Double.isFinite(value))return "—";
  return String.format(Locale.forLanguageTag("pt-BR"),"%.1f",value);
 }
 static String rounded(double value){
  return Double.isFinite(value)?String.valueOf(Math.round(value)):"—";
 }
 private static double bounded(double value,double min,double max){
  return value>=min&&value<=max?value:Double.NaN;
 }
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
