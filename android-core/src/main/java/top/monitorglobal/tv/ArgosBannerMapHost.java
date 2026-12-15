package top.monitorglobal.tv;

import android.graphics.Canvas;
import android.graphics.Typeface;

/**
 * Host-supplied map drawing for the area above/below the official strip.
 *
 * The rich map (epicenter, tsunami, Defesa Civil area, radar) is NOT part
 * of this core delivery yet: it stays in the Argos TV app (MapInset) and is
 * injected through this interface, so the strip promoted to the core keeps
 * the exact same map in Argos TV and simply draws no map in a host that
 * supplies no factory (mapSpace 0, strip only). A later phase promotes the
 * map drawing itself behind this same contract.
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
