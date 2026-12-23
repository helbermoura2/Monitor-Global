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

 @Test public void cgeJsonCarriesStructuredStates()throws Exception{
  String json=CgeStateMonitor.cgeJson(
   "CGE · ALERTA para alagamentos em São Paulo",states(),
   1700000000000L);
  JSONObject parsed=new JSONObject(json);
  assertEquals(1700000000000L,parsed.getLong("consultedAt"));
  JSONArray states=parsed.getJSONArray("states");
  assertEquals(3,states.length());
  assertEquals("alerta",states.getJSONObject(0).getString("level"));
  assertEquals("16h57",states.getJSONObject(0).getString("since"));
  assertEquals("temperatura",
   states.getJSONObject(2).getString("kind"));
  // O core relê o mesmo JSON sem perder área nem estado.
  CgeStates core=CgeStates.fromJson(json);
  assertNotNull(core);
  assertEquals("CGE · ALERTA",core.headline());
 }
 @Test public void cgeJsonTravelsSanitizedWithoutFakeValidity()
     throws Exception{
  MosaicoEventDetails details=new MosaicoEventDetails();
  details.infoKind="cge";
  details.cgeJson=CgeStateMonitor.cgeJson(
   "CGE · ALERTA para alagamentos em São Paulo",states(),0);
  // Validade honesta: ausencia, nunca o fim do slot de 15 s.
  details.validUntilEpochMs=0;
  MosaicoEventDetails clean=details.sanitized();
  assertEquals("cge",clean.infoKind);
  assertTrue(clean.cgeJson.contains("Subprefeitura de Penha"));
  assertEquals(0,clean.validUntilEpochMs);
  details.cgeJson="lixo sem json";
  assertEquals("",details.sanitized().cgeJson);
 }
}
