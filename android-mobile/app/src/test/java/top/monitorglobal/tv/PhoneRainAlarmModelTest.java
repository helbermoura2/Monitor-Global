package top.monitorglobal.tv;

import static org.junit.Assert.*;
import java.util.Arrays;
import org.junit.Test;

public class PhoneRainAlarmModelTest {
 private static PhoneRainAlarmModel.Grid grid(int centerX,int centerY,int radius,int dbz){
  int size=81;
  int[] values=new int[size*size];
  Arrays.fill(values,PhoneRainAlarmModel.MISSING);
  for(int row=0;row<size;row++)for(int col=0;col<size;col++){
   int x=(col-40)*2,y=(40-row)*2;
   if(Math.hypot(x-centerX,y-centerY)<=radius)values[row*size+col]=dbz;
  }
  return new PhoneRainAlarmModel.Grid(size,size,2,-80,80,values);
 }

 @Test public void nearestIntensityAreaMotionAndEtaAreDerivedFromEcho(){
  // Echo starts west/southwest and moves east/north-east towards the centre.
  PhoneRainAlarmModel.Grid older=grid(-32,-14,10,35);
  PhoneRainAlarmModel.Grid latest=grid(-24,-6,10,35);
  PhoneRainAlarmModel.Result result=PhoneRainAlarmModel.analyze(latest,older,20,false);
  assertTrue(result.echoFound);
  assertFalse(result.rainNow);
  assertTrue(result.nearestKm>=10&&result.nearestKm<=18);
  assertEquals("sudoeste",PhoneRainAlarmModel.bearingTo(result.nearestXKm,result.nearestYKm));
  assertTrue(result.intensityScore>=5&&result.intensityScore<=7);
  assertTrue(result.areaFraction>0&&result.areaFraction<0.2);
  assertTrue(result.areaScore>=1);
  assertNotNull(result.motion);
  assertTrue(result.motion.speedKmh>20&&result.motion.speedKmh<35);
  assertEquals("nordeste",PhoneRainAlarmModel.cardinal(result.motion.headingDeg));
  assertNotNull(result.etaMinutes);
  assertTrue(result.etaMinutes>10&&result.etaMinutes<70);
  assertTrue(result.qualifiesForAlarm());
 }

 @Test public void noEchoNeverInventsRainOrEta(){
  PhoneRainAlarmModel.Result result=PhoneRainAlarmModel.analyze(
   grid(200,200,1,50),grid(200,200,1,50),20,false);
  assertFalse(result.echoFound);
  assertFalse(result.rainNow);
  assertNull(result.motion);
  assertNull(result.etaMinutes);
  assertFalse(result.qualifiesForAlarm());
 }

 @Test public void echoMovingAwayHasNoArrivalEstimate(){
  PhoneRainAlarmModel.Grid older=grid(-24,0,10,40);
  PhoneRainAlarmModel.Grid latest=grid(-32,0,10,40);
  PhoneRainAlarmModel.Result result=PhoneRainAlarmModel.analyze(latest,older,20,false);
  assertTrue(result.echoFound);
  assertNotNull(result.motion);
  assertEquals("oeste",PhoneRainAlarmModel.cardinal(result.motion.headingDeg));
  assertNull(result.etaMinutes);
  assertFalse(result.qualifiesForAlarm());
 }

 @Test public void rainOverPlaceQualifiesImmediately(){
  PhoneRainAlarmModel.Result result=PhoneRainAlarmModel.analyze(grid(0,0,8,30),null,0,false);
  assertTrue(result.rainNow);
  assertEquals(0,result.etaMinutes,0);
  assertTrue(result.qualifiesForAlarm());
 }

 @Test public void distanceIsRoundedWithoutFalsePrecision(){
  assertEquals("a menos de 5 km",PhoneRainAlarmModel.distanceText(3.2));
  assertEquals("a cerca de 20 km",PhoneRainAlarmModel.distanceText(20.3));
  assertEquals("a cerca de 25 km",PhoneRainAlarmModel.distanceText(23.1));
 }

 @Test public void notificationPolicyDeduplicatesEpisodeAndAllowsRainStart(){
  PhoneRainAlarmModel.Result approaching=PhoneRainAlarmModel.analyze(
   grid(-24,-6,10,35),grid(-32,-14,10,35),20,false);
  long now=1_800_000_000_000L;
  assertTrue(PhoneRainAlarmModel.shouldNotify(approaching,now,0,0,Double.NaN,null,0,false));
  assertFalse(PhoneRainAlarmModel.shouldNotify(approaching,now+10*60000L,now,now,
   approaching.nearestKm,approaching.etaMinutes,approaching.intensityScore,false));
  assertFalse(PhoneRainAlarmModel.shouldNotify(approaching,now+40*60000L,now,now,
   approaching.nearestKm,approaching.etaMinutes,approaching.intensityScore,false));
  PhoneRainAlarmModel.Result started=PhoneRainAlarmModel.analyze(grid(0,0,8,35),null,0,false);
  assertTrue(PhoneRainAlarmModel.shouldNotify(started,now+10*60000L,now,now,
   approaching.nearestKm,approaching.etaMinutes,approaching.intensityScore,false));
 }
}
