package top.monitorglobal.tv;

import android.graphics.Canvas;
import android.graphics.Typeface;

/**
 * Map drawing for the area above/below the official strip (or, in a host
 * side column, wherever the host places the frame).
 *
 * Fase 3: the rich official map (epicenter, tsunami coasts, satellite
 * basemap, USGS ShakeMap/estimated MMI) lives in this core as MapInset,
 * behind this same contract; ArgosBannerConfig.defaultMapHostFactory()
 * supplies it, so Argos TV and Mosaico TV draw the exact same map. A host
 * may still inject its own factory, or none (mapSpace 0, strip only).
 *
 * Coordinates are the virtual map frame: 200x250 units, already translated
 * and clipped by the strip. Implementations must tolerate being prepared
 * for several alerts and closed once, on detach.
 */
public interface ArgosBannerMapHost {
 /** Movimento do mapa vivo: OFF parado, SOFT um gesto, FULL
  *  continuo enquanto na tela (replay incluso, via bodyMode). */
 int MOTION_OFF=0,MOTION_SOFT=1,MOTION_FULL=2;
 static int motionCode(TvEffectsController.EffectsMode mode){
  if(mode==TvEffectsController.EffectsMode.FULL)return MOTION_FULL;
  if(mode==TvEffectsController.EffectsMode.SOFT)return MOTION_SOFT;
  return MOTION_OFF;
 }
 void prepare(Alert alert,boolean intensity);
 void draw(Canvas canvas,Alert alert,Typeface font,int accentColor);
 void draw(Canvas canvas,Alert alert,Typeface font,int accentColor,
           float markerProgress,float shakingProgress);
 void draw(Canvas canvas,Alert alert,Typeface font,int accentColor,
           float markerProgress,float shakingProgress,String mode);
 /**
  * Mapa vivo: elapsedMs e o relogio da apresentacao e motion o
  * modo do corpo. Implementacao padrao delega ao desenho
  * estatico (hosts antigos nao quebram); o MapInset do core
  * desenha aneis do epicentro pulsando, faixas MMI respirando
  * e brilho viajando, sem inventar dado.
  */
 default void draw(Canvas canvas,Alert alert,Typeface font,int accentColor,
           float markerProgress,float shakingProgress,String mode,
           long elapsedMs,int motion){
  draw(canvas,alert,font,accentColor,markerProgress,shakingProgress,mode);
 }
 boolean hasShaking(Alert alert);
 void close();
}
