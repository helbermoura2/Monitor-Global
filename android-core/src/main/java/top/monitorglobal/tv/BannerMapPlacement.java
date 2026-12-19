package top.monitorglobal.tv;

import android.content.Context;
import android.graphics.Canvas;

/** Shared placement of the portrait map frame above/below the 960x126 strip.
 * Fase 3: the map drawing itself (MapInset) lives in this core too. The
 * frame's right edge is a parameter: the Argos TV overlay anchors it at
 * OledNewsChrome.RIGHT (925, the strip's right edge, unchanged), while a
 * host drawing the map in a side column (Mosaico L) passes that column's
 * right edge in the same virtual units. Helber 2026-12-19: the column
 * host may also pass its LEFT edge -- the frame then stretches from
 * that left edge to the red right edge of the column and mapSpace-4
 * tall (Mosaico L: 739..948 x 352), drawn 1:1 in virtual units
 * (uniform scale, no anisotropic distortion), header 23 and footer
 * 46 anchored to the frame, image area frameWidth-4 x frameHeight-70.
 * Without a left edge everything is the historical 200x250 portrait
 * frame, pixel-identical (Argos TV unchanged). */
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
 /** Column left edge: only a finite edge strictly inside the right
  * edge stretches the frame; anything else is 0 = historical frame. */
 static float sanitizeLeftEdge(float leftEdge,float rightEdge){
  return Float.isFinite(leftEdge)&&leftEdge>0&&leftEdge<sanitizeRightEdge(rightEdge)
   ?leftEdge:0f;
 }
 /** Virtual frame width the inner drawing must use: right-left in
  * column mode, the historical 200 otherwise. */
 static float frameWidth(float leftEdge,float rightEdge){
  float left=sanitizeLeftEdge(leftEdge,rightEdge);
  return left>0?sanitizeRightEdge(rightEdge)-left:FRAME_WIDTH;
 }
 /** Virtual frame height the inner drawing must use: mapSpace-4 in
  * column mode (the map fills the column), the historical 250
  * otherwise. */
 static float frameHeight(float leftEdge,float rightEdge,float mapSpace){
  return sanitizeLeftEdge(leftEdge,rightEdge)>0?mapSpace-4f:FRAME_HEIGHT;
 }
 static int begin(Canvas c,float sx,float sy,float mapSpace,float bodyHeight,boolean below,float reveal,boolean full){
  return begin(c,sx,sy,mapSpace,bodyHeight,below,reveal,full,DEFAULT_RIGHT_EDGE);
 }
 static int begin(Canvas c,float sx,float sy,float mapSpace,float bodyHeight,boolean below,float reveal,boolean full,float rightEdge){
  return begin(c,sx,sy,mapSpace,bodyHeight,below,reveal,full,rightEdge,0f);
 }
 static int begin(Canvas c,float sx,float sy,float mapSpace,float bodyHeight,boolean below,float reveal,boolean full,float rightEdge,float leftEdge){
  float height=mapSpace-4f,width=portraitWidth(height*sy,sx),slide=(1-reveal)*(full?24:14);
  float edge=sanitizeRightEdge(rightEdge),left=sanitizeLeftEdge(leftEdge,edge);
  int save=c.save();c.clipRect(0,below?bodyHeight:0,Math.max(960f,edge),below?bodyHeight+mapSpace:mapSpace);
  if(left>0){
   // Column mode: frame is exactly left..right x mapSpace-4 in
   // virtual units; translate only (uniform 1:1 scale), the inner
   // drawing uses frameWidth/frameHeight instead of 200/250.
   c.translate(left,below?bodyHeight+4-slide:slide);
   c.clipRect(0,0,edge-left,height);return save;
  }
  c.translate(leftEdge(edge,width),below?bodyHeight+4-slide:slide);c.scale(width/FRAME_WIDTH,height/FRAME_HEIGHT);c.clipRect(0,0,FRAME_WIDTH,FRAME_HEIGHT);return save;
 }
}
