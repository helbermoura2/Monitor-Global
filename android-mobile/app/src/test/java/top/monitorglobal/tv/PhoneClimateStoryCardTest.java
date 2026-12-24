package top.monitorglobal.tv;

import org.junit.Test;
import static org.junit.Assert.*;

/** The climate story card must stay story-sized for EventShareCard. */
public class PhoneClimateStoryCardTest {
 @Test public void storyCardIs1080x1920(){
  assertEquals(1080,PhoneClimateStoryCard.WIDTH);
  assertEquals(1920,PhoneClimateStoryCard.HEIGHT);
 }
}
