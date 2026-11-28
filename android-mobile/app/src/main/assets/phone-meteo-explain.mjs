// Explain validated forecast values without a network call or inferred severe risk.
// This deterministic interpreter is not a generative model or an official alert.
import {MODELS,SURFACE_FIELDS} from './phone-models-advanced.mjs';
const TTL=600000;
const finite=Number.isFinite;
const f=(x)=>x.toLocaleString('pt-BR',{maximumFractionDigits:2});
const number=(x,min,max)=>finite(x)&&x>=min&&x<=max;
const br=t=>new Date(t).toLocaleString('pt-BR',{timeZone:'America/Sao_Paulo',day:'2-digit',month:'2-digit',hour:'2-digit',minute:'2-digit'})+' BRT';
const names={temperature_2m:'Temperatura',precipitation:'Chuva horária',wind_speed_10m:'Vento',wind_gusts_10m:'Rajadas',surface_pressure:'Pressão na superfície',cape:'CAPE'};
function interval(s,unit,min,max){
 if(!s||s.expected!==31||s.available!==31||![s.p10,s.p50,s.p90].every(x=>number(x,min,max))||s.p10>s.p50||s.p50>s.p90)return null;
 return 'Mediana '+f(s.p50)+' '+unit+'; P10–P90 de '+f(s.p10)+' a '+f(s.p90)+' '+unit+'.';
}
export function explainForecast(data,time,field,now=Date.now()){
 if(!data||!finite(now)||!finite(data.queriedAt)||data.queriedAt>now||now-data.queriedAt>=TTL||!Array.isArray(data.rows)||data.rows.length>24)return null;
 const row=data.rows.find(r=>r.time===time);
 if(!row||!finite(row.from)||row.from<now||row.time-row.from!==3600000||row.time>now+26*3600000)return null;
 const lines=[],notes=['Previsão pontual; não é observação, aviso oficial ou garantia. A rodada do modelo não foi informada.'];
 let source;
 if(data.kind==='comparison'){
  if(!Object.hasOwn(SURFACE_FIELDS,field))return null;
  source='Open-Meteo · NOAA GFS, ECMWF IFS, DWD ICON';
  const [unit,min,max]=SURFACE_FIELDS[field];
  const vals=Object.entries(MODELS).flatMap(([id,label])=>number(row.models?.[id]?.[field],min,max)?[{label,n:row.models[id][field]}]:[]);
  if(!vals.length)lines.push(names[field]+': sem valores válidos dos modelos neste horário.');
  else if(vals.length===1)lines.push(names[field]+': apenas '+vals[0].label+' disponível ('+f(vals[0].n)+' '+unit+'). Não é possível avaliar a concordância.');
  else {
   const sorted=[...vals].sort((a,b)=>a.n-b.n),lo=sorted[0],hi=sorted.at(-1);
   lines.push(names[field]+': '+vals.map(x=>x.label+' '+f(x.n)+' '+unit).join(' · ')+'.');
   lines.push('Amplitude entre '+vals.length+'/3 modelos: '+f(hi.n-lo.n)+' '+unit+'. '+(hi.n===lo.n?'Valores iguais na precisão fornecida.':'Menor valor: '+lo.label+'; maior: '+hi.label+'.'));
   if(field==='precipitation')lines.push(vals.filter(x=>x.n>0).length+'/'+vals.length+' modelos com algum acumulado positivo no intervalo. Zero previsto não exclui chuva local.');
   if(vals.length<3)notes.push('Comparação incompleta: modelo(s) ausente(s).');
  }
  notes.push('A amplitude dos modelos não é intervalo de confiança nem probabilidade calibrada.');
 }else if(data.kind==='ensemble'){
  if(!['temperature_2m','precipitation'].includes(field))return null;
  source='Open-Meteo · NOAA GEFS (31 membros)';
  const rain=field==='precipitation',s=rain?row.rain:row.temperature,[unit,min,max]=SURFACE_FIELDS[field];
  const summary=interval(s,unit,min,max);
  lines.push(summary||'Estatística indisponível: '+(Number.isInteger(s?.available)&&s.available>=0&&s.available<=31?s.available:'—')+'/31 membros válidos.');
  if(summary&&rain&&s.exceedance?.threshold===1&&Number.isInteger(s.exceedance.count)&&s.exceedance.count>=0&&s.exceedance.count<=31)lines.push(s.exceedance.count+'/31 membros preveem pelo menos 1 mm nesta hora; frequência de membros, não probabilidade calibrada.');
  const a=data.accumulation;
  if(rain&&a&&a.from>=now&&Number.isInteger(a.hours)&&a.hours>=1&&a.hours<=24&&a.to-a.from===a.hours*3600000){
   const q=interval(a.summary,'mm',0,12000);
   lines.push('Acumulado '+a.hours+' h ('+br(a.from)+' → '+br(a.to)+'): '+(q||'indisponível por membros incompletos.'));
  }
  notes.push('P10 e P90 descrevem a dispersão dos membros. O resultado real pode ficar fora dessa faixa.');
 }else if(data.kind==='profile'){
  source='Open-Meteo · NOAA GFS';
  lines.push(number(row.cape,0,15000)?'CAPE '+f(row.cape)+' J/kg: energia potencial para convecção, se uma parcela conseguir ascender.':'CAPE indisponível.');
  lines.push(number(row.cin,-2000,2000)?'CIN '+f(row.cin)+' J/kg (convenção da fonte): representa a barreira à convecção.':'CIN indisponível.');
  lines.push(number(row.liftedIndex,-50,50)?'LI '+f(row.liftedIndex)+': índice de instabilidade; valores negativos podem favorecer ascensão.':'LI indisponível.');
  const sh=row.shear850500;
  lines.push(sh?.lowerHpa===850&&sh?.upperHpa===500&&number(sh.speedMs,0,225)&&number(sh.depthM,1,23000)?'Cisalhamento 850–500 hPa: '+f(sh.speedMs)+' m/s em '+f(sh.depthM)+' m de espessura geopotencial. Não é cisalhamento 0–6 km AGL.':'Cisalhamento 850–500 hPa indisponível.');
  notes.push('Índices isolados não determinam ocorrência, intensidade ou localização de tempestades. Perfil previsto, não radiossondagem.');
 }else return null;
 const ids=data.kind==='profile'?['cape','cin','lifted_index','shear']:data.kind==='comparison'?['coverage',...(lines.length>1?['spread']:[]),...(lines.length>2?['rain_members']:[])]:['quantiles',...(lines.some(l=>l.includes('membros preveem pelo menos'))?['member_frequency']:[]),...(lines.some(l=>l.startsWith('Acumulado '))?['accumulation']:[])];
 return {source,validAt:row.time,intervalFrom:row.from,lines,notes,items:ids.length===lines.length?ids.map((id,i)=>({id,text:lines[i]})):[],mode:'rules-local',officialAlert:false,calibrated:false};
}
