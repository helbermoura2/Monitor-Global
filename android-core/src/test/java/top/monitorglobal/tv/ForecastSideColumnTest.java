package top.monitorglobal.tv;

import static org.junit.Assert.*;
import java.util.Arrays;
import org.junit.Test;

/** Regressao do filme do Helber em 2026-12-29 (previsao no L):
 *  faixa branca degrade atras do titulo, hora a hora repetida
 *  central/lateral/ticker e lateral espremida. No core, o
 *  divisor entre celulas desenhava um retangulo translucido
 *  enorme sobre o titulo (drawRect com largura/altura no lugar
 *  de direita/baixo) e o ticker repetia agora/proximo dia que
 *  a central com lateral ja mostra. */
public class ForecastSideColumnTest {
 @Test public void cellDividerIsThinLineBelowTitleRow(){
  // Divisor fino, inteiro abaixo da linha do titulo (30..54):
  // nunca uma placa translucida sobre as letras.
  assertEquals(1f,TvBroadcastInfoView.FORECAST_DIVIDER_WIDTH,0f);
  assertTrue(TvBroadcastInfoView.FORECAST_DIVIDER_TOP>=54f);
  assertTrue(TvBroadcastInfoView.FORECAST_DIVIDER_BOTTOM
   >TvBroadcastInfoView.FORECAST_DIVIDER_TOP);
  assertTrue(TvBroadcastInfoView.FORECAST_DIVIDER_BOTTOM<=94f);
 }
 @Test public void sideColumnTickerDoesNotRepeatCenter(){
  DailyWeatherBrief.Forecast f=new DailyWeatherBrief.Forecast(
   "resumo","ticker antigo",23,37,18,76,false,
   Arrays.asList(new DailyWeatherBrief.Hour(
    11,34,0,6,10,34,0)),
   Arrays.asList(
    new DailyWeatherBrief.Day("2026-12-29",23,37,76,0,0),
    new DailyWeatherBrief.Day("2026-12-30",24,37,0,0,0),
    new DailyWeatherBrief.Day("2026-12-31",24,36,10,1,0),
    new DailyWeatherBrief.Day("2027-01-01",23,35,20,2,0),
    new DailyWeatherBrief.Day("2027-01-02",22,34,30,3,0)),
   0L);
  String ticker=DailyWeatherBrief.sideColumnTicker(f);
  // Condicao atual complementa; agora/vento/umidade e os dias
  // da central (29, 30, 31, 01) nao repetem no ticker.
  assertTrue(ticker.contains("céu limpo agora"));
  assertFalse(ticker.contains("agora 34"));
  assertFalse(ticker.contains("vento"));
  assertFalse(ticker.contains("umidade"));
  assertFalse(ticker.contains("30/12"));
  assertFalse(ticker.contains("31/12"));
  assertFalse(ticker.contains("01/01"));
  // O dia que a central nao alcanca entra no ticker.
  assertTrue(ticker.contains("02/01 22–34 °C, chuva 30%"));
 }
 @Test public void sidePagesAlternateHourlyAndSummary(){
  // Lateral so Alberta maior: hora a hora pagina na tarja.
  assertEquals(0,TvBroadcastInfoView.forecastSidePage(0));
  assertEquals(0,TvBroadcastInfoView.forecastSidePage(4499));
  assertEquals(1,TvBroadcastInfoView.forecastSidePage(4500));
  assertEquals(0,TvBroadcastInfoView.forecastSidePage(9000));
 }
 @Test public void sideTickerCarriesValidityAndSource(){
  long valid=java.time.ZonedDateTime.of(2026,12,31,0,0,0,0,
   java.time.ZoneId.of("America/Sao_Paulo"))
   .toInstant().toEpochMilli();
  DailyWeatherBrief.Forecast f=new DailyWeatherBrief.Forecast(
   "resumo","ticker",24,37,18,0,false,
   Arrays.asList(new DailyWeatherBrief.Hour(23,26,3,8,0,86,0)),
   Arrays.asList(new DailyWeatherBrief.Day(
    "2026-12-30",24,37,0,0,0)),valid);
  String ticker=DailyWeatherBrief.sideColumnTicker(f);
  assertTrue(ticker.contains("previsão Open-Meteo"));
  assertTrue(ticker.contains("válido até 31/12 às 00:00"));
 }
}
