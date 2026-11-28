import {categoryRequest,validateCategoryOrder,selectNationalOrder,NATIONAL_AI_POLICY} from '../android-mobile/app/src/main/assets/phone-meteo-ai-contract.mjs';
import {GEMINI_MODEL,BRIEFING_MODEL} from './weather-briefing.mjs';
const PATH='/mobile-meteo-ai-order',LIMIT_DAY=4,LIMIT_MONTH=20;
const json=(data,status=200)=>Response.json(data,{status,headers:{'Access-Control-Allow-Origin':'*','Cache-Control':'no-store'}});
function parse(request){
 const u=new URL(request.url);
 if(request.method!=='GET'||u.pathname!==PATH||u.search.length>160||
    [...u.searchParams.keys()].length!==2||u.searchParams.getAll('kind').length!==1||u.searchParams.getAll('ids').length!==1)return null;
 return categoryRequest(u.searchParams.get('kind'),u.searchParams.get('ids').split(','));
}
const local=req=>({policy:NATIONAL_AI_POLICY,kind:req.kind,ids:req.ids,mode:'rules-local'});
const enabled=env=>env.NATIONAL_METEO_AI_FREE_CONFIRMED==='true'&&
 ((env.NATIONAL_METEO_GEMINI_FREE==='true'&&typeof env.GEMINI_API_KEY==='string'&&env.GEMINI_API_KEY.length>0)||(env.NATIONAL_METEO_WORKERS_FREE==='true'&&!!env.AI));
export async function handleNationalMeteo(request,env){
 const req=parse(request);if(!req)return json({error:'invalid-request'},400);
 if(!enabled(env)||!env.EARTHQUAKE_ALERTS||req.ids.length<2)return json(local(req));
 try{return await env.EARTHQUAKE_ALERTS.get(env.EARTHQUAKE_ALERTS.idFromName('national-meteo-ai-order-v1')).fetch(request);}
 catch{return json(local(req));}
}
async function deadline(fn,ms=8000){
 const controller=new AbortController();let timer;
 try{return await Promise.race([Promise.resolve().then(()=>fn(controller.signal)),new Promise((_,reject)=>{timer=setTimeout(()=>{controller.abort();reject(Error('timeout'));},ms);})]);}
 finally{clearTimeout(timer);}
}
async function readBounded(response){
 if(!response.ok||!response.body||Number(response.headers.get('content-length')||0)>8192)throw Error('provider-response');
 const reader=response.body.getReader(),decoder=new TextDecoder();let n=0,out='';
 try{for(;;){const {done,value}=await reader.read();if(done)break;n+=value.length;if(n>8192){await reader.cancel();throw Error('size');}out+=decoder.decode(value,{stream:true});}return JSON.parse(out+decoder.decode());}
 finally{reader.releaseLock();}
}
const prompt=req=>'Ordene TODAS as categorias de explicação meteorológica por utilidade editorial geral. Não há dados de clima, local ou horário. Responda somente JSON {"ids":[...]}, uma permutação completa destas categorias: '+JSON.stringify(req.ids)+'. Tipo: '+req.kind+'. Não escreva fatos ou previsões.';
async function provider(req,env,fetcher){
 const p=prompt(req);
 if(env.NATIONAL_METEO_GEMINI_FREE==='true'&&env.GEMINI_API_KEY){
  try{
   const data=await deadline(async signal=>readBounded(await fetcher('https://generativelanguage.googleapis.com/v1beta/models/'+GEMINI_MODEL+':generateContent',{
    method:'POST',signal,headers:{'content-type':'application/json','x-goog-api-key':env.GEMINI_API_KEY},
    body:JSON.stringify({contents:[{parts:[{text:p}]}],generationConfig:{maxOutputTokens:256,responseMimeType:'application/json'}})
   })));
   const raw=data?.candidates?.[0]?.content?.parts?.filter(x=>!x.thought).map(x=>x.text||'').join('')||'';
   if(raw.length>512)throw Error('size');
   const obj=JSON.parse(raw);if(Object.keys(obj).length!==1||!validateCategoryOrder(req,obj.ids))throw Error('invalid');
   return {provider:'gemini',ids:obj.ids};
  }catch{}
 }
 if(env.NATIONAL_METEO_WORKERS_FREE==='true'&&env.AI){
  try{
   const data=await deadline(()=>env.AI.run(BRIEFING_MODEL,{messages:[{role:'user',content:p}],temperature:0,max_tokens:128}));
   const raw=data?.response;if(typeof raw==='string'&&raw.length>512)throw Error('size');
   const obj=typeof raw==='string'?JSON.parse(raw):raw;
   if(!obj||Object.keys(obj).length!==1||!validateCategoryOrder(req,obj.ids))throw Error('invalid');
   return {provider:'workers-ai',ids:obj.ids};
  }catch{}
 }
 return null;
}
// One shared durable object, finite key space, one reservation per uncached key.
// Reserve two attempts up front for possible primary+fallback; no refund/retry storm.
export async function handleNationalMeteoInObject(request,env,storage,{now=Date.now(),fetcher=fetch}={}){
 const req=parse(request);if(!req)return json({error:'invalid-request'},400);
 const fallback=local(req);
 if(!enabled(env)||req.ids.length<2||typeof storage?.transaction!=='function')return json(fallback);
 const day=new Date(now).toISOString().slice(0,10),month=day.slice(0,7),key='order:v1:'+req.kind+':'+req.ids.join(',');
 try{
  const reservation=await storage.transaction(async tx=>{
   const cached=await tx.get(key);
   if(cached?.until>now){
    if(['gemini','workers-ai'].includes(cached.mode)&&validateCategoryOrder(req,cached.ids))return {cached:{...fallback,ids:cached.ids,mode:cached.mode}};
    return {cached:fallback};
   }
   const old=await tx.get('budget:v1'),daily=old?.day===day?old.daily:0,monthly=old?.month===month?old.monthly:0;
   if(!Number.isSafeInteger(daily)||daily<0||!Number.isSafeInteger(monthly)||monthly<0||daily+2>LIMIT_DAY||monthly+2>LIMIT_MONTH)return {cached:fallback};
   await tx.put('budget:v1',{day,month,daily:daily+2,monthly:monthly+2});
   await tx.put(key,{mode:'rules-local',until:now+3600000});
   return {reserved:true};
  });
  if(!reservation.reserved)return json(reservation.cached);
  const result=await selectNationalOrder(req.kind,req.ids,{enabled:true,select:()=>provider(req,env,fetcher)});
  await storage.put(key,{mode:result.mode,ids:result.ids,until:now+(result.mode==='rules-local'?3600000:30*86400000)});
  return json(result);
 }catch{return json(fallback);}
}
