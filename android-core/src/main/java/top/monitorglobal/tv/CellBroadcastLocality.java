package top.monitorglobal.tv;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Localidade declarada no próprio texto do Cell Broadcast.
 *
 * A captura do celular recebe só texto, severidade e pacote de origem —
 * nenhum campo estruturado de área/município e nenhuma posição do
 * aparelho. Mas a mensagem da Defesa Civil quase sempre nomeia o lugar
 * ("...pelas Zonas Sul e Oeste de Sao Paulo.", "Chuva forte avançando
 * por Jacareí, São José dos Campos e Caçapava."). Extrair esse trecho
 * literal é honesto: é o que o aviso diz, rotulado pela origem celular
 * que a tarja já mostra. Sem padrão reconhecido, devolve "" e a tarja
 * mantém "Localidade não informada" — nunca inventa cidade.
 */
final class CellBroadcastLocality {
 private CellBroadcastLocality(){}

 private static final String TOKEN="[A-ZÀ-ÖØ-Þ][\\p{L}'’-]*";
 private static final String PLACE=TOKEN+"(?:\\s+(?:(?:de|do|da|dos|das|e)\\s+)?"+TOKEN+")*";
 private static final String PLACE_LIST=PLACE+"(?:\\s*,\\s*"+PLACE+")*(?:\\s+e\\s+"+PLACE+")?";
 private static final String DIRECTION=
  "(?:norte|sul|leste|oeste|central|centro|nordeste|noroeste|sudeste|sudoeste)";

 // "Zonas Sul e Oeste de Sao Paulo" / "zonas norte e leste de São Paulo"
 private static final Pattern ZONAS=Pattern.compile(
  "\\b(zonas?)\\s+("+DIRECTION+"(?:\\s+e\\s+"+DIRECTION+")*)\\s+de\\s+("+PLACE+")(?=[.!]|$)",
  Pattern.CASE_INSENSITIVE|Pattern.UNICODE_CASE);
 // "avançando por Jacareí, São José dos Campos e Caçapava"
 // "se espalhando pelas Zonas..." cai no padrão de zonas, que roda antes.
 private static final Pattern MOVEMENT=Pattern.compile(
  "\\b(?:avançando|avancando|se\\s+espalhando|espalhando|atingindo|passando|chegando|avança|avanca)"
   +"\\s+(?:por|pel[oa]s?|em|n[oa]s?)\\s+("+PLACE_LIST+")(?=[.!]|$)",
  Pattern.CASE_INSENSITIVE|Pattern.UNICODE_CASE);
 // "Chuva forte em São Paulo." / "temporal na Baixada Santista."
 // Lugar com maiúscula depois de preposição locativa, fechando a frase:
 // "em risco", "na área" e afins começam minúsculos e não casam.
 private static final Pattern LOCATIVE=Pattern.compile(
  "\\b(?:em|no|na|nos|nas)\\s+("+PLACE+")(?=[.!]|$)");

 static String extract(String message){
  if(message==null)return "";
  // Chrome da notificacao fora antes de procurar o lugar nomeado.
  String text=CellBroadcastText.clean(message);
  Matcher zonas=ZONAS.matcher(text);
  if(zonas.find()){
   StringBuilder out=new StringBuilder();
   out.append(zonas.group(1).toLowerCase(Locale.ROOT).startsWith("zonas")?"Zonas":"Zona");
   for(String word:zonas.group(2).toLowerCase(Locale.ROOT).split(" ")){
    out.append(' ').append("e".equals(word)?"e":capitalize(word));
   }
   out.append(" de ").append(clean(zonas.group(3)));
   return sane(out.toString());
  }
  Matcher movement=MOVEMENT.matcher(text);
  if(movement.find())return sane(clean(movement.group(1)));
  Matcher locative=LOCATIVE.matcher(text);
  if(locative.find())return sane(clean(locative.group(1)));
  return "";
 }

 private static String capitalize(String word){
  return word.isEmpty()?word:Character.toUpperCase(word.charAt(0))+word.substring(1);
 }

 // Cell Broadcast costuma vir sem acento (GSM 7-bit): restaura só os
 // nomes inequívocos, sem reescrever o resto do trecho literal.
 private static String clean(String place){
  return place.trim()
   .replaceAll("(?i)\\bSao\\b","São")
   .replaceAll("(?i)\\bJose\\b","José")
   .replaceAll("(?i)\\bJoao\\b","João");
 }

 private static String sane(String place){
  String out=place.replaceAll("\\s+"," ").trim();
  if(out.length()<3||out.length()>80)return "";
  if(out.matches(".*\\d.*"))return "";
  String lower=out.toLowerCase(Locale.ROOT);
  if(lower.startsWith("defesa civil")||lower.contains("municipios vizinhos")
      ||lower.contains("municípios vizinhos"))return "";
  return out;
 }
}
