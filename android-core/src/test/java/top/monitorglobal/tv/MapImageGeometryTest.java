package top.monitorglobal.tv;
import org.junit.Test;
import static org.junit.Assert.*;
/**
 * Regressao beta117 (foto civil MG): preto entre o cabecalho
 * RADAR.MG e o mapa na coluna 209x352 (caixa de imagem 205x282).
 * O escopo civil apertado renderizava 1024x972 (aspecto 1,05) e o
 * fit-inside desenhava 205x195, sobrando ~44 acima e abaixo.
 * Correcao de classe: escopo civil nasce portrait (geografia
 * expandida, nunca cortada/distorcida) e o desenho na coluna e
 * cover centrado com clip na caixa; overlay historico 200x250
 * dos demais eventos continua fit-inside exato.
 */
public class MapImageGeometryTest {
 private static void assertDest(float[] dest,float left,float top,
                                float right,float bottom){
  assertEquals(left,dest[0],0.6f);assertEquals(top,dest[1],0.6f);
  assertEquals(right,dest[2],0.6f);assertEquals(bottom,dest[3],0.6f);
 }
 @Test public void civilScopeIsBornPortraitForColumnBox(){
  // Cidade unica em MG: escopo apertado 1,30x1,16 graus.
  InfraredPlan.Scope tight=new InfraredPlan.Scope(
   "MG",-44.55,-20.48,-43.25,-19.32);
  assertEquals(972,tight.height);
  InfraredPlan.Scope portrait=tight.portraitColumn();
  // Longitude e centro intactos; latitude expandida de verdade.
  assertEquals(tight.west,portrait.west,1e-9);
  assertEquals(tight.east,portrait.east,1e-9);
  assertTrue(portrait.south<tight.south);
  assertTrue(portrait.north>tight.north);
  // Bitmap nasce no aspecto da caixa 205x282: 1024x1409.
  assertEquals(1409,portrait.height);
  assertEquals(205d/282d,
   (double)InfraredPlan.WIDTH/portrait.height,0.001);
  // JPEG do produtor (largura maxima 512) mantem o aspecto.
  assertEquals(205d/282d,512d/Math.round(1409*512/1024d),0.002);
 }
 @Test public void tallCivilScopeExpandsLongitudeInstead(){
  InfraredPlan.Scope tall=new InfraredPlan.Scope(
   "MG",-44.55,-22.0,-43.25,-16.0).portraitColumn();
  assertEquals(-22.0,tall.south,1e-9);
  assertEquals(-16.0,tall.north,1e-9);
  assertTrue(tall.west<-44.55&&tall.east>-43.25);
  assertEquals(205d/282d,
   (double)InfraredPlan.WIDTH/tall.height,0.002);
 }
 @Test public void columnBoxIsFilledWithoutDistortion(){
  // Frame civil portrait (unico): preenche 205x282 exato.
  assertDest(TvBroadcastInfoView.mapImageDest(209f,352f,1024,1409,true),
   2f,24f,207f,306f);
  // Frame civil antigo landscape (512x486 apos JPEG): cover
  // preenche a altura, excedente lateral recortado no clip.
  float[] old=TvBroadcastInfoView.mapImageDest(209f,352f,512,486,true);
  assertEquals(24f,old[1],0.01f);assertEquals(306f,old[3],0.01f);
  assertTrue(old[0]<2f&&old[2]>207f);
  assertEquals(512d/486d,(old[2]-old[0])/(old[3]-old[1]),0.001);
  // Sequencia landscape (SUDESTE 1024x691): mesmo cover, sem
  // faixa preta acima/abaixo, aspecto preservado.
  float[] seq=TvBroadcastInfoView.mapImageDest(209f,352f,1024,691,false);
  assertEquals(24f,seq[1],0.01f);assertEquals(306f,seq[3],0.01f);
  assertTrue(seq[0]<2f&&seq[2]>207f);
  assertEquals(1024d/691d,(seq[2]-seq[0])/(seq[3]-seq[1]),0.001);
 }
 @Test public void historicalOverlayKeepsExactFitInside(){
  // 200x250 nao civil: fit-inside de sempre (196x132 centrado).
  float[] dest=TvBroadcastInfoView.mapImageDest(200f,250f,1024,691,false);
  assertDest(dest,2f,24f+(180f-691f*196f/1024f)/2f,198f,
   24f+(180f+691f*196f/1024f)/2f);
  // Civil historico com bitmap portrait: cover recorta so o
  // contexto expandido, largura cheia sem faixa lateral.
  float[] civil=TvBroadcastInfoView.mapImageDest(200f,250f,1024,1409,true);
  assertEquals(2f,civil[0],0.01f);assertEquals(198f,civil[2],0.01f);
  assertTrue(civil[1]<24f&&civil[3]>204f);
 }
}
