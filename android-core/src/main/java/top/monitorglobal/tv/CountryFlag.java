package top.monitorglobal.tv;
import android.content.Context;
import android.graphics.*;
import java.text.Normalizer;
import java.util.*;
/** Flag of the named country/region, never a nearest-coast guess for an ocean. */
final class CountryFlag {
 private static String normal(String s){return Normalizer.normalize(s,Normalizer.Form.NFD).replaceAll("\\p{M}","").toLowerCase(Locale.ROOT).trim();}
 /**
  * ISO do pais do sismo: countryCode real do feed, ou o pais
  * nomeado no fim do titulo ("..., Japao" / "· Japao"). Oceano
  * sem pais nomeado = "" (sem bandeira inventada da costa mais
  * perto). Tsunami nao ganha bandeira: o boletim cita costas,
  * nao um pais do epicentro.
  */
 static String code(Alert alert){
  if(alert==null||!"earthquake".equals(alert.kind))return "";
  String code=alert.countryCode==null?"":alert.countryCode.trim()
   .toUpperCase(Locale.ROOT);
  if(code.matches("[A-Z]{2}"))return code;
  String place=normal((alert.title==null?"":alert.title)
   .replaceFirst(" · EXEMPLO$",""));String found="";
  for(String iso:Locale.getISOCountries()){Locale country=new Locale("",iso);for(Locale language:new Locale[]{Locale.ENGLISH,Locale.forLanguageTag("pt-BR")}){
   String name=normal(country.getDisplayCountry(language));if(place.endsWith(", "+name)||place.endsWith(" · "+name)){if(!found.isEmpty()&&!found.equals(iso))return "";found=iso;}
  }}
  return found.matches("[A-Z]{2}")?found:"";
 }
 static Bitmap load(Context c,Alert alert){
  return loadCode(c,code(alert));
 }
 /** Bandeira por ISO conhecido (ex. BR na tarja do Brasil, que
  *  e Brasil por definicao mesmo sem countryCode no feed).
  *  Asset flags/<iso>.png e do host; sem asset, null honesto. */
 static Bitmap loadCode(Context c,String code){
  if(c==null||code==null||!code.matches("[A-Z]{2}"))return null;
  try(java.io.InputStream in=c.getAssets().open("flags/"+code.toLowerCase(Locale.ROOT)+".png")){return BitmapFactory.decodeStream(in);}catch(java.io.IOException e){return null;}
 }
}
