package top.monitorglobal.tv;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Shader;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.Typeface;

/**
 * Argos Orbis OLED rendering of the user-supplied 1920x1080 Pixlr news template.
 * Virtual canvas is 960x126 (the existing Android TV safe-area and animation size).
 * Main bar: x=8..925, y=30..94, pure #000000 with safe overscan spacing.
 * Red left/right tags: same separated locations as the approved template.
 * No floating text panels are drawn above the lower third.
 *
 * This is a native redraw, not a copyrighted CNN bitmap, logo or intro video.
 * Text, event data, map frames and animation timelines remain live and native.
 */
final class OledNewsChrome {
 static final int OLED=Color.BLACK, INK=Color.WHITE;
 static final int RED=0xffbf1827, RED_BRIGHT=0xffed1231, RED_DARK=0xff850008;
 static final int FOOTER=0xff101115, MUTE=0xffb9c2c8;
 static final float LEFT=8f, LEFT_TAB_RIGHT=254f, RIGHT_TAB_LEFT=804f, RIGHT=925f;
 static final float TAB_BOTTOM=30f, FOOTER_GREY_TOP=94f;
 static final float BODY_TOP=30f, BODY_END=94f, FOOTER_END=126f;
 static final float CONTENT_RIGHT=829f, BRAND_PLATE_LEFT=790f;
 static final float LOGO_CENTER_X=878f, LOGO_SIZE=56f;
 static final long FOOTER_SLOT_MS=4000L, FOOTER_FADE_MS=400L;
 // Dedicated reusable brush prevents market text/shader state leaking into the radar mark.
 private static final ThreadLocal<Paint> LOGO_BRUSH=ThreadLocal.withInitial(()->new Paint(Paint.ANTI_ALIAS_FLAG));
 private static final Typeface TITLE=Typeface.create("sans-serif",Typeface.BOLD),REGULAR=Typeface.create("sans-serif",Typeface.NORMAL),INSCRIPTION=Typeface.create("sans-serif-medium",Typeface.NORMAL);
 private static final LinearGradient FOOTER_GRADIENT=new LinearGradient(0,94,0,126,new int[]{0xff25262a,0xff090a0e,0xff17191e},null,Shader.TileMode.CLAMP);
 private static final LinearGradient TAB_GRADIENT=new LinearGradient(0,-5,0,TAB_BOTTOM,RED_BRIGHT,RED_DARK,Shader.TileMode.CLAMP);
 private static final ThreadLocal<EdgeFade> EDGES=ThreadLocal.withInitial(EdgeFade::new);
 private static final class EdgeFade {
  final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
  final PorterDuffXfermode mask=new PorterDuffXfermode(PorterDuff.Mode.DST_IN);
  float left=Float.NaN,right=Float.NaN;LinearGradient leading,trailing;
  void bounds(float l,float r){if(l==left&&r==right)return;left=l;right=r;leading=new LinearGradient(l,0,l+19,0,new int[]{0x00ffffff,0xffffffff},null,Shader.TileMode.CLAMP);trailing=new LinearGradient(r-19,0,r,0,new int[]{0xffffffff,0x00ffffff},null,Shader.TileMode.CLAMP);}
 }
 private OledNewsChrome(){}

 static Typeface titleFont(Typeface unused){
  // Native display face with CNN Sans-like width; proprietary font files are not redistributed.
  return TITLE;
 }
 static Typeface regularFont(){
  return REGULAR;
 }
 private static void fill(Canvas canvas,Paint p,float left,float top,float right,float bottom,int color){
  p.setStyle(Paint.Style.FILL);p.setShader(null);p.setColor(color);
  canvas.drawRect(left,top,right,bottom,p);
 }
 private static void fitted(Canvas c,Paint p,String value,Typeface face,
                             float x,float baseline,float width,float desired,int color){
  if(value==null||value.isEmpty())return;
  p.setTypeface(face);p.setTextScaleX(1);float size=desired;
  p.setTextSize(size);
  while(size>11f&&p.measureText(value)>width){size-=.5f;p.setTextSize(size);}
  String display=value;
  while(!display.isEmpty()&&p.measureText(display)>width)display=display.substring(0,display.offsetByCodePoints(display.length(),-1));
  p.setColor(color);p.setShader(null);p.setStyle(Paint.Style.FILL);
  c.drawText(display,x,baseline,p);
 }
 static void base(Canvas c,Paint p){base(c,p,StripGeometry.DEFAULT);}
 static void base(Canvas c,Paint p,StripGeometry g){
  // The original white banner is now pitch-black OLED with a thin old-news red left edge.
  fill(c,p,LEFT,BODY_TOP,g.right,BODY_END,OLED);
  fill(c,p,LEFT,BODY_TOP,LEFT+3f,BODY_END,RED_DARK);
  fill(c,p,LEFT+3f,BODY_TOP,g.right,BODY_END,OLED);
  // Only the original lower ticker; no floating right-hand boxes above the banner.
  p.setShader(FOOTER_GRADIENT);
  p.setStyle(Paint.Style.FILL);c.drawRoundRect(LEFT,94,g.right,126,0,0,p);p.setShader(null);
  fill(c,p,LEFT,94,g.right,95,0xff36383f);
  // Grey brand block at the ticker's right edge, matching the Pixlr original.
  fill(c,p,g.brandPlateLeft,FOOTER_GREY_TOP,g.right,126,0xff333436);
 }
 // CNN-style tab (Helber, 2026-12-19, demo v2 aprovada olhando
 // quadros reais da CNN): the red tab hugs its label with a short
 // pad, sits flush on the body top edge, top corners rounded and
 // the square base fused into the body -- no fixed-width bar, no
 // floating pill. LEFT_TAB_RIGHT/RIGHT_TAB_LEFT survive only as
 // the historical width caps: a long label shrinks its type
 // instead of growing past the old bar.
 static final float TAB_PAD=14f,TAB_LIVE_EXTRA=16f,TAB_CORNER=8f;
 /** Width of the hugging tab for a label; leaves p set to the
  *  fitted type size so callers can draw/measure consistently. */
 static float tabWidth(Paint p,String label,boolean left){
  float max=left?LEFT_TAB_RIGHT-LEFT:RIGHT-RIGHT_TAB_LEFT;
  float extra=!left&&"AO VIVO".equals(label)?TAB_LIVE_EXTRA:0f;
  return tabWidth(p,label,left?21.5f:20f,max,extra,12f);
 }
 static float tabWidth(Paint p,String label,float desired,
                       float maxWidth,float extra,float minSize){
  p.setTypeface(titleFont(null));p.setTextScaleX(1f);
  float size=desired;p.setTextSize(size);
  while(size>minSize&&p.measureText(label)+2*TAB_PAD+extra>maxWidth){
   size-=.5f;p.setTextSize(size);
  }
  return Math.min(maxWidth,p.measureText(label)+2*TAB_PAD+extra);
 }
 /** Tab silhouette: rounded top corners, square base at y=30. */
 static void tabShape(Canvas c,Paint p,float l,float r){
  Path path=new Path();
  path.moveTo(l,TAB_BOTTOM);
  path.lineTo(l,TAB_CORNER);
  path.quadTo(l,0,l+TAB_CORNER,0);
  path.lineTo(r-TAB_CORNER,0);
  path.quadTo(r,0,r,TAB_CORNER);
  path.lineTo(r,TAB_BOTTOM);
  path.close();
  c.drawPath(path,p);
 }
 static void tab(Canvas c,Paint p,String label,boolean left){tab(c,p,label,left,StripGeometry.DEFAULT);}
 static void tab(Canvas c,Paint p,String label,boolean left,StripGeometry g){
  float extra=!left&&"AO VIVO".equals(label)?TAB_LIVE_EXTRA:0f;
  float w=tabWidth(p,label,left);
  final float l=left?LEFT:g.right-w,r=l+w;
  p.setShader(TAB_GRADIENT);
  p.setStyle(Paint.Style.FILL);
  tabShape(c,p,l,r);p.setShader(null);
  p.setColor(INK);c.save();c.clipRect(l,0,r,TAB_BOTTOM);
  c.drawText(label,l+TAB_PAD+extra,20.4f,p);c.restore();
 }
 static void brand(Canvas c,Paint p,long elapsed,boolean animate){brand(c,p,elapsed,animate,StripGeometry.DEFAULT);}
 static void brand(Canvas c,Paint p,long elapsed,boolean animate,StripGeometry g){
  // Detailed official logo shared by every TV lower third.
  // Only its eyelids compress: the frame, labels and four icons stay still.
  if(OfficialArgosLogo.available()){
   OfficialArgosLogo.draw(c,elapsed,animate,255,g.dx);
   return;
  }
  // Native fallback if the detailed asset is unavailable.
  // The project-wide official radar-eye vector, with rotating sweep and blinking eye.
  float sweep=animate?(elapsed%BroadcastVisuals.RADAR_PERIOD_MS)/(float)BroadcastVisuals.RADAR_PERIOD_MS*360f:0f;
  float blink=animate?(elapsed%BroadcastVisuals.BLINK_PERIOD_MS)/(float)BroadcastVisuals.BLINK_PERIOD_MS:0f;
  float open=1f;
  if(animate&&blink>.81f&&blink<.89f)
   open=Math.max(.015f,Math.abs(2f*((blink-.81f)/.08f)-1f));
  // The right-hand panel carries ONLY the official animated radar-eye artwork.
  // Center the complete vector (including its corner symbols) inside the safe area.
  c.save();c.clipRect(g.logoX,31,g.right,94);
  Paint logo=LOGO_BRUSH.get();
  logo.reset();logo.setAntiAlias(true);
  // Slightly smaller eye provides independent space for both official inscriptions.
  c.save();c.translate(g.logoCenterX-LOGO_SIZE/2f,36);
  c.scale(LOGO_SIZE/128f,LOGO_SIZE/128f);
  RadarLogoView.drawArtwork(c,logo,sweep,open,false);
  c.restore();
  // Broadcast lettering remains readable at TV scale rather than shrinking to 3px.
  logo.reset();logo.setAntiAlias(true);logo.setShader(null);
  logo.setTypeface(INSCRIPTION);
  logo.setTextAlign(Paint.Align.CENTER);logo.setColor(0xffc4a16a);
  logo.setTextSize(7.5f);
  c.drawText("ΠΑΝΟΠΤΗΣ",g.logoCenterX,42f,logo);
  logo.setTextSize(7.2f);
  c.drawText("CUSTOS ORBIS",g.logoCenterX,89.5f,logo);
  logo.setTextAlign(Paint.Align.LEFT);
  c.restore();
 }
 /** One address at a time: 3.2s fully shown, 0.4s fades on each side. */
 static String footerText(long elapsed){
  return (Math.max(0L,elapsed)/FOOTER_SLOT_MS)%2L==0L?"argosorbis.com.br":"@argosorbis";
 }
 static int footerOpacity(long elapsed,boolean animated){
  if(!animated)return 255;
  long phase=Math.floorMod(elapsed,FOOTER_SLOT_MS);
  if(phase<FOOTER_FADE_MS)return Math.round(255f*phase/FOOTER_FADE_MS);
  if(phase>FOOTER_SLOT_MS-FOOTER_FADE_MS)
   return Math.round(255f*(FOOTER_SLOT_MS-phase)/FOOTER_FADE_MS);
  return 255;
 }
 /** Uniform bullet spacing between ticker sections without altering source figures. */
 static String tickerDisplay(String raw){
  if(raw==null)return "";
  return raw.replaceAll("\\s*•\\s*","      •      ");
 }
 static Typeface clockFont(){return titleFont(null);}
 /** Dark-red clock plate in the footer, shared by every strip/opening. */
 static void clockPlate(Canvas c,Paint p,String clock){
  clockPlate(c,p,clock,0L,TvEffectsController.EffectsMode.OFF);
 }
 /** Relogio vivo: dois-pontos respirando e barra de segundos reais
  *  sob a placa; OFF = placa parada com a hora certa. */
 static void clockPlate(Canvas c,Paint p,String clock,long elapsed,
                        TvEffectsController.EffectsMode mode){
  p.setShader(null);p.setStyle(Paint.Style.FILL);p.setColor(RED_DARK);
  c.drawRect(LEFT,BroadcastVisuals.FOOTER_TOP,106,BroadcastVisuals.FOOTER_TOP+BroadcastVisuals.FOOTER_HEIGHT,p);
  p.setTypeface(clockFont());p.setTextAlign(Paint.Align.LEFT);p.setTextScaleX(1f);p.setTextSize(18f);p.setColor(Color.WHITE);
  float x=58-p.measureText(clock)/2f;
  int colon=clock.indexOf(':');
  if(colon<0||mode==null||mode==TvEffectsController.EffectsMode.OFF){
   c.drawText(clock,x,118,p);
  }else{
   String head=clock.substring(0,colon),tail=clock.substring(colon+1);
   c.drawText(head,x,118,p);
   float colonX=x+p.measureText(head);
   p.setColor(Color.argb(
    Math.round(255*TarjaViva.colonAlpha(elapsed,mode)),255,255,255));
   c.drawText(":",colonX,118,p);
   p.setColor(Color.WHITE);
   c.drawText(tail,colonX+p.measureText(":"),118,p);
  }
  TarjaViva.drawSecondsBar(c,p,System.currentTimeMillis(),mode);
 }
 static Typeface tickerFont(){
  return regularFont();
 }
 /** Alpha feather for the scrolling news text: no abrupt half-letter at the edges. */
 static void fadeTickerEdges(Canvas c,float left,float right){
  if(right-left<52f)return;
  EdgeFade cache=EDGES.get();cache.bounds(left,right);Paint fade=cache.paint;
  fade.setStyle(Paint.Style.FILL);fade.setXfermode(cache.mask);
  float spread=19f;
  fade.setShader(cache.leading);c.drawRect(left,95,left+spread,124,fade);
  fade.setShader(cache.trailing);c.drawRect(right-spread,95,right,124,fade);
  fade.setShader(null);fade.setXfermode(null);
 }
 static void brandFooter(Canvas c,Paint p,long elapsed,boolean animated){brandFooter(c,p,elapsed,animated,StripGeometry.DEFAULT);}
 static void brandFooter(Canvas c,Paint p,long elapsed,boolean animated,StripGeometry g){
  int opacity=footerOpacity(elapsed,animated);
  if(opacity<=0)return;
  // Paint just one address over the grey plate already drawn by base().
  // A fade-through-blank guarantees both labels are never present together.
  int layer=c.save();
  c.clipRect(g.brandPlateLeft+2,FOOTER_GREY_TOP,g.right-2,126);
  // Center the single visible address optically, not against the left box edge.
  // OFF/reduced-motion: quadro parado de verdade -- o endereco
  // congela no primeiro, sem trocar de slot com o elapsed.
  String address=footerText(animated?elapsed:0L);
  p.setTypeface(regularFont());p.setTextScaleX(1f);p.setShader(null);
  float size=address.startsWith("@")?15.8f:14.8f, available=g.right-g.brandPlateLeft-12;
  p.setTextSize(size);
  while(size>9.5f&&p.measureText(address)>available){size-=.5f;p.setTextSize(size);}
  p.setColor(INK);p.setStyle(Paint.Style.FILL);
  p.setAlpha(opacity);
  float centerY=(FOOTER_GREY_TOP+126f)/2f;
  float baseline=centerY-(p.ascent()+p.descent())/2f;
  c.drawText(address,(g.brandPlateLeft+g.right-p.measureText(address))/2f,baseline,p);
  p.setAlpha(255);
  c.restoreToCount(layer);
 }
}
