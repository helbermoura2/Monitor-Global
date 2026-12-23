package top.monitorglobal.tv;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Typeface;

/** One introductory scene, followed by the existing data scene in the SAME window.
 * The host partitions the canvas during the wipe; it never crossfades two banners.
 *
 * Fundo limpo, movimento nas letras (Helber, 2026-12-18, demo v3
 * aprovada): nenhum efeito, grafico, tint, anel, sweep ou motivo
 * atras das letras em nenhuma categoria -- a area atras da chamada
 * fica limpa pra enxergar legal, inclusive sem o grafico azul atras
 * do COTACOES. O movimento e das letras: a chamada entra de um
 * lado, do outro ou de baixo pra cima, sob mascara, letra a letra
 * com o espacamento natural da palavra (avanco medido na string
 * inteira, kerning preservado: ALERTA SEVERO nunca um longe do
 * outro). EXTREMO entra com impacto e pisca duas vezes ao assentar;
 * SEVERO entra macio, sem piscar -- extremo bem mais forte que
 * severo. Chamada primeiro, informacoes depois atras dela na
 * costura; tarja oficial inteira intocada, efeito so dentro da
 * tarja, Breaking News (GLOBAL_M6) intocado. Tempos da gramatica
 * existentes (FULL hold ate 2600ms, costura 2600-3350ms; SOFT
 * 750ms; OFF nenhuma), so as letras comecam cedo (FULL 120ms) em
 * vez de esperar o sweep que saiu.
 */
final class BannerOpening {
 private static final float CENTER_X=480f, TITLE_WIDTH=750f;
 // Limite do conteudo: tint/motivo/sweep nunca passam daqui; a
 // direita mora o logo oficial intocado.
 static final float CONTENT_RIGHT=812f;
 static final float SWEEP_EXTENT=CONTENT_RIGHT-CENTER_X; // 332
 private static Typeface boldTypeface;private static Typeface bold(){if(boldTypeface==null)boldTypeface=Typeface.create("sans-serif",Typeface.BOLD);return boldTypeface;}

 enum Variant { BREAKING, BRAZIL, REGIONAL, TSUNAMI, WEATHER, RAIN, MARKET,
  SUMMARY, SATELLITE, VOICE, HAIL, STORM, SEVERE_POTENTIAL, BULLETIN, SEVERE, EXTREME, CGE }

 private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
 private final TvEffectsController effects;
 private final StripGeometry geo;
 private float contentRight(){return CONTENT_RIGHT+geo.dx;}
 private final long slot;
 private final String title,status;
 private final Variant variant;
 private final int accent;
 private final float intensity; // 0 calm .. 1 maximum urgency
 private boolean stopped;
 private boolean holdUntilSlotEnd;
 // Fundo limpo: a serie real NAO desenha grafico atras do titulo
 // COTACOES (Helber, 2026-12-18). O grafico vive no painel proprio
 // do overlay e nos cards da lateral do L; aqui a chamada entra
 // sobre fundo preto limpo. Metodo mantido p/ o host nao mudar.
 void marketSeries(double[] series){}
 private Bitmap chrome;
 private long clockMinute=Long.MIN_VALUE;
 private String clock;
 private final float titleSize,titleBaselineOffset;

 BannerOpening(TvEffectsController policy,long duration){
  this(policy,duration,title(policy.category),policy.demonstration?"TESTE FICTÍCIO":policy.replay?"REPLAY":"AO VIVO");
 }
 BannerOpening(TvEffectsController policy,long duration,String headline,String status){
  effects=policy;geo=policy.geometry;slot=duration;title=headline;this.status=status;
  variant=variant(policy.category,headline);
  accent=accent(variant);
  intensity=intensity(variant);
  paint.setTypeface(bold());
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
   // CGE: chamada pelo estado; alerta maximo com a forca do
   // extremo, alerta com a do severo, atencao/observacao proprios.
   case CGE:return h.contains("MÁXIMO")?Variant.EXTREME
    :h.contains("ALERTA")?Variant.SEVERE:Variant.CGE;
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
   case SEVERE_POTENTIAL:case CGE:return 0xffffaa3c;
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
   case CGE:return .65f;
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
   case VOICE:return "CONSULTA POR VOZ";case CIVIL:return "DEFESA CIVIL";case CGE:return "CGE · SÃO PAULO";default:return "BREAKING NEWS";}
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
  c.save();c.clipRect(8,0,geo.right,height);
  drawChrome(c,elapsed);
  if(variant==Variant.BREAKING){drawBreaking(c,elapsed,center,footer);c.restore();resetPaint();return;}
  float textArrival=TvEffectsController.ease(TvEffectsController.phase(elapsed-120,360));
  drawTitle(c,center,255,textArrival,elapsed);
  // Brilho dourado na MESMA geometria do corpo (sem fatiar a barra
  // vermelha nem saltar na costura), so depois que o titulo
  // assenta: um gesto principal por vez. Na abertura segurada de
  // COTAÇÕES segue vivo o tempo todo; extremo mais rapido/forte
  // que severo, tambem no brilho da aba.
  TarjaViva.drawShineLine(c,paint,TarjaViva.ACCENT_LEFT,
   geo.accentRight,TarjaViva.ACCENT_Y,elapsed,
   effects.mode(),variant==Variant.EXTREME,
   TarjaViva.OPENING_SHINE_SETTLE_MS);
  rect(c,8,footer-1,contentRight(),footer,accent);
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
  rect(c,8,footer-1,geo.right,footer,0xfffa5260);
 }

 private void drawStandard(Canvas c,long elapsed,float height){
  float footer=height-32,center=(30+footer)/2;
  c.save();c.clipRect(8,0,geo.right,height);
  drawChrome(c,elapsed);
  long in=65, fade=120;
  float appear=TvEffectsController.ease(TvEffectsController.phase(elapsed-in,fade));
  float leave=holding()?0f:TvEffectsController.ease(TvEffectsController.phase(elapsed-(transitionStart()-fade),fade));
  int opacity=Math.round(255*appear*(1-leave));
  drawTitle(c,center-6*leave,opacity,appear,elapsed);
  c.restore();
  paint.setTextAlign(Paint.Align.LEFT);paint.setAlpha(255);
 }

 /** Direcao de entrada das letras por variante: -1 da esquerda,
  *  +1 da direita, 0 de baixo pra cima. */
 static int letterDirection(Variant v){
  switch(v){
   case EXTREME:case SUMMARY:case VOICE:case BULLETIN:return -1;
   case BRAZIL:case REGIONAL:case TSUNAMI:case SATELLITE:return 1;
   default:return 0; // SEVERE, MARKET, WEATHER, RAIN, HAIL, STORM, SEVERE_POTENTIAL
  }
 }
 /** EXTREMO pisca duas vezes ao assentar (palavra-chave); severo
  *  e os demais nunca piscam. Fator de alpha 0..1 no relogio da
  *  abertura; fora da janela, 1. */
 static float extremeBlinkAlpha(Variant v,long elapsed,boolean full){
  if(v!=Variant.EXTREME)return 1f;
  long start=full?620L:420L;
  long t=elapsed-start;
  if(t<0||t>=560)return 1f;
  // Dois mergulhos curtos e legiveis, sem strobe: 140ms cada.
  long cycle=t%280;
  if(cycle>=140)return 1f;
  float dip=(float)Math.sin(Math.PI*cycle/140f);
  return 1f-.72f*dip;
 }
 private void drawTitle(Canvas c,float centerY,int opacity,float arrival,
                        long elapsed){
  paint.setTypeface(bold());paint.setTextAlign(Paint.Align.LEFT);paint.setTextScaleX(1);
  float scale=variant==Variant.EXTREME?1f+.08f*(1-arrival):1f;
  paint.setTextSize(titleSize*scale);paint.setShader(null);paint.setStyle(Paint.Style.FILL);
  float baseline=centerY+titleBaselineOffset*scale;
  int split=title.lastIndexOf(' ');
  // BREAKING NEWS intocado: "BREAKING " branco + "NEWS" vermelho,
  // como sempre foi -- head vazio pintava a chamada inteira de
  // vermelho e o branco sumia.
  String head=variant==Variant.SUMMARY||split<0
   ?"":title.substring(0,split+1);
  String keyword=head.isEmpty()?title:title.substring(split+1);
  float headWidth=paint.measureText(head);
  float totalWidth=headWidth+paint.measureText(keyword);
  float startX=CENTER_X-totalWidth/2f;
  if(variant==Variant.BREAKING){
   // Breaking News intocado: string inteira, kerning preservado.
   if(opacity>0){
    paint.setColor(Color.argb(opacity,245,250,255));
    if(!head.isEmpty())c.drawText(head,startX,baseline,paint);
    paint.setColor(Color.argb(opacity,250,82,96));
    c.drawText(keyword,startX+headWidth,baseline,paint);
   }
   paint.setTextAlign(Paint.Align.LEFT);
   return;
  }
  // Letras entrando sob mascara, fundo limpo atras. O avanco de
  // cada letra e medido na string inteira (measureText do prefixo),
  // entao o espaco entre palavras e o natural da fonte -- nada de
  // ALERTA longe do SEVERO. EXTREMO: ALERTA da esquerda, EXTREMO
  // de baixo pra cima em dourado e piscando ao assentar; SEVERO:
  // tudo de baixo pra cima, macio, sem piscar.
  boolean full=effects.full();
  long startMs=full?120L:65L;
  long stagger=variant==Variant.EXTREME?26L:variant==Variant.SEVERE?38L:32L;
  long letterMs=variant==Variant.EXTREME?240L:300L;
  int direction=letterDirection(variant);
  int length=title.length();
  c.save();c.clipRect(8,30,contentRight(),94);
  for(int i=0;i<length;){
   int next=title.offsetByCodePoints(i,1);
   String glyph=title.substring(i,next);
   boolean inKeyword=i>=head.length();
   int order=direction>0?length-1-i:i;
   float progress=TvEffectsController.ease(TvEffectsController.phase(
    elapsed-startMs-order*stagger,letterMs));
   if(progress>0&&opacity>0&&!glyph.equals(" ")){
    int rgb=!inKeyword||variant==Variant.SUMMARY?0xf5faff
     :variant==Variant.EXTREME?TarjaViva.GOLD_BRIGHT:accent;
    float alpha=opacity*progress;
    if(inKeyword)alpha*=extremeBlinkAlpha(variant,elapsed,full);
    paint.setColor(Color.argb(Math.round(alpha),
     Color.red(rgb),Color.green(rgb),Color.blue(rgb)));
    float x=startX+paint.measureText(title.substring(0,i));
    float dx=0f,dy=0f;
    int dir=variant==Variant.EXTREME&&inKeyword?0:direction;
    if(dir<0)dx=-46f*(1-progress);
    else if(dir>0)dx=46f*(1-progress);
    else dy=34f*(1-progress);
    c.drawText(glyph,x+dx,baseline+dy,paint);
   }
   i=next;
  }
  c.restore();
  paint.setTextAlign(Paint.Align.LEFT);
 }
 private void resetPaint(){paint.setShader(null);paint.setStyle(Paint.Style.FILL);paint.setAlpha(255);}
 void prepare(){
  if(chrome!=null)return;
  chrome=Bitmap.createBitmap((int)Math.ceil(geo.right),126,Bitmap.Config.ARGB_8888);
  Canvas canvas=new Canvas(chrome);
  OledNewsChrome.base(canvas,paint,geo);
  OledNewsChrome.tab(canvas,paint,title,true,geo);
  OledNewsChrome.tab(canvas,paint,status,false,geo);
 }
 private void drawChrome(Canvas c,long elapsed){
  prepare();
  c.drawBitmap(chrome,0f,0f,null);
  long now=System.currentTimeMillis(),minute=now/60000;
  if(minute!=clockMinute){clockMinute=minute;clock=NewsBannerView.formatClock(now);}
  OledNewsChrome.clockPlate(c,paint,clock,elapsed,effects.mode());
  if(variant!=Variant.BREAKING)
   TarjaViva.drawLiveDot(c,paint,status,elapsed,effects.mode(),geo);
  OledNewsChrome.brandFooter(c,paint,elapsed,true,geo);
  BroadcastVisuals.radar(c,paint,android.os.SystemClock.uptimeMillis(),true,geo);
 }
}
