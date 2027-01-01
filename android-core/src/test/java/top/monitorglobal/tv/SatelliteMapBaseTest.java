package top.monitorglobal.tv;
import org.junit.Test;
import static org.junit.Assert.*;
/**
 * Regressao do mapa cinza da chuva (2027-01-01): o PNG
 * infravermelho NASA e 100% opaco e cinza acima de -20 C
 * (media real medida 106,106,106 em Sao Paulo); com alfa
 * fixo sobre o satelite ele lavava a base. O recorte tem
 * que apagar o cinza quente e manter topo frio colorido
 * e branco, sem inventar cor.
 */
public class SatelliteMapBaseTest {
 @Test public void warmGraySurfaceDisappears(){
  // Cinza quente medido na imagem real e vizinhos da paleta.
  assertEquals(0,SatelliteMapBase.infraredAlpha(0xff6a6a6a));
  assertEquals(0,SatelliteMapBase.infraredAlpha(0xff606060));
  assertEquals(0,SatelliteMapBase.infraredAlpha(0xff8c8c8c));
  assertEquals(0,SatelliteMapBase.infraredAlpha(0xff000000));
 }
 @Test public void coldColoredTopsStay(){
  // Cores reais da paleta NASA abaixo de -20 C.
  assertEquals(235,SatelliteMapBase.infraredAlpha(0xff00aa26));
  assertEquals(235,SatelliteMapBase.infraredAlpha(0xff0099c7));
  assertEquals(235,SatelliteMapBase.infraredAlpha(0xffff0000));
 }
 @Test public void whiteColdTopStaysAsRamp(){
  assertEquals(180,SatelliteMapBase.infraredAlpha(0xffffffff));
  int light=SatelliteMapBase.infraredAlpha(0xffc8c8c8);
  assertTrue(light>0&&light<180);
  assertEquals(0,SatelliteMapBase.infraredAlpha(0xff8c8c8c));
 }
 @Test public void reliefBlendIsQgisShare(){
  assertEquals(82,SatelliteMapBase.RELIEF_ALPHA);
  assertEquals("World_Shaded_Relief",SatelliteMapBase.RELIEF);
  assertEquals("World_Imagery",SatelliteMapBase.IMAGERY);
 }
}
