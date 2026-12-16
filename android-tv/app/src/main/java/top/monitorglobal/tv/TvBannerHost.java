package top.monitorglobal.tv;

import android.content.Context;
import android.graphics.Color;

/**
 * Builds the core strip configuration from Argos TV preferences, exactly as
 * the strip read them before the Fase 1 promotion: effects mode, theme
 * accent/top, map inset size, cinema mode, M6+ opening toggle and the
 * official map from the core (Fase 3: MapInset promoted whole, supplied by
 * ArgosBannerConfig.defaultMapHostFactory(); the overlay map is unchanged,
 * anchored at the default right edge) and the Brazil strip backup model
 * preference. No behavior change in the overlay.
 */
final class TvBannerHost {
 static final String GLOBAL_M6_INTRO_PREF="globalM6IntroEnabled";
 private TvBannerHost(){}

 static ArgosBannerConfig config(Context context){return config(context,null);}
 static ArgosBannerConfig config(Context context,Alert alert){
  return new ArgosBannerConfig.Builder()
   .effectsMode(TvEffectsPrefs.configMode(context))
   .accentColor(Color.parseColor(Prefs.get(context).getInt("themeVersion",0)<2
     ?"#38bdf8":Prefs.get(context).getString("themeAccent","#38bdf8")))
   .mapBelow(Prefs.get(context).getBoolean("themeTop",false))
   .mapSpace(Banner.insetDp(context))
   .weatherMapEnabled(Prefs.get(context).getBoolean("weatherSatellite",true))
   .mapHostFactory(ArgosBannerConfig.defaultMapHostFactory())
   .globalM6IntroEnabled(Prefs.get(context).getBoolean(GLOBAL_M6_INTRO_PREF,true))
   .cinemaModeEnabled(CinemaMode.enabled(context))
   .brazilAlert(alert!=null&&BrazilNationalBannerView.isBrazilAlert(context,alert))
   .brazilBackupModel(Prefs.get(context).getInt(BrazilNationalBannerView.PREF_MODEL,
     BrazilNationalBannerView.MODEL_APPROVED)==BrazilNationalBannerView.MODEL_BACKUP)
   .frameListener(new ArgosBannerConfig.FrameListener(){
     @Override public void frame(long startedNanos,long durationNanos,boolean animated){
      RuntimeDiagnostics.frame(startedNanos,durationNanos,animated);
     }
     @Override public void resetFrameClock(){RuntimeDiagnostics.resetFrameClock();}
    })
   .build();
 }
}
