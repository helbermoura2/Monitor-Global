package top.monitorglobal.tv;

import android.content.Context;
import android.graphics.Canvas;

/** Shared placement of the portrait map frame above/below the 960x126 strip.
 * Fase 3: the map drawing itself (MapInset) lives in this core too. The
 * frame's right edge is a parameter: the Argos TV overlay anchors it at
 * OledNewsChrome.RIGHT (925, the strip's right edge, unchanged), while a
 * host drawing the map in a side column (Mosaico L) passes that column's
 * right edge in the same virtual units. */
final class BannerMapPlacement {
 static final float FRAME_WIDTH=200f, FRAME_HEIGHT=250f;
 /** Overlay anchor: right edge of the official strip. */
 static final float DEFAULT_RIGHT_EDGE=OledNewsChrome.RIGHT;
 private BannerMapPlacement(){}
 static float portraitWidth(float physicalHeight,float xScale){return physicalHeight*.8f/xScale;}
 static int insetDp(Context c){android.util.DisplayMetrics m=c.getResources().getDisplayMetrics();int available=(int)(m.heightPixels/m.density)-126-64;return available<80?0:Math.min(230,available);}
 /** Invalid/absent edge falls back to the overlay anchor, never to zero. */
 static float sanitizeRightEdge(float rightEdge){
  return Float.isFinite(rightEdge)&&rightEdge>0?rightEdge:DEFAULT_RIGHT_EDGE;
 }
 static float leftEdge(float rightEdge,float width){return sanitizeRightEdge(rightEdge)-width;}
 static int begin(Canvas c,float sx,float sy,float mapSpace,float bodyHeight,boolean below,float reveal,boolean full){
  return begin(c,sx,sy,mapSpace,bodyHeight,below,reveal,full,DEFAULT_RIGHT_EDGE);
 }
 static int begin(Canvas c,float sx,float sy,float mapSpace,float bodyHeight,boolean below,float reveal,boolean full,float rightEdge){
  float height=mapSpace-4f,width=portraitWidth(height*sy,sx),slide=(1-reveal)*(full?24:14);
  float edge=sanitizeRightEdge(rightEdge);
  int save=c.save();c.clipRect(0,below?bodyHeight:0,Math.max(960f,edge),below?bodyHeight+mapSpace:mapSpace);
  c.translate(leftEdge(edge,width),below?bodyHeight+4-slide:slide);c.scale(width/FRAME_WIDTH,height/FRAME_HEIGHT);c.clipRect(0,0,FRAME_WIDTH,FRAME_HEIGHT);return save;
 }
}
