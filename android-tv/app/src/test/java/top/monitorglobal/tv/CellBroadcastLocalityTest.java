package top.monitorglobal.tv;

import static org.junit.Assert.*;
import org.junit.Test;

/**
 * Localidade do Cell Broadcast sai do trecho que a própria mensagem
 * nomeia — a captura não recebe área estruturada nem posição.
 */
public class CellBroadcastLocalityTest {
 @Test public void zonasFromRealSevereAlert(){
  // Texto real recebido pelo Helber em 2026-12-19 14:33 (sem acento).
  assertEquals("Zonas Sul e Oeste de São Paulo",CellBroadcastLocality.extract(
   "Alerta severo Defesa Civil:Chuva forte se espalhando pelas Zonas Sul e Oeste de Sao Paulo. "
    +"Tem raios, vento e condicao para granizo. Atinge municipios vizinhos. Abrigue-se."));
 }
 @Test public void zonasLowercaseWithAccent(){
  assertEquals("Zonas Norte e Leste de São Paulo",CellBroadcastLocality.extract(
   "Chuva forte persistente nas zonas norte e leste de São Paulo. Tem raios e vento. "
    +"Atinge municípios vizinhos. Abrigue-se!"));
  assertEquals("Zonas Central e Leste de São Paulo",CellBroadcastLocality.extract(
   "Alerta severo. Defesa Civil: Chuva nas Zonas Central e Leste de São Paulo. "
    +"Tem vento e raios. Atinge municípios vizinhos."));
 }
 @Test public void municipalityListFromMovement(){
  assertEquals("Jacareí, São José dos Campos e Caçapava",CellBroadcastLocality.extract(
   "Chuva forte avançando por Jacareí, São José dos Campos e Caçapava. Tem raios, vento e "
    +"chance de granizo. Atinge municípios vizinhos. Abrigue-se!"));
 }
 @Test public void locativeCapitalizedPlace(){
  assertEquals("São Paulo",CellBroadcastLocality.extract(
   "Defesa Civil: Chuva forte em São Paulo. Tem raios e vento. Abrigue-se."));
  assertEquals("Baixada Santista",CellBroadcastLocality.extract(
   "Defesa Civil: Temporal na Baixada Santista. Risco de alagamentos. Abrigue-se."));
 }
 @Test public void noDeclaredPlaceStaysEmpty(){
  // Sem lugar nomeado, nada é inventado: a tarja mantém o rótulo honesto.
  assertEquals("",CellBroadcastLocality.extract(
   "Alerta severo Defesa Civil: Chuva forte com raios e vento. Atinge municípios vizinhos. Abrigue-se."));
  assertEquals("",CellBroadcastLocality.extract(
   "Defesa Civil: Risco de alagamento em áreas de encosta. Saia de casa e ligue 199."));
  assertEquals("",CellBroadcastLocality.extract(""));
  assertEquals("",CellBroadcastLocality.extract(null));
 }
}
