package top.monitorglobal.tv;
import org.junit.Test;
import static org.junit.Assert.*;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
/**
 * Mapa animado estilo Moji (item 3, variante B): timeline pura da
 * sequencia do inset -- crossfade ~250 ms, hold no mais novo, loop
 * FULL / uma passada SOFT / parado no mais novo OFF, frame unico
 * intacto, saneamento (ordem, dedupe, teto de 6) e fases.
 * Sem Bitmap nativo: image null, como nos testes do core.
 */
public class ArgosMapSequenceTest {
 private static final TvEffectsController.EffectsMode FULL=
  TvEffectsController.EffectsMode.FULL;
 private static final TvEffectsController.EffectsMode SOFT=
  TvEffectsController.EffectsMode.SOFT;
 private static final TvEffectsController.EffectsMode OFF=
  TvEffectsController.EffectsMode.OFF;
 private static final long T0=1700000000000L;

 private static ArgosMapFrame frame(long at){
  return frame(at,ArgosMapFrame.Phase.NONE);
 }
 private static ArgosMapFrame frame(long at,ArgosMapFrame.Phase phase){
  ArgosMapFrame frame=new ArgosMapFrame(null,null,at,
   InfraredPlan.SOUTHEAST,ArgosMapFrame.Source.RADAR,"credito",false,
   null,0,0);
  frame.satelliteBase=true;
  frame.satelliteAt=at-600000L;
  frame.phase=phase;
  return frame;
 }
 private static List<ArgosMapFrame> frames(int count){
  List<ArgosMapFrame> list=new ArrayList<>();
  for(int i=0;i<count;i++)list.add(frame(T0+i*600000L));
  return list;
 }

 @Test public void cycleIsFramesTimes700PlusHold(){
  // ~6 s com 5-6 frames: 2 voltas cabem numa tarja de 15-17 s.
  assertEquals(5500,ArgosMapSequence.cycleMs(5));
  assertEquals(6200,ArgosMapSequence.cycleMs(6));
  assertEquals(0,ArgosMapSequence.cycleMs(1));
  assertEquals(0,ArgosMapSequence.cycleMs(0));
 }

 @Test public void crossfadeLasts250msBetweenNeighbours(){
  // Frame 1 entra aos 700 ms cruzando sobre o 0.
  ArgosMapSequence.State start=ArgosMapSequence.stateAt(6,700,FULL);
  assertEquals(1,start.index);
  assertEquals(0,start.previousIndex);
  assertEquals(0,start.incomingAlpha);
  // Meio do crossfade: alpha ~metade, dominante vira o que entra.
  ArgosMapSequence.State mid=ArgosMapSequence.stateAt(6,825,FULL);
  assertEquals(1,mid.index);
  assertEquals(0,mid.previousIndex);
  assertTrue(mid.incomingAlpha>100&&mid.incomingAlpha<160);
  assertEquals(1,mid.dominantIndex);
  // Antes da metade o rotulo (horario/chip) ainda e o do anterior.
  assertEquals(0,ArgosMapSequence.stateAt(6,760,FULL).dominantIndex);
  // Aos 950 ms (700+250) o crossfade acabou: frame cheio, sem anterior.
  ArgosMapSequence.State done=ArgosMapSequence.stateAt(6,950,FULL);
  assertEquals(1,done.index);
  assertEquals(-1,done.previousIndex);
  assertEquals(255,done.incomingAlpha);
  // E fica ate o proximo slot.
  assertEquals(1,ArgosMapSequence.stateAt(6,1399,FULL).index);
  assertEquals(2,ArgosMapSequence.stateAt(6,1400,FULL).index);
 }

 @Test public void holdKeepsNewestFor700Plus2s(){
  long newestSlot=5*ArgosMapSequence.FRAME_MS;
  assertEquals(5,ArgosMapSequence.stateAt(6,newestSlot,FULL).index);
  // Hold inteiro no mais novo, alpha cheio depois do crossfade.
  for(long t=newestSlot+250;t<6200;t+=250){
   ArgosMapSequence.State state=ArgosMapSequence.stateAt(6,t,FULL);
   assertEquals("t="+t,5,state.index);
   assertEquals("t="+t,-1,state.previousIndex);
   assertEquals("t="+t,255,state.incomingAlpha);
  }
 }

 @Test public void fullLoopsCrossfadingBackToOldest(){
  // A volta cruza do mais novo para o mais antigo; ticks mostram.
  ArgosMapSequence.State wrap=ArgosMapSequence.stateAt(6,6200+100,FULL);
  assertEquals(0,wrap.index);
  assertEquals(5,wrap.previousIndex);
  assertTrue(wrap.incomingAlpha>0&&wrap.incomingAlpha<255);
  // Segunda volta identica a primeira.
  ArgosMapSequence.State again=ArgosMapSequence.stateAt(6,6200+825,FULL);
  ArgosMapSequence.State first=ArgosMapSequence.stateAt(6,825,FULL);
  assertEquals(first.index,again.index);
  assertEquals(first.incomingAlpha,again.incomingAlpha);
 }

 @Test public void softPlaysOnceThenStopsOnNewest(){
  // Primeira entrada sem anterior (nao cruza de nada).
  ArgosMapSequence.State first=ArgosMapSequence.stateAt(6,0,SOFT);
  assertEquals(0,first.index);
  assertEquals(-1,first.previousIndex);
  assertEquals(255,first.incomingAlpha);
  // Passada igual ao FULL ate o hold...
  assertEquals(3,ArgosMapSequence.stateAt(6,3*700+300,SOFT).index);
  // ...e depois do ciclo para no mais novo, sem voltar.
  for(long t:new long[]{6200,10000,60000}){
   ArgosMapSequence.State state=ArgosMapSequence.stateAt(6,t,SOFT);
   assertEquals("t="+t,5,state.index);
   assertEquals("t="+t,-1,state.previousIndex);
   assertEquals("t="+t,255,state.incomingAlpha);
  }
 }

 @Test public void offAndReducedMotionStayOnNewest(){
  for(long t:new long[]{0,700,3500,6200,999999}){
   ArgosMapSequence.State state=ArgosMapSequence.stateAt(6,t,OFF);
   assertEquals("t="+t,5,state.index);
   assertEquals("t="+t,-1,state.previousIndex);
   assertEquals("t="+t,255,state.incomingAlpha);
   assertEquals("t="+t,5,state.dominantIndex);
  }
  // Modo ausente nao anima: parado no mais novo.
  assertEquals(5,ArgosMapSequence.stateAt(6,700,null).index);
 }

 @Test public void singleFrameIsUntouchedInEveryMode(){
  // Host antigo / frame unico: ele mesmo, sempre, alpha cheio.
  for(TvEffectsController.EffectsMode mode:
      new TvEffectsController.EffectsMode[]{FULL,SOFT,OFF}){
   for(long t:new long[]{0,700,100000}){
    ArgosMapSequence.State state=ArgosMapSequence.stateAt(1,t,mode);
    assertEquals(0,state.index);
    assertEquals(-1,state.previousIndex);
    assertEquals(255,state.incomingAlpha);
   }
  }
  assertEquals(0,ArgosMapSequence.stateAt(0,700,FULL).index);
 }

 @Test public void sanitizeSortsDedupesAndCapsAtSixNewest(){
  List<ArgosMapFrame> delivered=new ArrayList<>();
  for(int i=7;i>=0;i--)delivered.add(frame(T0+i*600000L));
  delivered.add(frame(T0+7*600000L)); // duplicado do mais novo
  delivered.add(null);
  delivered.add(frame(0));            // sem horario: fora
  List<ArgosMapFrame> clean=ArgosMapSequence.sanitize(delivered);
  assertEquals(ArgosMapSequence.MAX_FRAMES,clean.size());
  for(int i=0;i<clean.size();i++)
   assertEquals(T0+(i+2)*600000L,clean.get(i).at);
  assertTrue(ArgosMapSequence.sanitize(null).isEmpty());
  assertTrue(ArgosMapSequence.sanitize(new ArrayList<>()).isEmpty());
 }

 @Test public void phasesOrderAndLabels(){
  // Mesmo instante: nuvem -> chuva -> raios (variante B).
  List<ArgosMapFrame> clean=ArgosMapSequence.sanitize(Arrays.asList(
   frame(T0,ArgosMapFrame.Phase.LIGHTNING),
   frame(T0,ArgosMapFrame.Phase.CLOUD),
   frame(T0,ArgosMapFrame.Phase.RAIN)));
  assertEquals(3,clean.size());
  assertEquals("NUVEM",clean.get(0).phaseLabel());
  assertEquals("CHUVA",clean.get(1).phaseLabel());
  assertEquals("RAIOS",clean.get(2).phaseLabel());
  assertEquals("",frame(T0).phaseLabel());
  // Wire: nome desconhecido vira composto, sem chip inventado.
  assertEquals(ArgosMapFrame.Phase.CLOUD,ArgosTarja.phaseOf("CLOUD"));
  assertEquals(ArgosMapFrame.Phase.LIGHTNING,ArgosTarja.phaseOf("LIGHTNING"));
  assertEquals(ArgosMapFrame.Phase.NONE,ArgosTarja.phaseOf(""));
  assertEquals(ArgosMapFrame.Phase.NONE,ArgosTarja.phaseOf("PIRATE"));
  assertEquals(ArgosMapFrame.Phase.NONE,ArgosTarja.phaseOf(null));
 }

 @Test public void sameSequenceDetectionAvoidsRestart(){
  List<ArgosMapFrame> a=frames(4);
  assertTrue(ArgosMapSequence.sameSequence(a,frames(4)));
  assertFalse(ArgosMapSequence.sameSequence(a,frames(5)));
  List<ArgosMapFrame> phased=frames(4);
  phased.get(3).phase=ArgosMapFrame.Phase.RAIN;
  assertFalse(ArgosMapSequence.sameSequence(a,phased));
  assertFalse(ArgosMapSequence.sameSequence(a,null));
 }

 @Test public void satelliteBaseAndPhaseCrossTheWire(){
  // O furo antigo: satelliteBase/satelliteAt nao atravessavam e o
  // inset rotulava radar sem validar a idade da base (radar
  // antigo fora do sistema por ordem do Helber, 2026-12-22).
  ArgosTarja.MapFrameData data=new ArgosTarja.MapFrameData(
   null,T0,"RADAR","SUDESTE",-54,-27,-38,-17,"INPE",false)
   .withSatelliteBase(T0-600000L).withPhase("RAIN");
  ArgosMapFrame frame=ArgosTarja.toMapFrame(data);
  assertTrue(frame.satelliteBase);
  assertEquals(T0-600000L,frame.satelliteAt);
  assertEquals(ArgosMapFrame.Phase.RAIN,frame.phase);
  // Builders preservam um ao outro e o motion.
  ArgosTarja.MapFrameData full=data.withMotion("nuvens p/ leste",
   T0,T0-600000L);
  assertTrue(full.satelliteBase);
  assertEquals("RAIN",full.phase);
  assertEquals("nuvens p/ leste",full.motionText);
  // Sem declarar: composto sem base, como sempre.
  ArgosMapFrame plain=ArgosTarja.toMapFrame(new ArgosTarja.MapFrameData(
   null,T0,"RADAR","SUDESTE",-54,-27,-38,-17,"INPE",false));
  assertFalse(plain.satelliteBase);
  assertEquals(ArgosMapFrame.Phase.NONE,plain.phase);
 }

 @Test public void footerTimingAdvancesPerFrame(){
  // Horario do footer e o do frame dominante, com a base GOES
  // quando difere do radar. T0 = 2023-11-14T22:13:20Z = 19:13 BRT.
  ArgosMapFrame older=frame(T0);
  ArgosMapFrame newer=frame(T0+1800000L);
  assertEquals("19:13 BRT · há 30 min · sat 19:03",
   TvBroadcastInfoView.sequenceTiming(older,T0+1800000L));
  assertEquals("19:43 BRT · há 0 min · sat 19:33",
   TvBroadcastInfoView.sequenceTiming(newer,T0+1800000L));
  newer.satelliteAt=newer.at;
  assertEquals("19:43 BRT · há 0 min",
   TvBroadcastInfoView.sequenceTiming(newer,T0+1800000L));
 }
}
