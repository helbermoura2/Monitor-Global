package top.monitorglobal.tv;

import org.junit.Test;
import java.time.*;
import static org.junit.Assert.*;

/**
 * Premium animated icons: storm/fog/partly keep their own glyph, every
 * motion stays inside the icon box, the bolt is a ramp (never strobe)
 * and extreme pulses one clear step stronger than severe.
 */
public class PhoneIconsTest {
 private long brazil(int hour){
  return ZonedDateTime.of(2026,11,15,hour,0,0,0,ZoneId.of("America/Sao_Paulo"))
   .toInstant().toEpochMilli();
 }

 @Test public void stormAndFogNeverFallBackToRainOrCloud(){
  long day=brazil(12);
  assertEquals(PhoneIcons.STORM,PhoneIcons.condition("Thunderstorms",day));
  assertEquals(PhoneIcons.STORM,PhoneIcons.condition("StrongStorms",day));
  assertEquals(PhoneIcons.FOG,PhoneIcons.condition("Fog",day));
  assertEquals(PhoneIcons.RAIN,PhoneIcons.condition("Rain",day));
  assertEquals(PhoneIcons.STORM,PhoneClimateForecast.icon(95,day));
  assertEquals(PhoneIcons.HAIL,PhoneClimateForecast.icon(96,day));
  assertEquals(PhoneIcons.HAIL,PhoneClimateForecast.icon(99,day));
  assertEquals(PhoneIcons.FOG,PhoneClimateForecast.icon(45,day));
  assertEquals(PhoneIcons.FOG,PhoneClimateForecast.icon(48,day));
  assertEquals(PhoneIcons.RAIN,PhoneClimateForecast.icon(82,day));
  assertEquals(PhoneIcons.SNOW,PhoneClimateForecast.icon(71,day));
  assertEquals(PhoneIcons.CLOUD,PhoneClimateForecast.icon(3,day));
  assertEquals(PhoneIcons.UNKNOWN,PhoneClimateForecast.icon(-1,day));
 }

 @Test public void partlyCloudyKeepsSunOrMoonWithTheCloud(){
  assertEquals(PhoneIcons.PARTLY,PhoneIcons.condition("PartlyCloudy",brazil(12)));
  assertEquals(PhoneIcons.PARTLY_NIGHT,PhoneIcons.condition("PartlyCloudy",brazil(2)));
  assertEquals(PhoneIcons.PARTLY,PhoneClimateForecast.icon(1,brazil(12)));
  assertEquals(PhoneIcons.PARTLY,PhoneClimateForecast.icon(2,brazil(12)));
  assertEquals(PhoneIcons.PARTLY_NIGHT,PhoneClimateForecast.icon(2,brazil(2)));
  assertEquals(PhoneIcons.SUN,PhoneClimateForecast.icon(0,brazil(12)));
  assertEquals(PhoneIcons.MOON,PhoneClimateForecast.icon(0,brazil(2)));
 }

 @Test public void boltIsASlowRampNeverAStrobe(){
  float previous=PhoneIcons.boltAlpha(0f);
  assertTrue(previous>=.3f);
  for(int step=1;step<=200;step++){
   float alpha=PhoneIcons.boltAlpha(step/200f);
   assertTrue(alpha>=.3f&&alpha<=1f);
   // At most a gentle change per 1/200 of the cycle: no flash frames.
   assertTrue(Math.abs(alpha-previous)<=.02f);
   previous=alpha;
  }
  assertEquals(1f,PhoneIcons.boltAlpha(.45f),.001f);
 }

 @Test public void extremePulsesStrongerThanSevereAndBothStayInTheBox(){
  float severePeak=0,extremePeak=0;
  for(int step=0;step<=100;step++){
   float phase=step/100f;
   float severe=PhoneIcons.pulseScale(PhoneIcons.SEVERE,phase);
   float extreme=PhoneIcons.pulseScale(PhoneIcons.EXTREME,phase);
   assertTrue(severe>=1f&&severe<=1.03f);
   assertTrue(extreme>=1f&&extreme<=1.07f);
   assertTrue(extreme>=severe);
   severePeak=Math.max(severePeak,severe);
   extremePeak=Math.max(extremePeak,extreme);
  }
  assertTrue(extremePeak>severePeak+.03f);
 }

 @Test public void everyMotionStaysInsideTheIconBox(){
  for(int step=0;step<=100;step++){
   float phase=step/100f;
   for(int i=0;i<3;i++){
    assertTrue(PhoneIcons.dropY(phase,i)>=17f&&PhoneIcons.dropY(phase,i)<=23f);
    assertTrue(PhoneIcons.dropAlpha(phase,i)>=0f&&PhoneIcons.dropAlpha(phase,i)<=1f);
    assertTrue(PhoneIcons.hailY(phase,i)>=17f&&PhoneIcons.hailY(phase,i)<=23f);
    assertTrue(Math.abs(PhoneIcons.fogOffset(phase,i))<=1.3f);
   }
   for(int i=0;i<2;i++){
    assertTrue(PhoneIcons.ringRadius(phase,i)>=2f&&PhoneIcons.ringRadius(phase,i)<=10.5f);
    assertTrue(PhoneIcons.ringAlpha(phase,i)>=0f&&PhoneIcons.ringAlpha(phase,i)<=1f);
   }
   assertTrue(Math.abs(PhoneIcons.rayAngle(phase))<=11f);
   assertTrue(Math.abs(PhoneIcons.cloudDrift(phase))<=.8f);
  }
 }

 @Test public void phaseWrapsAndRestPoseIsComplete(){
  assertEquals(0f,PhoneIcons.phaseAt(PhoneIcons.RAIN,0),.001f);
  assertEquals(PhoneIcons.phaseAt(PhoneIcons.RAIN,900),
   PhoneIcons.phaseAt(PhoneIcons.RAIN,900+PhoneIcons.cycleMillis(PhoneIcons.RAIN)),.001f);
  // Rest pose shows the bolt lit, so reduced motion never hides the storm.
  assertEquals(1f,PhoneIcons.boltAlpha(PhoneIcons.restPhase(PhoneIcons.STORM)),.001f);
  assertTrue(PhoneIcons.cycleMillis(PhoneIcons.STORM)>=2000);
  assertTrue(PhoneIcons.cycleMillis(PhoneIcons.SEVERE)>=2000);
 }
}
