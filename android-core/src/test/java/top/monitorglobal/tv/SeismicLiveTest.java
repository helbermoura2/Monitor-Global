package top.monitorglobal.tv;

import static org.junit.Assert.*;
import org.junit.Test;

/**
 * Sismo vivo premium no L (2026-12-18): tempo inteiro
 * slot+tail, ticker sem id interno, REPLAY uma vez sem
 * "NOVO SISMO", bandeira pelo pais real e gramatica de
 * animacao continua do corpo. Matematica/texto puros.
 */
public class SeismicLiveTest {
 private static Alert quake(String id,String title,double magnitude){
  Alert a=new Alert(id,"earthquake","v",title,
   "Profundidade: 10 km · GEOFON","earthquake",
   1800000000000L,1800000000000L,true);
  a.magnitude=magnitude;a.depth=10;a.source="GEOFON";
  a.originLatitude=-17.30;a.originLongitude=167.40;
  return a;
 }

 @Test public void tailKeepsWholeOverlayTimePerCategory(){
  // Slot padrao 20s (regional 15s): L nao encurta nada.
  assertEquals(45000,20000+SeismicInsetModel.tail(quake("a","M6,6 · Vanuatu",6.6)));
  assertEquals(55000,20000+SeismicInsetModel.tail(quake("a","M7,2 · Vanuatu",7.2)));
  assertEquals(65000,20000+SeismicInsetModel.tail(quake("a","M8,1 · Vanuatu",8.1)));
  assertEquals(35000,20000+SeismicInsetModel.tail(quake("a","M3,8 · Jacobina",3.8)));
  assertEquals(30000,15000+SeismicInsetModel.tail(quake("a","M5,4 · Katmandu",5.4)));
  Alert paired=quake("a","M6,6 · Vanuatu",6.6);
  paired.companion=new Alert("t","tsunami","v","Costas","",
   "warning",1800000000000L,1800000000000L,true);
  assertEquals(0,SeismicInsetModel.tail(paired));
  assertEquals(0,SeismicInsetModel.tail(paired.companion));
  assertEquals(45000,ArgosTarja.seismicRedirectDurationMs(
   20000,quake("a","M6,6 · Vanuatu",6.6)));
  assertEquals(25000,ArgosTarja.seismicTailMs(
   quake("a","M6,6 · Vanuatu",6.6)));
 }

 @Test public void tickerNeverLeaksInternalCatalogId(){
  Alert a=quake("breaking_news-EMSC:20261218_0001",
   "M6,6 · Vanuatu",6.6);
  a.feltSummary="Relatos de tremor sentido em Port-Vila";
  String footer=SeismicFooter.forEvent(a,false,true,false,"",false);
  assertFalse(footer,footer.contains("breaking_news"));
  assertFalse(footer,footer.contains("EMSC"));
  assertFalse(footer,footer.contains("REGISTRO ·"));
  // REPLAY uma vez so na tarja: o selo; ticker nao repete.
  assertFalse(footer,footer.contains("REPLAY"));
  assertTrue(footer,footer.contains("REGISTRO HISTÓRICO"));
  assertTrue(footer,footer.contains("NÃO É NOVO ALERTA"));
  assertTrue(footer,footer.contains("Relatos de tremor sentido"));
  assertTrue(footer,footer.contains("17,30° S / 167,40° L"));
  // Tsunami idem: sem id, sem agencia desencontrada.
  Alert tsunami=new Alert("breaking_news-PTWC:brief","tsunami","v",
   "Costas de Vanuatu","Aviso · PTWC","warning",
   1800000000000L,1800000000000L,true);
  String tsunamiFooter=SeismicFooter.forEvent(
   tsunami,false,false,false,"",false);
  assertFalse(tsunamiFooter,tsunamiFooter.contains("breaking_news"));
  assertFalse(tsunamiFooter,tsunamiFooter.contains("REGISTRO ·"));
 }

 @Test public void titleShowsRealNearestCityNotGenericRegion(){
  // Foto 2026-12-24: EMSC nomeou "SAO PAULO, Brasil", mas o
  // epicentro era a 12 km de Presidente Bernardes (oeste do
  // estado, perto de Presidente Prudente). Titulo exibido tem
  // que dizer a cidade real; identidade segue no original.
  Alert a=quake("emsc-sp","M2,7 · SAO PAULO, Brasil",2.7);
  a.nearbySummary="Cidades de referência próximas · USGS/GeoNames: "
   +"Presidente Bernardes \u2014 12 km; Santo Anastácio \u2014 16 km; "
   +"Álvares Machado \u2014 18 km · Distâncias ao epicentro; "
   +"não indica danos";
  assertEquals("Presidente Bernardes",a.nearestReferenceCity());
  assertEquals("M2,7 · perto de Presidente Bernardes, Brasil",
   a.displayTitle());
  assertEquals("M2,7 · SAO PAULO, Brasil",a.title);
  // Sem contexto real (em consulta/indisponivel/ausente), o
  // titulo original fica -- cidade nunca inventada.
  Alert pending=quake("x","M2,7 · SAO PAULO, Brasil",2.7);
  pending.nearbySummary="Cidades de referência em consulta";
  assertEquals(pending.title,pending.displayTitle());
  pending.nearbySummary="Cidades de referência indisponíveis";
  assertEquals(pending.title,pending.displayTitle());
  pending.nearbySummary="";
  assertEquals(pending.title,pending.displayTitle());
  // Tsunami nao troca titulo por cidade de sismo.
  Alert tsunami=new Alert("t","tsunami","v","Costas de Vanuatu","",
   "warning",1,1,true);
  tsunami.nearbySummary=a.nearbySummary;
  assertEquals("Costas de Vanuatu",tsunami.displayTitle());
 }

 @Test public void replayHeadingNeverSaysNewQuake(){
  Alert a=quake("a","M6,6 · Vanuatu",6.6);
  assertEquals("NOVO SISMO",
   NewsBannerView.stateLabel(a,false,false,false,false));
  assertEquals("SISMO REGISTRADO",
   NewsBannerView.stateLabel(a,false,false,true,false));
  assertEquals("SISMO FICTÍCIO",
   NewsBannerView.stateLabel(a,false,false,false,true));
  String heading=NewsBannerView.headingText(false,true,false,"",
   a.issuedAt,NewsBannerView.stateLabel(a,false,false,true,false));
  assertFalse(heading,heading.contains("REPLAY"));
  assertFalse(heading,heading.contains("NOVO SISMO"));
  assertTrue(heading,heading.startsWith("REGISTRO HISTÓRICO · "));
  String summary=NewsBannerView.headingText(false,true,true,
   "18/12/2026",a.issuedAt,"MAIORES MAGNITUDES DO DIA");
  assertTrue(summary,summary.contains("RESUMO HISTÓRICO"));
  assertFalse(summary,summary.contains("REPLAY"));
  String regional=NewsBannerView.regionalHeading(false,true,"Katmandu");
  assertEquals("REGISTRO HISTÓRICO · ÁREA MONITORADA · Katmandu",regional);
 }

 @Test public void flagCodeComesFromRealCountryOnly(){
  Alert coded=quake("a","M6,6 · Vanuatu",6.6);coded.countryCode="VU";
  assertEquals("VU",CountryFlag.code(coded));
  Alert named=quake("a","M6,8 · Honshu, Japão",6.8);
  assertEquals("JP",CountryFlag.code(named));
  Alert ocean=quake("a","M6,1 · Oceano Pacífico",6.1);
  assertEquals("",CountryFlag.code(ocean));
  Alert tsunami=new Alert("t","tsunami","v","Costas de Vanuatu","",
   "warning",1,1,true);
  tsunami.countryCode="VU";
  assertEquals("",CountryFlag.code(tsunami));
 }

 @Test public void bodyAnimationGrammarLoopsInFull(){
  TvEffectsController.EffectsMode full=
   TvEffectsController.EffectsMode.FULL;
  TvEffectsController.EffectsMode soft=
   TvEffectsController.EffectsMode.SOFT;
  TvEffectsController.EffectsMode off=
   TvEffectsController.EffectsMode.OFF;
  // Brilho das letras: viaja, repete em FULL, repousa em OFF
  // e antes do settle (abertura intocada).
  float early=TarjaViva.textShineCenter(400,124,796,0,full);
  float late=TarjaViva.textShineCenter(3000,124,796,0,full);
  assertTrue(late>early);
  assertFalse(Float.isNaN(
   TarjaViva.textShineCenter(400+TarjaViva.TEXT_SHINE_CYCLE_MS,
    124,796,0,full)));
  assertTrue(Float.isNaN(TarjaViva.textShineCenter(400,124,796,0,off)));
  assertTrue(Float.isNaN(
   TarjaViva.textShineCenter(400,124,796,3350,full)));
  assertTrue(Float.isNaN(TarjaViva.textShineCenter(
   TarjaViva.TEXT_SHINE_CYCLE_MS+400,124,796,0,soft)));
  assertTrue(TarjaViva.TEXT_SHINE_CYCLE_MS>=1200);
  // Respiro continuo em FULL, parado em OFF.
  assertTrue(TarjaViva.breathPulse(600,0,2400,full)>0);
  assertTrue(TarjaViva.breathPulse(600+2400,0,2400,full)>0);
  assertEquals(0f,TarjaViva.breathPulse(600,0,2400,off),0f);
  // Magnitude conta ate o valor real e para nele.
  assertEquals("M6,6",TarjaViva.countText("M6,6",60000,3350,full));
  assertFalse("M6,6".equals(TarjaViva.countText("M6,6",3600,3350,full)));
 }
}
