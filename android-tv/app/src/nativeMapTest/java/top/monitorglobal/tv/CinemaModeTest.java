package top.monitorglobal.tv;

import android.content.Context;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowSettings;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class) @Config(sdk=35,qualifiers="w1280dp-h720dp-land")
public class CinemaModeTest {
 private Alert alert(String kind,double magnitude){
  Alert a=new Alert("test",kind,"1","Teste","","",1,1,true);
  a.magnitude=magnitude;
  return a;
 }
 @Test public void onlyLiveM6PlusAndRelayedCellBroadcastKeepTheirOverlays(){
  Context c=RuntimeEnvironment.getApplication();
  ShadowSettings.setCanDrawOverlays(true);
  Prefs.get(c).edit().clear().commit();
  Banner banner=new Banner(c);
  try{
   assertTrue(banner.showVoiceStatus("BOLETIM","Detalhes",15000,null));
   Prefs.get(c).edit().putBoolean(CinemaMode.PREF,true).commit();
   assertTrue(banner.applyCinemaMode());
   assertNull(banner.activeView());
   assertFalse(banner.showVoiceStatus("BOLETIM","Detalhes",15000,null));
   assertFalse(banner.show(alert("earthquake",5.9),false,false));
   assertFalse(banner.show(alert("tsunami",7.0),false,false));
   assertFalse(banner.show(alert("earthquake",Double.NaN),false,false));
   assertFalse(banner.show(alert("earthquake",6.0),false,true));
   assertTrue(banner.show(alert("earthquake",6.0),false,false));
   assertFalse(banner.applyCinemaMode());
   DefesaCivilSp.Notice notice=new DefesaCivilSp.Notice("cap","São Paulo","Alerta de teste do cenário","Severe",1,2);
   assertFalse(banner.showCivilAlert(notice,15000,null));
   assertFalse(banner.showCivilPhone(notice,15000,null,true));
   assertTrue(banner.showCivilPhone(notice,15000,null,false));
   assertFalse(banner.applyCinemaMode());
   Prefs.get(c).edit().putBoolean(CinemaMode.PREF,false).commit();
   assertTrue(banner.showCivilAlert(notice,15000,null));
   Prefs.get(c).edit().putBoolean(CinemaMode.PREF,true).commit();
   // Fila serial: o M6 permitido termina o tempo inteiro; o civil
   // enfileirado nao atropela nem e exibido no cinema.
   assertFalse(banner.applyCinemaMode());
   assertNotNull(banner.activeView());
   Prefs.get(c).edit().putBoolean(CinemaMode.PREF,false).commit();
   assertTrue(banner.showVoiceStatus("BOLETIM","Detalhes",15000,null));
  }finally{banner.forceHide();Prefs.get(c).edit().clear().commit();}
 }
}
