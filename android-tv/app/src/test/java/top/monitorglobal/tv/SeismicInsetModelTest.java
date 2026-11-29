package top.monitorglobal.tv;
import org.junit.Test;
import static org.junit.Assert.*;
public class SeismicInsetModelTest {
 private Alert event(double m){Alert a=new Alert("demo","earthquake","v1","M6,7","", "earthquake",1,1,false);a.magnitude=m;a.depth=191;a.originLatitude=53.67;a.originLongitude=158.22;return a;}
 @Test public void yelizovoModelHasWeakAndLightBands(){
  Alert a=event(6.7);double iii=SeismicInsetModel.extent(a.magnitude,a.depth,2.1),iv=SeismicInsetModel.extent(a.magnitude,a.depth,5);
  assertTrue(iii>iv&&iv>0);assertEquals(0,SeismicInsetModel.extent(a.magnitude,a.depth,11),0);
 }
 @Test public void pairedTsunamiNeverGetsStandaloneMap(){
  Alert a=event(6.7);assertEquals(25000,SeismicInsetModel.tail(a));
  a.companion=new Alert("tsunami","tsunami","v1","tsunami","","warning",1,1,true);
  assertEquals(0,SeismicInsetModel.tail(a));assertEquals(0,SeismicInsetModel.tail(a.companion));
 }
 @Test public void mapProgressDoesNotResetAtStripEnd(){
  float before=SeismicInsetModel.progress(14999,15000,25000),after=SeismicInsetModel.progress(15001,15000,25000);
  assertTrue(before>0&&after>=before&&after<1);assertEquals(1,SeismicInsetModel.progress(37000,15000,25000),0);
 }
 @Test public void durationsAndInvalidCoordinates(){
  assertEquals(15000,SeismicInsetModel.tail(event(5.5)));assertEquals(35000,SeismicInsetModel.tail(event(7.2)));assertEquals(45000,SeismicInsetModel.tail(event(8.2)));
  Alert invalid=event(6);invalid.depth=Double.NaN;assertEquals(0,SeismicInsetModel.tail(invalid));
 }
}
