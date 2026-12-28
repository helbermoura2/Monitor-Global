package top.monitorglobal.tv;
import org.junit.Test;import static org.junit.Assert.*;
public class RainBannerContentTest {
 RainForecast.Summary sample(String state,int arrival,int end,int duration,double amount,double rate,String label){return new RainForecast.Summary(state,"moderada","Chuva prevista em ~10 min",0,amount,"",1,999999,true,arrival,end,duration,rate,label);}
 @Test public void incomingRainHasArrivalAmountRateDurationAndEnd(){
  RainBannerContent c=new RainBannerContent(sample("soon",10,45,35,3.2,4.5,"Duração estimada: ~35 min"));
  assertEquals("EM APROX. 10 MIN",c.headline);assertEquals("3,2 mm",c.amount);assertEquals("4,5 mm/h",c.rate);assertEquals("~35 min",c.duration);assertEquals("Término em ~45 min",c.end);
  assertFalse(c.accessible.contains("temperatura"));assertTrue(c.accessible.contains("próximos 60 min"));
 }
 @Test public void unknownValuesNeverBecomeZeros(){
  RainBannerContent c=new RainBannerContent(sample("now",0,-1,-1,Double.NaN,Double.NaN,"Duração ainda indefinida"));
  assertEquals("INDISPONÍVEL",c.amount);assertEquals("INDISPONÍVEL",c.rate);assertEquals("INDEFINIDA",c.duration);assertEquals("Término ainda indefinido",c.end);assertFalse(c.accessible.contains("NaN"));
 }
 @Test public void intermittentForecastRetainsWindowMeaning(){
  RainBannerContent c=new RainBannerContent(sample("now",0,40,40,2,3,"Janela restante estimada: ~40 min"));assertTrue(c.durationLabel.contains("JANELA"));assertTrue(c.accessible.contains("Janela restante"));
 }

 static RainAlarmModel.Grid alarmGrid(int centerX,int centerY,int radius,int dbz){
  int size=81;int[] values=new int[size*size];
  java.util.Arrays.fill(values,RainAlarmModel.MISSING);
  for(int row=0;row<size;row++)for(int col=0;col<size;col++){
   int x=(col-40)*2,y=(40-row)*2;
   if(Math.hypot(x-centerX,y-centerY)<=radius)values[row*size+col]=dbz;
  }
  return new RainAlarmModel.Grid(size,size,2,-80,80,values);
 }
 static RainForecast.Summary alarmSummary(){
  long now=1700000000000L;
  RainAlarmModel.Result result=RainAlarmModel.analyze(
   alarmGrid(-24,-6,10,35),alarmGrid(-32,-14,10,35),20,false);
  return RainForecast.Summary.alarm(result,now-5*60000L,now);
 }
 @Test public void rainAlarmShowsDistanceIntensityAreaAndEta(){
  RainForecast.Summary summary=alarmSummary();
  assertNotNull(summary);assertTrue(summary.alarm);
  RainBannerContent c=new RainBannerContent(summary);
  assertEquals("ALARME DE CHUVA",c.topic);
  assertEquals("CHEGANDO À LIBERDADE",c.headline);
  assertTrue(c.amount.endsWith(" km"));assertFalse(c.amount.contains(","));
  assertTrue(c.amountLabel.startsWith("ECO MAIS PRÓXIMO"));
  assertTrue(c.rate.endsWith("/10"));
  // Intensidade e area separadas e grandes (foto 2026-12-26).
  assertEquals("INTENSIDADE DO ECO",c.rateLabel);
  assertTrue(c.areaValue.endsWith("/10"));
  assertEquals("ÁREA DO ECO",c.areaLabel);
  assertFalse(c.intensityWord.isEmpty());
  assertFalse(c.areaWord.isEmpty());
  assertTrue(c.duration.startsWith("~"));assertTrue(c.duration.endsWith(" min"));
  assertEquals("CHEGADA ESTIMADA",c.durationCaption);
  assertTrue(c.end.contains("Vem para nordeste"));
  assertTrue(c.accessible.contains("intensidade "));
  assertTrue(c.accessible.contains("área "));
  assertTrue(c.accessible.contains("pode mudar, enfraquecer ou dissipar"));
  assertFalse(c.accessible.contains("NaN"));
 }
 @Test public void rainAlarmOverLiberdadeAndNoEchoNeverAlarms(){
  long now=1700000000000L;
  RainAlarmModel.Result over=RainAlarmModel.analyze(alarmGrid(0,0,8,40),null,0,false);
  RainForecast.Summary summary=RainForecast.Summary.alarm(over,now-60000L,now);
  assertNotNull(summary);
  RainBannerContent c=new RainBannerContent(summary);
  assertEquals("ECO SOBRE A LIBERDADE",c.headline);
  assertEquals("AGORA",c.amount);assertEquals("AGORA",c.duration);
  assertTrue(c.end.contains("Deslocamento incerto"));
  RainAlarmModel.Result none=RainAlarmModel.analyze(
   alarmGrid(200,200,1,50),null,0,false);
  assertNull(RainForecast.Summary.alarm(none,now-60000L,now));
  // Quadro velho nao vira alarme.
  assertNull(RainForecast.Summary.alarm(over,now-40*60000L,now));
 }
 @Test public void rainAiDoesNotReadTheDisplayedNumbersAgain(){
  assertEquals("A chuva pode se intensificar.",WeatherTicker.composeRain("São 3 mm previstos. A chuva deve durar 35 min. A chuva pode se intensificar."));
 }
}
