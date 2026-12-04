package top.monitorglobal.tv;

import android.content.Context;

final class CinemaMode {
 static final String PREF="cinemaMode", REMOTE="cinemaRemote", SYNC="cinemaRemoteSync", APPLIED="cinemaRemoteApplied";
 private CinemaMode(){}
 static boolean enabled(Context context){return Prefs.get(context).getBoolean(PREF,false);}
 static boolean allowsEarthquake(Alert alert){
  return alert!=null&&"earthquake".equals(alert.kind)&&Double.isFinite(alert.magnitude)&&alert.magnitude>=6.0;
 }
}
