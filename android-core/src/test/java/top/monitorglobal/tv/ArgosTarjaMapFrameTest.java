package top.monitorglobal.tv;
import org.junit.Test;
import static org.junit.Assert.*;
/**
 * Fase 3 rodada 2 (core): MapFrameData placeholder do inset civil/
 * chuva/storm e a regra last-good do Handle.setMapFrame. Sem Bitmap nativo:
 * image null e exatamente o placeholder que reserva o mapSpace.
 */
public class ArgosTarjaMapFrameTest {
 private static ArgosTarja.MapFrameData placeholder(){
  return new ArgosTarja.MapFrameData(null,1700000000000L,"RADAR","SUDESTE",
   -54,-27,-38,-17,"RainViewer · rainviewer.com · cobertura parcial possível",true);
 }
 @Test public void placeholderWithRealMetaIsValid(){
  ArgosTarja.MapFrameData data=placeholder();
  assertNull(data.image);
  assertTrue(data.valid());
  ArgosMapFrame frame=ArgosTarja.toMapFrame(data);
  assertNotNull(frame);
  assertNull(frame.image);
  assertEquals(1700000000000L,frame.at);
  assertEquals(ArgosMapFrame.Source.RADAR,frame.source);
  assertEquals("SUDESTE",frame.scope.name);
  assertEquals(-54,frame.scope.west,0.001);
  assertEquals(-27,frame.scope.south,0.001);
  assertEquals(-38,frame.scope.east,0.001);
  assertEquals(-17,frame.scope.north,0.001);
  assertEquals("RainViewer · rainviewer.com · cobertura parcial possível",frame.credit());
  assertTrue(frame.partialRadarCoverage);
  assertTrue(frame.isRadar());
 }
 @Test public void everyWhitelistedSourceConverts(){
  for(String source:new String[]{"RADAR","RAINVIEWER","STORM","NASA","REALEARTH"}){
   ArgosTarja.MapFrameData data=new ArgosTarja.MapFrameData(
    null,1700000000000L,source,"BRASIL",-75,-35,-28,6,"credito",false);
   assertTrue(source,data.valid());
   assertEquals(source,ArgosTarja.toMapFrame(data).source.name());
  }
 }
 @Test public void invalidDataIsNoFrameAtAll(){
  // Fonte fora da whitelist, epoch ausente ou scope invalido: sem
  // inset e sem espaco reservado, nada inventado.
  assertNull(ArgosTarja.toMapFrame(null));
  assertNull(ArgosTarja.toMapFrame(new ArgosTarja.MapFrameData(
   null,1700000000000L,"PIRATE","SUDESTE",-54,-27,-38,-17,"",false)));
  assertNull(ArgosTarja.toMapFrame(new ArgosTarja.MapFrameData(
   null,0,"RADAR","SUDESTE",-54,-27,-38,-17,"",false)));
  assertNull(ArgosTarja.toMapFrame(new ArgosTarja.MapFrameData(
   null,1700000000000L,"RADAR","SUDESTE",-38,-27,-54,-17,"",false)));
  assertNull(ArgosTarja.toMapFrame(new ArgosTarja.MapFrameData(
   null,1700000000000L,"RADAR","SUDESTE",-54,-27,-38,Double.NaN,"",false)));
  assertNull(ArgosTarja.toMapFrame(new ArgosTarja.MapFrameData(
   null,1700000000000L,null,null,-54,-27,-38,-17,null,false)));
 }
 @Test public void rainFrameForPrefersLiveSupplierFallsBackToFixed(){
  ArgosMapFrame fixed=ArgosTarja.toMapFrame(placeholder());
  ArgosMapFrame supplied=ArgosTarja.toMapFrame(
   new ArgosTarja.MapFrameData(null,1700000600000L,"RAINVIEWER",
    "SUDESTE",-54,-27,-38,-17,"RainViewer",false));
  // Overlay chuva/tempo: supplier vivo manda quando tem frame.
  assertSame(supplied,TvBroadcastInfoView.frameFor(
   TvBroadcastInfoView.RAIN,supplied,fixed));
  assertSame(supplied,TvBroadcastInfoView.frameFor(
   TvBroadcastInfoView.WEATHER,supplied,fixed));
  // Mosaico (sem supplier) ou supplier ainda vazio: frame fixo
  // (placeholder/meta ou imagem tardia) desenha, nunca apaga.
  assertSame(fixed,TvBroadcastInfoView.frameFor(
   TvBroadcastInfoView.RAIN,null,fixed));
  assertNull(TvBroadcastInfoView.frameFor(
   TvBroadcastInfoView.RAIN,null,null));
  // Civil/storm ignoram supplier: so o frame fixo do inset.
  assertSame(fixed,TvBroadcastInfoView.frameFor(
   TvBroadcastInfoView.CIVIL_ALERT,supplied,fixed));
 }
 @Test public void lastGoodAcceptsSameOrNewerRefusesOlder(){
  long at=1700000000000L;
  // Placeholder e imagem tem o mesmo at: a troca tem que aceitar.
  assertTrue(ArgosTarja.mapFrameAccepts(at,at));
  assertTrue(ArgosTarja.mapFrameAccepts(at,at+600000L));
  // Entrega atrasada/fora de ordem nunca regride o inset.
  assertFalse(ArgosTarja.mapFrameAccepts(at,at-1));
  assertFalse(ArgosTarja.mapFrameAccepts(at,0));
  // Sem frame na tela, qualquer frame real entra.
  assertTrue(ArgosTarja.mapFrameAccepts(0,at));
  assertFalse(ArgosTarja.mapFrameAccepts(0,0));
 }
}
