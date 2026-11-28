// Backup público de observações METAR, sem chave de API. Não gera previsão.
export async function handleWeatherObservations(url, fetcher=fetch) {
  if(url.searchParams.get('format')==='mobile-v1')return handleMobileMetar(url,fetcher);
  const ids=(url.searchParams.get('ids')||'SBSP,SBGR,SBMT').split(',').map(x=>x.trim().toUpperCase());
  if(!ids.length || ids.length>60 || ids.some(x=>!/^[A-Z][A-Z0-9]{3}$/.test(x)))return Response.json({error:'Códigos ICAO inválidos'},{status:400,headers:{'Access-Control-Allow-Origin':'*'}});
  const c=new AbortController(),timer=setTimeout(()=>c.abort(),10000);
  try{
    const r=await fetcher('https://aviationweather.gov/api/data/metar?ids='+ids.join(',')+'&format=json',{signal:c.signal});
    if(!r.ok)throw Error('HTTP '+r.status);
    const data=await r.json();if(!Array.isArray(data))throw Error('Dados inválidos');
    const stations=data.filter(x=>ids.includes(x.icaoId) && typeof x.rawOb==='string' && Number.isFinite(x.obsTime) && Number.isFinite(x.lat) && Number.isFinite(x.lon)).map(x=>({icao:x.icaoId,lat:x.lat,lng:x.lon,raw:x.rawOb,updatedAt:x.obsTime*1000,source:'NOAA Aviation Weather Center'}));
    return Response.json({stations,source:'NOAA Aviation Weather Center'},{headers:{'Access-Control-Allow-Origin':'*','Cache-Control':'public, max-age=120'}});
  }catch(e){return Response.json({error:'Observações METAR indisponíveis'},{status:502,headers:{'Access-Control-Allow-Origin':'*'}});}finally{clearTimeout(timer);}
}

const MOBILE_IDS='SBEG,SBBE,SBPV,SBRB,SBMQ,SBBV,SBPJ,SBSV,SBRF,SBFZ,SBNT,SBSL,SBJP,SBMO,SBTE,SBAR,SBBR,SBGO,SBCY,SBCG,SBSP,SBGR,SBMT,SBGL,SBRJ,SBCF,SBVT,SBCT,SBFL,SBPA';
// Additive fixed-batch contract. Existing METAR callers retain their original schema.
export async function handleMobileMetar(url,fetcher=fetch){
 const headers={'Access-Control-Allow-Origin':'*','Cache-Control':'public, max-age=120'};
 const fail=(message,status)=>Response.json({error:message},{status,headers:{...headers,'Cache-Control':'no-store'}});
 if(url.searchParams.get('ids')!==MOBILE_IDS||url.searchParams.get('format')!=='mobile-v1'||[...url.searchParams].length!==2)return fail('Consulta móvel inválida',400);
 const c=new AbortController(),timer=setTimeout(()=>c.abort(),10000);
 try{
  const r=await fetcher('https://aviationweather.gov/api/data/metar?ids='+MOBILE_IDS+'&format=json',{signal:c.signal,redirect:'error'});
  if(!r.ok||!r.body||Number(r.headers.get('content-length')||0)>262144)throw Error('Invalid upstream');
  const reader=r.body.getReader(),parts=[];let size=0;
  try{for(;;){const {done,value}=await reader.read();if(done)break;size+=value.length;if(size>262144){await reader.cancel();throw Error('Oversized upstream');}parts.push(value);}}finally{reader.releaseLock();}
  const bytes=new Uint8Array(size);let off=0;for(const p of parts){bytes.set(p,off);off+=p.length;}
  const data=JSON.parse(new TextDecoder().decode(bytes));
  if(!Array.isArray(data)||data.length>240)throw Error('Invalid schema');
  const allowed=new Set(MOBILE_IDS.split(',')),fields=['icaoId','obsTime','lat','lon','temp','dewp','wdir','wspd','wgst','altim','qcField','rawOb','name','elev'];
  const reports=data.filter(x=>x&&allowed.has(x.icaoId)).map(x=>Object.fromEntries(fields.filter(k=>Object.hasOwn(x,k)&&(typeof x[k]==='string'||typeof x[k]==='number'||x[k]===null)).map(k=>[k,x[k]])));
  return Response.json({version:'mobile-v1',source:'NOAA Aviation Weather Center',reports},{headers});
 }catch{return fail('Observações METAR indisponíveis',502);}finally{clearTimeout(timer);}
}

export async function handleMobilePluviometers(url,fetcher=fetch){
 const headers={'Access-Control-Allow-Origin':'*','X-Content-Type-Options':'nosniff','Cache-Control':'public, max-age=120'};
 const fail=(message,status)=>Response.json({error:message},{status,headers:{...headers,'Cache-Control':'no-store'}});
 if(url.search||url.hash)return fail('Consulta pluviométrica inválida',400);
 const c=new AbortController(),timer=setTimeout(()=>c.abort(),15000),limit=4*1024*1024;
 try{
  const r=await fetcher('https://resources.cemaden.gov.br/dados/311_24.json',{signal:c.signal,redirect:'error',cf:{cacheEverything:true,cacheTtl:120}});
  if(!r.ok||!r.body||Number(r.headers.get('content-length')||0)>limit||!/^application\/json\b/i.test(r.headers.get('content-type')||''))throw Error('Invalid upstream');
  const reader=r.body.getReader(),parts=[];let size=0;
  try{for(;;){const {done,value}=await reader.read();if(done)break;size+=value.length;if(size>limit){await reader.cancel();throw Error('Oversized upstream');}parts.push(value);}}finally{reader.releaseLock();}
  // Send data as inert text, never as executable JSONP. Validation is on device.
  return new Response(new Blob(parts),{headers:{...headers,'Content-Type':'text/plain; charset=utf-8'}});
 }catch{return fail('Pluviômetros indisponíveis',502);}finally{clearTimeout(timer);}
}
