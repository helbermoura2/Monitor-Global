package top.monitorglobal.tv;

import android.content.Context;
import android.graphics.Canvas;

/** Shared placement of the portrait map frame above/below the 960x126 strip.
 * Geometry only: the map drawing itself stays in the host app for now
 * (Argos TV MapInset, supplied through ArgosBannerMapHost). */
final class BannerMapPlacement {
 static final float FRAME_WIDTH=200f, FRAME_HEIGHT=250f;
 private BannerMapPlacement(){}
 static float portraitWidth(float physicalHeight,float xScale){return physicalHeight*.8f/xScale;}
 static int insetDp(Context c){android.util.DisplayMetrics m=c.getResources().getDisplayMetrics();int available=(int)(m.heightPixels/m.density)-126-64;return available<80?0:Math.min(230,available);}
 static int begin(Canvas c,float sx,float sy,float mapSpace,float bodyHeight,boolean below,float reveal,boolean full){
  float height=mapSpace-4f,width=portraitWidth(height*sy,sx),slide=(1-reveal)*(full?24:14);
  int save=c.save();c.clipRect(0,below?bodyHeight:0,960,below?bodyHeight+mapSpace:mapSpace);
  c.translate(OledNewsChrome.RIGHT-width,below?bodyHeight+4-slide:slide);c.scale(width/FRAME_WIDTH,height/FRAME_HEIGHT);c.clipRect(0,0,FRAME_WIDTH,FRAME_HEIGHT);return save;
 }
}
