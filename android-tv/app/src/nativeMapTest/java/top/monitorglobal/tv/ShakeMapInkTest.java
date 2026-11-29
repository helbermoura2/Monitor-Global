package top.monitorglobal.tv;
import org.junit.Test;
import static org.junit.Assert.*;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
@RunWith(RobolectricTestRunner.class) @Config(sdk=35)
public class ShakeMapInkTest {
 @Test public void opacityFadesAtCoverageBoundaryAndPreservesHue(){
  ShakeMapGrid g=new ShakeMapGrid(-50,-40,-30,-20,2,2,new float[]{4,4,4,4},1);
  int color=SeismicInsetModel.mmiColor(4);
  int center=MapInset.officialInk(color,g,-45,-25),edge=MapInset.officialInk(color,g,-50,-25);
  assertEquals(color&0xffffff,center&0xffffff);
  assertTrue(center>>>24>0);assertTrue(center>>>24<color>>>24);
  assertEquals(0,edge>>>24);assertEquals(0,MapInset.officialInk(color,g,-51,-25)>>>24);
  assertTrue(MapInset.officialInk(color,g,-49.6,-25)>>>24<center>>>24);
 }
}
