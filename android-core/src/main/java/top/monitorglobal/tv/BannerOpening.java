package top.monitorglobal.tv;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Typeface;

/** One introductory scene, followed by the existing data scene in the SAME window.
 * The host partitions the canvas during the wipe; it never crossfades two banners.
 *
 * Per-event entrance variants (approved models, 2026-12-15): every event except
 * Breaking News (GLOBAL_M6, unchanged) differentiates inside the strip only,
 * centered in the strip: accent-colored symmetric sweep from the center, giant
 * title settling at the center with its keyword in the accent color, a centered
 * motif framing the title and a bar growing from the center under it.
 * Civil alerts (SEVERE/EXTREME, FULL and SOFT alike) never draw a
 * triangle/exclamation behind the title: EXTREME gets triple rings
 * plus a double bar, SEVERE one ring plus a single bar, both born
 * legible and never strobing. Tint, motif and sweep stop at the
 * content limit x=812 so the official logo is never reddened
 * (Breaking News entrance itself is unchanged). Timing is
 * the existing Breaking News grammar for all of them (FULL: sweep 0-700ms, title
 * 700-1060ms, hold to 2600ms, seam 2600-3350ms; SOFT 750ms; OFF none), so no
 * data is delayed. ALERTA EXTREMO is much stronger than ALERTA SEVERO: dark-red
 * body, larger title with impact scale, triple thick sweep, glowing tab shine.
 */
final class BannerOpening {
 private static final float CENTER_X=480f, TITLE_WIDTH=750f;
 // Limite do conteudo: tint/motivo/sweep nunca passam daqui; a
 // direita mora o logo oficial intocado.
 static final float CONTENT_RIGHT=812f;
 static final float SWEEP_EXTENT=CONTENT_RIGHT-CENTER_X; // 332
 static int civilRingCount(Variant v){
  return v==Variant.EXTREME?3:v==Variant.SEVERE?1:0;}
 static int civilBarCount(Variant v){
  return v==Variant.EXTREME?2:v==Variant.SEVERE?1:0;}
 private static final Typeface BOLD=Typeface.create("sans-serif",Typeface.BOLD);

 enum Variant { BREAKING, BRAZIL, REGIONAL, TSUNAMI, WEATHER, RAIN, MARKET,
  SUMMARY, SATELLITE, VOICE, HAIL, STORM, SEVERE_POTENTIAL, BULLETIN, SEVERE, EXTREME }

 private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
 private final Path path=new Path();
 private final TvEffectsController effects;
 private final long slot;
 private final String title,status;
 private final Variant variant;
 private final int accent;
 private final float intensity; // 0 calm .. 1 maximum urgency
 private boolean stopped;
 private boolean holdUntilSlotEnd;
 // Serie real do dolar p/ grafico atras do titulo COTAÇÕES (L);
 // vazia = motivo baseline/seta existente, nenhum dado inventado.
 private double[] marketSeries=new double[0];
 void marketSeries(double[] series){
  marketSeries=DollarQuote.cleanSeries(series);
 }
 private Bitmap chrome;
 private long clockMinute=Long.MIN_VALUE;
 private String clock;
 private final float titleSize,titleBaselineOffset;

 BannerOpening(TvEffectsController policy,long duration){
  this(policy,duration,title(policy.category),policy.demonstration?"TESTE FICTÍCIO":policy.replay?"REPLAY":"AO VIVO");
 }
 BannerOpening(TvEffectsController policy,long duration,String headline,String status){
  effects=policy;slot=duration;title=headline;this.status=status;
  variant=variant(policy.category,headline);
  accent=accent(variant);
  intensity=intensity(variant);
  paint.setTypeface(BOLD);
  float base=policy.full()?(variant==Variant.EXTREME?55f:intensity>=.8f?50f:47f):40f;
  paint.setTextSize(base);
  float width=paint.measureText(title);
  if(width>TITLE_WIDTH)paint.setTextSize(paint.getTextSize()*TITLE_WIDTH/width);
  titleSize=paint.getTextSize();
  titleBaselineOffset=-(paint.ascent()+paint.descent())/2f;
 }

 /** Event variant: category first; VOICE and CIVIL split by their dynamic headline. */
 static Variant variant(TvEffectsController.EffectsCategory category,String headline){
  String h=headline==null?"":headline.toUpperCase(java.util.Locale.ROOT);
  switch(category){
   case BRAZIL:return Variant.BRAZIL;
   case REGIONAL:return Variant.REGIONAL;
   case TSUNAMI:return Variant.TSUNAMI;
   case WEATHER:return Variant.WEATHER;
   case RAIN:return Variant.RAIN;
   case MARKET:return Variant.MARKET;
   case SUMMARY:return Variant.SUMMARY;
   case SATELLITE:return Variant.SATELLITE;
   case CIVIL:return h.contains("EXTREMO")?Variant.EXTREME:Variant.SEVERE;
   case VOICE:
    if(h.contains("GRANIZO"))return Variant.HAIL;
    if(h.contains("TEMPESTADE")||h.contains("RAIOS"))return Variant.STORM;
    if(h.contains("POTENCIAL SEVERO"))return Variant.SEVERE_POTENTIAL;
    if(h.contains("BOLETIM"))return Variant.BULLETIN;
    return Variant.VOICE;
   default:return Variant.BREAKING;
  }
 }
 static int accent(Variant v){
  switch(v){
   case REGIONAL:return 0xfff47a89;
   case TSUNAMI:return 0xffffc56b;
   case MARKET:return 0xff3166b4;
   case SUMMARY:return 0xff8fa3b8;
   case HAIL:case STORM:return 0xffa9a6fa;
   case SEVERE_POTENTIAL:return 0xffffaa3c;
   case SEVERE:return 0xffff526b;
   case EXTREME:return 0xffff1e2d;
   case BREAKING:return 0xfffa5260;
   default:return 0xff58dce5; // BRAZIL, WEATHER, RAIN, SATELLITE, VOICE, BULLETIN
  }
 }
 static float intensity(Variant v){
  switch(v){
   case EXTREME:case TSUNAMI:return 1f;
   case SEVERE:case HAIL:case STORM:case SEVERE_POTENTIAL:return .85f;
   case BRAZIL:return .8f;
   case REGIONAL:return .65f;
   case RAIN:return .55f;
   case SUMMARY:return .15f;
   default:return .35f; // WEATHER, MARKET, SATELLITE, VOICE, BULLETIN
  }
 }
 Variant variant(){return variant;}

 static String title(TvEffectsController.EffectsCategory category){
  switch(category){case BRAZIL:return "SISMO NO BRASIL";case REGIONAL:return "SISMO REGIONAL";
   case RAIN:return "CHUVA";case WEATHER:return "TEMPERATURA";case MARKET:return "COTAÇÕES";
   case SATELLITE:return "SATÉLITE";case TSUNAMI:return "TSUNAMI";case SUMMARY:return "RESUMO DIÁRIO";
   case VOICE:return "CONSULTA POR VOZ";case CIVIL:return "DEFESA CIVIL";default:return "BREAKING NEWS";}
 }
 long duration(){return effects.full()?GlobalM6Intro.END_MS:750;}
 /** Atraso do icone do corpo, no relogio DO CORPO: o corpo comeca
  * em transitionStart() (FULL 2600, SOFT 450), entao o settle cai
  * exatamente no fim da abertura na apresentacao (FULL 3350,
  * SOFT 750) -- nunca meio pulso na revelacao, nunca parado
  * depois dela. Sem abertura (OFF/curto/desligada): 0. */
 long bodyIconDelayMs(){
  return visible(0)?Math.max(0,duration()-transitionStart()):0;}
 /** Settle do corpo no relogio da apresentacao inteira. */
 long presentationSettleMs(){return visible(0)?duration():0;}
 /** Opt-in (marketHeadline route): keep this opening scene up for the
  * whole slot -- visible until the host ends the slot, never seaming
  * into the strip body. Only the MARKET variant can hold; every other
  * category keeps the normal opening grammar. */
 void holdUntilSlotEnd(boolean hold){holdUntilSlotEnd=hold&&variant==Variant.MARKET;}
 boolean holding(){return holdUntilSlotEnd&&!stopped&&effects.openingAllowed();}
 long transitionStart(){return holding()?slot:effects.full()?GlobalM6Intro.HOLD_END_MS:duration()-300;}
 boolean visible(long elapsed){
  if(holding())return elapsed>=0;
  return !stopped&&effects.openingAllowed()&&slot>duration()+2000&&elapsed>=0&&elapsed<duration();
 }
 float contentFraction(long elapsed){
  if(holding())return 0f;
  return TvEffectsController.ease(TvEffectsController.phase(elapsed-transitionStart(),duration()-transitionStart()));
 }
 void stop(){stopped=true;chrome=null;}
 private void rect(Canvas c,float l,float t,float r,float b,int color){paint.setShader(null);paint.setStyle(Paint.Style.FILL);paint.setColor(color);c.drawRect(l,t,r,b,paint);}
 boolean standard(){return !effects.full();}
 float arrival(long elapsed){return TvEffectsController.ease(TvEffectsController.phase(elapsed,effects.full()?450:160));}

 void draw(Canvas c,long elapsed,float height){
  if(standard()){drawStandard(c,elapsed,height);return;}
  float footer=height-32,center=(30+footer)/2;
  c.save();c.clipRect(8,0,925,height);
  drawChrome(c,elapsed);
  if(variant==Variant.BREAKING){drawBreaking(c,elapsed,center,footer);c.restore();resetPaint();return;}
  float sweepIn=TvEffectsController.ease(TvEffectsController.phase(elapsed,GlobalM6Intro.TITLE_START_MS));
  float sweepOpacity=1-TvEffectsController.ease(TvEffectsController.phase(elapsed-(GlobalM6Intro.TITLE_START_MS-180),180));
  float textArrival=TvEffectsController.ease(TvEffectsController.phase(elapsed-GlobalM6Intro.TITLE_START_MS,360));
  drawBodyTint(c,textArrival,footer);
  drawMotif(c,elapsed,center,textArrival);
  if(sweepOpacity>0)drawSweep(c,center,sweepIn,sweepOpacity);
  drawTitle(c,center,Math.round(255*textArrival),textArrival,elapsed);
  drawBar(c,center,elapsed,textArrival);
  // Brilho dourado na MESMA geometria do corpo (sem fatiar a barra
  // vermelha nem saltar na costura), so depois que o titulo
  // assenta: um gesto principal por vez. Na abertura segurada de
  // COTAÇÕES segue vivo o tempo todo; extremo mais rapido/forte
  // que severo, tambem no brilho da aba.
  TarjaViva.drawShineLine(c,paint,TarjaViva.ACCENT_LEFT,
   TarjaViva.ACCENT_RIGHT,TarjaViva.ACCENT_Y,elapsed,
   effects.mode(),variant==Variant.EXTREME,
   TarjaViva.OPENING_SHINE_SETTLE_MS);
  if(variant==Variant.EXTREME||variant==Variant.SEVERE)
   drawTabShine(c,elapsed);
  rect(c,8,footer-1,CONTENT_RIGHT,footer,accent);
  c.restore();resetPaint();
 }

 /** Original Breaking News entrance, unchanged. */
 private void drawBreaking(Canvas c,long elapsed,float center,float footer){
  float arrival=TvEffectsController.ease(TvEffectsController.phase(elapsed,GlobalM6Intro.TITLE_START_MS));
  float sweep=CENTER_X-372+744*arrival;
  float sweepOpacity=1-TvEffectsController.ease(TvEffectsController.phase(elapsed-(GlobalM6Intro.TITLE_START_MS-180),180));
  if(sweepOpacity>0)for(int k=5;k>=0;k--){
   paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(2+k*4);paint.setColor(Color.argb(Math.round((160-k*23)*sweepOpacity),255,k<2?82:38,k<2?107:66));
   c.drawLine(Math.max(CENTER_X-372,sweep-65-k*9),center-7,Math.min(CENTER_X+372,sweep+24+k*8),center-7,paint);
  }
  float textArrival=TvEffectsController.ease(TvEffectsController.phase(elapsed-GlobalM6Intro.TITLE_START_MS,360));
  drawTitle(c,center,Math.round(255*textArrival),1f,elapsed);
  rect(c,8,footer-1,925,footer,0xfffa5260);
 }

 private void drawStandard(Canvas c,long elapsed,float height){
  float footer=height-32,center=(30+footer)/2;
  c.save();c.clipRect(8,0,925,height);
  drawChrome(c,elapsed);
  long in=65, fade=120;
  float appear=TvEffectsController.ease(TvEffectsController.phase(elapsed-in,fade));
  float leave=holding()?0f:TvEffectsController.ease(TvEffectsController.phase(elapsed-(transitionStart()-fade),fade));
  int opacity=Math.round(255*appear*(1-leave));
  if(variant!=Variant.BREAKING){
   drawBodyTint(c,appear*(1-leave),footer);
   drawMotif(c,elapsed,center,appear*(1-leave)*.7f);
  }
  drawTitle(c,center+8*(1-appear)-6*leave,opacity,1f,elapsed);
  float half=44*appear;
  int line=variant==Variant.BREAKING?Color.argb(opacity,217,39,77)
   :Color.argb(opacity,Color.red(accent),Color.green(accent),Color.blue(accent));
  rect(c,CENTER_X-half,center+23,CENTER_X+half,center+25,line);
  if(variant==Variant.EXTREME)
   rect(c,CENTER_X-half*.72f,center+27.5f,CENTER_X+half*.72f,
    center+29,line);
  c.restore();
  paint.setTextAlign(Paint.Align.LEFT);paint.setAlpha(255);
 }

 /** Symmetric sweep born at the strip center, in the event accent color. */
 private void drawSweep(Canvas c,float center,float progress,float opacity){
  int lines=variant==Variant.EXTREME?3:intensity>=.8f?2:1;
  float extent=SWEEP_EXTENT*progress;
  for(int k=0;k<lines;k++){
   float y=center-7+(k-(lines-1)/2f)*7f;
   paint.setShader(null);paint.setStyle(Paint.Style.STROKE);
   paint.setStrokeCap(Paint.Cap.ROUND);
   paint.setStrokeWidth((2.5f+5f*intensity)*(k==0?1.4f:1f));
   int alpha=Math.round((120+110*intensity)*opacity*(k==0?1f:.6f));
   paint.setColor(k==lines-1&&lines>1?Color.argb(alpha,255,255,255)
    :Color.argb(alpha,Color.red(accent),Color.green(accent),Color.blue(accent)));
   c.drawLine(CENTER_X-extent,y,CENTER_X+extent,y,paint);
  }
  paint.setStrokeCap(Paint.Cap.BUTT);
 }

 /** Dark-red body for the civil alerts; EXTREME much deeper than SEVERE. */
 private void drawBodyTint(Canvas c,float amount,float footer){
  if(variant!=Variant.EXTREME&&variant!=Variant.SEVERE)return;
  int alpha=Math.round((variant==Variant.EXTREME?150:55)*amount);
  if(alpha<=0)return;
  rect(c,11,30,CONTENT_RIGHT,footer,Color.argb(alpha,90,4,10));
  if(variant==Variant.EXTREME)
   rect(c,11,30,CONTENT_RIGHT,footer,Color.argb(Math.round(70*amount),150,8,18));
 }

 /** Bar growing from the center under the title; SUMMARY keeps three calm dots. */
 private void drawBar(Canvas c,float center,long elapsed,float textArrival){
  float hold=TvEffectsController.ease(TvEffectsController.phase(
   elapsed-GlobalM6Intro.TITLE_START_MS,GlobalM6Intro.HOLD_END_MS-GlobalM6Intro.TITLE_START_MS));
  int alpha=Math.round(255*textArrival);
  if(variant==Variant.SUMMARY){
   paint.setShader(null);paint.setStyle(Paint.Style.FILL);
   for(int i=-1;i<=1;i++){
    float seq=.35f+.65f*(float)Math.sin(Math.PI*
     ((elapsed/900f-(i+1)*.22f)%1f+1f)%1f);
    paint.setColor(Color.argb(Math.round(alpha*seq),
     Color.red(accent),Color.green(accent),Color.blue(accent)));
    c.drawCircle(CENTER_X+i*22,center+26,3.5f,paint);
   }
   return;
  }
  float half=(60+90*intensity)*hold;
  int bar=Color.argb(alpha,Color.red(accent),Color.green(accent),
   Color.blue(accent));
  if(variant==Variant.EXTREME){
   // Barra dupla: principal + secundaria mais curta, ambas acima
   // da linha de acento (y=92,0) -- nada de fatia sobre fatia.
   rect(c,CENTER_X-half,center+21,CENTER_X+half,center+24.5f,bar);
   rect(c,CENTER_X-half*.72f,center+27,CENTER_X+half*.72f,center+28.5f,bar);
   return;
  }
  if(variant==Variant.SEVERE){
   rect(c,CENTER_X-half,center+22,CENTER_X+half,center+25,bar);
   return;
  }
  float thick=2+5*intensity;
  rect(c,CENTER_X-half,center+24,CENTER_X+half,center+24+thick,bar);
 }

 /** Continuous shine across the left tab, inside the strip:
  *  EXTREME fast/strong, SEVERE slow/contained. */
 private void drawTabShine(Canvas c,long elapsed){
  boolean extreme=variant==Variant.EXTREME;
  // Segura ate o titulo assentar e entra/sai com envelope
  // senoidal: nada de paralelogramo de borda dura cortando o
  // texto da aba a cada ciclo. Extremo mais rapido/forte.
  long t=elapsed-TarjaViva.OPENING_SHINE_SETTLE_MS;
  if(t<0)return;
  long period=extreme?1100L:2600L;
  float cycle=(t%period)/(float)period;
  float envelope=(float)Math.sin(Math.PI*cycle)
   *TvEffectsController.ease(TvEffectsController.phase(t,440));
  if(envelope<=0.01f)return;
  float x=8+246*cycle;
  c.save();c.clipRect(8,0,254,30);
  paint.setShader(null);paint.setStyle(Paint.Style.FILL);
  paint.setColor(Color.argb(Math.round((extreme?70:34)*envelope),
   255,255,255));
  path.reset();path.moveTo(x-28,30);path.lineTo(x,0);path.lineTo(x+22,0);path.lineTo(x-6,30);path.close();
  c.drawPath(path,paint);
  c.restore();
 }

 /** Centered motif behind the title, clipped to the strip body. */
 private void drawMotif(Canvas c,long elapsed,float center,float amount){
  if(amount<=0||variant==Variant.SUMMARY)return;
  int base=Math.round((35+55*intensity)*amount);
  c.save();c.clipRect(11,30,CONTENT_RIGHT,94);
  paint.setShader(null);paint.setStyle(Paint.Style.STROKE);
  paint.setStrokeCap(Paint.Cap.ROUND);
  switch(variant){
   case BRAZIL:case REGIONAL:{
    for(int i=0;i<3;i++){
     float phase=((elapsed+i*460)%1380)/1380f;
     float r=18+95*phase;
     paint.setStrokeWidth(2.5f);
     paint.setColor(Color.argb(Math.round(base*(1-phase)),Color.red(accent),Color.green(accent),Color.blue(accent)));
     c.drawOval(CENTER_X-r*1.9f,center-r*.42f,CENTER_X+r*1.9f,center+r*.42f,paint);
    }break;}
   case TSUNAMI:{
    paint.setStrokeWidth(3f);
    for(int row=-1;row<=1;row++){
     path.reset();
     for(float x=-260;x<=260;x+=13){
      float y=center+row*15+(float)Math.sin((x+elapsed*.25f)/38f)*6f;
      if(x==-260)path.moveTo(CENTER_X+x,y);else path.lineTo(CENTER_X+x,y);
     }
     paint.setColor(Color.argb(base,Color.red(accent),Color.green(accent),Color.blue(accent)));
     c.drawPath(path,paint);
    }break;}
   case WEATHER:{
    paint.setStrokeWidth(3f);
    paint.setColor(Color.argb(base,Color.red(accent),Color.green(accent),Color.blue(accent)));
    c.drawCircle(CENTER_X,center,17,paint);
    double rot=elapsed*.00035;
    for(int i=0;i<8;i++){
     double a=rot+i*Math.PI/4;
     c.drawLine(CENTER_X+(float)Math.cos(a)*24,center+(float)Math.sin(a)*11,
      CENTER_X+(float)Math.cos(a)*34,center+(float)Math.sin(a)*16,paint);
    }break;}
   case RAIN:case HAIL:{
    paint.setStyle(Paint.Style.FILL);
    for(int i=-6;i<=6;i++){
     if(i==0)continue;
     float fall=((elapsed*.09f)+Math.abs(i)*17)%58;
     float x=CENTER_X+i*34,y=center-28+fall;
     paint.setColor(Color.argb(base,Color.red(accent),Color.green(accent),Color.blue(accent)));
     if(variant==Variant.HAIL)c.drawCircle(x,y,3.6f,paint);
    }
    if(variant==Variant.RAIN){paint.setStrokeWidth(2.6f);
     for(int i=-6;i<=6;i++){if(i==0)continue;
      float fall=((elapsed*.09f)+Math.abs(i)*17)%58;
      c.drawLine(CENTER_X+i*34,center-28+fall,CENTER_X+i*34-3,center-17+fall,paint);}}
    break;}
   case MARKET:{
    // Serie real entregue pelo host: grafico de area vivo atras do
    // titulo, ponta pulsando. Sem serie: baseline + seta, nenhum
    // dado inventado; a seta do corpo segue o sinal real do Brent.
    if(marketSeries.length>=2){
     TarjaViva.drawAreaChart(c,paint,marketSeries,CENTER_X-300,
      center-26,CENTER_X+300,center+26,0xff6aa7f4,elapsed,700,
      effects.mode());
     break;
    }
    paint.setStrokeWidth(3f);
    paint.setColor(Color.argb(base,Color.red(accent),Color.green(accent),Color.blue(accent)));
    c.drawLine(CENTER_X-170,center+20,CENTER_X+170,center+20,paint);
    paint.setStyle(Paint.Style.FILL);
    path.reset();
    path.moveTo(CENTER_X-60,center-8);path.lineTo(CENTER_X+30,center-8);
    path.lineTo(CENTER_X+30,center-20);path.lineTo(CENTER_X+70,center);
    path.lineTo(CENTER_X+30,center+20);path.lineTo(CENTER_X+30,center+8);
    path.lineTo(CENTER_X-60,center+8);path.close();
    c.drawPath(path,paint);
    break;}
   case SATELLITE:{
    paint.setStrokeWidth(2.4f);
    paint.setColor(Color.argb(base,Color.red(accent),Color.green(accent),Color.blue(accent)));
    c.drawOval(CENTER_X-170,center-24,CENTER_X+170,center+24,paint);
    double a=elapsed*.0011;
    float x=CENTER_X+(float)Math.cos(a)*170,y=center+(float)Math.sin(a)*24;
    paint.setStyle(Paint.Style.FILL);c.drawCircle(x,y,5,paint);
    c.drawCircle(CENTER_X,center,4,paint);
    break;}
   case VOICE:{
    // Bars rest in the opening: they move only while narration really
    // plays, in the strip body icon.
    paint.setStyle(Paint.Style.FILL);
    for(int i=-4;i<=4;i++){
     float h=10+12*(1-Math.abs(i)*.16f);
     paint.setColor(Color.argb(base,Color.red(accent),Color.green(accent),Color.blue(accent)));
     c.drawRoundRect(CENTER_X+i*22-4,center-h/2,CENTER_X+i*22+4,center+h/2,4,4,paint);
    }break;}
   case SEVERE:case EXTREME:{
    // Aneis emoldurando o titulo, nunca triangulo/exclamacao
    // atras das letras: extremo triplo e muito mais forte,
    // severo simples. Respiracao lenta no mesmo pulso do corpo,
    // sem strobe; SOFT (amount 70%) idem, so mais contido.
    boolean extreme=variant==Variant.EXTREME;
    float pulse=BroadcastIcons.alertPulse(extreme,elapsed,
     effects.full()?GlobalM6Intro.TITLE_START_MS:0,effects.mode());
    int rings=civilRingCount(variant);
    paint.setStyle(Paint.Style.STROKE);
    for(int i=0;i<rings;i++){
     float rx=(extreme?235f+47f*i:282f)*(1f+(extreme?.012f:.006f)*pulse);
     float ry=(extreme?23f+4f*i:27f)*(1f+(extreme?.02f:.01f)*pulse);
     paint.setStrokeWidth(extreme?2.6f-.55f*i:2f);
     float strength=extreme?1f-.22f*i:.8f;
     paint.setColor(Color.argb(Math.round(base*strength
      *(.85f+.15f*pulse)),Color.red(accent),Color.green(accent),
      Color.blue(accent)));
     c.drawOval(CENTER_X-rx,center-ry,CENTER_X+rx,center+ry,paint);
    }
    break;}
   case STORM:{
    // Cloud + bolt: thunderstorm is not rain (semantic fix).
    paint.setStyle(Paint.Style.FILL);
    paint.setColor(Color.argb(base,247,243,234));
    c.drawOval(CENTER_X-70,center-24,CENTER_X+10,center+6,paint);
    c.drawOval(CENTER_X-40,center-34,CENTER_X+50,center+4,paint);
    c.drawOval(CENTER_X+10,center-20,CENTER_X+74,center+6,paint);
    float glow=.45f+.55f*(float)Math.sin(Math.PI*
     Math.min(1f,(elapsed%2400)/1400f));
    paint.setColor(Color.argb(Math.round((120+135*glow)*amount),
     245,206,107));
    path.reset();
    path.moveTo(CENTER_X+12,center-2);path.lineTo(CENTER_X-20,center+22);
    path.lineTo(CENTER_X-2,center+22);path.lineTo(CENTER_X-12,center+34);
    path.lineTo(CENTER_X+24,center+8);path.lineTo(CENTER_X+4,center+8);
    path.close();c.drawPath(path,paint);
    break;}
   case SEVERE_POTENTIAL:{
    paint.setStyle(Paint.Style.FILL);
    paint.setColor(Color.argb(base+25,Color.red(accent),Color.green(accent),Color.blue(accent)));
    path.reset();path.moveTo(CENTER_X+8,center-29);path.lineTo(CENTER_X-14,center+3);
    path.lineTo(CENTER_X-1,center+3);path.lineTo(CENTER_X-9,center+29);
    path.lineTo(CENTER_X+15,center-4);path.lineTo(CENTER_X+2,center-4);path.close();
    c.drawPath(path,paint);
    break;}
   case BULLETIN:{
    paint.setStrokeWidth(2.6f);
    paint.setColor(Color.argb(base,Color.red(accent),Color.green(accent),Color.blue(accent)));
    c.drawLine(CENTER_X-190,center+18,CENTER_X+190,center+18,paint);
    c.drawArc(CENTER_X-26,center-8,CENTER_X+26,center+44,180,180,false,paint);
    break;}
   default:break;
  }
  c.restore();
  paint.setStrokeCap(Paint.Cap.BUTT);
 }

 private void drawTitle(Canvas c,float centerY,int opacity,float arrival,
                        long elapsed){
  paint.setTypeface(BOLD);paint.setTextAlign(Paint.Align.LEFT);paint.setTextScaleX(1);
  // EXTREME lands with a slight impact scale, settling at the center.
  float scale=variant==Variant.EXTREME?1f+.14f*(1-arrival):1f;
  paint.setTextSize(titleSize*scale);paint.setShader(null);paint.setStyle(Paint.Style.FILL);
  float baseline=centerY+titleBaselineOffset*scale;
  // Stagger de letras na entrada, exceto critico (severo/extremo/
  // tsunami nascem legiveis) e Breaking News intocado.
  boolean critical=variant==Variant.BREAKING||variant==Variant.SEVERE
   ||variant==Variant.EXTREME||variant==Variant.TSUNAMI;
  int split=title.lastIndexOf(' ');
  String head=variant==Variant.BREAKING||variant==Variant.SUMMARY||split<0
   ?"":title.substring(0,split+1);
  String keyword=head.isEmpty()?title:title.substring(split+1);
  float headWidth=paint.measureText(head);
  float totalWidth=headWidth+paint.measureText(keyword);
  float x=CENTER_X-totalWidth/2f;
  // Critico/Breaking: string inteira, kerning preservado, nasce
  // legivel. EXTREMO: palavra-chave em dourado oficial sobre o
  // vermelho profundo (contraste), severo segue no acento.
  if(critical){
   if(opacity>0){
    paint.setColor(Color.argb(opacity,245,250,255));
    if(!head.isEmpty())c.drawText(head,x,baseline,paint);
    int rgb=variant==Variant.EXTREME?TarjaViva.GOLD_BRIGHT
     :variant==Variant.BREAKING||variant==Variant.SUMMARY
     ?0xf5faff:accent;
    paint.setColor(Color.argb(opacity,Color.red(rgb),
     Color.green(rgb),Color.blue(rgb)));
    c.drawText(keyword,x+headWidth,baseline,paint);
   }
   paint.setTextAlign(Paint.Align.LEFT);
   return;
  }
  int index=0;
  for(int part=0;part<2;part++){
   String text=part==0?head:keyword;
   int rgb=part==0||variant==Variant.SUMMARY||variant==Variant.BREAKING
    ?0xf5faff:accent;
   for(int i=0;i<text.length();){
    int next=text.offsetByCodePoints(i,1);
    String glyph=text.substring(i,next);
    // Stagger comeca quando o titulo chega (FULL 700ms, SOFT 65ms).
    float progress=TarjaViva.letterProgress(index,
     elapsed-(effects.full()?GlobalM6Intro.TITLE_START_MS:65),
     effects.mode(),critical);
    if(progress>0&&opacity>0){
     paint.setColor(Color.argb(Math.round(opacity*progress),
      Color.red(rgb),Color.green(rgb),Color.blue(rgb)));
     c.drawText(glyph,x,baseline+(1f-progress)*5f,paint);
    }
    x+=paint.measureText(glyph);
    i=next;index++;
   }
  }
  paint.setTextAlign(Paint.Align.LEFT);
 }
 private void resetPaint(){paint.setShader(null);paint.setStyle(Paint.Style.FILL);paint.setAlpha(255);}
 void prepare(){
  if(chrome!=null)return;
  chrome=Bitmap.createBitmap(925,126,Bitmap.Config.ARGB_8888);
  Canvas canvas=new Canvas(chrome);
  OledNewsChrome.base(canvas,paint);
  OledNewsChrome.tab(canvas,paint,title,true);
  OledNewsChrome.tab(canvas,paint,status,false);
 }
 private void drawChrome(Canvas c,long elapsed){
  prepare();
  c.drawBitmap(chrome,0f,0f,null);
  long now=System.currentTimeMillis(),minute=now/60000;
  if(minute!=clockMinute){clockMinute=minute;clock=NewsBannerView.formatClock(now);}
  OledNewsChrome.clockPlate(c,paint,clock,elapsed,effects.mode());
  if(variant!=Variant.BREAKING)
   TarjaViva.drawLiveDot(c,paint,status,elapsed,effects.mode());
  OledNewsChrome.brandFooter(c,paint,elapsed,true);
  BroadcastVisuals.radar(c,paint,android.os.SystemClock.uptimeMillis(),true);
 }
}
