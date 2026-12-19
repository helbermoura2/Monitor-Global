package top.monitorglobal.tv;

import org.json.JSONArray;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

/**
 * Frame de radar civil na lateral do L: o escopo sai das sedes da
 * area do CAP. Regressao de 2026-12-16 (alerta EXTREMO real Salto/
 * Itu/Cabreuva, foto do Helber): a area truncada "..., Itu/SP +3"
 * derrubava o escopo inteiro e a lateral ficava so com texto.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk=35)
public class CivilRadarScopeTest {
 private static JSONArray catalogue()throws Exception{
  return new JSONArray()
   .put(city("Araçariguama","SP",-47.06,-23.44))
   .put(city("Cabreúva","SP",-47.14,-23.31))
   .put(city("Indaiatuba","SP",-47.21,-23.09))
   .put(city("Itu","SP",-47.30,-23.26))
   .put(city("Salto","SP",-47.29,-23.20))
   .put(city("São Paulo","SP",-46.63,-23.55))
   .put(city("São Caetano do Sul","SP",-46.55,-23.62))
   .put(city("Cabeceira Grande","MG",-46.86,-16.03))
   .put(city("Riachinho","MG",-46.03,-16.23));
 }
 private static JSONArray city(String name,String uf,double lon,double lat)
    throws Exception{
  return new JSONArray().put("0").put(name).put(uf).put(lon).put(lat);
 }

 @Test public void truncatedSeatListStillScopesRadar()throws Exception{
  // Area real do alerta 204096/2026 em data/defesa-civil-br.json.
  InfraredPlan.Scope scope=StormLocation.civilScope(catalogue(),
   "Sedes na área CAP: Araçariguama/SP, Cabreúva/SP, Indaiatuba/SP, Itu/SP +3");
  assertNotNull(scope);
  assertEquals("SP",scope.name);
  assertTrue(scope.west<-47.30&&scope.east>-47.06);
  assertTrue(scope.south<-23.44&&scope.north>-23.09);
 }

 @Test public void untruncatedAndPlainSeatListsScope()throws Exception{
  assertNotNull(StormLocation.civilScope(catalogue(),
   "Sedes na área CAP: São Caetano do Sul/SP, São Paulo/SP"));
  InfraredPlan.Scope mg=StormLocation.civilScope(catalogue(),
   "Cabeceira Grande/MG, Riachinho/MG");
  assertNotNull(mg);
  assertEquals("MG",mg.name);
 }

 @Test public void joinedDescriptionsAndCutTokensDoNotKillScope()
    throws Exception{
  // Descricoes juntas com "; " e corte de 350 chars do updater.
  assertNotNull(StormLocation.civilScope(catalogue(),
   "Sedes na área CAP: Itu/SP, Salto/SP +12; Região de Sorocaba"));
  assertNotNull(StormLocation.civilScope(catalogue(),
   "Sedes na área CAP: Itu/SP, Cabre"));
 }

 @Test public void civilScopeIsPortraitForColumnBox()throws Exception{
  // Foto beta117 (civil MG): escopo apertado renderizava
  // 1024x972 e sobrava preto na caixa portrait 205x282 da
  // coluna. O escopo civil nasce expandido no aspecto da caixa,
  // sem cortar cidade nenhuma do aviso.
  InfraredPlan.Scope mg=StormLocation.civilScope(catalogue(),
   "Cabeceira Grande/MG, Riachinho/MG");
  assertNotNull(mg);
  assertEquals(1409,mg.height);
  assertEquals(205d/282d,(double)InfraredPlan.WIDTH/mg.height,0.001);
  assertTrue(mg.west<-46.86&&mg.east>-46.03);
  assertTrue(mg.south<-16.23&&mg.north>-16.03);
 }

 @Test public void noKnownSeatOrMixedUfStaysWithoutScope()
    throws Exception{
  assertNull(StormLocation.civilScope(catalogue(),""));
  assertNull(StormLocation.civilScope(catalogue(),null));
  assertNull(StormLocation.civilScope(catalogue(),
   "Região metropolitana"));
  assertNull(StormLocation.civilScope(catalogue(),
   "Sedes na área CAP: Itu/SP, Riachinho/MG"));
 }
}
