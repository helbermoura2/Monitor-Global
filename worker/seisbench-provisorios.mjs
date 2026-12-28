// Feed provisorio SeisBench: detector externo (processo separado) publica via
// POST autenticado; TV le GET /api/provisorios.json. Provisorio rotulado,
// gate >=4 estacoes validado aqui e no cliente TV. Site/celular escondidos.
const KEY = 'seisbench:provisorios';
export const SEISBENCH_ROTULO = 'PROVISÓRIO — aguardando fonte oficial';
const EMPTY = {enabled:true, publicavel:true, exibir_tv:true, exibir_site:false,
  exibir_celular:false, deteccoes:[]};

function validFeed(d){
  if(!d || typeof d !== 'object' || !Array.isArray(d.deteccoes)) return null;
  const deteccoes = d.deteccoes.filter(x => x && x.status === 'provisional'
    && x.rotulo === SEISBENCH_ROTULO && Number.isInteger(x.estacoes) && x.estacoes >= 4
    && typeof x.id === 'string' && x.id.length > 0
    && Number.isFinite(x.lat) && Number.isFinite(x.lon)
    && Number.isFinite(x.incertezaKm) && typeof x.origemUtc === 'string'
    && !Number.isNaN(Date.parse(x.origemUtc))).slice(0, 20);
  return {...EMPTY, gerado_em: typeof d.gerado_em === 'string' ? d.gerado_em : null,
    fonte: 'SeisBench EQTransformer + RSBR (FDSN)', deteccoes};
}

export async function handleSeisBenchProvisorios(request, env){
  const kv = env?.TTS_USAGE;
  if(request.method === 'POST'){
    const token = env?.SEISBENCH_INGEST_TOKEN;
    if(!token) return Response.json({ok:false,error:'ingest_not_configured'},{status:503});
    if(request.headers.get('Authorization') !== `Bearer ${token}`)
      return Response.json({ok:false,error:'unauthorized'},{status:401});
    if(!kv) return Response.json({ok:false,error:'kv_unavailable'},{status:503});
    let body; try{ body = await request.json(); }catch{ body = null; }
    const feed = validFeed(body);
    if(!feed) return Response.json({ok:false,error:'invalid_feed'},{status:400});
    await kv.put(KEY, JSON.stringify(feed));
    return Response.json({ok:true,deteccoes:feed.deteccoes.length});
  }
  let feed = EMPTY;
  if(kv){
    try{ feed = validFeed(JSON.parse(await kv.get(KEY))) || EMPTY; }catch{ feed = EMPTY; }
  }
  return Response.json(feed, {headers:{'Cache-Control':'no-store'}});
}
