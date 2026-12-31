package top.monitorglobal.tv;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;
import static org.junit.Assert.*;

public class PhoneClimateForecastTest {
 private JSONObject payload(long start)throws Exception{
  JSONArray hourTimes=new JSONArray(),temperature=new JSONArray(),feels=new JSONArray(),rain=new JSONArray();
  JSONArray humidity=new JSONArray(),wind=new JSONArray(),uv=new JSONArray(),amount=new JSONArray();
  for(int i=0;i<360;i++){
   hourTimes.put(start/1000+i*3600L);
   temperature.put(20+i%10);feels.put(21+i%10);rain.put(i%101);
   humidity.put(60);wind.put(8);uv.put(i%12);amount.put(0.5);
  }
  JSONArray dayTimes=new JSONArray(),codes=new JSONArray(),max=new JSONArray(),min=new JSONArray();
  JSONArray dayRain=new JSONArray(),dayWind=new JSONArray();
  for(int i=0;i<15;i++){
   dayTimes.put(start/1000+i*86_400L);codes.put(i==0?61:2);
   max.put(30-i%5);min.put(19+i%4);dayRain.put(40+i);dayWind.put(12+i);
  }
  return new JSONObject()
   .put("latitude",-23.58).put("longitude",-46.66).put("utc_offset_seconds",-10_800)
   .put("current",new JSONObject().put("time",start/1000+900).put("temperature_2m",25.4)
    .put("apparent_temperature",27.1).put("relative_humidity_2m",70).put("wind_speed_10m",6.2)
    .put("weather_code",61))
   .put("current_units",new JSONObject().put("temperature_2m","°C").put("apparent_temperature","°C")
    .put("relative_humidity_2m","%").put("wind_speed_10m","km/h"))
   .put("hourly",new JSONObject().put("time",hourTimes).put("temperature_2m",temperature)
    .put("apparent_temperature",feels).put("precipitation_probability",rain)
    .put("precipitation",amount)
    .put("relative_humidity_2m",humidity).put("wind_speed_10m",wind).put("uv_index",uv))
   .put("hourly_units",new JSONObject().put("temperature_2m","°C")
    .put("precipitation_probability","%").put("precipitation","mm").put("wind_speed_10m","km/h"))
   .put("daily",new JSONObject().put("time",dayTimes).put("weather_code",codes)
    .put("temperature_2m_max",max).put("temperature_2m_min",min)
    .put("precipitation_probability_max",dayRain).put("wind_speed_10m_max",dayWind))
   .put("daily_units",new JSONObject().put("temperature_2m_max","°C")
    .put("precipitation_probability_max","%").put("wind_speed_10m_max","km/h"));
 }

 @Test public void parsesCurrentNext24HoursAnd15Days()throws Exception{
  long start=1_800_000_000_000L/86_400_000L*86_400_000L;
  var forecast=PhoneClimateForecast.parse(payload(start),PhoneLocalWeather.DEFAULT,start+1_800_000,start,"{}");
  assertEquals(24,forecast.hours.size());
  assertEquals(15,forecast.days.size());
  assertEquals(25.4,forecast.current.temperature,.01);
  assertEquals("Chuva fraca",PhoneClimateForecast.label(forecast.current.code));
  assertTrue(forecast.fresh(start+60_000));
  assertFalse(forecast.fresh(start+2*3_600_000L));
  assertTrue(forecast.cacheUsable(start+2*3_600_000L));
 }

 @Test public void sensationIsPreciseNotSolarInflated(){
  // Helber's photos, 25/12: 27 degrees at 64% humidity at night
  // read 30, and 35 degrees at 33% humidity read 40, both from
  // Open-Meteo apparent_temperature with its solar term. The
  // precise shade indices read about 28 and about 35 instead.
  assertEquals(28.4,PhoneClimateForecast.preciseFeels(27,64,3.7),.2);
  assertEquals(35.3,PhoneClimateForecast.preciseFeels(35,33,3.9),.2);
  assertEquals(34.3,PhoneClimateForecast.preciseFeels(34,35,3.3),.2);
  // Humid heat really does feel hotter; dry heat barely moves.
  assertTrue(PhoneClimateForecast.preciseFeels(30,85,5)>36);
  assertTrue(PhoneClimateForecast.preciseFeels(35,20,5)<36);
  // Cold wind chill, and mild air reads as itself.
  assertTrue(PhoneClimateForecast.preciseFeels(5,60,30)<1);
  assertEquals(20,PhoneClimateForecast.preciseFeels(20,60,3),.01);
  // Parse ignores the payload apparent_temperature entirely:
  // the fixture says 27.1 for 25.4 degrees at 70% humidity, the
  // precise value is the heat index of the displayed readings.
  long start=1_800_000_000_000L/86_400_000L*86_400_000L;
  try{
   var forecast=PhoneClimateForecast.parse(payload(start),
    PhoneLocalWeather.DEFAULT,start+1_800_000,start,"{}");
   assertEquals(PhoneClimateForecast.preciseFeels(25.4,70,6.2),
    PhoneClimateForecast.displayFeels(forecast.current),.01);
   assertFalse(forecast.metFeels);
  }catch(Exception e){fail(e.toString());}
 }

 @Test public void rainVolume24hSumsOnlyRealHourlyAmounts()throws Exception{
  long start=1_800_000_000_000L/86_400_000L*86_400_000L;
  var forecast=PhoneClimateForecast.parse(payload(start),PhoneLocalWeather.DEFAULT,start+1_800_000,start,"{}");
  // 24 hours at 0,5 mm each, from the same Open-Meteo payload.
  assertEquals(12.0,PhoneClimateForecast.rainVolume24h(forecast.hours),.01);
  // Cached payload without hourly precipitation: no invented volume,
  // and the forecast itself still parses.
  JSONObject legacy=payload(start);
  legacy.getJSONObject("hourly").remove("precipitation");
  legacy.getJSONObject("hourly_units").remove("precipitation");
  var cached=PhoneClimateForecast.parse(legacy,PhoneLocalWeather.DEFAULT,start+1_800_000,start,"{}");
  assertTrue(Double.isNaN(PhoneClimateForecast.rainVolume24h(cached.hours)));
  // One missing hour also makes the total unavailable.
  JSONObject partial=payload(start);
  partial.getJSONObject("hourly").getJSONArray("precipitation").put(3,JSONObject.NULL);
  var incomplete=PhoneClimateForecast.parse(partial,PhoneLocalWeather.DEFAULT,start+1_800_000,start,"{}");
  assertTrue(Double.isNaN(PhoneClimateForecast.rainVolume24h(incomplete.hours)));
 }

 @Test public void rejectsWrongCoordinates()throws Exception{
  long start=1_800_000_000_000L/86_400_000L*86_400_000L;
  JSONObject payload=payload(start).put("latitude",0);
  try{
   PhoneClimateForecast.parse(payload,PhoneLocalWeather.DEFAULT,start,start,"{}");
   fail("expected invalid coordinates");
  }catch(org.json.JSONException expected){}
 }
}
