// Gate SeisBench por canal: TV exibe provisório rotulado; celular escondido.
public final class ProvisoriosGate {
  public static final boolean ENABLED_DEFAULT = false;
  public static final boolean EXIBIR_TV = true;
  public static final boolean EXIBIR_CELULAR = false;
  public static final String ROTULO = "Provisório — aguardando fonte oficial";
  private ProvisoriosGate() {}
  public static boolean visivelTv(boolean enabled, boolean publicavel, boolean provisorio, int estacoes) {
    return EXIBIR_TV && enabled && publicavel && provisorio && estacoes >= 4;
  }
  public static boolean visivelCelular(boolean enabled, boolean publicavel, boolean provisorio, int estacoes) {
    return false; // celular: sempre escondido
  }
  // Compatibilidade: visivel() é o gate da TV; nunca usar no celular/site.
  public static boolean visivel(boolean enabled, boolean publicavel, boolean provisorio, int estacoes) {
    return visivelTv(enabled, publicavel, provisorio, estacoes);
  }
}
