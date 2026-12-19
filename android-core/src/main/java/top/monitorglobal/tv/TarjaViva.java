package top.monitorglobal.tv;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Shader;
import android.graphics.Typeface;
import java.util.Locale;

/**
 * Tarjas vivas (demo aprovada pelo Helber, 2026-12-17): a tarja pronta
 * inteira, com TODOS os campos reais vivos enquanto esta na tela.
 * FULL = gesto continuo em loop sem emenda; SOFT = um gesto e para no
 * estado final; OFF = parado no estado final (nunca meio-gesto
 * congelado). Critico nasce legivel: sem stagger, sem contagem que
 * esconda o dado. Movimento nunca inventa dado: numero conta ate o
 * valor real e para nele, seta/pilula seguem o sinal real, grafico so
 * desenha serie real (sem serie = vazio honesto, nenhum ponto
 * sintetizado), voz so com narracao de verdade (BroadcastIcons).
 * Sem strobe: todo ciclo >= 1,2 s e toda mudanca de alpha e rampa
 * lenta. Easing ease-out cubico (regua Emil Kowalski), nada linear.
 * Desenho e funcao pura do elapsed do relogio que ja redesenha a
 * tarja; nenhum animator, thread ou alocacao por frame alem de
 * gradientes cacheados por caixa/cor.
 */
final class TarjaViva {
 private TarjaViva(){}
 static final int GOLD=0xffe9b949, GOLD_BRIGHT=0xfff5ce6b;
 static final long SHINE_CYCLE_MS=4800L, SHINE_EXTREME_CYCLE_MS=3000L;
 // Geometria unica da linha de acento: abertura e corpo desenham na
 // MESMA linha, sem salto nem fatia na costura abertura->corpo.
 static final float ACCENT_LEFT=11f, ACCENT_RIGHT=812f, ACCENT_Y=92.0f;
 // Espessura unica do acento: 92,0+1,8=93,8, nunca invade o
 // rodape (y=94); a validade da Defesa Civil usa a mesma caixa.
 static float accentThickness(boolean extreme){return extreme?1.8f:1.2f;}
 // Brilhos da abertura so entram depois que o titulo assenta
 // (700+360ms): um gesto principal por vez, critico nasce legivel.
 static final long OPENING_SHINE_SETTLE_MS=1060L;
 static final long COUNT_MS=900L, CHART_DRAW_MS=1100L;
 static final long STAGGER_START_MS=80L, STAGGER_STEP_MS=18L,
  STAGGER_LETTER_MS=240L;

 static float easeOutCubic(float t){
  t=Math.max(0f,Math.min(1f,t));
  float u=1f-t;return 1f-u*u*u;
 }
 /** Fase 0..1 dentro do gesto repetido, ou -1 no repouso final:
  *  OFF sempre repousa, SOFT repousa depois do primeiro gesto e
  *  nada se move antes de settleMs (critico nasce legivel). */
 static float loopPhase(long elapsedMs,long settleMs,long cycleMs,
                        TvEffectsController.EffectsMode mode){
  if(mode==null||mode==TvEffectsController.EffectsMode.OFF)return -1f;
  long t=elapsedMs-settleMs;
  if(t<0||cycleMs<=0)return -1f;
  if(mode==TvEffectsController.EffectsMode.SOFT&&t>=cycleMs)return -1f;
  return (t%cycleMs)/(float)cycleMs;
 }
 static boolean full(TvEffectsController.EffectsMode mode){
  return mode==TvEffectsController.EffectsMode.FULL;
 }

 // ---- Brilho dourado viajando na linha de acento ----
 /** Centro do brilho em [left,right], ou NaN em repouso. Extremo
  *  viaja mais rapido e mais forte que severo/normal. */
 static float shineCenter(long elapsedMs,float left,float right,
                          TvEffectsController.EffectsMode mode,
                          boolean extreme){
  long cycle=extreme?SHINE_EXTREME_CYCLE_MS:SHINE_CYCLE_MS;
  float phase=loopPhase(elapsedMs,0,cycle,mode);
  if(phase<0)return Float.NaN;
  // SOFT: uma passagem so, mais curta que o ciclo FULL, e repousa.
  if(!full(mode)&&elapsedMs>cycle/3)return Float.NaN;
  float travel=full(mode)?phase
   :Math.min(1f,elapsedMs/(float)(cycle/3));
  // Smoothstep: nasce fora da faixa visivel e pousa fora dela; o
  // envelope senoidal (shineAlpha) apaga as pontas do ciclo, sem
  // pop de nascimento nem sumico no fim. Extremo segue mais
  // rapido/forte pelo ciclo menor e pico maior.
  float smooth=travel*travel*(3f-2f*travel);
  return left-90f+(right-left+180f)*smooth;
 }
 /** Envelope 0..1 do brilho: zero nas pontas do ciclo, pico no
  *  meio; com settleMs, fade-in suave depois do titulo assentar
  *  (fase continua a do corpo, sem salto na costura). */
 static float shineAlpha(long elapsedMs,
                         TvEffectsController.EffectsMode mode,
                         boolean extreme,long settleMs){
  long cycle=extreme?SHINE_EXTREME_CYCLE_MS:SHINE_CYCLE_MS;
  float phase=loopPhase(elapsedMs,0,cycle,mode);
  if(phase<0)return 0f;
  float travel=full(mode)?phase
   :Math.min(1f,elapsedMs/(float)(cycle/3));
  if(!full(mode)&&elapsedMs>cycle/3)return 0f;
  float envelope=(float)Math.sin(Math.PI*travel);
  float fade=settleMs<=0?1f
   :easeOutCubic((elapsedMs-settleMs)/440f);
  return envelope*fade;
 }
 static void drawShineLine(Canvas c,Paint p,float left,float right,
                           float y,long elapsedMs,
                           TvEffectsController.EffectsMode mode,
                           boolean extreme){
  drawShineLine(c,p,left,right,y,elapsedMs,mode,extreme,0L);
 }
 static void drawShineLine(Canvas c,Paint p,float left,float right,
                           float y,long elapsedMs,
                           TvEffectsController.EffectsMode mode,
                           boolean extreme,long settleMs){
  p.setShader(null);p.setStyle(Paint.Style.FILL);
  // Linha de acento permanente, discreta: existe tambem em OFF.
  p.setColor(Color.argb(extreme?90:52,233,185,73));
  c.drawRect(left,y,right,y+accentThickness(extreme),p);
  float center=shineCenter(elapsedMs,left,right,mode,extreme);
  if(Float.isNaN(center))return;
  float half=extreme?130f:95f;
  int peak=Math.round((extreme?235:170)
   *shineAlpha(elapsedMs,mode,extreme,settleMs));
  if(peak<=0)return;
  int segments=28;
  for(int i=0;i<segments;i++){
   float x0=center-half+2*half*i/segments;
   float x1=center-half+2*half*(i+1)/segments;
   if(x1<left||x0>right)continue;
   float d=Math.abs((x0+x1)/2f-center)/half;
   float bell=Math.max(0f,1f-d*d);
   p.setColor(Color.argb(Math.round(peak*bell),245,206,107));
   c.drawRect(Math.max(left,x0),y,Math.min(right,x1),
    y+accentThickness(extreme),p);
  }
 }

 // ---- AO VIVO pulsando ----
 static boolean liveLabel(String label){return "AO VIVO".equals(label);}
 /** Pulso 0..1 do ponto AO VIVO; repouso = 0 (ponto aceso firme). */
 static float livePulse(long elapsedMs,
                        TvEffectsController.EffectsMode mode){
  float phase=loopPhase(elapsedMs,0,2000L,mode);
  if(phase<0)return 0f;
  return (float)Math.sin(phase*Math.PI);
 }
 static void drawLiveDot(Canvas c,Paint p,String label,long elapsedMs,
                         TvEffectsController.EffectsMode mode){
  drawLiveDot(c,p,label,elapsedMs,mode,StripGeometry.DEFAULT);
 }
 static void drawLiveDot(Canvas c,Paint p,String label,long elapsedMs,
                         TvEffectsController.EffectsMode mode,StripGeometry g){
  if(!liveLabel(label))return;
  // Aba direita x=804..925, rotulo centrado: o ponto mora a esquerda
  // do texto medido, sem mover nem cobrir o rotulo.
  p.setShader(null);p.setStyle(Paint.Style.FILL);
  p.setTypeface(OledNewsChrome.titleFont(null));p.setTextScaleX(1f);
  p.setTextSize(20f);
  float textLeft=(g.rightTabLeft+g.right
   -p.measureText(label))/2f;
  float cx=Math.max(814f+g.dx,textLeft-13f),cy=15f;
  float pulse=livePulse(elapsedMs,mode);
  if(pulse>0){
   p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(1.4f);
   p.setColor(Color.argb(Math.round(150*(1f-pulse)),245,206,107));
   c.drawCircle(cx,cy,4.5f+4.5f*pulse,p);
   p.setStyle(Paint.Style.FILL);
  }
  p.setColor(Color.argb(215+Math.round(40*pulse),255,255,255));
  c.drawCircle(cx,cy,3.6f+.7f*pulse,p);
  p.setColor(GOLD);
  c.drawCircle(cx,cy,1.6f,p);
 }

 // ---- Relogio vivo: dois-pontos respirando + barra de segundos ----
 static float colonAlpha(long elapsedMs,
                         TvEffectsController.EffectsMode mode){
  float phase=loopPhase(elapsedMs,0,2000L,mode);
  if(phase<0)return 1f;
  return .35f+.65f*(float)Math.sin(phase*Math.PI);
 }
 static float secondsFraction(long nowMs){
  return Math.floorMod(nowMs,60000L)/60000f;
 }
 static void drawSecondsBar(Canvas c,Paint p,long nowMs,
                            TvEffectsController.EffectsMode mode){
  // Trilha sempre; preenchimento dourado so com movimento ligado
  // (OFF parado: relogio continua certo, sem barra andando).
  p.setShader(null);p.setStyle(Paint.Style.FILL);
  p.setColor(Color.argb(70,255,255,255));
  c.drawRect(OledNewsChrome.LEFT,124.4f,106f,126f,p);
  if(mode==null||mode==TvEffectsController.EffectsMode.OFF)return;
  float width=(106f-OledNewsChrome.LEFT)*secondsFraction(nowMs);
  p.setColor(GOLD);
  c.drawRect(OledNewsChrome.LEFT,124.4f,
   OledNewsChrome.LEFT+width,126f,p);
 }

 // ---- Stagger de letras na entrada (critico sem stagger) ----
 static float letterProgress(int index,long elapsedMs,
                             TvEffectsController.EffectsMode mode,
                             boolean critical){
  if(critical||mode==null
   ||mode==TvEffectsController.EffectsMode.OFF)return 1f;
  long t=elapsedMs-STAGGER_START_MS-index*STAGGER_STEP_MS;
  return easeOutCubic(t/(float)STAGGER_LETTER_MS);
 }
 static long staggerDoneMs(int letters){
  return STAGGER_START_MS+letters*STAGGER_STEP_MS+STAGGER_LETTER_MS;
 }
 /** Mesmo encaixe do fitted() da tarja (encolhe, depois reticencias),
  *  desenhando letra a letra com alpha/subida em stagger. Depois do
  *  stagger (ou OFF/critico) e o texto final exato, na mesma posicao. */
 static float drawStaggerText(Canvas c,Paint p,String raw,float x,
                              float baseline,float size,float minimum,
                              int color,Typeface face,float maxWidth,
                              long elapsedMs,
                              TvEffectsController.EffectsMode mode,
                              boolean critical){
  return drawStaggerText(c,p,raw,x,baseline,size,minimum,color,
   face,maxWidth,elapsedMs,mode,critical,false);
 }
 /** Headline sismico vivo sem efeito atras das letras (fundo
  *  limpo, Helber 2026-12-18): depois do stagger, em FULL uma
  *  onda discreta de brilho viaja NOS glifos (ate -12% de
  *  luminosidade, leitura intacta), letra a letra. SOFT/OFF
  *  repousam no texto final exato. Nada pintado atras. */
 static float drawStaggerText(Canvas c,Paint p,String raw,float x,
                              float baseline,float size,float minimum,
                              int color,Typeface face,float maxWidth,
                              long elapsedMs,
                              TvEffectsController.EffectsMode mode,
                              boolean critical,boolean livingLetters){
  return drawStaggerText(c,p,raw,x,baseline,size,minimum,color,
   face,maxWidth,elapsedMs,mode,critical,livingLetters,false);
 }
 /** Titulo pre-encaixado (livingLetters) ou titulo da tarja
  *  (noEllipsis): nunca perde caractere nem ganha reticencias --
  *  encolhe abaixo do minimo ate caber inteiro, fundo limpo. */
 static float drawStaggerText(Canvas c,Paint p,String raw,float x,
                              float baseline,float size,float minimum,
                              int color,Typeface face,float maxWidth,
                              long elapsedMs,
                              TvEffectsController.EffectsMode mode,
                              boolean critical,boolean livingLetters,
                              boolean noEllipsis){
  String text=raw==null?"":raw;
  p.setTypeface(face);p.setTextScaleX(1f);p.setShader(null);
  p.setStyle(Paint.Style.FILL);
  float chosen=size;p.setTextSize(chosen);
  while(chosen>minimum&&p.measureText(text)>maxWidth){
   chosen-=.5f;p.setTextSize(chosen);
  }
  // Titulo integro: encolhe abaixo do minimo antes de qualquer
  // reticencia (piso de leitura 8); so texto corrido elipsa.
  if(livingLetters||noEllipsis){
   while(chosen>8f&&p.measureText(text)>maxWidth){
    chosen-=.5f;p.setTextSize(chosen);
   }
  }
  // Headline pre-encaixado pelo HeadlineFit (livingLetters):
  // encolheu/quebrou em duas linhas antes; nunca reticencias
  // aqui -- o fim do titulo sempre aparece inteiro. A soma dos
  // avancos glifo a glifo pode passar um fio da medida da string
  // inteira (kerning), e era isso que cortava o fim com "…".
  while(!livingLetters&&!noEllipsis&&!text.isEmpty()
   &&p.measureText(text)>maxWidth){
   String cut=text.substring(0,text.offsetByCodePoints(
    text.length(),-1));
   if(p.measureText(cut+"…")<=maxWidth){text=cut+"…";break;}
   text=cut;
  }
  int baseAlpha=Color.alpha(color);
  float cursor=x;
  int index=0;
  for(int i=0;i<text.length();){
   int next=text.offsetByCodePoints(i,1);
   String glyph=text.substring(i,next);
   float progress=letterProgress(index,elapsedMs,mode,critical);
   if(progress>0){
    int red=Color.red(color),green=Color.green(color),
     blue=Color.blue(color);
    if(livingLetters&&progress>=1f
     &&mode==TvEffectsController.EffectsMode.FULL){
     float phase=loopPhase(elapsedMs,900L,TEXT_SHINE_CYCLE_MS,mode);
     if(phase>=0){
      double wave=Math.max(0,Math.sin(
       2*Math.PI*(phase-index*0.045)));
      float factor=1f-.12f*(float)wave;
      red=Math.round(red*factor);green=Math.round(green*factor);
      blue=Math.round(blue*factor);
     }
    }
    p.setColor(Color.argb(Math.round(baseAlpha*progress),
     red,green,blue));
    c.drawText(glyph,cursor,baseline+(1f-progress)*4f,p);
   }
   cursor+=p.measureText(glyph);
   i=next;index++;
  }
  p.setAlpha(255);
  return cursor-x;
 }

 // ---- Numero contando ate o valor real e parando nele ----
 static double countUp(double real,long elapsedMs,long settleMs,
                       TvEffectsController.EffectsMode mode){
  if(mode==null||mode==TvEffectsController.EffectsMode.OFF
   ||!Double.isFinite(real))return real;
  float t=easeOutCubic((elapsedMs-settleMs)/(float)COUNT_MS);
  return t>=1f?real:real*t;
 }
 static boolean counting(long elapsedMs,long settleMs,
                         TvEffectsController.EffectsMode mode){
  return mode!=null&&mode!=TvEffectsController.EffectsMode.OFF
   &&elapsedMs-settleMs<COUNT_MS;
 }
 /** Conta o primeiro numero do texto real ("31°C", "4,5 mm",
  *  "~35 min", "US$ 87,34") preservando prefixo/sufixo/casas; sem
  *  numero, OFF ou contagem pronta = texto real exato, sem tocar. */
 static String countText(String raw,long elapsedMs,long settleMs,
                         TvEffectsController.EffectsMode mode){
  if(raw==null||!counting(elapsedMs,settleMs,mode))return raw;
  int start=-1,end=-1;
  for(int i=0;i<raw.length();i++){
   char ch=raw.charAt(i);
   if(Character.isDigit(ch)){start=i;break;}
   if((ch=='-'||ch=='+')&&i+1<raw.length()
    &&Character.isDigit(raw.charAt(i+1))){start=i;break;}
  }
  if(start<0)return raw;
  end=start;
  if(raw.charAt(end)=='-'||raw.charAt(end)=='+')end++;
  int decimals=0;boolean seenDecimal=false;
  while(end<raw.length()){
   char ch=raw.charAt(end);
   if(Character.isDigit(ch)){if(seenDecimal)decimals++;end++;}
   else if((ch==','||ch=='.')&&!seenDecimal&&end+1<raw.length()
    &&Character.isDigit(raw.charAt(end+1))){seenDecimal=true;end++;}
   else break;
  }
  double real;
  try{
   real=Double.parseDouble(raw.substring(start,end).replace(',','.'));
  }catch(NumberFormatException e){return raw;}
  double shown=countUp(real,elapsedMs,settleMs,mode);
  String number=String.format(Locale.forLanguageTag("pt-BR"),
   "%."+decimals+"f",shown);
  // Sinal explicito do dado real (+1,10%) nao some na contagem.
  if(raw.charAt(start)=='+'&&shown>=0)number="+"+number;
  return raw.substring(0,start)+number+raw.substring(end);
 }

 // ---- Grafico de area vivo (serie real ou vazio honesto) ----
 /** Pontos normalizados [x0,y0,x1,y1...] na caixa; serie plana vira
  *  linha no meio; menos de 2 pontos reais = vazio (sem grafico). */
 static float[] chartPoints(double[] series,float left,float top,
                            float right,float bottom){
  if(series==null||series.length<2)return new float[0];
  double min=Double.POSITIVE_INFINITY,max=Double.NEGATIVE_INFINITY;
  int valid=0;
  for(double v:series)if(Double.isFinite(v)){
   min=Math.min(min,v);max=Math.max(max,v);valid++;
  }
  if(valid<2)return new float[0];
  double span=max-min;
  float[] points=new float[series.length*2];
  for(int i=0;i<series.length;i++){
   double v=Double.isFinite(series[i])?series[i]:(min+max)/2;
   float x=left+(right-left)*i/(series.length-1f);
   float y=span<=0?(top+bottom)/2f
    :(float)(bottom-(v-min)/span*(bottom-top));
   points[i*2]=x;points[i*2+1]=y;
  }
  return points;
 }
 static float chartProgress(long elapsedMs,long settleMs,
                            TvEffectsController.EffectsMode mode){
  if(mode==null||mode==TvEffectsController.EffectsMode.OFF)return 1f;
  return easeOutCubic((elapsedMs-settleMs)/(float)CHART_DRAW_MS);
 }
 private static final Path CHART_PATH=new Path();
 private static LinearGradient chartGradient;
 private static float gradTop=Float.NaN,gradBottom=Float.NaN;
 private static int gradColor;
 /** Area em gradiente + linha desenhando + ponta pulsando sempre
  *  (FULL). Retorna false sem serie real: nada e desenhado. */
 static boolean drawAreaChart(Canvas c,Paint p,double[] series,
                              float left,float top,float right,
                              float bottom,int color,long elapsedMs,
                              long settleMs,
                              TvEffectsController.EffectsMode mode){
  float[] points=chartPoints(series,left,top,right,bottom);
  if(points.length<4)return false;
  // O Paint e compartilhado pela tarja inteira: cap/join/width
  // do fio do grafico nao podem vazar para o proximo quadro --
  // a borda do painel de cotacoes desenhava BUTT/MITER no
  // primeiro quadro e ROUND/ROUND nos seguintes, e o quadro
  // parado do reduced-motion mexia entre um desenho e outro.
  Paint.Cap capBefore=p.getStrokeCap();
  Paint.Join joinBefore=p.getStrokeJoin();
  float widthBefore=p.getStrokeWidth();
  float progress=chartProgress(elapsedMs,settleMs,mode);
  float limitX=left+(right-left)*progress;
  c.save();c.clipRect(left,top-3,right+3,bottom+3);
  // Area sob a curva ate o ponto desenhado.
  CHART_PATH.reset();
  CHART_PATH.moveTo(points[0],bottom);
  float lastX=points[0],lastY=points[1];
  for(int i=0;i<points.length;i+=2){
   float x=points[i],y=points[i+1];
   if(x<=limitX){CHART_PATH.lineTo(x,y);lastX=x;lastY=y;}
   else{
    float px=points[i-2],py=points[i-1];
    float f=(limitX-px)/Math.max(.001f,x-px);
    lastX=limitX;lastY=py+(y-py)*f;
    CHART_PATH.lineTo(lastX,lastY);
    break;
   }
  }
  CHART_PATH.lineTo(lastX,bottom);CHART_PATH.close();
  if(chartGradient==null||gradTop!=top||gradBottom!=bottom
   ||gradColor!=color){
   gradTop=top;gradBottom=bottom;gradColor=color;
   chartGradient=new LinearGradient(0,top,0,bottom,
    Color.argb(120,Color.red(color),Color.green(color),
     Color.blue(color)),
    Color.argb(0,Color.red(color),Color.green(color),
     Color.blue(color)),Shader.TileMode.CLAMP);
  }
  p.setStyle(Paint.Style.FILL);p.setShader(chartGradient);
  c.drawPath(CHART_PATH,p);p.setShader(null);
  // Linha: brilho largo atras, fio vivo na frente.
  for(int pass=0;pass<2;pass++){
   CHART_PATH.reset();
   CHART_PATH.moveTo(points[0],points[1]);
   for(int i=2;i<points.length;i+=2){
    float x=points[i],y=points[i+1];
    if(x<=limitX)CHART_PATH.lineTo(x,y);
    else{CHART_PATH.lineTo(lastX,lastY);break;}
   }
   p.setStyle(Paint.Style.STROKE);
   p.setStrokeCap(Paint.Cap.ROUND);p.setStrokeJoin(Paint.Join.ROUND);
   p.setStrokeWidth(pass==0?4.5f:2f);
   p.setColor(pass==0
    ?Color.argb(70,Color.red(color),Color.green(color),Color.blue(color))
    :color);
   c.drawPath(CHART_PATH,p);
  }
  // Ponta viva: pulsa em FULL, um pulso em SOFT, firme em OFF.
  float phase=loopPhase(elapsedMs,settleMs,1600L,mode);
  float pulse=phase<0?0f:(float)Math.sin(phase*Math.PI);
  if(progress>=1f&&pulse>0){
   p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(1.3f);
   p.setColor(Color.argb(Math.round(160*(1f-pulse)),
    Color.red(color),Color.green(color),Color.blue(color)));
   c.drawCircle(lastX,lastY,3.5f+4f*pulse,p);
  }
  p.setStyle(Paint.Style.FILL);p.setColor(color);
  c.drawCircle(lastX,lastY,2.6f+.8f*pulse,p);
  p.setColor(Color.WHITE);
  c.drawCircle(lastX,lastY,1.2f,p);
  c.restore();
  p.setAlpha(255);p.setStyle(Paint.Style.FILL);p.setShader(null);
  p.setStrokeCap(capBefore);p.setStrokeJoin(joinBefore);
  p.setStrokeWidth(widthBefore);
  return true;
 }

 // ---- Brilho vivo viajando sobre letras/numeros do corpo ----
 static final long TEXT_SHINE_CYCLE_MS=5200L;
 private static final Path SHINE_BAND=new Path();
 /** Centro x do brilho sobre uma caixa de texto, ou NaN em
  *  repouso (OFF, antes do settle, SOFT depois de uma passagem).
  *  FULL repete sem emenda: envelope senoidal zera nas pontas. */
 static float textShineCenter(long elapsedMs,float left,float right,
                              long settleMs,TvEffectsController.EffectsMode mode){
  float phase=loopPhase(elapsedMs,settleMs,TEXT_SHINE_CYCLE_MS,mode);
  if(phase<0)return Float.NaN;
  float smooth=phase*phase*(3f-2f*phase);
  return left-60f+(right-left+120f)*smooth;
 }
 static float textShineAlpha(long elapsedMs,long settleMs,
                             TvEffectsController.EffectsMode mode){
  float phase=loopPhase(elapsedMs,settleMs,TEXT_SHINE_CYCLE_MS,mode);
  if(phase<0)return 0f;
  return (float)Math.sin(Math.PI*phase);
 }
 /** Faixa dourada diagonal discreta sobre a caixa (letras e
  *  numeros vivos sem esconder o dado: alpha baixo, texto ja
  *  desenhado continua legivel por baixo). */
 static void drawTextShine(Canvas c,Paint p,float left,float top,
                           float right,float bottom,long elapsedMs,
                           long settleMs,TvEffectsController.EffectsMode mode){
  float center=textShineCenter(elapsedMs,left,right,settleMs,mode);
  if(Float.isNaN(center))return;
  float envelope=textShineAlpha(elapsedMs,settleMs,mode);
  if(envelope<=0)return;
  float half=55f;
  int segments=18;
  p.setShader(null);p.setStyle(Paint.Style.FILL);
  c.save();c.clipRect(left,top,right,bottom);
  for(int i=0;i<segments;i++){
   float x0=center-half+2*half*i/segments;
   float x1=center-half+2*half*(i+1)/segments;
   if(x1<left||x0>right)continue;
   float d=Math.abs((x0+x1)/2f-center)/half;
   float bell=Math.max(0f,1f-d*d);
   p.setColor(Color.argb(Math.round(34*envelope*bell),
    245,206,107));
   // Diagonal suave: a faixa inclina com a altura da caixa.
   float skew=(bottom-top)*.35f;
   SHINE_BAND.reset();
   SHINE_BAND.moveTo(x0,bottom);SHINE_BAND.lineTo(x0+skew,top);
   SHINE_BAND.lineTo(x1+skew,top);SHINE_BAND.lineTo(x1,bottom);
   SHINE_BAND.close();c.drawPath(SHINE_BAND,p);
  }
  c.restore();p.setAlpha(255);
 }
 /** Pulso continuo 0..1 (respiro) para halo/ponto do corpo;
  *  repouso = 0. Ciclo sempre >= 1,2s, sem strobe. */
 static float breathPulse(long elapsedMs,long settleMs,long cycleMs,
                          TvEffectsController.EffectsMode mode){
  float phase=loopPhase(elapsedMs,settleMs,Math.max(1200L,cycleMs),mode);
  if(phase<0)return 0f;
  return (float)Math.sin(phase*Math.PI);
 }

 // ---- Pilula de percentual balancando na direcao real ----
 static float pillBob(long elapsedMs,
                      TvEffectsController.EffectsMode mode,int direction){
  if(direction==0)return 0f;
  float phase=loopPhase(elapsedMs,0,2800L,mode);
  if(phase<0)return 0f;
  return (float)Math.sin(phase*2*Math.PI)*1.6f*direction;
 }
}
