package top.monitorglobal.tv;

import org.junit.Test;
import static org.junit.Assert.*;

/** The climate story card must stay story-sized for EventShareCard. */
public class PhoneClimateStoryCardTest {
 @Test public void storyCardIs1080x1920(){
  assertEquals(1080,PhoneClimateStoryCard.WIDTH);
  assertEquals(1920,PhoneClimateStoryCard.HEIGHT);
 }
 @Test public void modelDrizzleWithoutAmountDoesNotAssertDrizzle(){
  PhoneClimateForecast.Current sunny=new PhoneClimateForecast.Current(0,35,36,32,7.7,51,0.0,20);
  assertEquals("Poucas nuvens",PhoneClimateForecast.currentLabel(sunny));
  PhoneClimateForecast.Current wet=new PhoneClimateForecast.Current(0,22,22,90,5,51,0.4,95);
  assertEquals("Garoa",PhoneClimateForecast.currentLabel(wet));
  PhoneClimateForecast.Current cached=new PhoneClimateForecast.Current(0,35,36,32,7.7,51,Double.NaN,Double.NaN);
  assertEquals("Possibilidade de garoa",PhoneClimateForecast.currentLabel(cached));
 }
}
