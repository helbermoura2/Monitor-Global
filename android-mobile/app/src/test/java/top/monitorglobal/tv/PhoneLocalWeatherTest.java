package top.monitorglobal.tv;

import java.util.List;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;
import static org.junit.Assert.*;

public class PhoneLocalWeatherTest {
 private final PhoneLocalWeather.City curitiba=new PhoneLocalWeather.City("4106902","Curitiba","PR",-49.27,-25.42);

 @Test public void municipalitySearchAndWarningMatchRequireTheRightState(){
  assertEquals(List.of(curitiba),PhoneLocalWeather.search(List.of(curitiba,PhoneLocalWeather.DEFAULT),"curi, pr"));
  assertTrue(PhoneLocalWeather.search(List.of(curitiba),"curi, sp").isEmpty());
  assertTrue(PhoneLocalWeather.includesCity("Curitiba/PR, Pinhais/PR",curitiba));
  assertFalse(PhoneLocalWeather.includesCity("Curitiba/SP",curitiba));
  assertFalse(PhoneLocalWeather.includesCity("Região metropolitana de Curitiba/PR",curitiba));
  assertEquals(curitiba.title(),PhoneLocalWeather.restore(curitiba.encode().toString()).title());
 }

 @Test public void forecastKeepsMissingValuesAndDropsHoursOutsideTheWindow()throws Exception{
  long start=1_800_000_000L/3600*3600;
  JSONObject hours=new JSONObject()
   .put("time",new JSONArray().put(start-3600).put(start).put(start+3600).put(start+14_400))
   .put("temperature_2m",new JSONArray().put(18).put(JSONObject.NULL).put(22).put(21))
   .put("precipitation_probability",new JSONArray().put(0).put(60).put(JSONObject.NULL).put(50));
  JSONObject payload=new JSONObject().put("latitude",curitiba.lat).put("longitude",curitiba.lon)
   .put("utc_offset_seconds",0).put("hourly_units",new JSONObject().put("temperature_2m","°C").put("precipitation_probability","%"))
   .put("hourly",hours);
  var forecast=PhoneLocalWeather.parseForecast(payload,curitiba,start*1000+1);
  assertEquals(2,forecast.hours.size());
  assertEquals((start+3600)*1000,forecast.hours.get(0).at);
  assertTrue(Double.isNaN(forecast.hours.get(0).probability));
  assertEquals(50,forecast.hours.get(1).probability,0);
  assertTrue(forecast.fresh((start+3600)*1000));
 }
}
