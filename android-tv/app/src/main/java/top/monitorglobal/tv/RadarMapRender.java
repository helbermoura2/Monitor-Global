package top.monitorglobal.tv;

import android.graphics.*;
import android.content.Context;
import java.util.Collections;
import java.util.List;

/**
 * Mapa da lateral: satelite GOES do mesmo escopo como base, eco de
 * radar translucido por cima e pins das cidades do aviso. Sem base
 * de satelite, fundo escuro premium (oceano profundo + terra azul
 * noite) -- nunca a caixa cinza do CAPPI vazio: sem dado e abaixo
 * da escala sao transparentes (RadarIntensity.pixel), entao o que
 * nao tem eco mostra o satelite, nao hatch cinza.
 */
final class RadarMapRender {
 static int color(float v,int x,int y){return RadarIntensity.pixel(v,x,y);}
 interface Sampler {float sample(double lat,double lon);}

 static Bitmap render(Context context,WeatherSatelliteClient geography,
                      InfraredPlan.Scope scope,RadarMapClient.Frame frame)
     throws Exception{
  return render(geography,scope,frame::sample);
 }
 static Bitmap render(WeatherSatelliteClient geography,InfraredPlan.Scope scope,
                      Sampler sampler)throws Exception{
  return render(geography,scope,sampler,null,Collections.emptyList());
 }

 /**
  * Composicao completa. base = bitmap do satelite ja georreferenciado
  * no mesmo escopo (WeatherSatelliteClient.latest(scope)); pode ser
  * null. pins = cidades do aviso (cap em StormLocation.MAX_PINS);
  * vazio mantem as capitais de referencia SP/Rio/BH.
  */
 static Bitmap render(WeatherSatelliteClient geography,InfraredPlan.Scope scope,
                      Sampler sampler,Bitmap base,List<StormLocation> pins)
     throws Exception{
  return render(geography,scope,sampler,base,pins,InfraredPlan.WIDTH);
 }
 /** Render reduzido da sequencia (512px): amostragem 1/4 dos
  *  pixels, geometria 1024 escalada no canvas (contorno, estados,
  *  cidades e pins no mesmo lugar). */
 static Bitmap render(WeatherSatelliteClient geography,InfraredPlan.Scope scope,
                      Sampler sampler,Bitmap base,List<StormLocation> pins,
                      int targetWidth)
     throws Exception{
  int w=Math.min(InfraredPlan.WIDTH,Math.max(1,targetWidth));
  int h=Math.max(1,(int)Math.round((double)scope.height*w/InfraredPlan.WIDTH));
  int[] pixels=new int[w*h];
  double top=InfraredPlan.merc(scope.north),bottom=InfraredPlan.merc(scope.south);
  for(int y=0;y<h;y++){
   if(Thread.currentThread().isInterrupted())throw new java.io.IOException("Cancelado");
   double merc=top-(y+.5)/h*(top-bottom),lat=Math.toDegrees(2*Math.atan(Math.exp(merc))-Math.PI/2);
   for(int x=0;x<w;x++){
    double lon=scope.west+(x+.5)/w*(scope.east-scope.west);
    pixels[y*w+x]=color(sampler.sample(lat,lon),x,y);
   }
  }
  Bitmap out=Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888);
  try{
   Canvas canvas=new Canvas(out);
   float scale=(float)w/InfraredPlan.WIDTH;
   canvas.scale(scale,scale);
   Path outline=geography.outline(scope);
   Paint p=new Paint(Paint.ANTI_ALIAS_FLAG|Paint.FILTER_BITMAP_FLAG);
   if(base!=null&&!base.isRecycled()){
    // Satelite inteiro como base (inclui oceano e watermark da
    // fonte); o eco translucido entra por cima, sem apagar nuvens.
    canvas.drawBitmap(base,null,
     new RectF(0,0,InfraredPlan.WIDTH,scope.height),p);
   }else{
    // Sem satelite: oceano profundo em gradiente + terra azul
    // noite premium. Honesto pelo rotulo; nunca cinza claro.
    p.setShader(new LinearGradient(0,0,0,scope.height,0xff07131f,0xff03080f,Shader.TileMode.CLAMP));
    canvas.drawRect(0,0,InfraredPlan.WIDTH,scope.height,p);p.setShader(null);
    p.setColor(0xff0e2233);canvas.drawPath(outline,p);
   }
   Bitmap overlay=Bitmap.createBitmap(pixels,w,h,Bitmap.Config.ARGB_8888);
   try{p.setShader(null);canvas.drawBitmap(overlay,null,
    new RectF(0,0,InfraredPlan.WIDTH,scope.height),p);}
   finally{overlay.recycle();}
   p.setStyle(Paint.Style.STROKE);p.setColor(0xccf2d492);p.setStrokeWidth(2);
   canvas.drawPath(outline,p);
   if(scope==WeatherSatelliteSequence.RADAR_REGION)
    WeatherBroadcastCartography.states(geography.contextForMap(),canvas,scope);
   drawReferenceCities(geography,canvas,scope,pins);
   drawPins(canvas,scope,pins);
   return out;
  }catch(Exception|OutOfMemoryError e){out.recycle();throw e;}
 }

 /** Capitais de referencia, exceto as que ja viraram pin do aviso. */
 private static void drawReferenceCities(WeatherSatelliteClient geography,
                                         Canvas canvas,InfraredPlan.Scope scope,
                                         List<StormLocation> pins){
  Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
  p.setStyle(Paint.Style.FILL);
  p.setTextSize(scope==InfraredPlan.SOUTHEAST?40:36);
  p.setTypeface(Typeface.DEFAULT_BOLD);p.setShadowLayer(3,0,1,Color.BLACK);
  if(!hasPin(pins,"São Paulo"))
   geography.city(canvas,p,scope,-46.63,-23.55,"São Paulo");
  if(scope!=InfraredPlan.BRAZIL){
   if(!hasPin(pins,"Rio de Janeiro"))
    geography.city(canvas,p,scope,-43.20,-22.90,"Rio de Janeiro");
   if(!hasPin(pins,"Belo Horizonte"))
    geography.city(canvas,p,scope,-43.94,-19.92,"Belo Horizonte");
  }
 }
 private static boolean hasPin(List<StormLocation> pins,String name){
  if(pins==null)return false;
  for(StormLocation pin:pins)if(name.equals(pin.pinName()))return true;
  return false;
 }

 /** Pins sobre um bitmap pronto (satelite puro, sem eco). Desenha
  *  no proprio bitmap do frame, que e exclusivo do produtor. */
 static void drawPinsOn(Bitmap image,InfraredPlan.Scope scope,
                        List<StormLocation> pins){
  if(image==null||image.isRecycled()||pins==null||pins.isEmpty())return;
  Canvas canvas=new Canvas(image);
  float scale=(float)image.getWidth()/InfraredPlan.WIDTH;
  canvas.scale(scale,scale);
  drawPins(canvas,scope,pins);
 }

 /** Celulas GLM desenhadas: brilho dourado proporcional a
  *  contagem real da janela (sem interpolar posicao nem tempo).
  *  Pulso e animacao do host; aqui o dado assado e honesto. */
 static void drawLightningCells(Bitmap image,InfraredPlan.Scope scope,
                                List<double[]> cells){
  if(image==null||image.isRecycled()||cells==null||cells.isEmpty())return;
  Canvas canvas=new Canvas(image);
  float scale=(float)image.getWidth()/InfraredPlan.WIDTH;
  canvas.scale(scale,scale);
  Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
  p.setStyle(Paint.Style.FILL);
  for(double[] cell:cells){
   float x=scope.x(cell[0]),y=scope.y(cell[1]);
   if(x<0||y<0||x>InfraredPlan.WIDTH||y>scope.height)continue;
   double count=Math.max(1,cell[2]);
   float radius=(float)Math.min(26,7+4*Math.log10(count+1));
   p.setColor(0x33ffd75e);canvas.drawCircle(x,y,radius*1.9f,p);
   p.setColor(0x99ffbe2e);canvas.drawCircle(x,y,radius,p);
   p.setColor(0xfffff3c4);canvas.drawCircle(x,y,radius*.38f,p);
  }
 }

 static final float PIN_TEXT_SIZE=58f;
 static void drawPins(Canvas canvas,InfraredPlan.Scope scope,
                      List<StormLocation> pins){
  placedPlates.clear();
  if(pins==null)return;
  // Sem poluir: cap de pins e distancia minima entre eles no mapa.
  java.util.List<float[]> placed=new java.util.ArrayList<>();
  int drawn=0;
  for(StormLocation pin:pins){
   if(drawn>=StormLocation.MAX_PINS)break;
   float x=scope.x(pin.pinLon()),y=scope.y(pin.pinLat());
   if(x<10||y<10||x>InfraredPlan.WIDTH-10||y>scope.height-10)continue;
   boolean crowded=false;
   for(float[] other:placed)
    if(Math.hypot(x-other[0],y-other[1])<54){crowded=true;break;}
   if(crowded)continue;
   placed.add(new float[]{x,y});drawn++;
   drawPin(canvas,scope,pin,PIN_TEXT_SIZE);
  }
 }

 private static final java.util.List<float[]> placedPlates=
  new java.util.ArrayList<>();
 /** Placa do nome sem sobrepor outra placa: tenta direita,
  *  esquerda, abaixo e acima do pin, dentro do mapa. */
 static float[] platePosition(float x,float y,float headR,
     float plateW,float plateH,InfraredPlan.Scope scope){
  float headY=y-headR*1.55f;
  float[][] tries={
   {x+headR+8,headY-plateH/2},
   {x-headR-8-plateW,headY-plateH/2},
   {x-plateW/2,y+10},
   {x-plateW/2,headY-headR-plateH-8}};
  float[] best=null;
  for(float[] t:tries){
   float left=Math.max(4,Math.min(t[0],InfraredPlan.WIDTH-plateW-4));
   float top=Math.max(4,Math.min(t[1],scope.height-plateH-4));
   boolean clash=false;
   for(float[] r:placedPlates)
    if(left<r[0]+r[2]+4&&left+plateW+4>r[0]
      &&top<r[1]+r[3]+4&&top+plateH+4>r[1]){clash=true;break;}
   if(best==null)best=new float[]{left,top};
   if(!clash){best=new float[]{left,top};break;}
  }
  placedPlates.add(new float[]{best[0],best[1],plateW,plateH});
  return best;
 }
 /** Pin premium dourado: cabeca com anel, ponta na cidade e nome
  *  em placa escura translucida (legivel sobre nuvem clara). */
 static void drawPin(Canvas canvas,InfraredPlan.Scope scope,
                     StormLocation pin,float textSize){
  float x=scope.x(pin.pinLon()),y=scope.y(pin.pinLat());
  if(x<8||y<8||x>InfraredPlan.WIDTH-8||y>scope.height-8)return;
  Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
  float headR=textSize*.52f,headY=y-headR*1.55f;
  // Sombra suave no ponto exato.
  p.setColor(0x66000000);p.setStyle(Paint.Style.FILL);
  canvas.drawCircle(x,y+2,headR*.42f,p);
  // Corpo do pin: ponta na cidade, cabeca acima.
  Path body=new Path();
  body.moveTo(x,y);
  body.lineTo(x-headR*.72f,headY+headR*.62f);
  body.arcTo(new RectF(x-headR,headY-headR,x+headR,headY+headR),140,260,false);
  body.lineTo(x,y);body.close();
  p.setColor(0xfff2c14e);canvas.drawPath(body,p);
  p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(2.5f);p.setColor(0xff7a5410);
  canvas.drawPath(body,p);
  p.setStyle(Paint.Style.FILL);p.setColor(0xff101820);
  canvas.drawCircle(x,headY,headR*.44f,p);
  p.setColor(0xffffffff);canvas.drawCircle(x,headY,headR*.18f,p);
  // Nome em placa, sem sair do mapa.
  p.setTypeface(Typeface.DEFAULT_BOLD);p.setTextSize(textSize);
  String name=pin.pinName();
  float textW=p.measureText(name),pad=textSize*.34f;
  float plateW=textW+pad*2,plateH=textSize*1.34f;
  float[] plate=platePosition(x,y,headR,plateW,plateH,scope);
  float left=plate[0],topPlate=plate[1];
  p.setColor(0xc70a121c);
  canvas.drawRoundRect(new RectF(left,topPlate,left+plateW,topPlate+plateH),
   plateH*.32f,plateH*.32f,p);
  p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(1.6f);p.setColor(0x99f2c14e);
  canvas.drawRoundRect(new RectF(left,topPlate,left+plateW,topPlate+plateH),
   plateH*.32f,plateH*.32f,p);
  p.setStyle(Paint.Style.FILL);p.setColor(Color.WHITE);
  p.setShadowLayer(3,0,1,Color.BLACK);
  canvas.drawText(name,left+pad,topPlate+plateH*.72f,p);
 }
}
