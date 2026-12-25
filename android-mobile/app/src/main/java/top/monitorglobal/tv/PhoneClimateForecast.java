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
  final double temperature,feels,rainChance,humidity,wind,uv;
  Hour(long at,double temperature,double feels,double rainChance,double humidity,double wind,double uv){
   this.at=at;this.temperature=temperature;this.feels=feels;this.rainChance=rainChance;
   this.humidity=humidity;this.wind=wind;this.uv=uv;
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
  Forecast(String cityId,long checkedAt,Current current,List<Hour> hours,List<Day> days,String raw){
   this.cityId=cityId;this.checkedAt=checkedAt;this.current=current;this.hours=hours;this.days=days;this.raw=raw;
  }
  boolean fresh(long now){return checkedAt<=now+5*60_000L&&now-checkedAt<=FRESH_MS;}
  boolean cacheUsable(long now){return checkedAt<=now+5*60_000L&&now-checkedAt<=CACHE_MS;}
 }

 static Forecast fetch(PhoneLocalWeather.City city)throws Exception{
  String url="https://api.open-meteo.com/v1/forecast?latitude="+city.lat+"&longitude="+city.lon+
   "&current=temperature_2m,relative_humidity_2m,apparent_temperature,weather_code,wind_speed_10m,precipitation,cloud_cover"+
   "&hourly=temperature_2m,apparent_temperature,precipitation_probability,relative_humidity_2m,wind_speed_10m,uv_index"+
   "&daily=weather_code,temperature_2m_max,temperature_2m_min,precipitation_probability_max,wind_speed_10m_max"+
   "&timezone=auto&timeformat=unixtime&forecast_days=16";
  HttpURLConnection connection=(HttpURLConnection)new URL(url).openConnection();
  connection.setConnectTimeout(5000);connection.setReadTimeout(9000);connection.setInstanceFollowRedirects(false);
  try{
   if(connection.getResponseCode()!=200)throw new IOException("Previsão detalhada indisponível");
   try(InputStream stream=connection.getInputStream()){
    String raw=read(stream,240_000);
    long now=System.currentTimeMillis();
    return parse(new JSONObject(raw),city,now,now,raw);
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

  JSONObject hourly=payload.getJSONObject("hourly"),hourlyUnits=payload.getJSONObject("hourly_units");
  if(!"°C".equals(hourlyUnits.optString("temperature_2m"))||!"%".equals(hourlyUnits.optString("precipitation_probability"))||
    !"km/h".equals(hourlyUnits.optString("wind_speed_10m")))throw new JSONException("Unidades horárias inválidas");
  JSONArray times=hourly.getJSONArray("time");
  JSONArray temperature=hourly.getJSONArray("temperature_2m"),feels=hourly.getJSONArray("apparent_temperature");
  JSONArray rain=hourly.getJSONArray("precipitation_probability"),humidity=hourly.getJSONArray("relative_humidity_2m");
  JSONArray wind=hourly.getJSONArray("wind_speed_10m"),uv=hourly.getJSONArray("uv_index");
  int length=times.length();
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
    bounded(feels.optDouble(i,Double.NaN),-90,75),
    bounded(rain.optDouble(i,Double.NaN),0,100),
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
 // Open-Meteo apparent_temperature is a model estimate, not an
 // observation. Helber's 25/12 01:40 card showed 27 degrees with a
 // 30-degree sensation at 64% humidity and 3.7 km/h wind at night:
 // the other displayed readings did not sustain that jump, and he
 // said it was not how it felt. A sensation more than 2 degrees
 // away from the temperature only enters when the displayed
 // conditions support it (very humid air or strong sun for heat,
 // strong wind for cold); otherwise it is honestly unavailable
 // instead of asserted. The raw model value stays in the payload.
 // Helber's 25/12 10:59 card then showed 34 degrees, few clouds
 // and no sensation at all: the sky label came from the weather
 // code while this gate only looked at the cloud-cover percent,
 // so the two readings disagreed and the sun lost. Daytime heat
 // is therefore also sustained by the displayed sky itself
 // (clear / few clouds / partly cloudy) or by partial cloud
 // cover, not only by near-clear sky.
 static double displayFeels(Current current){
  return displayFeels(current.temperature,current.feels,current.humidity,
   current.wind,Double.NaN,current.at,current.cloudCover,current.code);
 }
 static double displayFeels(Hour hour){
  return displayFeels(hour.temperature,hour.feels,hour.humidity,
   hour.wind,hour.uv,hour.at,Double.NaN,-1);
 }
 private static double displayFeels(double temperature,double feels,
   double humidity,double wind,double uv,long at,double cloudCover,int code){
  if(!Double.isFinite(temperature)||!Double.isFinite(feels))return Double.NaN;
  double delta=feels-temperature;
  if(Math.abs(delta)<=2)return feels;
  if(delta>2&&(humidity>=80||uv>=6||
   (PhoneDaylight.isDay(at)&&((code>=0&&code<=2)||
    (Double.isFinite(cloudCover)&&cloudCover<=70)))))
   return feels;
  if(delta<-2&&wind>=15)return feels;
  return Double.NaN;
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
