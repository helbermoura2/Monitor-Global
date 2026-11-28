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
