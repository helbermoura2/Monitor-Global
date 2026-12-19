package top.monitorglobal.tv;

/**
 * Derived right-edge geometry of the official strip. The ready strip
 * was drawn for a right edge at 925 in the 960x126 virtual canvas; a
 * host whose side column/inset ends further right (Mosaico L: 948)
 * passes that edge and the whole right block -- AO VIVO tab, brand
 * plate, official logo, content limit -- translates by the same
 * delta, backgrounds extending to the new edge. Nothing is
 * redrawn, resized or invented: at the default 925 every value is
 * exactly the historical constant, so Argos TV is unchanged.
 */
final class StripGeometry {
 static final float DEFAULT_RIGHT=925f;
 static final StripGeometry DEFAULT=new StripGeometry(DEFAULT_RIGHT);
 final float right,dx,rightTabLeft,brandPlateLeft,contentRight,
  brandDividerX,logoX,logoCenterX,accentRight;
 private StripGeometry(float right){
  this.right=right;dx=right-DEFAULT_RIGHT;
  rightTabLeft=OledNewsChrome.RIGHT_TAB_LEFT+dx;
  brandPlateLeft=OledNewsChrome.BRAND_PLATE_LEFT+dx;
  contentRight=BroadcastVisuals.CONTENT_RIGHT_LIMIT+dx;
  brandDividerX=BroadcastVisuals.BRAND_DIVIDER_X+dx;
  logoX=830f+dx;logoCenterX=OledNewsChrome.LOGO_CENTER_X+dx;
  accentRight=TarjaViva.ACCENT_RIGHT+dx;
 }
 /** Clamp [925,960]; NaN/absent falls back to the default edge. */
 static float sanitize(float rightEdge){
  if(Float.isNaN(rightEdge)||rightEdge<=0)return DEFAULT_RIGHT;
  return Math.max(DEFAULT_RIGHT,Math.min(960f,rightEdge));
 }
 static StripGeometry of(float rightEdge){
  float right=sanitize(rightEdge);
  return right==DEFAULT_RIGHT?DEFAULT:new StripGeometry(right);
 }
}
