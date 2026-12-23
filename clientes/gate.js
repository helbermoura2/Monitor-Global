// Site/celular/TV: mesmo gate. Padrão desligado = nada em tela.
export function provisoriosVisiveis(feed){
  if(!feed||feed.enabled!==true||feed.publicavel!==true)return[];
  return (feed.deteccoes||[]).filter(d=>d.status==='provisional'&&d.estacoes>=4)
    .map(d=>({...d,rotulo:'PROVISÓRIO — aguardando fonte oficial'}));
}
