// Public CGE bulletins, not the private SMS delivery channel. Never infer active flooding.
export const CGE_BULLETINS_URL='https://www.cgesp.org/v3/noticias.jsp';
export const CGE_BULLETIN_MAX_AGE_MS=6*3600000;
function text(value){
 const entities={amp:'&',lt:'<',gt:'>',quot:'"',apos:"'",nbsp:' ',aacute:'á',eacute:'é',iacute:'í',oacute:'ó',uacute:'ú',atilde:'ã',otilde:'õ',ccedil:'ç',acirc:'â',ecirc:'ê',ocirc:'ô',Aacute:'Á',Eacute:'É',Iacute:'Í',Oacute:'Ó',Uacute:'Ú',Atilde:'Ã',Otilde:'Õ',Ccedil:'Ç'};
 return String(value||'').replace(/<script\b[^>]*>[\s\S]*?<\/script>|<style\b[^>]*>[\s\S]*?<\/style>/gi,'').replace(/<[^>]+>/g,' ').replace(/&(#x[\da-f]+|#\d+|\w+);/gi,(match,e)=>{if(e[0]==='#'){const n=e[1].toLowerCase()==='x'?parseInt(e.slice(2),16):Number(e.slice(1));return n>0&&n<=0x10ffff?String.fromCodePoint(n):'';}return entities[e]??match;}).replace(/\s+/g,' ').trim();
}
function timeBrt(raw){
 const m=text(raw).match(/\b(\d{2})\/(\d{2})\/(\d{4})\s+(\d{2}):(\d{2})\b/);if(!m)return NaN;
 const [_,day,month,year,hour,minute]=m;const iso=`${year}-${month}-${day}T${hour}:${minute}:00-03:00`,ts=Date.parse(iso);
 const local=new Date(ts-3*3600000);if(!Number.isFinite(ts)||local.getUTCDate()!==+day||local.getUTCMonth()+1!==+month||local.getUTCHours()!==+hour)return NaN;
 return ts;
}
function rawBulletins(html){
 const blocks=String(html).split(/<div\b[^>]*class=["']noticia["'][^>]*>/i).slice(1);
 if(!blocks.length)throw Error('Formato dos boletins CGE não reconhecido');
 const items=[],seen=new Set();
 for(const block of blocks){
  const id=block.match(/href=["'](?:https:\/\/www\.cgesp\.org\/v3\/)?noticias\.jsp\?id=(\d+)["']/i)?.[1];
  const title=text(block.match(/<h1\b[^>]*>([\s\S]*?)<\/h1>/i)?.[1]);
  const time=timeBrt(block.match(/<h2\b[^>]*>([\s\S]*?)<\/h2>/i)?.[1]);
  const article=block.split(/<div\b[^>]*class=["']barra-compartilhamento["']/i)[0];
  const paragraphs=[...article.matchAll(/<p\b[^>]*>([\s\S]*?)<\/p>/gi)].map(m=>text(m[1])).filter(Boolean);
  if(!id||seen.has(id)||!title||!paragraphs.length||!Number.isFinite(time))continue;seen.add(id);
  const fullText=paragraphs.join('\n\n');
  items.push({sourceId:id,title,time,paragraphs,fullText});
 }
 return items.sort((a,b)=>b.time-a.time);
}
export function parseCgeBulletins(html,now=Date.now()){
 const items=[];
 for(const raw of rawBulletins(html)){
  const {sourceId:id,title,time,paragraphs,fullText}=raw;
  if(!/chuva|tempestade|raios|trovoada|rajadas|alagamento|transbordamento|deslizamento|frente fria|altas temperaturas|baixas? temperaturas?|baixa umidade|calor|frio/i.test(title+' '+fullText))continue;
  if(time>now+5*60000||now-time>CGE_BULLETIN_MAX_AGE_MS)continue;
  // Preserve the source's wording; forecasts and observations may coexist in one bulletin.
  const summary=paragraphs.find(p=>/radar.*(?:mostra|indica)|(?:zona|regi[aã]o).*(?:aten[cç][aã]o|alerta)/i.test(p))||paragraphs[0];
  items.push({sourceId:id,title,time,description:fullText.slice(0,16000),summary:summary.slice(0,400),link:'https://www.cgesp.org/v3/noticias.jsp?id='+id,displayUntil:time+CGE_BULLETIN_MAX_AGE_MS});
 }
 return items.sort((a,b)=>b.time-a.time).slice(0,1);
}

// Estados de criticidade do CGE: observação, atenção, alerta e
// alerta máximo para alagamentos/transbordamentos/deslizamentos
// (Portaria PPC) e para altas/baixas temperaturas (Portaria
// 802/2025; calor atenção 32°C, alerta 35°C, alerta máximo >37°C;
// frio atenção 13°C, alerta 10°C), mais baixa umidade do ar
// (atenção/alerta/emergência). A fonte oficial publica em texto nos
// boletins (zonas/marginais por nome; alerta de transbordamento por
// subprefeitura). Leitura conservadora: só seção oficial reconhecida
// vira estado; boletim mais novo manda por área+tipo (término volta
// para observação); área sem menção não é inventada. Sem API oficial
// de estados — a página de notícias é a fonte, cache de 120 s.
const CGE_AREAS=['Marginal Pinheiros','Marginal Tietê','Zona Sudeste','Zona Norte','Zona Leste','Zona Oeste','Zona Sul','Centro'];
const CGE_SECTION=/(t[ée]rmino d[oa]s? estados? de (observa[çc][ãa]o|aten[çc][ãa]o|alerta|emerg[êe]ncia)(?: m[áa]ximo)?|novos? estados? de (observa[çc][ãa]o|aten[çc][ãa]o|alerta|emerg[êe]ncia)(?: m[áa]ximo)?|permanecem? em (?:estado de )?(observa[çc][ãa]o|aten[çc][ãa]o|alerta|emerg[êe]ncia)(?: m[áa]ximo)?|estado (?:[ée] )?de (observa[çc][ãa]o|aten[çc][ãa]o|alerta|emerg[êe]ncia)(?: m[áa]ximo)?|alerta m[áa]ximo)\s+(?:para|por)\s+(?:a\s+)?(alagamentos?|transbordamentos?(?: de c[óo]rregos)?|deslizamentos?|altas temperaturas|baixas? temperaturas?|baixa umidade(?: relativa)? do ar)/gi;
function cgeLevel(word,header){
 if(/emerg/i.test(word||header))return 'emergencia';
 if(/m[áa]ximo/i.test(header))return 'alerta_maximo';
 if(/observa/i.test(word))return 'observacao';
 return /alerta/i.test(word)?'alerta':'atencao';
}
function cgeKind(word){
 if(/deslizamento/i.test(word))return 'deslizamento';
 if(/baixas? temperaturas?/i.test(word))return 'temperatura_baixa';
 if(/umidade/i.test(word))return 'umidade';
 if(/temperatura/i.test(word))return 'temperatura';
 return 'alagamento';
}
// Cidade toda (calor/frio/umidade): frase oficial corrida, em
// qualquer nível — não só atenção. A última menção do boletim
// manda (decretou atenção de tarde e voltou à observação à
// noite no mesmo texto); boletim mais novo manda entre boletins.
function cgeCitywide(full,raw,put){
 const re=/estado (?:[ée] )?de (observa[çc][ãa]o|aten[çc][ãa]o|alerta(?: m[áa]ximo)?|emerg[êe]ncia)\s+(?:para|por)\s+(?:a\s+)?(altas temperaturas|baixas? temperaturas?|baixa umidade(?: relativa)? do ar)/gi;
 const last=new Map();
 for(const m of full.matchAll(re)){
  const start=Math.max(full.lastIndexOf('.',m.index)+1,0);
  let end=full.indexOf('.',m.index);if(end<0)end=full.length;
  const sentence=full.slice(start,end);
  // Intervalo já encerrado citado no boletim não é estado vigente.
  if(/\bentre as \d{1,2}h\d{2} e as \d{1,2}h\d{2}/i.test(sentence))continue;
  const kind=cgeKind(m[2]),level=cgeLevel(m[1],m[0]);
  const time=(sentence.match(/(\d{1,2}h\d{2})/)||[])[1]||'';
  let date=(sentence.match(/(\d{2}\/\d{2})(?:\/\d{2,4})?/)||[])[1]||'';
  if(!date){const d=sentence.match(/\((\d{2})\)/);
   if(d)date=d[1]+'/'+String(new Date(raw.time-3*3600000).getUTCMonth()+1).padStart(2,'0');}
  const except=sentence.match(/com exce[çc][ãa]o d[aeo] (Zona \w+|Centro)/i);
  last.set(kind,{kind,level,
   area:'São Paulo (cidade toda'+(except?', exceto '+except[1]:'')+')',
   since:time?(date?time+' de '+date:time):(date?'de '+date:''),
   detail:sentence.trim().slice(0,240)});
 }
 for(const s of last.values())put(s.kind,s.area,s.level,s.since,s.detail,raw);
}
function cgeSince(section,area){
 const esc=area.replace(/[.*+?^${}()|[\]\\]/g,'\\$&');
 const m=section.match(new RegExp(esc+'[^.;]{0,40}?(\\d{1,2}h\\d{2})','i'));
 return m?m[1]:'';
}
export function parseCgeStates(html,now=Date.now()){
 const found=new Map();
 const put=(kind,area,level,since,detail,raw)=>{
  const key=kind+'|'+area;
  if(found.has(key))return;
  found.set(key,{kind,area,level,since:since||'',detail:detail||'',
   sourceId:raw.sourceId,publishedAt:raw.time,
   link:'https://www.cgesp.org/v3/noticias.jsp?id='+raw.sourceId});
 };
 for(const raw of rawBulletins(html)){
  if(raw.time>now+5*60000||now-raw.time>CGE_BULLETIN_MAX_AGE_MS)continue;
  const full=raw.title+' '+raw.fullText;
  cgeCitywide(full,raw,put);
  // Alerta por subprefeitura (transbordamento/iminência), frase corrida.
  for(const m of full.matchAll(/subprefeitura de ([A-ZÀ-Ú][\wÀ-ú/ ]{2,40}?)(?: na Zona| permanece| em estado|,)/gi)){
   const around=full.slice(m.index,m.index+320);
   if(/estado de alerta|alerta devido|transbordamento/i.test(around))
    put('alagamento','Subprefeitura de '+m[1].trim(),'alerta',
     (around.match(/desde [àa]s\s*(\d{1,2}h\d{2})/i)||[])[1]||'',around.split('.')[0].trim().slice(0,240),raw);
  }
  for(const m of full.matchAll(/subprefeituras de ([A-ZÀ-Ú][\wÀ-ú/ ]{2,60}?):\s*([\s\S]{0,300}?)(?=Permanecem|Novo estado|T[ée]rmino|$)/gi)){
   if(!/transbordamento/i.test(m[2]))continue;
   for(const name of m[1].split(/\s+e\s+/))
    put('alagamento','Subprefeitura de '+name.trim(),'alerta',
     (m[2].match(/[àa]s\s*(\d{1,2}h\d{2})/i)||[])[1]||'',m[2].trim().slice(0,240),raw);
  }
  // Alerta de extravasamento listado sem "subprefeitura":
  // "Estado de alerta, 18h02 Itaim Paulista, Extravasamento do
  // Córrego Três Pontes - Av Marechal Tito, nº 7557" (24/12/2026).
  for(const m of full.matchAll(/estado de (alerta(?: m[áa]ximo)?),\s*(\d{1,2}h\d{2})\s+([A-ZÀ-Ú][\wÀ-ú/ ]{2,40}?),\s*(?:extravasamento|transbordamento|imin[êe]ncia)/gi))
   put('alagamento','Subprefeitura de '+m[3].trim(),cgeLevel(m[1],m[0]),m[2],
    full.slice(m.index,m.index+240).split('.')[0].trim(),raw);
  // Seções por zona/marginal.
  const headers=[...full.matchAll(CGE_SECTION)];
  for(let i=0;i<headers.length;i++){
   const header=headers[i],start=header.index+header[0].length;
   const end=i+1<headers.length?headers[i+1].index:full.length;
   let section=full.slice(start,end);
   const cut=section.search(/\b(As [áa]reas de chuva|Conforme|Essas instabilidades|Medidas simples|Queda de [Gg]ranizo|Rajadas de vento|Tend[êe]ncia|MAIORES [ÍI]NDICES|Em caso de d[úu]vida)\b/);
   if(cut>=0)section=section.slice(0,cut);
   const level=/t[ée]rmino/i.test(header[0])?'observacao'
    :cgeLevel(header[2]||header[3]||header[4]||header[5]||'',header[0]);
   const kind=cgeKind(header[6]);
   // Calor/frio/umidade são cidade toda (cgeCitywide): a seção
   // não captura zona/subprefeitura do texto seguinte — era isso
   // que inventava "Subprefeitura de de São Miguel..." no calor.
   if(kind==='temperatura'||kind==='temperatura_baixa'||kind==='umidade')continue;
   for(const area of CGE_AREAS)
    // Só item de lista oficial ("Zona Leste, desde às 15h06"): menção
    // corrida dentro do detalhe de transbordamento não vira estado da zona.
    if(new RegExp('(^|\\d{1,2}h\\d{2}\\s+|[:;]\\s*)'+area.replace(/ /g,'\\s+')+'\\s*,\\s*(desde\\s+)?((às|das)\\s*)?\\d{1,2}h\\d{2}','i').test(section))
     put(kind,area,level,cgeSince(section,area),'',raw);
   // Alerta listado por subprefeitura dentro da seção.
   for(const m of section.matchAll(/(?:subprefeituras?:?\s*)([A-ZÀ-Ú][\wÀ-ú/ ]{2,40}?)(?:,| desde| às|$)/gi))
    if(level==='alerta')put(kind,'Subprefeitura de '+m[1].trim(),level,
     cgeSince(section,m[1].trim()),'',raw);
  }
 }
 const order={emergencia:0,alerta_maximo:1,alerta:2,atencao:3,observacao:4};
 const states=[...found.values()].sort((a,b)=>
  order[a.level]-order[b.level]||a.kind.localeCompare(b.kind)||a.area.localeCompare(b.area));
 return {states,stateKey:states.map(s=>s.kind+'|'+s.area+'|'+s.level).join(';')};
}

export async function handleCgeBulletins(fetcher=fetch,now=Date.now(),cache=globalThis.caches?.default){
 const headers={'Access-Control-Allow-Origin':'*','Cache-Control':'public, max-age=120'};
 const cacheKey=new Request('https://black-sky-9ba0.terrestre.workers.dev/cge-bulletins');
 if(cache){try{const hit=await cache.match(cacheKey);if(hit)return hit;}catch(e){}}
 const controller=new AbortController(),timer=setTimeout(()=>controller.abort(),10000);
 try{
  const r=await fetcher(CGE_BULLETINS_URL,{signal:controller.signal,headers:{'User-Agent':'MonitorGlobal/1.0 (+https://monitorglobal.top)','Accept':'text/html'}});
  if(!r.ok)throw Error('HTTP '+r.status);
  const html=await r.text();if(html.length>1500000)throw Error('Página excede o limite');
  const items=parseCgeBulletins(html,now);const {states,stateKey}=parseCgeStates(html,now);
  const response=Response.json({ok:true,source:'CGE — Prefeitura de São Paulo',consultedAt:now,items,states,stateKey},{headers});
  if(cache){try{await cache.put(cacheKey,response.clone());}catch(e){}}
  return response;
 }catch(e){return Response.json({ok:false,source:'CGE — Prefeitura de São Paulo',error:'Boletins indisponíveis',consultedAt:now,items:[],states:[],stateKey:''},{status:502,headers:{...headers,'Cache-Control':'no-store'}});}
 finally{clearTimeout(timer);}
}
