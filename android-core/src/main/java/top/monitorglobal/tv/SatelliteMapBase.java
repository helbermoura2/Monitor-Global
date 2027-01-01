package top.monitorglobal.tv;
import android.graphics.*;
/**
 * Mapa real novo (estilo QGIS aprovado pelo Helber em
 * 2027-01-01: "coloca esse mapa novo pra tudo no
 * mosaico/argos"): base de satelite Esri World Imagery
 * misturada com o relevo sombreado Esri World Shaded Relief
 * (32%), cor e brilho realcados, e o infravermelho GOES
 * banda 13 RECORTADO por cima.
 *
 * Causa provada do mapa cinza da chuva (imagem real NASA
 * GIBS de 2027-01-01 04:00 UTC, escopo Sao Paulo): o PNG
 * infravermelho nasce 100% OPACO mesmo com
 * TRANSPARENT=TRUE, e a paleta e cinza para tudo acima de
 * -20 C (media medida 106,106,106; saturacao zero em
 * 100% dos pixels). Desenhar esse cinza opaco com alfa
 * 158 sobre o satelite lavava a base inteira: a saturacao
 * media caia de 33 para 12,5 e o mapa virava um veu cinza
 * -- pior justamente com nuvem/chuva quente sobre a
 * cidade. O recorte mantem so o que a legenda colorida
 * marca como topo frio (pixel saturado, -20 C ou mais
 * frio, e o branco dos topos mais frios) e o cinza claro
 * frio em rampa; o cinza quente da superficie e da nuvem
 * baixa vira transparente e o satelite+relevo aparece.
 * Nenhum dado e inventado: cor que fica e cor da fonte,
 * na mesma posicao; eco de chuva continua sendo so o
 * RainViewer sobre esta base.
 */
final class SatelliteMapBase {
 /** Mistura do relevo sombreado sobre o satelite (QGIS). */
 static final int RELIEF_ALPHA=82; // 32% de 255
 static final String IMAGERY="World_Imagery";
 static final String RELIEF="World_Shaded_Relief";
 static final String REFERENCE="Reference/World_Boundaries_and_Places";

 private SatelliteMapBase(){}

 /** Alfa do pixel infravermelho recortado (0 = some). */
 static int infraredAlpha(int pixel){
  int r=(pixel>>16)&0xff,g=(pixel>>8)&0xff,b=pixel&0xff;
  int max=Math.max(r,Math.max(g,b)),min=Math.min(r,Math.min(g,b));
  int saturation=max-min;
  int colored=saturation>=28?235
   :saturation>12?235*(saturation-12)/16:0;
  // Cinza claro frio (topo alto ainda sem cor na paleta):
  // rampa de min 140 (some) ate 255 (branco frio, alfa 180).
  int coldGray=min<=140?0:Math.min(180,(min-140)*180/115);
  return Math.max(colored,coldGray);
 }

 /** Copia do infravermelho com o cinza quente transparente. */
 static Bitmap keyedInfrared(Bitmap infrared){
  if(infrared==null||infrared.isRecycled())return null;
  int width=infrared.getWidth(),height=infrared.getHeight();
  int[] pixels=new int[width*height];
  infrared.getPixels(pixels,0,width,0,0,width,height);
  for(int i=0;i<pixels.length;i++){
   int alpha=infraredAlpha(pixels[i]);
   pixels[i]=alpha==0?0:(alpha<<24)|(pixels[i]&0x00ffffff);
  }
  return Bitmap.createBitmap(pixels,width,height,
   Bitmap.Config.ARGB_8888);
 }

 /** Pinta satelite+relevo realcados na caixa dada; relief
  *  pode ser null (satelite puro realcado, nunca cinza). */
 static void drawBase(Canvas canvas,Bitmap imagery,Bitmap relief,
                      RectF box,Paint paint){
  paint.setAlpha(255);
  paint.setColorFilter(enhance());
  if(imagery!=null)canvas.drawBitmap(imagery,null,box,paint);
  if(relief!=null){
   paint.setAlpha(RELIEF_ALPHA);
   canvas.drawBitmap(relief,null,box,paint);
   paint.setAlpha(255);
  }
  paint.setColorFilter(null);
 }

 /** Cor +12% e brilho +5%, como no mapa QGIS aprovado. */
 static ColorMatrixColorFilter enhance(){
  ColorMatrix saturation=new ColorMatrix();
  saturation.setSaturation(1.12f);
  ColorMatrix brightness=new ColorMatrix(new float[]{
   1.05f,0,0,0,0, 0,1.05f,0,0,0, 0,0,1.05f,0,0,
   0,0,0,1,0});
  brightness.preConcat(saturation);
  return new ColorMatrixColorFilter(brightness);
 }
}
