package top.monitorglobal.tv;
import org.junit.Test;
import static org.junit.Assert.*;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
/** Mapa animado (item 3): pareamento, frescor e alocacao <=6. */
public class MapSequencePlanTest {
 private static final long MIN=60000L;
 private static final long NOW=1700000000000L;

 @Test public void compositePairsEchoWithinToleranceOnce(){
  List<Long> goes=Arrays.asList(NOW-50*MIN,NOW-40*MIN,NOW-30*MIN,
   NOW-20*MIN,NOW-10*MIN,NOW);
  List<Long> echo=Arrays.asList(NOW-48*MIN,NOW-39*MIN,NOW-31*MIN,
   NOW-18*MIN,NOW-9*MIN,NOW-1*MIN);
  List<MapSequencePlan.Slot> slots=MapSequencePlan.pair(goes,echo,true);
  assertEquals(6,slots.size());
  for(MapSequencePlan.Slot slot:slots)assertTrue(slot.composite());
  assertEquals(NOW-1*MIN,slots.get(5).at());
  assertEquals(NOW,slots.get(5).satelliteAt);
 }

 @Test public void echoExpectedDropsUnpairedBaseNeverAnimatesAlone(){
  List<Long> goes=Arrays.asList(NOW-30*MIN,NOW-20*MIN,NOW-10*MIN,NOW);
  // Eco so nos dois tempos mais novos: os antigos caem fora.
  List<Long> echo=Arrays.asList(NOW-11*MIN,NOW-2*MIN);
  List<MapSequencePlan.Slot> slots=MapSequencePlan.pair(goes,echo,true);
  assertEquals(2,slots.size());
  assertEquals(NOW-10*MIN,slots.get(0).satelliteAt);
  // Eco fora da tolerancia de 6 min nao pareia.
  assertTrue(MapSequencePlan.pair(
   Collections.singletonList(NOW),
   Collections.singletonList(NOW-7*MIN),true).isEmpty());
  // Sem eco no evento: satelite puro rotulado entra inteiro.
  assertEquals(4,MapSequencePlan.pair(goes,
   Collections.emptyList(),false).size());
 }

 @Test public void freshGateAppliesToNewestNotHistory(){
  List<MapSequencePlan.Slot> slots=MapSequencePlan.pair(
   Arrays.asList(NOW-85*MIN,NOW-35*MIN),Collections.emptyList(),false);
  assertTrue(MapSequencePlan.freshEnough(slots,NOW));
  List<MapSequencePlan.Slot> stale=MapSequencePlan.pair(
   Arrays.asList(NOW-70*MIN,NOW-36*MIN),Collections.emptyList(),false);
  assertFalse(MapSequencePlan.freshEnough(stale,NOW));
  // Relogio futuro nunca entra.
  assertFalse(MapSequencePlan.freshEnough(MapSequencePlan.pair(
   Collections.singletonList(NOW+MIN),Collections.emptyList(),false),NOW));
 }

 @Test public void lightningPhaseBudgetKeepsTotalWithinSix(){
  assertEquals(6,MapSequencePlan.compositeBudget(0));
  assertEquals(5,MapSequencePlan.compositeBudget(1));
  assertEquals(3,MapSequencePlan.compositeBudget(3));
  List<MapSequencePlan.Slot> slots=MapSequencePlan.pair(
   Arrays.asList(NOW-50*MIN,NOW-40*MIN,NOW-30*MIN,NOW-20*MIN,
    NOW-10*MIN,NOW),Collections.emptyList(),false);
  List<MapSequencePlan.Slot> thinned=MapSequencePlan.thin(slots,3);
  assertEquals(3,thinned.size());
  assertEquals(NOW-50*MIN,thinned.get(0).satelliteAt);
  assertEquals(NOW,thinned.get(2).satelliteAt);
 }

 @Test public void lightningWindowsLabelRealWindow(){
  MapSequencePlan.LightningWindow slice=new MapSequencePlan.LightningWindow(
   NOW-5*MIN,NOW,Arrays.asList(new double[]{-46.6,-23.5,12},
    new double[]{-70,0,99}));
  assertTrue(slice.evolutionSlice());
  assertTrue(slice.label().contains("janela de 5 min"));
  assertTrue(MapSequencePlan.lightningFresh(slice,NOW));
  assertFalse(MapSequencePlan.lightningFresh(slice,NOW+36*MIN));
  // Celula fora do escopo nao desenha; contagem ordena.
  List<double[]> cells=MapSequencePlan.cellsInScope(slice,-50,-27,-40,-18);
  assertEquals(1,cells.size());
  assertEquals(12,cells.get(0)[2],0.001);
  MapSequencePlan.LightningWindow whole=
   new MapSequencePlan.LightningWindow(NOW-15*MIN,NOW,
    Collections.emptyList());
  assertFalse(whole.evolutionSlice());
  assertTrue(whole.label().contains("janela de 15 min"));
 }

 @Test public void civilSeedStartsOncePerEvent(){
  // Regressao 2026-12-19: civil severo MG entrou no L com inset
  // estatico porque so chuva/temperatura disparavam a sequencia.
  // A seed do frame real (scope + eco) dispara uma vez por evento.
  InfraredPlan.Scope scope=new InfraredPlan.Scope(
   "MG",-51,-23,-39,-14);
  MapSequencePlan.Seed seed=MapSequencePlan.Seed.of(scope,true);
  assertNotNull(seed);
  assertSame(scope,seed.scope);
  assertTrue(seed.echoExpected);
  assertTrue(MapSequencePlan.seedStarts("civil-1",seed,null));
  assertTrue(MapSequencePlan.seedStarts("civil-1",seed,"rain-9"));
  // Uma vez por evento: segundo disparo do mesmo evento nao entra.
  assertFalse(MapSequencePlan.seedStarts("civil-1",seed,"civil-1"));
  // Sem frame real nao ha seed: demo/replay/phone nao ganham
  // sequencia, e evento nulo nunca dispara.
  assertNull(MapSequencePlan.Seed.of(null,true));
  assertFalse(MapSequencePlan.seedStarts("civil-1",null,null));
  assertFalse(MapSequencePlan.seedStarts(null,seed,null));
 }

 @Test public void sequenceMetaAllOrNothing(){
  assertTrue(MapSequencePlan.sequenceMetaValid("rain-1",0,6));
  assertTrue(MapSequencePlan.sequenceMetaValid("rain-1",5,6));
  assertFalse(MapSequencePlan.sequenceMetaValid("rain-1",6,6));
  assertFalse(MapSequencePlan.sequenceMetaValid("rain-1",0,7));
  assertFalse(MapSequencePlan.sequenceMetaValid("rain-1",0,1));
  assertFalse(MapSequencePlan.sequenceMetaValid("",0,6));
  assertFalse(MapSequencePlan.sequenceMetaValid("a b",0,6));
  assertEquals("rain_1-"+NOW,MapSequencePlan.sequenceId("rain/1",NOW));
 }
}
