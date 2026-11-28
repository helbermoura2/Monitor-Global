// Read data-only JSON or one tightly framed JSONP call. Never execute remote JavaScript.
export const MAX_CEMADEN_BYTES=4*1024*1024;
export function parseCemadenPayload(text){
 if(typeof text!=='string'||text.length>MAX_CEMADEN_BYTES)throw Error('Resposta pluviométrica fora do limite');
 const input=text.trim();
 let data;
 try{data=JSON.parse(input);}catch{
  const wrapper=input.match(/^([A-Za-z_$][A-Za-z0-9_$]{0,63})\s*\(([\s\S]*)\)\s*;?$/);
  if(!wrapper)throw Error('Envelope não reconhecido');
  data=JSON.parse(wrapper[2]);
 }
 if(!Array.isArray(data)||data.length!==1||!data[0]||typeof data[0]!=='object'||!Array.isArray(data[0].estacao)||data[0].estacao.length>20000)throw Error('Esquema de pluviômetros não confirmado');
 return data[0];
}

export const MAX_CEMADEN_AGE=30*60000;
export function normalizeRainGauges(payload,now=Date.now()){
 const match=typeof payload?.atualizado==='string'&&payload.atualizado.match(/^(\d{4}-\d{2}-\d{2}) (\d{2}:\d{2}:\d{2}) UTC$/);
 const snapshotAt=match?Date.parse(match[1]+'T'+match[2]+'Z'):NaN;
 if(!Number.isFinite(snapshotAt)||new Date(snapshotAt).toISOString().slice(0,19)!==match[1]+'T'+match[2]||snapshotAt>now+60000||now-snapshotAt>=MAX_CEMADEN_AGE)throw Error('Arquivo CEMADEN sem horário válido ou expirado');
 if(!Array.isArray(payload.estacao)||payload.estacao.length>10000)throw Error('Catálogo pluviométrico fora do limite');
 const stations=new Map();
 for(const x of payload.estacao){
  if(!x||x.sigla!=='CEMADEN'||x.tipoestacao!=='Pluviométrica'||!Number.isSafeInteger(x.idestacao)||x.idestacao<=0||typeof x.codestacao!=='string'||!/^[A-Za-z0-9_-]{1,32}$/.test(x.codestacao)||typeof x.uf!=='string'||!/^[A-Z]{2}$/.test(x.uf)||typeof x.cidade!=='string'||x.cidade.length>100||typeof x.nomeestacao!=='string'||x.nomeestacao.length>150||!Number.isFinite(x.longitude)||x.longitude< -75||x.longitude> -28||!Number.isFinite(x.latitude)||x.latitude< -35||x.latitude>6)continue;
  const mm=typeof x.acumulado==='number'&&Number.isFinite(x.acumulado)&&x.acumulado>=0&&x.acumulado<=2000?x.acumulado:null;
  const rainBand=mm===null?'missing':mm===0?'zero':mm<10?'light':mm<30?'moderate':mm<60?'high':'very_high';
  const id='CEMADEN:'+x.idestacao;
  if(!stations.has(id))stations.set(id,{id,code:x.codestacao,name:x.nomeestacao,city:x.cidade,uf:x.uf,lon:x.longitude,lat:x.latitude,kind:'rain_gauge',source:'CEMADEN',snapshotAt,observedAt:null,rain24Mm:mm,rainBand,measurements:null});
 }
 return {snapshotAt,items:[...stations.values()]};
}
