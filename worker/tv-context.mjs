// Optional, bounded TV context. Never drives alert eligibility or tsunami classification.
import {queryImageExposure,validImageExposure} from '../seismic-image-data.mjs';
import {referencePlaces} from './alert-cartography.mjs';
import {distanceKm} from '../population-exposure-worker.mjs';
// "Em consulta" (enrichment still running) is NOT "indisponível"
// (providers answered and there is no real data). The first display
// never waits for optional context, but it must not claim absence
// while the lookup is still in flight.
const missing={populationSummary:'Estimativa de população indisponível',nearbySummary:'Cidades de referência indisponíveis'};
const pending={populationSummary:'Estimativa de população em consulta',nearbySummary:'Cidades de referência em consulta'};
const isReal=(field,value)=>!!value&&value!==missing[field]&&value!==pending[field];
export function contextVersionOf(value){
 const text=String(value?.populationSummary||'')+'\n'+String(value?.nearbySummary||'');
 let hash=0x811c9dc5;for(let i=0;i<text.length;i++){hash^=text.charCodeAt(i);hash=Math.imul(hash,0x01000193);}
 return 'ctx-'+(hash>>>0).toString(16);
}
function finish(populationSummary,nearbySummary,state){
 const value={populationSummary,nearbySummary,contextState:state};
 value.contextVersion=contextVersionOf(value);return value;
}
export function contextSummary(ev,exposure,places,{inFlight=false}={}){
 let populationSummary=inFlight?pending.populationSummary:missing.populationSummary;
 if(validImageExposure(exposure)){
  const count=Math.round(Number(exposure.ranges[0].population)).toLocaleString('pt-BR');
  populationSummary=exposure.method==='geonames-localities'?`~${count} pessoas nas localidades da área estimada · GeoNames · cobertura parcial`:`ESTIMATIVA · População potencialmente exposta a tremor fraco ou maior (MMI III+): ~${count} · ${exposure.method==='pager'?'USGS PAGER':'WorldPop, modelo estimado'}${exposure.partial?' · parcial':''}`;
  populationSummary+=' · Não é contagem de vítimas';
 }
 const seen=new Set();const nearby=(Array.isArray(places)?places:[]).filter(p=>p.name&&typeof p.lat==='number'&&typeof p.lon==='number'&&Number.isFinite(p.lat)&&Number.isFinite(p.lon)&&Math.abs(p.lat)<=90&&Math.abs(p.lon)<=180).map(p=>({...p,distance:distanceKm(ev.lat,ev.lon,p.lat,p.lon)})).sort((a,b)=>a.distance-b.distance).filter(p=>{const key=[p.name,p.lat,p.lon].join('|');if(seen.has(key))return false;seen.add(key);return true;}).slice(0,5);
 const nearbySummary=nearby.length?`Cidades de referência próximas${nearby.length<5?' ('+nearby.length+' disponíveis)':''} · USGS/GeoNames: `+nearby.map(p=>String(p.name).replace(/[\r\n\t]/g,' ').slice(0,65)+' — '+Math.round(p.distance)+' km').join('; ')+' · Distâncias ao epicentro; não indica danos':inFlight?pending.nearbySummary:missing.nearbySummary;
 const real=[isReal('populationSummary',populationSummary),isReal('nearbySummary',nearbySummary)];
 return finish(populationSummary,nearbySummary,real.every(Boolean)?'ready':real.some(Boolean)?'partial':inFlight?'pending':'unavailable');
}
// Merge a fresh lookup with the last REAL summaries of the same
// event: a revision (or a failed retry) never downgrades real data
// back to "indisponível"/"em consulta", field by field.
function mergeReal(lastReal,fresh){
 const out={...fresh};
 for(const field of ['populationSummary','nearbySummary'])
  if(!isReal(field,out[field])&&isReal(field,lastReal?.[field]))out[field]=lastReal[field];
 const real=[isReal('populationSummary',out.populationSummary),isReal('nearbySummary',out.nearbySummary)];
 out.contextState=real.every(Boolean)?'ready':real.some(Boolean)?fresh.contextState==='pending'?'pending':'partial':fresh.contextState;
 out.contextVersion=contextVersionOf(out);return out;
}
export function createTvEnricher({exposure=queryImageExposure,places=referencePlaces,clock=Date.now,budgetMs=4000}={}){
 // Cache keyed by event id, not by revision parameters: magnitude/
 // depth/coordinate revisions of the same event keep the last real
 // summaries while the new lookup runs in the background.
 const cache=new Map();
 async function context(ev,env){
  const key=String(ev.id),params=JSON.stringify([ev.mag,ev.depth,ev.lat,ev.lon]),now=clock();
  for(const [k,v]of cache)if(!v.job&&v.until<=now)cache.delete(k);
  let entry=cache.get(key);
  if(!entry){
   entry={until:now+60000,params:null,lastReal:null,value:contextSummary(ev,null,[],{inFlight:true})};
   cache.set(key,entry);while(cache.size>24)cache.delete(cache.keys().next().value);
  }
  if(!entry.job&&(entry.params!==params||entry.until<=now)){
   entry.params=params;entry.until=now+60000;
   // Serve last real data (or honest "em consulta") immediately;
   // never freeze a revision back to "indisponível".
   entry.value=mergeReal(entry.lastReal,contextSummary(ev,null,[],{inFlight:true}));
   entry.job=Promise.allSettled([Promise.resolve().then(()=>exposure(ev,env)),Promise.resolve().then(()=>places(ev))]).then(([e,p])=>{
    const fresh=contextSummary(ev,e.status==='fulfilled'?e.value:null,p.status==='fulfilled'?p.value:[]);
    const result=mergeReal(entry.lastReal,fresh);
    entry.lastReal={populationSummary:isReal('populationSummary',result.populationSummary)?result.populationSummary:entry.lastReal?.populationSummary,
                    nearbySummary:isReal('nearbySummary',result.nearbySummary)?result.nearbySummary:entry.lastReal?.nearbySummary};
    entry.value=result;
    entry.until=clock()+(result.contextState==='ready'?1800000:60000);
    entry.job=null;return result;
   }).catch(()=>{entry.job=null;return entry.value;});
   env?.TV_WAIT_UNTIL?.(entry.job);
  }
  // Production keeps optional work alive off the official-alert response path.
  if(!entry.job||typeof env?.TV_WAIT_UNTIL==='function')return entry.value;
  let timer;try{return await Promise.race([entry.job,new Promise(resolve=>{timer=setTimeout(()=>resolve(entry.value),budgetMs);})]);}finally{clearTimeout(timer);}
 }
 return async function enrich(snapshot,features,env){
  // At most three latest eligible quakes per shared snapshot, not per TV/poll.
  const candidates=snapshot.alerts.filter(a=>a.kind==='earthquake'&&a.eligible).slice(0,3);
  await Promise.all(candidates.map(async a=>{
   const f=features.find(f=>(f.tvId||'USGS:'+f.id)===a.id),c=f?.geometry?.coordinates;
   if(!c||![c[0],c[1],a.magnitude].every(Number.isFinite)||Math.abs(c[0])>180||Math.abs(c[1])>90||!Number.isFinite(a.depth))return Object.assign(a,finish(missing.populationSummary,missing.nearbySummary,'unavailable'));
   try{Object.assign(a,await context({id:f.id,provider:f.provider||'USGS',mag:a.magnitude,depth:a.depth,lat:c[1],lon:c[0],time:a.eventTime,timeIso:new Date(a.eventTime).toISOString()},env));}catch{Object.assign(a,finish(missing.populationSummary,missing.nearbySummary,'unavailable'));}
  }));return snapshot;
 };
}
export const enrichTvSnapshot=createTvEnricher();
