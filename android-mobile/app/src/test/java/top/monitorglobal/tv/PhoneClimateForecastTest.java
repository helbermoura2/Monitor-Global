package top.monitorglobal.tv;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;
import static org.junit.Assert.*;

public class PhoneClimateForecastTest {
 private JSONObject payload(long start)throws Exception{
  JSONArray hourTimes=new JSONArray(),temperature=new JSONArray(),feels=new JSONArray(),rain=new JSONArray();
  JSONArray humidity=new JSONArray(),wind=new JSONArray(),uv=new JSONArray();
  for(int i=0;i<360;i++){
   hourTimes.put(start/1000+i*3600L);
   temperature.put(20+i%10);feels.put(21+i%10);rain.put(i%101);
   humidity.put(60);wind.put(8);uv.put(i%12);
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
    .put("relative_humidity_2m",humidity).put("wind_speed_10m",wind).put("uv_index",uv))
   .put("hourly_units",new JSONObject().put("temperature_2m","°C")
    .put("precipitation_probability","%").put("wind_speed_10m","km/h"))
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

 @Test public void rejectsWrongCoordinates()throws Exception{
  long start=1_800_000_000_000L/86_400_000L*86_400_000L;
  JSONObject payload=payload(start).put("latitude",0);
  try{
   PhoneClimateForecast.parse(payload,PhoneLocalWeather.DEFAULT,start,start,"{}");
   fail("expected invalid coordinates");
  }catch(org.json.JSONException expected){}
 }
}
