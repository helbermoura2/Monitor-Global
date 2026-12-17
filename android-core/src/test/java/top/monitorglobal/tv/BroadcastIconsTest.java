package top.monitorglobal.tv;

import static org.junit.Assert.*;
import org.junit.Test;

/** Premium animated event icons: semantic mapping and the FULL/SOFT/OFF
 *  gesture grammar (plano §6.3). Pure math, no canvas. */
public class BroadcastIconsTest {
 private static final TvEffectsController.EffectsMode FULL=
  TvEffectsController.EffectsMode.FULL;
 private static final TvEffectsController.EffectsMode SOFT=
  TvEffectsController.EffectsMode.SOFT;
 private static final TvEffectsController.EffectsMode OFF=
  TvEffectsController.EffectsMode.OFF;

 @Test public void thunderstormIsStormWithBoltNotRain(){
  long at=System.currentTimeMillis();
  for(String key:new String[]{"Thunderstorms","StrongStorms",
      "ScatteredThunderstorms","IsolatedThunderstorms"})
   assertEquals(key,BroadcastIcons.Icon.STORM,
    BroadcastIcons.conditionIcon(key,at));
  assertEquals(BroadcastIcons.Icon.RAIN,
   BroadcastIcons.conditionIcon("Rain",at));
  assertEquals(BroadcastIcons.Icon.RAIN,
   BroadcastIcons.conditionIcon("HeavyRain",at));
  assertEquals(BroadcastIcons.Icon.HAIL,
   BroadcastIcons.conditionIcon("Hail",at));
 }

 @Test public void noCycleCanStrobe(){
  int[] kinds={BroadcastIcons.Icon.RAIN,BroadcastIcons.Icon.STORM,
   BroadcastIcons.Icon.HAIL,BroadcastIcons.Icon.SUN,
   BroadcastIcons.Icon.QUAKE,BroadcastIcons.Icon.TSUNAMI,
   BroadcastIcons.Icon.MARKET,BroadcastIcons.Icon.SATELLITE,
   BroadcastIcons.Icon.VOICE,BroadcastIcons.Icon.SUMMARY,
   BroadcastIcons.Icon.ALERT_SEVERE,BroadcastIcons.Icon.ALERT_EXTREME};
  for(int kind:kinds)
   assertTrue("cycle >= 1.2s for kind "+kind,
    BroadcastIcons.cycleMs(kind)>=1200);
 }

 @Test public void offAlwaysRestsInFinalState(){
  for(long elapsed:new long[]{0,500,5000,60000})
   assertEquals(-1f,BroadcastIcons.cyclePhase(
    BroadcastIcons.Icon.STORM,elapsed,0,OFF),0f);
  assertEquals(0f,BroadcastIcons.alertPulse(true,5000,0,OFF),0f);
  assertEquals(0f,BroadcastIcons.alertPulse(false,5000,0,OFF),0f);
 }

 @Test public void softPlaysOneGestureThenRests(){
  long cycle=BroadcastIcons.cycleMs(BroadcastIcons.Icon.RAIN);
  assertTrue(BroadcastIcons.cyclePhase(
   BroadcastIcons.Icon.RAIN,cycle/2,0,SOFT)>=0f);
  assertEquals(-1f,BroadcastIcons.cyclePhase(
   BroadcastIcons.Icon.RAIN,cycle,0,SOFT),0f);
  assertEquals(-1f,BroadcastIcons.cyclePhase(
   BroadcastIcons.Icon.RAIN,cycle*3,0,SOFT),0f);
  // FULL keeps looping past the first gesture.
  assertTrue(BroadcastIcons.cyclePhase(
   BroadcastIcons.Icon.RAIN,cycle*3+100,0,FULL)>=0f);
 }

 @Test public void criticalBornLegibleBeforeSettle(){
  // Before settleMs the icon rests in the final state, in every mode.
  assertEquals(-1f,BroadcastIcons.cyclePhase(
   BroadcastIcons.Icon.ALERT_EXTREME,1000,3350,FULL),0f);
  assertEquals(0f,BroadcastIcons.alertPulse(true,1000,3350,FULL),0f);
  assertEquals(0f,BroadcastIcons.alertPulse(false,1000,3350,FULL),0f);
  assertTrue(BroadcastIcons.alertPulse(true,3350+1100,3350,FULL)>0f);
 }

 @Test public void extremeBreathesStrongerAndMoreOftenThanSevere(){
  // Shorter cycle: extreme returns sooner.
  assertTrue(BroadcastIcons.cycleMs(BroadcastIcons.Icon.ALERT_EXTREME)
   <BroadcastIcons.cycleMs(BroadcastIcons.Icon.ALERT_SEVERE));
  // At the same instant after settle, extreme pulse leads severe.
  float extreme=BroadcastIcons.alertPulse(true,1100,0,FULL);
  float severe=BroadcastIcons.alertPulse(false,1100,0,FULL);
  assertTrue(extreme>severe);
  // Both are slow ramps bounded by 1: never a strobe.
  for(long t=0;t<20000;t+=50){
   assertTrue(BroadcastIcons.alertPulse(true,t,0,FULL)<=1f);
   assertTrue(BroadcastIcons.alertPulse(false,t,0,FULL)<=1f);
  }
 }
}
