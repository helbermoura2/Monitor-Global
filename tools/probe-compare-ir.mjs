// Fetch the exact GIBS IR product used in the app, with its original observation time.
import {writeFile,readFile} from 'node:fs/promises';
import {spawnSync} from 'node:child_process';
import '../android-mobile/app/src/main/assets/phone-goes-model.js';
const M=globalThis.BrazilSatelliteModel,now=Date.now(),origin='https://appassets.androidplatform.net';
const radar=JSON.parse(await readFile('/tmp/argos-inpe-cappi15l.json','utf8'));
if(!Number.isFinite(radar.time)||radar.time>now||now-radar.time>=M.MAX_AGE)throw Error('CAPPI recente indisponível; não alterar horário para simular atualidade');
async function get(url,limit){
 const r=await fetch(url,{signal:AbortSignal.timeout(25000),redirect:'error',headers:{Origin:origin,Accept:'*/*'}});
 if(!r.ok||!r.body||!['*',origin].includes(r.headers.get('access-control-allow-origin'))||Number(r.headers.get('content-length')||0)>limit)throw Error('GIBS indisponível ou CORS não confirmado: '+r.status);
 let size=0;const chunks=[],reader=r.body.getReader();
 try{for(;;){const {done,value}=await reader.read();if(done)break;size+=value.length;if(size>limit){await reader.cancel();throw Error('GIBS excedeu limite');}chunks.push(value);}}finally{reader.releaseLock();}
 return {bytes:Buffer.concat(chunks,size),type:r.headers.get('content-type')||''};
}
const domain=await get(M.domainUrl(now,'ir'),300000);
const candidates=M.frames(domain.bytes.toString('utf8'),now).filter(t=>Math.abs(t-radar.time)<70*60000).sort((a,b)=>Math.abs(a-radar.time)-Math.abs(b-radar.time));
for(const time of candidates.slice(0,6)){
 try{
  const url=M.imageUrl(time,'ir'),{bytes,type}=await get(url,3000000);
  if(!/^image\/png\b/.test(type)||bytes.length<1000||!bytes.subarray(0,8).equals(Buffer.from([137,80,78,71,13,10,26,10]))||bytes.readUInt32BE(16)!==1200||bytes.readUInt32BE(20)!==1200)throw Error('PNG IR inválido');
  const inspected=spawnSync(process.env.ARGOS_PYTHON||'python3',['tools/check-compare-ir-content.py'],{input:bytes,encoding:'utf8',timeout:15000,maxBuffer:65536});
  if(inspected.error||inspected.status!==0)throw Error('Conteúdo IR rejeitado: '+String(inspected.stderr||inspected.error?.message||'invalid').slice(-700));
  const content=JSON.parse(inspected.stdout);
  if(!Number.isFinite(content.coverage)||content.coverage<.98)throw Error('Cobertura IR insuficiente');
  await writeFile('/tmp/argos-compare-ir.png',bytes);
  await writeFile('/tmp/argos-compare-ir.json',JSON.stringify({time,url,radarTime:radar.time,clock:Math.max(time,radar.time)+60000,domain:domain.bytes.toString('utf8')}));
  console.log(JSON.stringify({radarTime:new Date(radar.time).toISOString(),satelliteTime:new Date(time).toISOString(),differenceMinutes:Math.abs(time-radar.time)/60000,bytes:bytes.length,coverage:content.coverage,replay:true}));
  process.exit(0);
 }catch(e){console.log('GIBS candidate rejected:',e.message);}
}
throw Error('Sem quadro infravermelho real compatível; diagnóstico não aprovado');
