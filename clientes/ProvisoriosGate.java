package br.com.argosorbis;
// Mobile e TV: mesmo gate do site. Padrão desligado.
public final class ProvisoriosGate {
  public static final boolean ENABLED_DEFAULT=false;
  public static final String ROTULO="PROVISÓRIO — aguardando fonte oficial";
  public static boolean visivel(boolean enabled,boolean publicavel,String status,int estacoes){
    return enabled&&publicavel&&"provisional".equals(status)&&estacoes>=4;
  }
}
