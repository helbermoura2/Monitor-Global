package top.monitorglobal.tv;

import static org.junit.Assert.*;
import org.junit.Test;

/** Tarja CGE premium (1.0.253): estados estruturados, reserva do
 *  detalhe antigo, aba pelo estado e rolante sem reticencias --
 *  a classe do erro da foto 2026-12-23 (categoria nova caindo em
 *  reserva generica com "..." e lateral vazia). */
public class CgeStatesTest {
 private static final String JSON="{\"title\":\"CGE · ALERTA para "
  +"alagamentos em São Paulo\",\"consultedAt\":1700000000000,"
  +"\"states\":["
  +"{\"kind\":\"alagamento\",\"area\":\"Subprefeitura de Penha\","
  +"\"level\":\"alerta\",\"since\":\"16h57\"},"
  +"{\"kind\":\"alagamento\",\"area\":\"Zona Leste\","
  +"\"level\":\"atencao\",\"since\":\"15h06\"},"
  +"{\"kind\":\"temperatura\",\"area\":\"São Paulo (cidade toda)\","
  +"\"level\":\"atencao\",\"since\":\"08h10 de 21/12\"},"
  +"{\"kind\":\"deslizamento\",\"area\":\"Zona Norte\","
  +"\"level\":\"observacao\"}]}";

 @Test public void structuredJsonDrivesHeadlineGroupsAndTicker(){
  CgeStates states=CgeStates.fromJson(JSON);
  assertNotNull(states);
  assertEquals("alerta",states.worstLevel());
  assertEquals("CGE · ALERTA",states.headline());
  assertEquals(1,states.byLevel("alerta").size());
  assertEquals(2,states.byLevel("atencao").size());
  assertEquals(1700000000000L,states.consultedAt);
  String detail=states.detailText();
  assertTrue(detail.contains(
   "ALERTA: Subprefeitura de Penha · desde 16h57"));
  assertTrue(detail.contains("altas temperaturas"));
  assertTrue(detail.contains("Fonte: CGE"));
  assertFalse(detail.contains("..."));
  assertTrue(states.ticker().contains("Subprefeitura de Penha"));
 }

 @Test public void jsonRoundTripKeepsEveryArea()throws Exception{
  CgeStates states=CgeStates.fromJson(JSON);
  CgeStates again=CgeStates.fromJson(CgeStates.json(states));
  assertNotNull(again);
  assertEquals(states.states.size(),again.states.size());
  assertEquals(states.detailText(),again.detailText());
 }

 @Test public void invalidJsonFallsBackToGroupedDetail(){
  String detail="ALERTA: Subprefeitura de Penha · desde 16h57\n"
   +"ATENÇÃO: Zona Leste · desde 15h06 · "
   +"São Paulo (cidade toda) (altas temperaturas) · desde 08h10\n"
   +"Fonte: CGE · Prefeitura de São Paulo";
  CgeStates states=CgeStates.parse(
   "CGE · ALERTA para alagamentos em São Paulo",detail,"{lixo");
  assertEquals("alerta",states.worstLevel());
  assertEquals(3,states.states.size());
  assertEquals("16h57",states.byLevel("alerta").get(0).since);
  assertEquals("temperatura",
   states.byLevel("atencao").get(1).kind);
  assertEquals("08h10",states.byLevel("atencao").get(1).since);
 }

 @Test public void noStructureIsHonestObservationNeverInvented(){
  CgeStates states=CgeStates.parse(
   "CGE · São Paulo volta à observação","","");
  assertEquals("observacao",states.worstLevel());
  assertFalse(states.anyAboveObservation());
  assertEquals("CGE · OBSERVAÇÃO",states.headline());
 }

 @Test public void unknownLevelOrKindNeverEnters(){
  CgeStates states=CgeStates.fromJson("{\"states\":["
   +"{\"kind\":\"alagamento\",\"area\":\"Zona Sul\","
   +"\"level\":\"perigo\"},"
   +"{\"kind\":\"meteoro\",\"area\":\"Zona Sul\","
   +"\"level\":\"alerta\"},"
   +"{\"kind\":\"alagamento\",\"area\":\"Zona Sul\","
   +"\"level\":\"alerta\"}]}");
  assertNotNull(states);
  assertEquals(1,states.states.size());
 }

 @Test public void iconFollowsPhenomenonAndLevel(){
  assertEquals(BroadcastIcons.Icon.RAIN,
   TvBroadcastInfoView.cgeIcon(CgeStates.fromJson(JSON)));
  CgeStates heat=CgeStates.parse("CGE · ATENÇÃO para altas "
   +"temperaturas em São Paulo",
   "ATENÇÃO: São Paulo (cidade toda) (altas temperaturas) "
   +"· desde 08h10",null);
  assertEquals(BroadcastIcons.Icon.SUN,
   TvBroadcastInfoView.cgeIcon(heat));
  CgeStates max=CgeStates.parse("CGE · ALERTA MÁXIMO para "
   +"alagamentos em São Paulo",
   "ALERTA MÁXIMO: Marginal Tietê · desde 17h02",null);
  assertEquals(BroadcastIcons.Icon.ALERT_EXTREME,
   TvBroadcastInfoView.cgeIcon(max));
  assertEquals("CGE · ALERTA MÁXIMO",max.headline());
 }

 @Test public void areasScrollSlowlyWithPausesNeverEllipsis(){
  assertEquals(0f,TvBroadcastInfoView.cgeScrollOffset(0,300,true),0f);
  assertEquals(0f,
   TvBroadcastInfoView.cgeScrollOffset(2499,300,true),0f);
  float mid=TvBroadcastInfoView.cgeScrollOffset(2500+5000,300,true);
  assertTrue(mid>0f&&mid<300f);
  assertEquals(300f,
   TvBroadcastInfoView.cgeScrollOffset(2500+20000,300,true),0f);
  // Sem movimento: inicio legivel parado, nunca cortado no meio.
  assertEquals(0f,
   TvBroadcastInfoView.cgeScrollOffset(99999,300,false),0f);
  assertEquals(0f,TvBroadcastInfoView.cgeScrollOffset(99999,0,true),0f);
 }

 @Test public void placeholderIsSaoPauloScopeWithoutFakeTime(){
  ArgosMapFrame frame=TvBroadcastInfoView.cgePlaceholder();
  assertNull(frame.image);
  assertEquals(0,frame.at);
  assertEquals("SÃO PAULO",frame.scope.name);
  // Frame tardio real sempre aceito sobre o placeholder.
  assertTrue(ArgosTarja.mapFrameAccepts(frame.at,1700000000000L));
 }

 @Test public void openingVariantFollowsCgeState(){
  assertEquals(BannerOpening.Variant.EXTREME,
   BannerOpening.variant(TvEffectsController.EffectsCategory.CGE,
    "CGE · ALERTA MÁXIMO"));
  assertEquals(BannerOpening.Variant.SEVERE,
   BannerOpening.variant(TvEffectsController.EffectsCategory.CGE,
    "CGE · ALERTA"));
  assertEquals(BannerOpening.Variant.CGE,
   BannerOpening.variant(TvEffectsController.EffectsCategory.CGE,
    "CGE · ATENÇÃO"));
  assertEquals("CGE · SÃO PAULO",
   BannerOpening.title(TvEffectsController.EffectsCategory.CGE));
  assertEquals("CGE · SÃO PAULO",
   ArgosTarja.headline(ArgosTarja.Category.CGE));
 }
}
