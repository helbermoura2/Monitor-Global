package top.monitorglobal.tv;

import static org.junit.Assert.*;
import org.junit.Test;

/**
 * Correcoes da foto Curilas M7,2 (2026-12-18): titulo longo
 * encolhe, depois duas linhas, so entao reticencias avisadas
 * (nunca marquee cortando dos dois lados nem clip mudo);
 * cabecalho do inset encolhe antes de elipsar; icone vira
 * emblema no topo da placa, fora do numero/letras.
 * Medicao falsa proporcional a Rajdhani (~0,425 x fonte/char,
 * calibrada pelos titulos da foto: cabem ~29 e ~25,5 em 628).
 */
public class HeadlineFitTest {
 // Caixa-alta da Rajdhani e mais larga (~0,52) que o misto.
 private static final HeadlineFit.Measure MEASURE=(text,size)->
  text.codePointCount(0,text.length())*size
   *(text.equals(text.toUpperCase(java.util.Locale.ROOT))?.52f:.425f);
 private static final float WIDTH=628f; // 672 - reserva da bandeira

 @Test public void shortHeadlineKeepsFullSizeOneLine(){
  HeadlineFit.Plan plan=HeadlineFit.plan("78 km a leste de Shikotan",
   31,HeadlineFit.HEADLINE_FLOOR,WIDTH,MEASURE);
  assertEquals(HeadlineFit.ONE_LINE,plan.mode);
  assertEquals(31f,plan.size,0f);
  assertEquals("78 km a leste de Shikotan",plan.line1);
 }

 @Test public void curilasTitleShrinksInsteadOfScrolling(){
  String title="NOVA ESTIMATIVA · 78 km a leste de Shikotan, Rússia";
  HeadlineFit.Plan plan=HeadlineFit.plan(title,31,
   HeadlineFit.HEADLINE_FLOOR,WIDTH,MEASURE);
  assertEquals(HeadlineFit.ONE_LINE,plan.mode);
  assertTrue("encolheu: "+plan.size,plan.size<31f);
  assertTrue("acima do piso: "+plan.size,
   plan.size>=HeadlineFit.HEADLINE_FLOOR);
  assertEquals(title,plan.line1);
  assertTrue(MEASURE.width(plan.line1,plan.size)<=WIDTH);
 }

 @Test public void longerTitleGoesTwoLinesWhole(){
  String title="Ameaça internacional de tsunami · Regiões costeiras "
   +"do Pacífico norte não devem esperar ondas destrutivas";
  HeadlineFit.Plan plan=HeadlineFit.plan(title,31,
   HeadlineFit.HEADLINE_FLOOR,WIDTH,MEASURE);
  assertEquals(HeadlineFit.TWO_LINES,plan.mode);
  assertEquals(title,plan.line1+" "+plan.line2);
  assertTrue(plan.size>=HeadlineFit.TWO_LINE_FLOOR);
  assertTrue(MEASURE.width(plan.line1,plan.size)<=WIDTH);
  assertTrue(MEASURE.width(plan.line2,plan.size)<=WIDTH);
  assertFalse(plan.line1.contains("…"));
  assertFalse(plan.line2.contains("…"));
 }

 @Test public void extremeTitleEllipsizesWarnedNeverClipped(){
  StringBuilder title=new StringBuilder();
  for(int i=0;i<40;i++)title.append("palavra ");
  HeadlineFit.Plan plan=HeadlineFit.plan(title.toString().trim(),31,
   HeadlineFit.HEADLINE_FLOOR,WIDTH,MEASURE);
  assertEquals(HeadlineFit.ELLIPSIS,plan.mode);
  assertTrue(plan.line2.endsWith("…"));
  assertTrue(MEASURE.width(plan.line1,plan.size)<=WIDTH);
  assertTrue(MEASURE.width(plan.line2,plan.size)<=WIDTH);
 }

 @Test public void insetHeaderShrinksBeforeEllipsizing(){
  String header="BOLETIM INFORMATIVO DE TSUNAMI";
  float chosen=HeadlineFit.fitSize(header,13,9.5f,184,MEASURE);
  assertTrue("encolheu: "+chosen,chosen<13f);
  assertTrue(MEASURE.width(header,chosen)<=184);
  assertEquals(header,HeadlineFit.ellipsize(header,chosen,184,MEASURE));
 }

 @Test public void emblemSitsAboveTheDatumNeverBehindIt(){
  // Emblema ~18x18 centrado em (68,41): fundo em 50, acima do
  // topo optico da magnitude (baseline 79, fonte 36) e do
  // TSUNAMI (baseline 75); nada mais atras do numero/letras.
  assertEquals(18f,BroadcastVisuals.EVENT_EMBLEM_SIZE,0f);
  assertEquals(BroadcastVisuals.EVENT_CENTER_X,
   BroadcastVisuals.EVENT_EMBLEM_X+BroadcastVisuals.EVENT_EMBLEM_SIZE/2f,0f);
  float emblemBottom=BroadcastVisuals.EVENT_EMBLEM_Y
   +BroadcastVisuals.EVENT_EMBLEM_SIZE;
  assertEquals(50f,emblemBottom,0f);
  assertTrue(emblemBottom
   <BroadcastVisuals.SEISMIC_MAGNITUDE_BASELINE-36f*.72f);
  assertTrue(emblemBottom
   <BroadcastVisuals.SEISMIC_CATEGORY_BASELINE-25f*.72f);
  assertTrue(BroadcastVisuals.SEISMIC_CAPTION_BASELINE
   >BroadcastVisuals.SEISMIC_CATEGORY_BASELINE);
 }
}
