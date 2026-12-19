package top.monitorglobal.tv;

import static org.junit.Assert.*;
import org.junit.Test;

/**
 * Regressão do EXTREMO repetindo na TV a cada ~1 min: a
 * acessibilidade relê a notificação com o chrome volátil
 * ("Google · 8 minutos atrás Recolher ...") e UUID novo, e o
 * dedupe por UUID deixava cada releitura entrar. O fingerprint do
 * conteúdo substantivo é o mesmo em todas as releituras e só é
 * marcado na exibição confirmada.
 */
public class CivilPhoneDedupeTest {
 private static final String BODY=
  "Alerta extremo Defesa Civil: Chuva muito forte nas Zonas Sul e Oeste de Sao Paulo. "
   +"Tem raios, vento e condicao para granizo. Atinge municipios vizinhos. "
   +"Abrigue-se e ligue 199.";

 private static String reread(int minutesAgo){
  String when=minutesAgo==0?"agora mesmo"
   :minutesAgo==1?"1 minuto atrás":minutesAgo+" minutos atrás";
  return "Google · "+when+" Recolher "+BODY;
 }

 @Test public void replayZeroToEightMinutesIsOneAlert(){
  String fingerprint=CellBroadcastText.fingerprint("Extreme",reread(0));
  String stored="";
  int displays=0;
  for(int minute=0;minute<=8;minute++){
   String text=reread(minute);
   // Texto exibido limpo do chrome em todas as releituras.
   assertEquals(BODY,CellBroadcastText.clean(text));
   String current=CellBroadcastText.fingerprint("Extreme",text);
   assertEquals("minuto "+minute,fingerprint,current);
   if(CivilPhoneShownFingerprints.contains(stored,current))continue;
   displays++;
   // Marca só na exibição confirmada (o onDisplayed da TV).
   stored=CivilPhoneShownFingerprints.remember(stored,current);
  }
  assertEquals(1,displays);
 }

 @Test public void firstCaptureAlreadyOldShowsOnceAndNeverLost(){
  // Primeira captura já com 8 minutos: mostra uma vez, não é
  // suprimida pela idade do chrome; as releituras seguintes, não.
  String stored="";
  int displays=0;
  for(int minute:new int[]{8,9,10}){
   String current=CellBroadcastText.fingerprint("Extreme",reread(minute));
   if(CivilPhoneShownFingerprints.contains(stored,current))continue;
   displays++;
   stored=CivilPhoneShownFingerprints.remember(stored,current);
  }
  assertEquals(1,displays);
  // Sem exibição confirmada nada é marcado: volta na próxima
  // consulta em vez de se perder.
  String pending=CellBroadcastText.fingerprint("Extreme",reread(3));
  assertFalse(CivilPhoneShownFingerprints.contains("",pending));
  assertFalse(CivilPhoneShownFingerprints.contains("",pending));
 }

 @Test public void chromeVariantsShareFingerprint(){
  String fingerprint=CellBroadcastText.fingerprint("Extreme",BODY);
  String[] variants={
   "Google · há 3 minutos Expandir "+BODY,
   "Google 4 min atrás Recolher "+BODY,
   "Recolher Google · 5 minutos atrás "+BODY,
   "14:33 · Google · 6 minutos atrás "+BODY+" Dispensar",
   BODY+" · Google · 7 minutos atrás",
   "Alerta extremo "+BODY,
   "Alerta de emergência "+BODY,
   // Caixa/acento da captura não mudam a identidade.
   BODY.replace("Sao Paulo","São Paulo").replace("condicao","condição"),
  };
  for(String variant:variants)
   assertEquals(variant,fingerprint,
    CellBroadcastText.fingerprint("Extreme",variant));
 }

 @Test public void distinctSevereExtremeAndTextEnter(){
  String extreme=CellBroadcastText.fingerprint("Extreme",reread(8));
  // Mesmo texto como severo é outro aviso: entra também.
  assertNotEquals(extreme,CellBroadcastText.fingerprint("Severe",reread(8)));
  // Texto substantivo distinto (outra zona, outro telefone) entra.
  assertNotEquals(extreme,CellBroadcastText.fingerprint("Extreme",
   reread(8).replace("Sul e Oeste","Norte e Leste")));
  assertNotEquals(extreme,CellBroadcastText.fingerprint("Extreme",
   reread(8).replace("199","193")));
  // Duração no meio do corpo é conteúdo, não chrome de borda.
  assertNotEquals(
   CellBroadcastText.fingerprint("Severe",
    "Defesa Civil: Chuva forte ha 2 horas em Sao Paulo. Abrigue-se."),
   CellBroadcastText.fingerprint("Severe",
    "Defesa Civil: Chuva forte ha 3 horas em Sao Paulo. Abrigue-se."));
  // E o severo distinto não é bloqueado pelo extremo já exibido.
  String stored=CivilPhoneShownFingerprints.remember("",extreme);
  assertFalse(CivilPhoneShownFingerprints.contains(stored,
   CellBroadcastText.fingerprint("Severe",reread(8))));
 }

 @Test public void cleanKeepsSubstantiveTextAndHelpsLocality(){
  assertEquals(BODY,CellBroadcastText.clean(BODY));
  assertEquals("Zonas Sul e Oeste de São Paulo",
   CellBroadcastLocality.extract(reread(8)));
  assertEquals("",CellBroadcastText.clean(null));
  assertEquals("",CellBroadcastText.clean("Google · 8 minutos atrás Recolher"));
 }

 @Test public void shownFingerprintsAreBoundedAndOrdered(){
  String stored="";
  for(int i=0;i<CivilPhoneShownFingerprints.MAX_REMEMBERED+5;i++)
   stored=CivilPhoneShownFingerprints.remember(stored,
    CellBroadcastText.fingerprint("Extreme",BODY+" "+i));
  assertEquals(CivilPhoneShownFingerprints.MAX_REMEMBERED,
   stored.split(",").length);
  // O mais recente fica; lixo persistido não quebra a leitura.
  assertTrue(CivilPhoneShownFingerprints.contains(stored,
   CellBroadcastText.fingerprint("Extreme",
    BODY+" "+(CivilPhoneShownFingerprints.MAX_REMEMBERED+4))));
  assertFalse(CivilPhoneShownFingerprints.contains("lixo,,xyz",
   CellBroadcastText.fingerprint("Extreme",BODY)));
 }
}
