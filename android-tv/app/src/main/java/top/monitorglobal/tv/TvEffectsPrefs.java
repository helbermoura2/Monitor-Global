package top.monitorglobal.tv;

import android.content.Context;

/** Argos TV persistence for the strip effects mode. The mode itself and its
 * grammar live in the shared core (TvEffectsController); only reading and
 * writing the TV preference stays in the app. */
final class TvEffectsPrefs {
 static final String PREF_MODE="tvEffectsMode";
 private TvEffectsPrefs(){}
 static TvEffectsController.EffectsMode selected(Context c){
  try{return TvEffectsController.EffectsMode.valueOf(Prefs.get(c).getString(PREF_MODE,"FULL"));}
  catch(IllegalArgumentException e){return TvEffectsController.EffectsMode.FULL;}
 }
 static void select(Context c,TvEffectsController.EffectsMode mode){
  Prefs.get(c).edit().putString(PREF_MODE,mode.name()).apply();
 }
 static String label(Context c){
  switch(selected(c)){case SOFT:return "Suave";case OFF:return "Sem efeitos";default:return "Completo";}
 }
 static boolean enabled(Context c){
  return selected(c)!=TvEffectsController.EffectsMode.OFF&&BannerAnimators.enabled();
 }
 static ArgosBannerConfig.EffectsMode configMode(Context c){
  switch(selected(c)){
   case SOFT:return ArgosBannerConfig.EffectsMode.SOFT;
   case OFF:return ArgosBannerConfig.EffectsMode.OFF;
   default:return ArgosBannerConfig.EffectsMode.FULL;
  }
 }
}
