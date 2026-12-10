package top.monitorglobal.tv;

import android.Manifest;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.location.Location;
import android.location.LocationManager;
import java.util.List;

/**
 * Optional, one-shot GPS for weather. Nothing here tracks in the background:
 * callers only read the system's last known fix when the user opens/updates
 * the climate page or the widget refreshes, and only after the user opted in.
 * Manual municipality choice always wins: picking a city turns GPS off.
 */
final class PhoneGpsLocation {
 static final String PREFS="monitor-phone";
 static final String ENABLED="gpsWeatherEnabled";
 private static final String LAT="gpsWeatherLat",LON="gpsWeatherLon",AT="gpsWeatherAt";
 private static final long MAX_FIX_AGE_MS=2*60*60_000L;
 private PhoneGpsLocation(){}

 static SharedPreferences prefs(Context context){
  return context.getSharedPreferences(PREFS,Context.MODE_PRIVATE);
 }
 static boolean enabled(Context context){return prefs(context).getBoolean(ENABLED,false);}
 static boolean permitted(Context context){
  return context.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)==PackageManager.PERMISSION_GRANTED||
   context.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION)==PackageManager.PERMISSION_GRANTED;
 }
 static void setEnabled(Context context,boolean on){
  prefs(context).edit().putBoolean(ENABLED,on).apply();
 }
 static void remember(Context context,Location fix){
  if(fix==null)return;
  prefs(context).edit().putFloat(LAT,(float)fix.getLatitude()).putFloat(LON,(float)fix.getLongitude())
   .putLong(AT,fix.getTime()>0?fix.getTime():System.currentTimeMillis()).apply();
 }

 /** Last known fix only; never requests continuous updates. */
 static Location lastKnown(Context context){
  // Direct permission check so lint recognizes the guard for getLastKnownLocation.
  if(context.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)!=PackageManager.PERMISSION_GRANTED&&
   context.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION)!=PackageManager.PERMISSION_GRANTED)return null;
  try{
   LocationManager manager=(LocationManager)context.getSystemService(Context.LOCATION_SERVICE);
   if(manager==null)return null;
   Location best=null;
   for(String provider:manager.getProviders(true)){
    try{
     Location fix=manager.getLastKnownLocation(provider);
     if(fix!=null&&(best==null||fix.getTime()>best.getTime()))best=fix;
    }catch(SecurityException ignored){}catch(RuntimeException ignored){}
   }
   return best;
  }catch(SecurityException ignored){return null;}catch(RuntimeException ignored){return null;}
 }

 /**
  * Effective weather place: fresh GPS fix (named after the nearest catalog
  * municipality) when opted in and permitted, otherwise the manual city.
  * May load the municipality catalog; call off the UI thread when possible.
  */
 static PhoneLocalWeather.City effectiveCity(Context context,PhoneLocalWeather.City manual){
  if(!enabled(context)||!permitted(context))return manual;
  long now=System.currentTimeMillis();
  // No not-a-number sentinel here: lint's Range check tracks a constant
  // invalid longitude into the distance/City calls below and fails the
  // build, even though the finite/Brazil guard returns manual.
  double lat=0,lon=0;boolean located=false;
  Location fix=lastKnown(context);
  if(fix!=null&&now-fix.getTime()<=MAX_FIX_AGE_MS){lat=fix.getLatitude();lon=fix.getLongitude();located=true;remember(context,fix);}
  else{
   SharedPreferences prefs=prefs(context);
   long at=prefs.getLong(AT,0);
   if(at>0&&now-at<=MAX_FIX_AGE_MS){lat=prefs.getFloat(LAT,0f);lon=prefs.getFloat(LON,0f);located=true;}
  }
  if(!located||!Double.isFinite(lat)||!Double.isFinite(lon)||lat<-35||lat>6||lon<-75||lon>-28)return manual;
  String name="Localização atual",uf="GPS",id="gps0000";
  try{
   List<PhoneLocalWeather.City> cities=PhoneLocalWeather.catalog(context);
   PhoneLocalWeather.City nearest=null;double best=Double.MAX_VALUE;
   for(PhoneLocalWeather.City city:cities){
    double d=PhoneQuakeData.distance(lat,lon,city.lat,city.lon);
    if(d<best){best=d;nearest=city;}
   }
   if(nearest!=null&&best<=120){name=nearest.name;uf=nearest.uf;id=nearest.id;}
  }catch(Exception ignored){}
  return new PhoneLocalWeather.City(id,name,uf,lon,lat);
 }
 static boolean isGps(PhoneLocalWeather.City city,PhoneLocalWeather.City manual){
  return city!=null&&(city.lat!=manual.lat||city.lon!=manual.lon);
 }
}
