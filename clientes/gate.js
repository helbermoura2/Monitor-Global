// Gate SeisBench por canal: TV exibe provisório rotulado; site/celular escondido.
export const ROTULO_PROVISORIO = "Provisório — aguardando fonte oficial";

export function provisoriosVisiveis(feed, canal = "site") {
  if (canal !== "tv") return []; // site e celular: sempre escondido
  if (!feed || feed.enabled !== true || feed.publicavel !== true || feed.exibir_tv !== true) return [];
  if (feed.exibir_site === true || feed.exibir_celular === true) return []; // config inconsistente: não exibir
  return (feed.deteccoes || [])
    .filter(d => d && (d.provisorio === true || d.status === "provisional") && Number(d.estacoes) >= 4)
    .map(d => ({ ...d, rotulo: ROTULO_PROVISORIO }));
}
