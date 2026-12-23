package top.monitorglobal.tv;
import org.junit.Test;
import static org.junit.Assert.*;
public class SeisBenchProvisionalTest {
 @Test public void desligadoNaoEntra() throws Exception {
  assertTrue(SeisBenchProvisional.parse("{\"enabled\":false,\"publicavel\":false,\"deteccoes\":[]}").isEmpty());
 }
 @Test public void provisórioRotuladoEntra() throws Exception {
  String j="{\"enabled\":true,\"publicavel\":true,\"exibir_tv\":true,\"deteccoes\":[{\"id\":\"x1\",\"status\":\"provisional\",\"rotulo\":\"PROVISÓRIO — aguardando fonte oficial\",\"origemUtc\":\"2026-12-23T23:00:00Z\",\"lat\":-23.5,\"lon\":-46.6,\"incertezaKm\":25,\"estacoes\":6,\"magnitude\":3.2}]}";
  java.util.List<Alert> a=SeisBenchProvisional.parse(j);
  assertEquals(1,a.size());
  assertEquals(SeisBenchProvisional.ROTULO,a.get(0).title);
  assertTrue(a.get(0).detail.contains("aguardando fonte oficial"));
 }
 @Test public void poucasEstacoesNaoEntra() throws Exception {
  String j="{\"enabled\":true,\"publicavel\":true,\"deteccoes\":[{\"id\":\"x2\",\"status\":\"provisional\",\"rotulo\":\"PROVISÓRIO — aguardando fonte oficial\",\"origemUtc\":\"2026-12-23T23:00:00Z\",\"lat\":-23.5,\"lon\":-46.6,\"incertezaKm\":25,\"estacoes\":2}]}";
  assertTrue(SeisBenchProvisional.parse(j).isEmpty());
 }
}
