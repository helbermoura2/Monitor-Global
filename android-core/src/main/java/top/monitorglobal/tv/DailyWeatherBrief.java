package top.monitorglobal.tv;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.IOException;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.time.*;
import java.time.format.DateTimeFormatter;
import org.json.*;

final class DailyWeatherBrief {
 static final ZoneId ZONE=ZoneId.of("America/Sao_Paulo");
 private static final LocalTime MORNING=LocalTime.of(11,30), EVENING=LocalTime.of(23,45);
 private static final DateTimeFormatter DATE=DateTimeFormatter.ofPattern("dd/MM");
 private static final String URL_SOURCE="https://api.open-meteo.com/v1/forecast"
  +"?latitude=-23.555&longitude=-46.635&timezone=America%2FSao_Paulo&forecast_days=5"
  +"&daily=temperature_2m_min,temperature_2m_max,precipitation_sum,precipitation_probability_max,weather_code"
  +"&hourly=temperature_2m,precipitation_probability,weather_code,wind_speed_10m,wind_gusts_10m,relative_humidity_2m";

 static final class Slot {
  final ZonedDateTime at;
  final boolean tomorrow;
  Slot(ZonedDateTime at,boolean tomorrow){this.at=at;this.tomorrow=tomorrow;}
  LocalDate date(){return at.toLocalDate().plusDays(tomorrow?1:0);}
  String key(){return at.toLocalDate()+(tomorrow?"-evening":"-morning");}
  String title(){return (tomorrow?"Amanhã":"Hoje")+" · Liberdade · "+date().format(DATE);}
 }
 static Slot due(long millis){
  ZonedDateTime now=Instant.ofEpochMilli(millis).atZone(ZONE);
  LocalTime time=now.toLocalTime();
  if(!time.isBefore(EVENING))return new Slot(now.toLocalDate().atTime(EVENING).atZone(ZONE),true);
  if(!time.isBefore(MORNING)&&time.isBefore(MORNING.plusMinutes(40)))return new Slot(now.toLocalDate().atTime(MORNING).atZone(ZONE),false);
  return null;
 }
 static long next(long millis){
  ZonedDateTime now=Instant.ofEpochMilli(millis).atZone(ZONE);
  LocalDate day=now.toLocalDate();
  LocalTime time=now.toLocalTime();
  ZonedDateTime next=time.isBefore(MORNING)?day.atTime(MORNING).atZone(ZONE):
   time.isBefore(EVENING)?day.atTime(EVENING).atZone(ZONE):day.plusDays(1).atTime(MORNING).atZone(ZONE);
  return next.toInstant().toEpochMilli();
 }

 static String read(Slot slot,long millis)throws IOException,JSONException{
  return summarize(fetch(),slot,millis);
 }
 static Forecast readForecast(Slot slot,long millis)throws IOException,JSONException{
  return parse(fetch(),slot,millis);
 }
 /** Structured premium forecast: real hourly + next days, absence stays absence. */
 static final class Hour{final int hour;final double temp,wind,gust;final int chance,humidity,code;
  Hour(int h,double t,int c,double w,double g,int hu,int co){hour=h;temp=t;chance=c;wind=w;gust=g;humidity=hu;code=co;}}
 static final class Day{final String date;final double min,max,precip;final int chance,code;
  Day(String d,double mn,double mx,int c,int co,double pr){date=d;min=mn;max=mx;chance=c;code=co;precip=pr;}}
 static final class Forecast{
  final String summary,ticker;final double min,max;final int peakHour,peakChance;final boolean storm;
  // Granizo so com dado real da fonte: weather_code 96/99 do
  // Open-Meteo (trovoada com granizo). -1 = fonte nao indicou.
  final int hailHour,hailChance;
  final java.util.List<Hour> hours;final java.util.List<Day> days;final long validUntil;
  Forecast(String s,String t,double mn,double mx,int ph,int pc,boolean st,
   java.util.List<Hour> h,java.util.List<Day> d,long vu){
   this(s,t,mn,mx,ph,pc,st,h,d,vu,-1,-1);}
  Forecast(String s,String t,double mn,double mx,int ph,int pc,boolean st,
   java.util.List<Hour> h,java.util.List<Day> d,long vu,int hh,int hc){
   summary=s;ticker=t;min=mn;max=mx;peakHour=ph;peakChance=pc;storm=st;hours=h;days=d;validUntil=vu;
   hailHour=hh;hailChance=hc;}
  boolean hail(){return hailHour>=0&&hailChance>=0;}
  /** Texto da lateral DETALHES do L: chance de chuva hora a hora
   *  (dado real Open-Meteo) e granizo so quando a fonte indica. */
  String detailText(){
   // Lateral nunca repete a tarja (foto 2026-12-27 00:05: resumo
   // repetido e cortado na coluna). So o que a tarja nao mostra:
   // hora a hora compacto, sem quebra no meio do numero.
   StringBuilder out=new StringBuilder();
   if(!hours.isEmpty()){
    out.append("Chance de chuva hora a hora:");
    int n=Math.min(8,hours.size());
    for(int i=0;i<n;i++){Hour h=hours.get(i);
     out.append("\n").append(h.hour).append("h · ").append(h.chance)
      .append("% · ").append(Math.round(h.temp)).append("°C");
     if(h.code==96||h.code==99)out.append(" · granizo possível");}
   }
   if(hail())out.append("\nPossibilidade de granizo por volta das ")
    .append(hailHour).append("h (").append(hailChance)
    .append("% de chuva, fonte Open-Meteo).");
   return out.toString();
  }
 }
 /** JSON pro fio do Mosaico (host desenha tarja/lateral premium). */
 static String json(Forecast f)throws JSONException{
  JSONObject out=new JSONObject();
  out.put("min",f.min);out.put("max",f.max);out.put("peakHour",f.peakHour);
  out.put("peakChance",f.peakChance);out.put("storm",f.storm);
  if(f.hail()){out.put("hailHour",f.hailHour);out.put("hailChance",f.hailChance);}
  out.put("summary",f.summary);out.put("ticker",f.ticker);
  out.put("validUntil",f.validUntil);out.put("source","Open-Meteo");
  JSONArray hours=new JSONArray();
  for(Hour h:f.hours){JSONObject o=new JSONObject();o.put("hour",h.hour);
   o.put("temp",h.temp);o.put("chance",h.chance);o.put("code",h.code);
   if(h.code==96||h.code==99)o.put("hail",true);
   if(Double.isFinite(h.wind))o.put("wind",h.wind);
   if(Double.isFinite(h.gust))o.put("gust",h.gust);
   if(h.humidity>=0)o.put("humidity",h.humidity);hours.put(o);}
  out.put("hours",hours);
  JSONArray days=new JSONArray();
  for(Day d:f.days){JSONObject o=new JSONObject();o.put("date",d.date);
   o.put("min",d.min);o.put("max",d.max);o.put("chance",d.chance);
   o.put("code",d.code);if(Double.isFinite(d.precip))o.put("precip",d.precip);
   days.put(o);}
  out.put("days",days);
  return out.toString();
 }
 static Forecast fromJson(String raw){
  try{
   if(raw==null||raw.length()>4000)return null;
   JSONObject d=new JSONObject(raw);
   java.util.List<Hour> hours=new java.util.ArrayList<>();
   JSONArray hs=d.optJSONArray("hours");
   if(hs!=null)for(int i=0;i<hs.length()&&hours.size()<12;i++){
    JSONObject o=hs.getJSONObject(i);
    hours.add(new Hour(o.getInt("hour"),o.getDouble("temp"),o.getInt("chance"),
     o.optDouble("wind",Double.NaN),o.optDouble("gust",Double.NaN),
     o.optInt("humidity",-1),o.optInt("code",-1)));}
   java.util.List<Day> days=new java.util.ArrayList<>();
   JSONArray ds=d.optJSONArray("days");
   if(ds!=null)for(int i=0;i<ds.length()&&days.size()<5;i++){
    JSONObject o=ds.getJSONObject(i);
    days.add(new Day(o.getString("date"),o.getDouble("min"),o.getDouble("max"),
     o.optInt("chance",-1),o.optInt("code",-1),o.optDouble("precip",Double.NaN)));}
   return new Forecast(d.optString("summary",""),d.optString("ticker",""),
    d.getDouble("min"),d.getDouble("max"),d.optInt("peakHour",-1),
    d.optInt("peakChance",-1),d.optBoolean("storm"),hours,days,
    d.optLong("validUntil",0),d.optInt("hailHour",-1),
    d.optInt("hailChance",-1));
  }catch(JSONException e){return null;}
 }
 /** Ticker quando o L esta aberto (lateral so Alberta maior,
  *  ordem 2026-12-29 23:53): a central pagina hora a hora e
  *  resumo (pico, agora, proximos 3 dias); o ticker leva o
  *  que saiu da lateral -- validade e fonte -- mais condicao
  *  atual e dias seguintes, sem repetir numero ja na tela. */
 static String sideColumnTicker(Forecast f){
  StringBuilder ticker=new StringBuilder(
   "Liberdade · São Paulo – SP · previsão Open-Meteo");
  if(!f.hours.isEmpty()){
   ticker.append(" · ").append(conditionLabel(f.hours.get(0).code)
    .toLowerCase(java.util.Locale.ROOT)).append(" agora");
  }
  if(f.validUntil>0){
   java.time.ZonedDateTime valid=java.time.Instant
    .ofEpochMilli(f.validUntil).atZone(ZONE);
   ticker.append(String.format(java.util.Locale.ROOT,
    " · válido até %02d/%02d às %02d:%02d",
    valid.getDayOfMonth(),valid.getMonthValue(),
    valid.getHour(),valid.getMinute()));
  }
  for(int i=4;i<f.days.size();i++){
   Day d=f.days.get(i);
   String dd=d.date.length()>=10
    ?d.date.substring(8,10)+"/"+d.date.substring(5,7):d.date;
   ticker.append(" · ").append(dd).append(" ")
    .append(Math.round(d.min)).append("–")
    .append(Math.round(d.max)).append(" °C");
   if(d.chance>=0)ticker.append(", chuva ").append(d.chance).append("%");
  }
  return ticker.toString();
 }
 static String conditionLabel(int code){
  if(code==0)return "Céu limpo";if(code==1)return "Predomínio de céu limpo";
  if(code==2)return "Parcialmente nublado";if(code==3)return "Nublado";
  if(code==45||code==48)return "Nevoeiro";if(code>=51&&code<=57)return "Garoa";
  if(code>=61&&code<=67||code>=80&&code<=82)return code==65||code==82?"Chuva forte":"Chuva";
  if(code>=71&&code<=77||code==85||code==86)return "Neve";
  if(code==96||code==99)return "Trovoadas com granizo";
  if(code==95)return "Trovoadas";return "Condição indisponível";
 }

 static double readDailyRain(LocalDate day)throws IOException,JSONException{
  return dailyRain(fetch(),day);
 }

 static double dailyRain(JSONObject data,LocalDate day)throws JSONException{
  if(!ZONE.getId().equals(data.getString("timezone"))||
    !"mm".equals(data.getJSONObject("daily_units").getString("precipitation_sum")))
   throw new JSONException("Unidade ou fuso inválido");
  JSONObject daily=data.getJSONObject("daily");
  JSONArray dates=daily.getJSONArray("time"),totals=daily.getJSONArray("precipitation_sum");
  if(dates.length()!=totals.length())throw new JSONException("Totais diários incompletos");
  for(int i=0;i<dates.length();i++){
   if(!day.toString().equals(dates.getString(i))||totals.isNull(i))continue;
   double value=totals.getDouble(i);
   if(Double.isFinite(value)&&value>=0)return value;
  }
  throw new JSONException("Acumulado diário indisponível");
 }

 private static JSONObject fetch()throws IOException,JSONException{
  HttpURLConnection c=(HttpURLConnection)new URL(URL_SOURCE).openConnection();
  c.setConnectTimeout(6000);c.setReadTimeout(6000);c.setInstanceFollowRedirects(false);
  try{
   if(c.getResponseCode()!=200)throw new IOException("Open-Meteo indisponível");
   ByteArrayOutputStream bytes=new ByteArrayOutputStream();
   try(InputStream in=c.getInputStream()){
    byte[] buffer=new byte[4096];
    for(int count;(count=in.read(buffer))!=-1;){
     if(bytes.size()+count>262_144)throw new IOException("Previsão acima do limite");
     bytes.write(buffer,0,count);
    }
   }
   return new JSONObject(new String(bytes.toByteArray(),StandardCharsets.UTF_8));
  }finally{c.disconnect();}
 }

 static String summarize(JSONObject data,Slot slot,long millis)throws JSONException{
  return parse(data,slot,millis).summary;
 }
 static Forecast parse(JSONObject data,Slot slot,long millis)throws JSONException{
  if(!"America/Sao_Paulo".equals(data.getString("timezone")))throw new JSONException("Fuso incorreto");
  JSONObject daily=data.getJSONObject("daily"),hourly=data.getJSONObject("hourly");
  JSONArray dates=daily.getJSONArray("time"),hours=hourly.getJSONArray("time");
  String date=slot.date().toString();
  int day=-1;
  for(int i=0;i<dates.length();i++)if(date.equals(dates.getString(i)))day=i;
  if(day<0)throw new JSONException("Dia da previsão indisponível");
  double min=daily.getJSONArray("temperature_2m_min").getDouble(day),max=daily.getJSONArray("temperature_2m_max").getDouble(day);
  if(!Double.isFinite(min)||!Double.isFinite(max)||min< -30||max>60||min>max)throw new JSONException("Temperaturas inválidas");
  LocalDateTime first=slot.date().atStartOfDay();
  if(!slot.tomorrow){
   LocalDateTime now=Instant.ofEpochMilli(millis).atZone(ZONE).toLocalDateTime();
   first=now.withMinute(0).withSecond(0).withNano(0);
  }
  JSONArray chances=hourly.getJSONArray("precipitation_probability"),codes=hourly.getJSONArray("weather_code");
  JSONArray temps=hourly.optJSONArray("temperature_2m"),winds=hourly.optJSONArray("wind_speed_10m");
  JSONArray gusts=hourly.optJSONArray("wind_gusts_10m"),humids=hourly.optJSONArray("relative_humidity_2m");
  int peak=-1,probability=-1;boolean storm=false;
  int hailHour=-1,hailChance=-1;
  int forecastHours=0;
  java.util.List<Hour> hourList=new java.util.ArrayList<>();
  for(int i=0;i<hours.length();i++){
   LocalDateTime hour=LocalDateTime.parse(hours.getString(i));
   if(hour.isBefore(first))continue;
   if(chances.isNull(i)||codes.isNull(i))continue;
   int p=chances.getInt(i),code=codes.getInt(i);
   if(p<0||p>100)continue;
   if(hour.toLocalDate().equals(slot.date())){
    forecastHours++;
    boolean thunder=code==95||code==96||code==99;
    if(thunder&&!storm||thunder==storm&&p>probability){peak=hour.getHour();probability=p;storm=thunder;}
    // Granizo: so weather_code 96/99 da fonte, hora de maior chance.
    if((code==96||code==99)&&p>hailChance){hailHour=hour.getHour();hailChance=p;}
   }
   if(hourList.size()<12&&temps!=null&&i<temps.length()&&!temps.isNull(i)){
    double t=temps.getDouble(i);
    if(Double.isFinite(t)&&t>=-30&&t<=60)hourList.add(new Hour(hour.getHour(),t,p,
     winds!=null&&i<winds.length()&&!winds.isNull(i)?winds.getDouble(i):Double.NaN,
     gusts!=null&&i<gusts.length()&&!gusts.isNull(i)?gusts.getDouble(i):Double.NaN,
     humids!=null&&i<humids.length()&&!humids.isNull(i)?humids.getInt(i):-1,code));
   }
  }
  if(forecastHours==0)throw new JSONException("Chuva prevista indisponível");
  String rain=storm?"Chance de tempestade por volta das "+peak+"h":
   probability>=30?"Maior chance de chuva às "+peak+"h ("+probability+"%)":
   "Baixa chance de chuva "+(slot.tomorrow?"ao longo do dia":"no restante do dia");
  String summary="Mín. "+Math.round(min)+" °C · máx. "+Math.round(max)+" °C. "+rain+"."
   +(hailHour>=0?" Possibilidade de granizo por volta das "+hailHour
     +"h ("+hailChance+"%).":"");
  java.util.List<Day> dayList=new java.util.ArrayList<>();
  JSONArray dChance=daily.optJSONArray("precipitation_probability_max");
  JSONArray dCode=daily.optJSONArray("weather_code");
  JSONArray dPrecip=daily.optJSONArray("precipitation_sum");
  for(int i=day;i<dates.length()&&dayList.size()<5;i++){
   double mn=daily.getJSONArray("temperature_2m_min").getDouble(i);
   double mx=daily.getJSONArray("temperature_2m_max").getDouble(i);
   if(!Double.isFinite(mn)||!Double.isFinite(mx))continue;
   dayList.add(new Day(dates.getString(i),mn,mx,
    dChance!=null&&i<dChance.length()&&!dChance.isNull(i)?dChance.getInt(i):-1,
    dCode!=null&&i<dCode.length()&&!dCode.isNull(i)?dCode.getInt(i):-1,
    dPrecip!=null&&i<dPrecip.length()&&!dPrecip.isNull(i)?dPrecip.getDouble(i):Double.NaN));
  }
  // Ticker complementar: nunca repete o corpo da tarja.
  StringBuilder ticker=new StringBuilder("Liberdade · São Paulo – SP · previsão Open-Meteo");
  if(!hourList.isEmpty()){
   Hour h0=hourList.get(0);
   ticker.append(" · agora ").append(Math.round(h0.temp)).append(" °C, ")
    .append(conditionLabel(h0.code).toLowerCase(java.util.Locale.ROOT));
   if(Double.isFinite(h0.wind))ticker.append(" · vento ").append(Math.round(h0.wind)).append(" km/h");
   if(h0.humidity>=0)ticker.append(" · umidade ").append(h0.humidity).append("%");
  }
  // Sem hora a hora no ticker: ele ja mora grande nas celulas
  // da tarja e nas linhas da lateral (foto 2026-12-27 11:31,
  // repetido nos tres lugares). Ticker so complementa.
  if(hailHour>=0)ticker.append(" · granizo possível ~").append(hailHour)
   .append("h (").append(hailChance).append("%)");
  if(dayList.size()>1){Day d1=dayList.get(1);
   String dd=d1.date.length()>=10?d1.date.substring(8,10)+"/"+d1.date.substring(5,7):d1.date;
   ticker.append(" · ").append(dd).append(" ").append(Math.round(d1.min)).append("–")
    .append(Math.round(d1.max)).append(" °C");
   if(d1.chance>=0)ticker.append(", chuva ").append(d1.chance).append("%");}
  long validUntil=slot.date().plusDays(1).atStartOfDay(ZONE).toInstant().toEpochMilli();
  return new Forecast(summary,ticker.toString(),min,max,peak,probability,storm,
   hourList,dayList,validUntil,hailHour,hailChance);
 }
 private DailyWeatherBrief(){}
}
