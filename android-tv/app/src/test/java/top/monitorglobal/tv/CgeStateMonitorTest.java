package top.monitorglobal.tv;
import org.json.*;import org.junit.Test;import static org.junit.Assert.*;
public class CgeStateMonitorTest {
 private JSONArray states()throws Exception{
  return new JSONArray()
   .put(new JSONObject().put("kind","alagamento")
    .put("area","Subprefeitura de Penha").put("level","alerta")
    .put("since","16h57"))
   .put(new JSONObject().put("kind","alagamento")
    .put("area","Zona Leste").put("level","atencao").put("since","15h06"))
   .put(new JSONObject().put("kind","temperatura")
    .put("area","São Paulo (cidade toda)").put("level","atencao")
    .put("since","08h10 de 21/12"));
 }
 @Test public void titleUsesHighestOfficialState()throws Exception{
  assertEquals("CGE · ALERTA para alagamentos em São Paulo",
   CgeStateMonitor.title(states()));
 }
 @Test public void detailGroupsAreasByStateWithSince()throws Exception{
  String detail=CgeStateMonitor.detail(states());
  assertTrue(detail.contains("ALERTA: Subprefeitura de Penha · desde 16h57"));
  assertTrue(detail.contains("ATENÇÃO: Zona Leste · desde 15h06"));
  assertTrue(detail.contains("altas temperaturas"));
  assertTrue(detail.contains("Fonte: CGE"));
 }
 @Test public void narrationSpeaksCityAndAreas()throws Exception{
  String narration=CgeStateMonitor.narration(states());
  assertTrue(narration.contains("São Paulo"));
  assertTrue(narration.contains("Subprefeitura de Penha"));
  assertTrue(narration.contains("CGE da Prefeitura de São Paulo"));
 }
 @Test public void narrationFitsNeuralVoiceCap()throws Exception{
  JSONArray many=new JSONArray();
  for(int i=0;i<40;i++)many.put(new JSONObject()
   .put("kind","alagamento")
   .put("area","Subprefeitura de Nome Bem Comprido "+i)
   .put("level","alerta").put("since","16h57"));
  String narration=CgeStateMonitor.narration(many);
  assertTrue(narration.length()<=400);
  assertTrue(narration.contains("outras áreas na tarja"));
  assertTrue(narration.contains("CGE da Prefeitura de São Paulo"));
 }
 @Test public void observationOnlyTitleIsReturnToObservation()throws Exception{
  JSONArray only=new JSONArray().put(new JSONObject()
   .put("kind","alagamento").put("area","Zona Norte")
   .put("level","observacao").put("since",""));
  assertEquals("CGE · São Paulo volta à observação",
   CgeStateMonitor.title(only));
 }
}
