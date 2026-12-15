package top.monitorglobal.tv;

import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

/**
 * Provenance and timing for Civil Defense notices.
 * Never turns a phone relay into an official CAP confirmation.
 */
final class CivilSourceContext {
 private static final ZoneId BRASILIA=ZoneId.of("America/Sao_Paulo");
 private static final Locale PT_BR=Locale.forLanguageTag("pt-BR");
 private static final DateTimeFormatter EMISSION_CLOCK=DateTimeFormatter.ofPattern("HH:mm 'BRT'",PT_BR);
 private static final DateTimeFormatter EMISSION_DATE=DateTimeFormatter.ofPattern("dd/MM/uuuu",PT_BR);
 private CivilSourceContext(){}

 static String describe(DefesaCivilSp.Notice notice,long now,boolean phone,boolean replay,boolean demo){
  if(notice==null)return "ORIGEM DO AVISO INDISPONÍVEL";
  StringBuilder out=new StringBuilder();
  if(demo){
   out.append("SIMULAÇÃO · NÃO É ALERTA REAL · ");
   // Simulated phone relay keeps its provenance: demo must not relabel a
   // phone capture with the issuer as if it were an official CAP notice.
   if(phone)out.append("ORIGEM CELULAR · NÃO VERIFICADO VIA CAP · ORIGEM NÃO VERIFICADA VIA CAP");
   else out.append(notice.issuer);
  }
  else if(phone){
   out.append(replay?"REPLAY HISTÓRICO · NÃO É ALERTA ATUAL · NÃO É AVISO ATUAL · ":"");
   out.append("ORIGEM CELULAR · NÃO VERIFICADO VIA CAP · ORIGEM NÃO VERIFICADA VIA CAP");
  }else{
   out.append(replay?"REPLAY HISTÓRICO · NÃO É ALERTA ATUAL · ":"");
   out.append("CAP OFICIAL · EMISSOR: ").append(notice.issuer);
  }
  if(notice.sent>0&&notice.sent<=now){
   if(replay)append(out,"EMITIDO EM "+BrDates.dateTime(notice.sent));
   else append(out,liveEmission(notice.sent,now));
  }else append(out,"HORÁRIO DE EMISSÃO INDISPONÍVEL");
  if(notice.expires>0){
   append(out,(notice.expires>now?"VALIDADE INFORMADA ATÉ ":"VALIDADE ENCERRADA EM ")+BrDates.dateTime(notice.expires));
  }else append(out,"VALIDADE NÃO INFORMADA");
  return out.toString();
 }
 private static String liveEmission(long sent,long now){
   ZonedDateTime emission=Instant.ofEpochMilli(sent).atZone(BRASILIA);
   boolean sameDay=emission.toLocalDate().equals(Instant.ofEpochMilli(now).atZone(BRASILIA).toLocalDate());
   String prefix=sameDay?"EMITIDO ÀS ":"EMITIDO EM "+EMISSION_DATE.format(emission)+" ÀS ";
   return prefix+EMISSION_CLOCK.format(emission);
 }
 private static void append(StringBuilder out,String value){
  if(out.length()>0)out.append(" · ");
  out.append(value);
 }
}
