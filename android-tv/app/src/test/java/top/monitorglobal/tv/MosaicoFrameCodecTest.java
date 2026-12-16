package top.monitorglobal.tv;
import org.junit.Test;
import static org.junit.Assert.*;
import java.util.ArrayList;
import java.util.List;
/**
 * Fase 3 rodada 2: escada/teto/dimensoes do JPEG do EVENT_FRAME.
 * O encoder sintetico simula um frame ruidoso (pior caso de tamanho)
 * sem depender de Bitmap nativo no teste unitario; a escada pura e a
 * mesma que o encode real usa.
 */
public class MosaicoFrameCodecTest {
 @Test public void scaledSizeCapsWidthProportionallyAndNeverUpscales(){
  assertArrayEquals(new int[]{512,320},
   MosaicoFrameCodec.scaledSize(1024,640,512));
  assertArrayEquals(new int[]{384,240},
   MosaicoFrameCodec.scaledSize(1024,640,384));
  assertArrayEquals(new int[]{512,512},
   MosaicoFrameCodec.scaledSize(512,512,512));
  // Nunca amplia: frame menor que o teto vai como esta.
  assertArrayEquals(new int[]{320,200},
   MosaicoFrameCodec.scaledSize(320,200,512));
  // Altura minima 1, dimensao invalida vira 0.
  assertArrayEquals(new int[]{512,1},
   MosaicoFrameCodec.scaledSize(10000,3,512));
  assertArrayEquals(new int[]{0,0},MosaicoFrameCodec.scaledSize(0,100,512));
  assertArrayEquals(new int[]{0,0},MosaicoFrameCodec.scaledSize(100,-1,512));
 }
 @Test public void ladderOrderIsQ80Q70Q60ThenWidth384(){
  List<String> steps=new ArrayList<>();
  MosaicoFrameCodec.Encoded encoded=MosaicoFrameCodec.encodeLadder(
   (maxWidth,quality)->{
    steps.add(maxWidth+"x"+quality);
    return new MosaicoFrameCodec.Encoded(
     new byte[MosaicoFrameCodec.MAX_BYTES+1],maxWidth,100);
   });
  // Acima do teto em todos os degraus: descarta o frame, nao o evento.
  assertNull(encoded);
  assertEquals(java.util.Arrays.asList("512x80","512x70","512x60","384x60"),
   steps);
 }
 @Test public void firstStepWithinCapWins(){
  List<String> steps=new ArrayList<>();
  MosaicoFrameCodec.Encoded encoded=MosaicoFrameCodec.encodeLadder(
   (maxWidth,quality)->{
    steps.add(maxWidth+"x"+quality);
    int size=quality==80?MosaicoFrameCodec.MAX_BYTES+1
     :MosaicoFrameCodec.MAX_BYTES;
    return new MosaicoFrameCodec.Encoded(new byte[size],512,320);
   });
  assertNotNull(encoded);
  assertEquals(MosaicoFrameCodec.MAX_BYTES,encoded.bytes.length);
  assertEquals(512,encoded.width);
  assertEquals(320,encoded.height);
  assertEquals(java.util.Arrays.asList("512x80","512x70"),steps);
 }
 @Test public void narrowStepReportsItsRealDimensions(){
  MosaicoFrameCodec.Encoded encoded=MosaicoFrameCodec.encodeLadder(
   (maxWidth,quality)->maxWidth==384
    ?new MosaicoFrameCodec.Encoded(new byte[1024],384,240)
    :new MosaicoFrameCodec.Encoded(
      new byte[MosaicoFrameCodec.MAX_BYTES+1],512,320));
  assertNotNull(encoded);
  assertEquals(384,encoded.width);
  assertEquals(240,encoded.height);
  assertTrue(encoded.bytes.length<=262144);
 }
 @Test public void failingStepsAreSkippedNotFatal(){
  MosaicoFrameCodec.Encoded encoded=MosaicoFrameCodec.encodeLadder(
   (maxWidth,quality)->{
    if(quality==80)throw new RuntimeException("compress falhou");
    if(quality==70)return null;
    return new MosaicoFrameCodec.Encoded(new byte[2048],512,320);
   });
  assertNotNull(encoded);
  assertEquals(2048,encoded.bytes.length);
  assertNull(MosaicoFrameCodec.encodeLadder(null));
  assertNull(MosaicoFrameCodec.encodeLadder((maxWidth,quality)->null));
  // Bytes vazios ou dimensao invalida nao contam como frame.
  assertNull(MosaicoFrameCodec.encodeLadder(
   (maxWidth,quality)->new MosaicoFrameCodec.Encoded(new byte[0],512,320)));
  assertNull(MosaicoFrameCodec.encodeLadder(
   (maxWidth,quality)->new MosaicoFrameCodec.Encoded(new byte[10],0,320)));
 }
 @Test public void capIs256Kb(){
  assertEquals(262144,MosaicoFrameCodec.MAX_BYTES);
  assertEquals(512,MosaicoFrameCodec.MAX_WIDTH);
  assertEquals(384,MosaicoFrameCodec.FALLBACK_WIDTH);
 }
}
