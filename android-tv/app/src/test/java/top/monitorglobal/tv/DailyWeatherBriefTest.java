package top.monitorglobal.tv;

import java.time.Instant;
import java.time.LocalDate;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;
import static org.junit.Assert.*;

public class DailyWeatherBriefTest {
 @Test public void eveningTargetsTomorrowAcrossTheMonthBoundary(){
  long before=Instant.parse("2026-12-01T02:44:00Z").toEpochMilli();
  long evening=Instant.parse("2026-12-01T02:45:00Z").toEpochMilli();
  assertNull(DailyWeatherBrief.due(before));
  assertEquals(evening,DailyWeatherBrief.next(before));
  DailyWeatherBrief.Slot slot=DailyWeatherBrief.due(evening);
  assertEquals(LocalDate.of(2026,12,1),slot.date());
  assertEquals("Amanhã · Liberdade · 01/12",slot.title());
  assertNull(DailyWeatherBrief.due(Instant.parse("2026-12-01T03:00:00Z").toEpochMilli()));
 }
 @Test public void morningUsesTodayAndIgnoresPastStormHours()throws Exception{
  long now=Instant.parse("2026-12-01T14:30:00Z").toEpochMilli();
  DailyWeatherBrief.Slot slot=DailyWeatherBrief.due(now);
  JSONObject data=new JSONObject("{\"timezone\":\"America/Sao_Paulo\",\"daily\":{\"time\":[\"2026-12-01\"],"
   +"\"temperature_2m_min\":[19],\"temperature_2m_max\":[28]},\"hourly\":{\"time\":[\"2026-12-01T07:00\",\"2026-12-01T16:00\"],"
   +"\"precipitation_probability\":[90,55],\"weather_code\":[95,61]}}");
  assertEquals("Hoje · Liberdade · 01/12",slot.title());
  assertEquals("Mín. 19 °C · máx. 28 °C. Maior chance de chuva às 16h (55%).",DailyWeatherBrief.summarize(data,slot,now));
 }

 /** Exemplo Open-Meteo completo (5 dias, 48 horas) como o fetch
  *  real pede: daily min/max/chuva e hourly temp/chance/vento. */
 private static JSONObject openMeteoExample()throws Exception{
  JSONArray times=new JSONArray(),temps=new JSONArray(),
   chances=new JSONArray(),codes=new JSONArray(),winds=new JSONArray(),
   gusts=new JSONArray(),humids=new JSONArray();
  for(int day=1;day<=2;day++)for(int hour=0;hour<24;hour++){
   times.put(String.format("2026-12-%02dT%02d:00",day,hour));
   temps.put(20+(hour%5));
   boolean peak=day==1&&hour==16;
   chances.put(peak?55:10);
   codes.put(peak?61:2);
   winds.put(12);gusts.put(25);humids.put(70);
  }
  JSONObject hourly=new JSONObject()
   .put("time",times).put("temperature_2m",temps)
   .put("precipitation_probability",chances).put("weather_code",codes)
   .put("wind_speed_10m",winds).put("wind_gusts_10m",gusts)
   .put("relative_humidity_2m",humids);
  JSONObject daily=new JSONObject()
   .put("time",new JSONArray()
    .put("2026-12-01").put("2026-12-02").put("2026-12-03")
    .put("2026-12-04").put("2026-12-05"))
   .put("temperature_2m_min",new JSONArray().put(19).put(18).put(17).put(18).put(19))
   .put("temperature_2m_max",new JSONArray().put(28).put(27).put(26).put(27).put(29))
   .put("precipitation_sum",new JSONArray().put(4.2).put(1.0).put(0).put(0).put(0.5))
   .put("precipitation_probability_max",new JSONArray().put(55).put(40).put(20).put(10).put(5))
   .put("weather_code",new JSONArray().put(61).put(2).put(1).put(0).put(3));
  return new JSONObject().put("timezone","America/Sao_Paulo")
   .put("daily",daily).put("hourly",hourly);
 }
 private static DailyWeatherBrief.Forecast premiumForecast()throws Exception{
  long now=Instant.parse("2026-12-01T14:30:00Z").toEpochMilli();
  return DailyWeatherBrief.parse(openMeteoExample(),
   DailyWeatherBrief.due(now),now);
 }

 @Test public void parseBuildsHoursDaysAndComplementaryTicker()throws Exception{
  // Previsao premium (Helber, 2026-12-22): horas e dias reais do
  // Open-Meteo, ticker complementar sem repetir o summary.
  DailyWeatherBrief.Forecast forecast=premiumForecast();
  assertEquals("Mín. 19 °C · máx. 28 °C. Maior chance de chuva às 16h (55%).",
   forecast.summary);
  assertEquals(19,forecast.min,0.001);
  assertEquals(28,forecast.max,0.001);
  assertEquals(16,forecast.peakHour);
  assertEquals(55,forecast.peakChance);
  assertFalse(forecast.storm);
  // 12 horas a partir das 11h locais (slot da manha).
  assertEquals(12,forecast.hours.size());
  assertEquals(11,forecast.hours.get(0).hour);
  assertEquals(21,forecast.hours.get(0).temp,0.001);
  assertEquals(10,forecast.hours.get(0).chance);
  assertEquals(12,forecast.hours.get(0).wind,0.001);
  assertEquals(25,forecast.hours.get(0).gust,0.001);
  assertEquals(70,forecast.hours.get(0).humidity);
  assertEquals(2,forecast.hours.get(0).code);
  assertEquals(16,forecast.hours.get(5).hour);
  assertEquals(55,forecast.hours.get(5).chance);
  assertEquals(61,forecast.hours.get(5).code);
  assertEquals(22,forecast.hours.get(11).hour);
  // 5 dias a partir de hoje.
  assertEquals(5,forecast.days.size());
  assertEquals("2026-12-01",forecast.days.get(0).date);
  assertEquals(19,forecast.days.get(0).min,0.001);
  assertEquals(28,forecast.days.get(0).max,0.001);
  assertEquals(55,forecast.days.get(0).chance);
  assertEquals(61,forecast.days.get(0).code);
  assertEquals(4.2,forecast.days.get(0).precip,0.001);
  assertEquals("2026-12-05",forecast.days.get(4).date);
  // Ticker complementa (agora/vento/umidade/amanha), nunca repete
  // o corpo da tarja.
  assertTrue(forecast.ticker.contains("Liberdade · São Paulo – SP · previsão Open-Meteo"));
  assertTrue(forecast.ticker.contains("agora 21 °C"));
  assertTrue(forecast.ticker.contains("vento 12 km/h"));
  assertTrue(forecast.ticker.contains("umidade 70%"));
  assertTrue(forecast.ticker.contains("amanhã 18–27 °C, chuva 40%"));
  assertFalse(forecast.ticker.contains(forecast.summary));
  assertFalse(forecast.ticker.contains("Mín."));
  assertFalse(forecast.ticker.contains("Maior chance de chuva"));
  // Hora a hora NAO repete no ticker (foto 2026-12-27 11:31:
  // repetido na central, na lateral e no rodape); ele mora
  // grande nas celulas e nas linhas da lateral.
  assertFalse(forecast.ticker.contains("chuva hora a hora"));
  assertFalse(forecast.ticker.contains("11h 10%"));
  assertFalse(forecast.ticker.toLowerCase().contains("granizo"));
  assertFalse(forecast.hail());
  assertTrue(forecast.detailText().contains("16h · 55% · "));
  // Lateral DETALHES em linhas (foto 2026-12-22 23:46): hora a
  // hora nunca vira blocao achatado atras do relogio.
  assertTrue(forecast.detailText().startsWith("Chance de chuva hora a hora:\n11h · 10% · "));
  assertFalse(forecast.detailText().contains(forecast.summary));
  assertFalse(forecast.detailText().contains("Mín."));
  assertFalse(forecast.detailText().toLowerCase().contains("granizo"));
  assertTrue(forecast.validUntil>
   Instant.parse("2026-12-01T14:30:00Z").toEpochMilli());
 }

 @Test public void forecastJsonRoundTripKeepsEveryField()throws Exception{
  // forecastJson do fio do Mosaico: json -> fromJson sem perder
  // summary/ticker/horas/dias (Helber, 2026-12-22).
  DailyWeatherBrief.Forecast forecast=premiumForecast();
  String json=DailyWeatherBrief.json(forecast);
  assertTrue("forecastJson cabe no teto do fio",json.length()<=4000);
  DailyWeatherBrief.Forecast restored=DailyWeatherBrief.fromJson(json);
  assertNotNull(restored);
  assertEquals(forecast.summary,restored.summary);
  assertEquals(forecast.ticker,restored.ticker);
  assertEquals(forecast.min,restored.min,0.001);
  assertEquals(forecast.max,restored.max,0.001);
  assertEquals(forecast.peakHour,restored.peakHour);
  assertEquals(forecast.peakChance,restored.peakChance);
  assertEquals(forecast.storm,restored.storm);
  assertEquals(forecast.hailHour,restored.hailHour);
  assertEquals(forecast.hailChance,restored.hailChance);
  assertEquals(forecast.validUntil,restored.validUntil);
  assertEquals(forecast.hours.size(),restored.hours.size());
  for(int i=0;i<forecast.hours.size();i++){
   DailyWeatherBrief.Hour a=forecast.hours.get(i),b=restored.hours.get(i);
   assertEquals(a.hour,b.hour);
   assertEquals(a.temp,b.temp,0.001);
   assertEquals(a.chance,b.chance);
   assertEquals(a.wind,b.wind,0.001);
   assertEquals(a.gust,b.gust,0.001);
   assertEquals(a.humidity,b.humidity);
   assertEquals(a.code,b.code);
  }
  assertEquals(forecast.days.size(),restored.days.size());
  for(int i=0;i<forecast.days.size();i++){
   DailyWeatherBrief.Day a=forecast.days.get(i),b=restored.days.get(i);
   assertEquals(a.date,b.date);
   assertEquals(a.min,b.min,0.001);
   assertEquals(a.max,b.max,0.001);
   assertEquals(a.chance,b.chance);
   assertEquals(a.code,b.code);
   assertEquals(a.precip,b.precip,0.001);
  }
  // Ausencia honesta: lixo/vazio/acima do teto nao vira previsao.
  assertNull(DailyWeatherBrief.fromJson(null));
  assertNull(DailyWeatherBrief.fromJson(""));
  assertNull(DailyWeatherBrief.fromJson("nao e json"));
  assertNull(DailyWeatherBrief.fromJson("{\"min\":1,\"max\":2}".repeat(300)));
 }

 @Test public void hailOnlyWhenSourceCodeSaysSo()throws Exception{
  // Granizo (Helber, 2026-12-22): so weather_code 96/99 do
  // Open-Meteo indica; 95 (trovoada sem granizo) nao vira granizo.
  long now=Instant.parse("2026-12-01T14:30:00Z").toEpochMilli();
  DailyWeatherBrief.Slot slot=DailyWeatherBrief.due(now);
  JSONObject data=new JSONObject("{\"timezone\":\"America/Sao_Paulo\",\"daily\":{\"time\":[\"2026-12-01\"],"
   +"\"temperature_2m_min\":[19],\"temperature_2m_max\":[28]},\"hourly\":{\"time\":[\"2026-12-01T14:00\",\"2026-12-01T15:00\",\"2026-12-01T16:00\"],"
   +"\"precipitation_probability\":[69,32,44],\"weather_code\":[96,95,99],"
   +"\"temperature_2m\":[31,30,29]}}");
  DailyWeatherBrief.Forecast forecast=DailyWeatherBrief.parse(data,slot,now);
  assertTrue(forecast.hail());
  assertEquals(14,forecast.hailHour);
  assertEquals(69,forecast.hailChance);
  assertTrue(forecast.summary.contains("granizo por volta das 14h (69%)"));
  assertTrue(forecast.ticker.contains("granizo possível ~14h (69%)"));
  assertFalse(forecast.ticker.contains("14h 69%"));
  assertTrue(forecast.detailText().contains("14h · 69% · 31°C · granizo possível"));
  assertTrue(forecast.detailText().contains("15h · 32% ·"));
  DailyWeatherBrief.Forecast restored=
   DailyWeatherBrief.fromJson(DailyWeatherBrief.json(forecast));
  assertNotNull(restored);
  assertEquals(14,restored.hailHour);
  assertEquals(69,restored.hailChance);
 }
}
