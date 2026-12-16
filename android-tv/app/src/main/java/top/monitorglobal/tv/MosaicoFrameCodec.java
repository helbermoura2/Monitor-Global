package top.monitorglobal.tv;
import android.graphics.Bitmap;
import java.io.ByteArrayOutputStream;
/**
 * Fase 3 rodada 2: imagem do frame real (radar civil / inset storm)
 * para o EVENT_FRAME do Mosaico. O snapshot reduzido e tirado SINCRONO
 * do Bitmap original (largura maxima 512, proporcional) no ponto de
 * exibicao, antes de qualquer cleanup fechar o frame; o encode JPEG
 * roda fora da main (executor unico do MosaicoSinkClient). Escada:
 * q80 -> q70 -> q60 -> largura 384 q60; acima do teto de 256 KB o
 * frame e descartado, nunca o evento. O Bitmap original nunca e
 * segurado alem do cleanup: so o snapshot viaja, e ele e reciclado
 * apos o encode (Attachment.close, idempotente). Falha aqui nunca
 * afeta ack/fallback/narracao.
 */
final class MosaicoFrameCodec {
 static final int MAX_BYTES=262144;
 static final int MAX_WIDTH=512;
 static final int FALLBACK_WIDTH=384;
 /** Degraus (largura maxima, qualidade JPEG) na ordem da escada. */
 static final int[][] LADDER={{MAX_WIDTH,80},{MAX_WIDTH,70},{MAX_WIDTH,60},
  {FALLBACK_WIDTH,60}};

 private MosaicoFrameCodec(){}

 /** Snapshot reduzido sincrono; null se o original nao esta vivo. */
 static Attachment snapshot(WeatherSatelliteClient.Frame frame){
  if(frame==null||frame.image==null||frame.image.isRecycled())return null;
  Bitmap original=frame.image;
  try{
   int[] size=scaledSize(original.getWidth(),original.getHeight(),MAX_WIDTH);
   Bitmap copy=size[0]==original.getWidth()&&size[1]==original.getHeight()
    ?original.copy(original.getConfig()==null
      ?Bitmap.Config.ARGB_8888:original.getConfig(),false)
    :Bitmap.createScaledBitmap(original,size[0],size[1],true);
   return copy==null?null:new Attachment(copy);
  }catch(RuntimeException|OutOfMemoryError unavailable){
   return null;
  }
 }

 /** Dimensoes proporcionais com largura maxima; nunca amplia. */
 static int[] scaledSize(int width,int height,int maxWidth){
  if(width<=0||height<=0||maxWidth<=0)return new int[]{0,0};
  if(width<=maxWidth)return new int[]{width,height};
  int scaledHeight=Math.max(1,(int)Math.round((double)height*maxWidth/width));
  return new int[]{maxWidth,scaledHeight};
 }

 /** JPEG pronto para o Bundle, com as dimensoes reais codificadas. */
 static final class Encoded {
  final byte[] bytes;final int width,height;
  Encoded(byte[] bytes,int width,int height){
   this.bytes=bytes;this.width=width;this.height=height;
  }
 }

 /** Um degrau da escada: codifica no maximo maxWidth/quality. */
 interface StepEncoder {
  Encoded encode(int maxWidth,int quality);
 }

 /**
  * Escada pura: primeiro degrau dentro do teto vence; degrau que
  * falha (null) ou estoura o teto desce para o proximo; nenhum
  * dentro do teto = null (descarta o frame, nao o evento).
  */
 static Encoded encodeLadder(StepEncoder encoder){
  if(encoder==null)return null;
  for(int[] step:LADDER){
   Encoded encoded;
   try{encoded=encoder.encode(step[0],step[1]);}
   catch(RuntimeException|OutOfMemoryError unavailable){encoded=null;}
   if(encoded!=null&&encoded.bytes!=null&&encoded.bytes.length>0
    &&encoded.bytes.length<=MAX_BYTES
    &&encoded.width>0&&encoded.height>0)return encoded;
  }
  return null;
 }

 /** Encode do snapshot (fora da main); nao recicla o snapshot. */
 static Encoded encode(Bitmap snapshot){
  if(snapshot==null||snapshot.isRecycled())return null;
  return encodeLadder((maxWidth,quality)->{
   if(snapshot.isRecycled())return null;
   int[] size=scaledSize(snapshot.getWidth(),snapshot.getHeight(),maxWidth);
   Bitmap scaled=size[0]==snapshot.getWidth()&&size[1]==snapshot.getHeight()
    ?snapshot
    :Bitmap.createScaledBitmap(snapshot,size[0],size[1],true);
   try{
    ByteArrayOutputStream out=new ByteArrayOutputStream();
    if(!scaled.compress(Bitmap.CompressFormat.JPEG,quality,out))return null;
    return new Encoded(out.toByteArray(),scaled.getWidth(),scaled.getHeight());
   }finally{
    if(scaled!=snapshot&&!scaled.isRecycled())scaled.recycle();
   }
  });
 }

 /**
  * Snapshot aguardando encode/envio. close() recicla uma unica vez,
  * de qualquer thread; quem recebe a posse (Banner -> redirect ->
  * MosaicoSinkClient) fecha no fim do caminho, enviado ou nao.
  */
 static final class Attachment implements AutoCloseable {
  private Bitmap snapshot;
  Attachment(Bitmap snapshot){this.snapshot=snapshot;}
  synchronized Bitmap bitmap(){return snapshot;}
  @Override public synchronized void close(){
   if(snapshot!=null&&!snapshot.isRecycled())snapshot.recycle();
   snapshot=null;
  }
 }
}
