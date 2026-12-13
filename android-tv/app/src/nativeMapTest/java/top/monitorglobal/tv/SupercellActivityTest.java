package top.monitorglobal.tv;

import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=35, qualifiers="w1280dp-h720dp-land-hdpi")
public class SupercellActivityTest {
 @Test public void historicalMarkersStayOutOfTheLiveView(){
  try(var controller=Robolectric.buildActivity(SupercellActivity.class).setup()){
   View content=controller.get().findViewById(android.R.id.content);
   assertNotNull(find(content,"AO VIVO · DADOS INSUFICIENTES"));
   assertFalse(find(content,"Próximo ponto").isEnabled());

   find(content,"Replay histórico").performClick();
   assertNotNull(find(content,"REPLAY HISTÓRICO · 1/2"));
   assertNotNull(find(content,"Campinas – SP"));
   find(content,"Próximo ponto").performClick();
   assertNotNull(find(content,"REPLAY HISTÓRICO · 2/2"));
   assertNotNull(find(content,"Morungaba – SP"));

   find(content,"Ao vivo").performClick();
   assertNotNull(find(content,"AO VIVO · DADOS INSUFICIENTES"));
   assertNull(find(content,"Morungaba – SP"));
   assertFalse(find(content,"Próximo ponto").isEnabled());
  }
 }

 private static View find(View view,String text){
  if(view instanceof TextView&&text.contentEquals(((TextView)view).getText()))return view;
  if(view instanceof ViewGroup){
   ViewGroup group=(ViewGroup)view;
   for(int i=0;i<group.getChildCount();i++){
    View match=find(group.getChildAt(i),text);
    if(match!=null)return match;
   }
  }
  return null;
 }
}
