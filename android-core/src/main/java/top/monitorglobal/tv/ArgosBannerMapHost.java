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
 void prepare(Alert alert,boolean intensity);
 void draw(Canvas canvas,Alert alert,Typeface font,int accentColor);
 void draw(Canvas canvas,Alert alert,Typeface font,int accentColor,
           float markerProgress,float shakingProgress);
 void draw(Canvas canvas,Alert alert,Typeface font,int accentColor,
           float markerProgress,float shakingProgress,String mode);
 boolean hasShaking(Alert alert);
 void close();
}
