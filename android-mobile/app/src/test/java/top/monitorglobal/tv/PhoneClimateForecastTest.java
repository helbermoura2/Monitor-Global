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

 @Test public void sensationOnlyWhenDisplayedReadingsSustainIt(){
  // Helber's photo, 25/12 01:40: 27 degrees, model sensation 30,
  // humidity 64%, wind 3.7 km/h, night. Not sustained: unavailable.
  long night=1_800_000_000_000L/86_400_000L*86_400_000L+100*60_000L;
  var photo=new PhoneClimateForecast.Current(night,27,30,64,3.7,0,0,5);
  assertTrue(Double.isNaN(PhoneClimateForecast.displayFeels(photo)));
  // Close to the temperature it enters as-is.
  var close=new PhoneClimateForecast.Current(night,27,28.5,64,3.7,0,0,5);
  assertEquals(28.5,PhoneClimateForecast.displayFeels(close),.01);
  // Very humid air sustains a hotter sensation at night.
  var humid=new PhoneClimateForecast.Current(night,27,30,85,3.7,0,0,5);
  assertEquals(30,PhoneClimateForecast.displayFeels(humid),.01);
  // Strong wind sustains a colder sensation; calm air does not.
  var windy=new PhoneClimateForecast.Current(night,20,16,60,30,0,0,5);
  assertEquals(16,PhoneClimateForecast.displayFeels(windy),.01);
  var calm=new PhoneClimateForecast.Current(night,20,16,60,3,0,0,5);
  assertTrue(Double.isNaN(PhoneClimateForecast.displayFeels(calm)));
  // Helber's photo, 25/12 10:59: 34 degrees, few clouds (code 1),
  // humidity 35%, wind 3.3 km/h, late morning. The displayed sky
  // sustains the sensation even when the cloud-cover percent
  // disagrees with the label.
  long day=1_800_000_000_000L/86_400_000L*86_400_000L+14*3_600_000L;
  var sunnyCard=new PhoneClimateForecast.Current(day,34,38,35,3.3,1,0,55);
  assertEquals(38,PhoneClimateForecast.displayFeels(sunnyCard),.01);
  // Partial cloud cover in daytime also sustains it.
  var partly=new PhoneClimateForecast.Current(day,34,38,35,3.3,2,0,70);
  assertEquals(38,PhoneClimateForecast.displayFeels(partly),.01);
  // Overcast daytime sky with no other support still does not.
  var overcast=new PhoneClimateForecast.Current(day,34,38,35,3.3,3,0,95);
  assertTrue(Double.isNaN(PhoneClimateForecast.displayFeels(overcast)));
  // Strong sun sustains a hotter hourly sensation.
  var sunny=new PhoneClimateForecast.Hour(night,34,38,35,3,0,9);
  assertEquals(38,PhoneClimateForecast.displayFeels(sunny),.01);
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
