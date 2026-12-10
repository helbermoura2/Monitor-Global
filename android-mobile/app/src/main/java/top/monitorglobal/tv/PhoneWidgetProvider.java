package top.monitorglobal.tv;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.view.View;
import android.widget.RemoteViews;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;
import top.monitorglobal.mobile.R;

/**
 * Home-screen widget: municipal weather (Open-Meteo, same model as the
 * climate page) plus the most relevant recent earthquake: Brazilian
 * USP/RSBR records with no magnitude floor (72 h) take priority, world
 * events keep the USGS M5+ criterion. When the widget is tall enough a
 * rain section is added below the quake, reusing the hourly rain chance from
 * the same Open-Meteo forecast already fetched for the weather line (no
 * extra source and no Rainbow quota spent by the widget). Refresh is
 * periodic (30 min via appwidget-provider) and on app/city changes; last
 * good values are cached and labelled when stale. GPS is only read when the
 * user opted in.
 */
public final class PhoneWidgetProvider extends AppWidgetProvider {
 static final String EXTRA_TAB="top.monitorglobal.tv.WIDGET_TAB";
 private static final String QUAKE_URL=
  "https://earthquake.usgs.gov/earthquakes/feed/v1.0/summary/4.5_week.geojson";
 // Below this height (the usual 4x2) the rain section stays hidden so the
 // weather and quake blocks keep the layout they already had.
 private static final int RAIN_MIN_HEIGHT_DP=200;

 @Override public void onUpdate(Context context,AppWidgetManager manager,int[] ids){
  PendingResult pending=goAsync();
  new Thread(()->{
   try{update(context,manager,ids);}catch(RuntimeException ignored){}
   finally{pending.finish();}
  },"argos-widget").start();
 }

 @Override public void onAppWidgetOptionsChanged(Context context,AppWidgetManager manager,
   int id,Bundle options){
  // Resizing taller/shorter shows or hides the rain section.
  onUpdate(context,manager,new int[]{id});
 }

 /** Ask all placed widgets to refresh (city/GPS changed, app opened). */
 static void refreshAll(Context context){
  try{
   AppWidgetManager manager=AppWidgetManager.getInstance(context);
   int[] ids=manager.getAppWidgetIds(new ComponentName(context,PhoneWidgetProvider.class));
   if(ids.length==0)return;
   Intent intent=new Intent(context,PhoneWidgetProvider.class)
    .setAction(AppWidgetManager.ACTION_APPWIDGET_UPDATE).putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS,ids);
   context.sendBroadcast(intent);
  }catch(RuntimeException ignored){}
 }

 private static void update(Context context,AppWidgetManager manager,int[] ids){
  SharedPreferences prefs=PhoneGpsLocation.prefs(context);
  PhoneLocalWeather.City manual=PhoneLocalWeather.restore(prefs.getString("homeCity",""));
  PhoneLocalWeather.City city=PhoneGpsLocation.effectiveCity(context,manual);
  boolean gps=PhoneGpsLocation.isGps(city,manual);
  long now=System.currentTimeMillis();

  String weatherLine=prefs.getString("widgetWeather",""),weatherDetail=prefs.getString("widgetWeatherDetail","");
  String rainLine=prefs.getString("widgetRain",""),rainDetail=prefs.getString("widgetRainDetail","");
  long weatherAt=prefs.getLong("widgetWeatherAt",0);
  try{
   PhoneClimateForecast.Forecast forecast=PhoneClimateForecast.fetch(city);
   PhoneClimateForecast.Day today=forecast.days.get(0);
   weatherLine=PhoneClimateForecast.rounded(forecast.current.temperature)+"° · "+
    PhoneClimateForecast.label(forecast.current.code);
   weatherDetail="Máx "+PhoneClimateForecast.rounded(today.max)+"° · Mín "+
    PhoneClimateForecast.rounded(today.min)+"° · Chuva "+PhoneClimateForecast.rounded(today.rainChance)+
    "% · Sensação "+PhoneClimateForecast.rounded(forecast.current.feels)+"°";
   String[] rain=rainLines(forecast.hours,TimeZone.getDefault());
   rainLine=rain[0];rainDetail=rain[1];
   weatherAt=now;
   prefs.edit().putString("widgetWeather",weatherLine).putString("widgetWeatherDetail",weatherDetail)
    .putString("widgetRain",rainLine).putString("widgetRainDetail",rainDetail)
    .putLong("widgetWeatherAt",weatherAt).putString("widgetCity",city.title()).apply();
  }catch(Exception unavailable){/* keep cached values, labelled below */}

  String quakeLine=prefs.getString("widgetQuake",""),quakeDetail=prefs.getString("widgetQuakeDetail","");
  long quakeAt=prefs.getLong("widgetQuakeAt",0);
  boolean strong=prefs.getBoolean("widgetQuakeStrong",false);
  try{
   java.util.List<Alert> catalog=new java.util.ArrayList<>();
   try{catalog.addAll(PhoneQuakeData.catalogBrazil(now));}catch(Exception ignored){}
   try{catalog.addAll(PhoneQuakeData.catalog(QUAKE_URL));}catch(Exception ignored){}
   if(catalog.isEmpty())throw new java.io.IOException("Catálogos indisponíveis");
   Alert quake=relevant(catalog,now);
   if(quake!=null){
    quakeLine=String.format(Locale.forLanguageTag("pt-BR"),"M%.1f · %s",quake.magnitude,place(quake));
    quakeDetail=age(quake.eventTime,now)
     +(Double.isFinite(quake.depth)?" · prof. "+Math.round(quake.depth)+" km":"")
     +" · "+(quake.source.isEmpty()?"USGS":quake.source);
    strong=quake.magnitude>=6.5&&now-quake.eventTime<=24*3_600_000L
     ||isBrazil(quake)&&quake.magnitude>=4&&now-quake.eventTime<=72*3_600_000L;
    quakeAt=now;
    prefs.edit().putString("widgetQuake",quakeLine).putString("widgetQuakeDetail",quakeDetail)
     .putLong("widgetQuakeAt",quakeAt).putBoolean("widgetQuakeStrong",strong).apply();
   }
  }catch(Exception unavailable){/* keep cached values, labelled below */}

  boolean stale=weatherAt<=0||now-weatherAt>90*60_000L||quakeAt<=0||now-quakeAt>90*60_000L;
  for(int id:ids){
   RemoteViews views=new RemoteViews(context.getPackageName(),R.layout.widget_argos);
   views.setTextViewText(R.id.widget_city,city.title()+(gps?" · GPS":""));
   views.setTextViewText(R.id.widget_weather,weatherLine.isEmpty()?"Clima indisponível":weatherLine);
   views.setTextViewText(R.id.widget_weather_detail,
    weatherDetail.isEmpty()?"Toque para abrir o Argos Orbis":weatherDetail);
   views.setTextViewText(R.id.widget_quake,quakeLine.isEmpty()?"Sismo: sem dados recentes":quakeLine);
   views.setTextViewText(R.id.widget_quake_detail,
    quakeDetail.isEmpty()?"Brasil: todos (USP/RSBR) · Mundo: M5+":quakeDetail);
   views.setTextColor(R.id.widget_quake,strong?0xffff9d7a:0xffebc687);
   int minHeight=manager.getAppWidgetOptions(id)
    .getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT,0);
   boolean showRain=!rainLine.isEmpty()&&(minHeight<=0||minHeight>=RAIN_MIN_HEIGHT_DP);
   views.setViewVisibility(R.id.widget_rain_block,showRain?View.VISIBLE:View.GONE);
   views.setTextViewText(R.id.widget_rain,rainLine);
   views.setTextViewText(R.id.widget_rain_detail,rainDetail);
   views.setViewVisibility(R.id.widget_stale,stale?View.VISIBLE:View.GONE);
   views.setOnClickPendingIntent(R.id.widget_weather_block,open(context,"weather",1));
   views.setOnClickPendingIntent(R.id.widget_quake_block,open(context,"sismos",2));
   views.setOnClickPendingIntent(R.id.widget_rain_block,open(context,"weather",4));
   views.setOnClickPendingIntent(R.id.widget_root,open(context,"weather",3));
   manager.updateAppWidget(id,views);
  }
 }

 /**
  * Rain section text from the hourly rain chance already in the forecast:
  * a short tendency phrase plus the next four hours, e.g.
  * "Chuva provável a partir das 22h" / "21h 40% · 22h 80% · 23h 60% · 00h 40%".
  */
 static String[] rainLines(List<PhoneClimateForecast.Hour> hours,TimeZone zone){
  SimpleDateFormat hour=new SimpleDateFormat("HH'h'",Locale.forLanguageTag("pt-BR"));
  hour.setTimeZone(zone);
  StringBuilder detail=new StringBuilder();
  int shown=Math.min(4,hours.size());
  for(int i=0;i<shown;i++){
   if(i>0)detail.append(" · ");
   detail.append(hour.format(new Date(hours.get(i).at))).append(' ')
    .append(PhoneClimateForecast.rounded(hours.get(i).rainChance)).append('%');
  }
  String phrase="Sem chuva prevista nas próximas horas";
  int look=Math.min(6,hours.size());
  for(int i=0;i<look;i++){
   double chance=hours.get(i).rainChance;
   if(!Double.isFinite(chance))continue;
   if(chance>=50){
    phrase=i==0?"Chuva provável agora e nas próximas horas"
     :"Chuva provável a partir das "+hour.format(new Date(hours.get(i).at));
    break;
   }
   if(chance>=20&&phrase.startsWith("Sem chuva"))
    phrase="Chance de chuva nas próximas horas";
  }
  return new String[]{phrase,detail.toString()};
 }

 static boolean isBrazil(Alert a){return "BR".equalsIgnoreCase(a.countryCode)||"USP".equalsIgnoreCase(a.provider);}
 /**
  * Brazilian record first (no magnitude floor, last 72 h, most recent),
  * unless a world M6.5+ happened in the last 24 h. Without Brazil:
  * strongest M5+ in 24 h, otherwise most recent M5+ of the week.
  */
 static Alert relevant(List<Alert> catalog,long now){
  Alert recent=null,strongestToday=null,brazil=null,bigWorld=null;
  for(Alert a:catalog){
   if(isBrazil(a)&&PhoneRepository.brazilValid(a,now)){
    if(brazil==null||a.eventTime>brazil.eventTime)brazil=a;
    continue;
   }
   if(!PhoneRepository.globalValid(a,now))continue;
   if(recent==null||a.eventTime>recent.eventTime)recent=a;
   if(now-a.eventTime<=24*3_600_000L){
    if(strongestToday==null||a.magnitude>strongestToday.magnitude)strongestToday=a;
    if(a.magnitude>=6.5&&(bigWorld==null||a.magnitude>bigWorld.magnitude))bigWorld=a;
   }
  }
  if(bigWorld!=null)return bigWorld;
  if(brazil!=null)return brazil;
  return strongestToday!=null?strongestToday:recent;
 }
 private static String place(Alert quake){
  String title=quake.title==null?"":quake.title;
  int cut=title.indexOf(" · ");
  String place=cut>=0?title.substring(cut+3):title;
  return place.isEmpty()?"local do catálogo":place;
 }
 static String age(long at,long now){
  long minutes=Math.max(0,(now-at)/60_000L);
  if(minutes<60)return "há "+minutes+" min";
  long hours=minutes/60;
  if(hours<24)return "há "+hours+" h";
  return "há "+(hours/24)+" d";
 }
 private static PendingIntent open(Context context,String tab,int code){
  Intent intent=new Intent(context,PhoneActivity.class)
   .setFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_CLEAR_TOP)
   .putExtra(EXTRA_TAB,tab);
  return PendingIntent.getActivity(context,code,intent,
   PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
 }
}
