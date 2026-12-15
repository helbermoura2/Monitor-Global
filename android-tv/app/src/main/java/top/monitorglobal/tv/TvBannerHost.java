package top.monitorglobal.tv;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Typeface;

/**
 * Builds the core strip configuration from Argos TV preferences, exactly as
 * the strip read them before the Fase 1 promotion: effects mode, theme
 * accent/top, map inset size, cinema mode, M6+ opening toggle and the real
 * MapInset as the injected map host. No behavior change in the overlay.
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
   .mapHostFactory((ctx,invalidate)->new MapInsetHost(new MapInset(ctx,invalidate)))
   .globalM6IntroEnabled(Prefs.get(context).getBoolean(GLOBAL_M6_INTRO_PREF,true))
   .cinemaModeEnabled(CinemaMode.enabled(context))
   .brazilAlert(alert!=null&&BrazilNationalBannerView.isBrazilAlert(context,alert))
   .frameListener(new ArgosBannerConfig.FrameListener(){
     @Override public void frame(long startedNanos,long durationNanos,boolean animated){
      RuntimeDiagnostics.frame(startedNanos,durationNanos,animated);
     }
     @Override public void resetFrameClock(){RuntimeDiagnostics.resetFrameClock();}
    })
   .build();
 }

 /** Adapts the TV MapInset to the core map-host contract, unchanged. */
 static final class MapInsetHost implements ArgosBannerMapHost {
  private final MapInset inset;
  MapInsetHost(MapInset inset){this.inset=inset;}
  MapInset inset(){return inset;}
  @Override public void prepare(Alert alert,boolean intensity){inset.prepare(alert,intensity);}
  @Override public void draw(Canvas c,Alert a,Typeface font,int accent){inset.draw(c,a,font,accent);}
  @Override public void draw(Canvas c,Alert a,Typeface font,int accent,
                             float markerProgress,float shakingProgress){
   inset.draw(c,a,font,accent,markerProgress,shakingProgress);
  }
  @Override public void draw(Canvas c,Alert a,Typeface font,int accent,
                             float markerProgress,float shakingProgress,String mode){
   inset.draw(c,a,font,accent,markerProgress,shakingProgress,mode);
  }
  @Override public boolean hasShaking(Alert alert){return inset.hasShaking(alert);}
  @Override public void close(){inset.close();}
 }
}
