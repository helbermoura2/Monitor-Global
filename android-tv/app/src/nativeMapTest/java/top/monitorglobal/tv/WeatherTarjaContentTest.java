package top.monitorglobal.tv;
import android.content.Context;import android.view.ViewGroup;import org.junit.Test;import org.junit.runner.RunWith;import org.robolectric.*;import org.robolectric.annotation.*;import static org.junit.Assert.*;
/** Tarja pronta de temperatura INTEIRA na rota host: o conteudo
 *  que o overlay original desenha (corpo + ticker com briefing
 *  IA/outlook/tendencia + descricao) tem que sair igual via
 *  MosaicoEventDetails -> ArgosTarja.WeatherData -> core.
 *  Nunca mudar/enxugar a tarja pronta; so montar a lateral. */
@RunWith(RobolectricTestRunner.class) @Config(sdk=35,qualifiers="w1280dp-h720dp-land-hdpi") @GraphicsMode(GraphicsMode.Mode.NATIVE)
public class WeatherTarjaContentTest {
 private Object field(Object target,String name)throws Exception{
  java.lang.reflect.Field f=target.getClass().getDeclaredField(name);
  f.setAccessible(true);return f.get(target);
 }
 @Test public void hostWeatherStripCarriesWholeReadyContent()throws Exception{
  Context c=RuntimeEnvironment.getApplication();
  long now=System.currentTimeMillis();
  RainForecast.Summary rain=new RainForecast.Summary("soon","moderada",
   "Chuva prevista em ~12 min",0,1.8,"Pode terminar em ~47 min a partir de agora",
   now-60000,now+600000,false,12,47,35,3.1,"Duração estimada: ~35 min");
  WeatherForecast.Summary weather=new WeatherForecast.Summary(
   "22°C · sensação 23°C","Parcialmente nublado",
   "Vento 12 km/h · rajadas 19 km/h","Umidade 81%",
   "Modelo horário · ref. 12:00 BRT · gerado 12:05 BRT",now+1800000,false,
   "22°C","23°C","81%","12 km/h","19 km/h","PartlyCloudy",now-300000,now-600000);
  weather.windDirection="SE";
  String briefing="A chuva deve aumentar nas próximas horas na região.";
  String outlook="O tempo pode mudar durante a tarde com risco de pancadas.";
  String trend="Temperatura subiu 1,0°C desde a última atualização horária";
  ArgosBannerConfig config=new ArgosBannerConfig.Builder()
   .mapSpace(0).weatherMapEnabled(false).build();

  // Tarja pronta original (overlay), com cache/tendencia do Argos.
  TvBroadcastInfoView original=TvBroadcastInfoView.weather(c,rain,weather,false,config);
  original.weatherBriefing(briefing,outlook,trend);

  // Evento como o Banner monta + saneamento do fio.
  MosaicoEventDetails details=MosaicoEventDetails.weather(rain,weather,false);
  details.weatherBriefing=briefing;details.weatherOutlook=outlook;
  details.weatherTrend=trend;
  MosaicoEventDetails d=details.sanitized();
  assertEquals(rain.at,d.rainAtEpochMs);
  assertEquals(briefing,d.weatherBriefing);
  assertEquals(outlook,d.weatherOutlook);
  assertEquals(trend,d.weatherTrend);
  assertEquals(weather.temperature,d.weatherTemperature);
  assertEquals(weather.feelsValue,d.weatherFeelsValue);
  assertEquals(weather.windDirection,d.weatherWindDirection);
  assertEquals(weather.timing,d.weatherTiming);

  // Host monta WeatherData/RainData so com os campos do evento.
  ArgosTarja.RainData rainData=new ArgosTarja.RainData(d.rainState,d.rainLevel,
   d.rainTitle,d.stopText,d.rainDurationText,d.rainRateMmH,d.rainAmountMm,
   d.rainForecastRateMmH,d.rainAtEpochMs,d.rainExpiresEpochMs,
   d.rainArrivalMinutes,d.rainEndMinutes,d.rainDurationMinutes,d.rainLiquid);
  ArgosTarja.WeatherData data=new ArgosTarja.WeatherData(d.weatherTemperature,
   d.weatherCondition,d.weatherHumidity,d.weatherWind,d.weatherTiming,
   d.weatherTemperatureValue,d.weatherFeelsValue,d.weatherHumidityValue,
   d.weatherWindValue,d.weatherGustValue,d.weatherWindDirection,
   d.weatherConditionKey,d.weatherExpiresEpochMs,d.weatherGeneratedAtEpochMs,
   d.weatherReferenceAtEpochMs,d.weatherStormForecast,rainData)
   .withBriefing(d.weatherBriefing,d.weatherOutlook,d.weatherTrend);
  ArgosTarja.Handle handle=ArgosTarja.weather(c,data,false,15000,config,null);
  TvBroadcastInfoView hosted=(TvBroadcastInfoView)
   ((ViewGroup)handle.view()).getChildAt(0);

  // Conteudo inteiro, campo a campo e texto a texto.
  assertEquals(original.bannerHeadline(),hosted.bannerHeadline());
  assertEquals(original.bannerStatus(),hosted.bannerStatus());
  assertEquals(field(original,"baseTicker"),field(hosted,"baseTicker"));
  assertEquals(field(original,"ticker"),field(hosted,"ticker"));
  assertEquals(String.valueOf(original.getContentDescription()),
   String.valueOf(hosted.getContentDescription()));
  String ticker=(String)field(hosted,"ticker");
  assertTrue(ticker.contains("ANÁLISE"));
  assertTrue(ticker.contains(briefing));
  assertTrue(ticker.contains(outlook));
  assertTrue(ticker.contains(trend));
  WeatherForecast.Summary hostedWeather=
   (WeatherForecast.Summary)field(hosted,"weather");
  assertEquals(weather.temperatureValue,hostedWeather.temperatureValue);
  assertEquals(weather.feelsValue,hostedWeather.feelsValue);
  assertEquals(weather.humidityValue,hostedWeather.humidityValue);
  assertEquals(weather.windValue,hostedWeather.windValue);
  assertEquals(weather.gustValue,hostedWeather.gustValue);
  assertEquals(weather.windDirection,hostedWeather.windDirection);
  assertEquals(weather.conditionKey,hostedWeather.conditionKey);
  RainForecast.Summary hostedRain=(RainForecast.Summary)field(hosted,"rain");
  assertEquals(rain.at,hostedRain.at);
  assertEquals(rain.title,hostedRain.title);
  assertEquals(rain.arrivalMinutes,hostedRain.arrivalMinutes);
 }
 @Test public void modelIngredientOpeningSaysWhatItIs()throws Exception{
  // Helber (2026-12-31): nao pode colocar BOLETIM DO TEMPO; a
  // abertura da tarja tambem diz o que de fato e, ingrediente de
  // modelo na capital, sem bairro e sem parecer tempestade
  // observada. Titulo antigo de produtor tambem entra assim.
  Context c=RuntimeEnvironment.getApplication();
  TvBroadcastInfoView view=TvBroadcastInfoView.potentialForecast(
   c,-23.55,-46.63,"ICON+GFS",System.currentTimeMillis(),null,null,
   ArgosBannerConfig.defaults());
  assertEquals("INGREDIENTE DE MODELO",view.bannerHeadline());
  assertEquals("INGREDIENTE DE MODELO",view.openingHeadline());
  String ticker=(String)field(view,"ticker");
  assertTrue(ticker.startsWith("INGREDIENTE DE MODELO · AMBIENTE FAVORÁVEL A TEMPESTADE FORTE · CAPITAL"));
  assertTrue(ticker.contains("não é tempestade observada"));
  assertFalse(ticker.contains("Liberdade"));
  assertFalse(ticker.contains("BOLETIM DO TEMPO"));
  TvBroadcastInfoView old=TvBroadcastInfoView.localizedForecastPublic(
   c,"POTENCIAL SEVERO",-23.55,-46.63,"ICON",System.currentTimeMillis(),
   true,ArgosBannerConfig.defaults());
  assertEquals("INGREDIENTE DE MODELO",old.openingHeadline());
  assertFalse(((String)field(old,"ticker")).contains("Liberdade"));
 }
}
