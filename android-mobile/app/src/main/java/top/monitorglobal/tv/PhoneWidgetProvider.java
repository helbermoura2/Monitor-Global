package top.monitorglobal.tv;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.view.View;
import android.widget.RemoteViews;
import java.util.List;
import java.util.Locale;
import top.monitorglobal.mobile.R;

/**
 * Home-screen widget: municipal weather (Open-Meteo, same model as the
 * climate page) plus the most relevant recent earthquake (USGS M5+ catalog,
 * the same global criterion the app uses). Refresh is periodic (30 min via
 * appwidget-provider) and on app/city changes; last good values are cached
 * and labelled when stale. GPS is only read when the user opted in.
 */
public final class PhoneWidgetProvider extends AppWidgetProvider {
 static final String EXTRA_TAB="top.monitorglobal.tv.WIDGET_TAB";
 private static final String QUAKE_URL=
  "https://earthquake.usgs.gov/earthquakes/feed/v1.0/summary/4.5_week.geojson";

 @Override public void onUpdate(Context context,AppWidgetManager manager,int[] ids){
  PendingResult pending=goAsync();
  new Thread(()->{
   try{update(context,manager,ids);}catch(RuntimeException ignored){}
   finally{pending.finish();}
  },"argos-widget").start();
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
  long weatherAt=prefs.getLong("widgetWeatherAt",0);
  try{
   PhoneClimateForecast.Forecast forecast=PhoneClimateForecast.fetch(city);
   PhoneClimateForecast.Day today=forecast.days.get(0);
   weatherLine=PhoneClimateForecast.rounded(forecast.current.temperature)+"° · "+
    PhoneClimateForecast.label(forecast.current.code);
   weatherDetail="Máx "+PhoneClimateForecast.rounded(today.max)+"° · Mín "+
    PhoneClimateForecast.rounded(today.min)+"° · Chuva "+PhoneClimateForecast.rounded(today.rainChance)+
    "% · Sensação "+PhoneClimateForecast.rounded(forecast.current.feels)+"°";
   weatherAt=now;
   prefs.edit().putString("widgetWeather",weatherLine).putString("widgetWeatherDetail",weatherDetail)
    .putLong("widgetWeatherAt",weatherAt).putString("widgetCity",city.title()).apply();
  }catch(Exception unavailable){/* keep cached values, labelled below */}

  String quakeLine=prefs.getString("widgetQuake",""),quakeDetail=prefs.getString("widgetQuakeDetail","");
  long quakeAt=prefs.getLong("widgetQuakeAt",0);
  boolean strong=prefs.getBoolean("widgetQuakeStrong",false);
  try{
   Alert quake=relevant(PhoneQuakeData.catalog(QUAKE_URL),now);
   if(quake!=null){
    double distance=PhoneQuakeData.distance(city.lat,city.lon,quake.originLatitude,quake.originLongitude);
    quakeLine=String.format(Locale.forLanguageTag("pt-BR"),"M%.1f · %s",quake.magnitude,place(quake));
    quakeDetail=age(quake.eventTime,now)+" · "+Math.round(distance)+" km de "+city.name+" · USGS";
    strong=quake.magnitude>=6.5&&now-quake.eventTime<=24*3_600_000L;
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
    quakeDetail.isEmpty()?"Catálogo USGS M5+":quakeDetail);
   views.setTextColor(R.id.widget_quake,strong?0xffff9d7a:0xffebc687);
   views.setViewVisibility(R.id.widget_stale,stale?View.VISIBLE:View.GONE);
   views.setOnClickPendingIntent(R.id.widget_weather_block,open(context,"weather",1));
   views.setOnClickPendingIntent(R.id.widget_quake_block,open(context,"sismos",2));
   views.setOnClickPendingIntent(R.id.widget_root,open(context,"weather",3));
   manager.updateAppWidget(id,views);
  }
 }

 /** Strongest M5+ in the last 24h, otherwise the most recent M5+ of the week. */
 static Alert relevant(List<Alert> catalog,long now){
  Alert recent=null,strongestToday=null;
  for(Alert a:catalog){
   if(!PhoneRepository.globalValid(a,now))continue;
   if(recent==null||a.eventTime>recent.eventTime)recent=a;
   if(now-a.eventTime<=24*3_600_000L&&(strongestToday==null||a.magnitude>strongestToday.magnitude))
    strongestToday=a;
  }
  return strongestToday!=null?strongestToday:recent;
 }
 private static String place(Alert quake){
  String title=quake.title==null?"":quake.title;
  int cut=title.indexOf(" · ");
  String place=cut>=0?title.substring(cut+3):title;
  return place.isEmpty()?"local do catálogo USGS":place;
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
