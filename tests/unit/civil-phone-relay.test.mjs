import test from 'node:test';
import assert from 'node:assert/strict';
import {handleCivilPhoneRelay,civilBroadcastFingerprintText} from '../../worker/civil-phone-relay.mjs';
class Memory {
 map=new Map(); pending=Promise.resolve();
 async get(k){return this.map.get(k)}
 async put(k,v){this.map.set(k,v)}
 async delete(k){this.map.delete(k)}
 async transaction(fn){
  const previous=this.pending;
  let unlock;this.pending=new Promise(resolve=>{unlock=resolve});
  await previous;
  try{return await fn(this)}finally{unlock()}
 }
}
const URL='https://black-sky-9ba0.terrestre.workers.dev/civil-relay/v1/';
const call=async(storage,route,body,token='',time=1795386000000,ip='tester')=>{
 const args={method:body===undefined?'GET':'POST',headers:{'cf-connecting-ip':ip,...(token?{authorization:'Bearer '+token}:{})}};
 if(body!==undefined){args.body=JSON.stringify(body);args.headers['Content-Type']='application/json';}
 const response=await handleCivilPhoneRelay(new Request(URL+route,args),storage,{now:time});
 return {code:response.status,data:await response.json()};
};
async function setup(storage,now=1795386000000){
 const tv=await call(storage,'tv/register',{},'',now);
 assert.equal(tv.code,200);assert.match(tv.data.code,/^[0-9]{8}$/);
 const phone=await call(storage,'phone/pair',{code:tv.data.code},'',now);
 assert.equal(phone.code,200);
 return {tv:tv.data.tvToken,phone:phone.data.phoneToken};
}
const official='Alerta severo Defesa Civil: Chuva se espalhando pelas Zonas Oeste e Norte de São Paulo. Busque abrigo.';
test('secure pairing, two phones, private read; second attempt cannot reuse pair code',async()=>{
 const db=new Memory(),now=1795386000000;
 const t=await call(db,'tv/register',{},'',now);
 assert.match(t.data.tvToken,/^[0-9a-f]{64}$/);
 const p1=await call(db,'phone/pair',{code:t.data.code},'',now);
 assert.equal(p1.data.paired,true);
 assert.equal((await call(db,'phone/pair',{code:t.data.code},'',now)).code,404);
 const next=await call(db,'tv/code',{},t.data.tvToken,now);
 const p2=await call(db,'phone/pair',{code:next.data.code},'',now);
 assert.equal(p2.data.phones,2);
 const q=await call(db,'tv/poll',undefined,t.data.tvToken,now);
 assert.equal(q.data.pairedPhones,2);
 assert.equal((await call(db,'tv/poll',undefined,'1'.repeat(64),now)).code,401);
 assert.equal((await call(db,'phone/send',{test:true},t.data.tvToken,now)).code,401);
});
test('phone real Cell Broadcast observed: one distinct event per message, duplicate phones folded',async()=>{
 const db=new Memory(),now=1795386000000,{tv,phone}=await setup(db,now);
 const real={text:official,observedAt:now,severity:'Severe',source:'ACESSIBILIDADE',
  packageName:'com.samsung.android.cellbroadcastreceiver',test:false};
 assert.equal((await call(db,'phone/send',real,phone,now)).data.accepted,true);
 const same=await call(db,'phone/send',real,phone,now+1000);
 assert.equal(same.data.duplicate,true);
 const second=await call(db,'phone/send',{...real,text:official.replace('Oeste e Norte','Central e Leste'),observedAt:now+2000},phone,now+2000);
 assert.equal(second.data.accepted,true);
 const events=(await call(db,'tv/poll',undefined,tv,now+2000)).data.events;
 assert.equal(events.length,2);
 assert.ok(events.every(e=>e.type==='phone'));
 assert.equal((await call(db,'tv/poll',undefined,tv,now+5*60000+3000)).data.events.length,0);
});
test('manual simulation is separate and expires, real cannot fake own application or settings screen',async()=>{
 const db=new Memory(),now=1795386000000,{tv,phone}=await setup(db,now);
 const sim={test:true,text:'Alerta severo Defesa Civil: TESTE SIMULADO do Argos Orbis. Não é uma emergência.',severity:'Severe',
  source:'MANUAL_TEST',packageName:'top.monitorglobal.mobile.dev',observedAt:now};
 assert.equal((await call(db,'phone/send',sim,phone,now)).data.accepted,true);
 assert.equal((await call(db,'tv/poll',undefined,tv,now)).data.events[0].type,'test');
 assert.equal((await call(db,'tv/poll',undefined,tv,now+121000)).data.events.length,0);
 const invalid=[
  {...sim,test:false},
  {...sim,test:false,source:'ACESSIBILIDADE',packageName:'com.android.settings',text:official},
  {...sim,test:false,source:'ACESSIBILIDADE',packageName:'com.samsung.android.cellbroadcastreceiver',text:official,observedAt:now-130000},
  {...sim,test:false,source:'ACESSIBILIDADE',packageName:'com.samsung.android.cellbroadcastreceiver',text:official,observedAt:now+20000},
  {...sim,test:false,source:'NOTIFICACAO',packageName:'com.android.systemui',text:'Chuva forte com possibilidade de granizo'}
 ];
 for(const x of invalid)assert.equal((await call(db,'phone/send',x,phone,now)).code,400);
});
test('unpaired and invalid methods never expose events; missing/expired pair blocked',async()=>{
 const db=new Memory(),now=1795386000000;
 assert.equal((await call(db,'tv/poll',undefined,'a'.repeat(64),now)).code,401);
 const t=await call(db,'tv/register',{},'',now);
 assert.equal((await call(db,'phone/pair',{code:t.data.code},'',now+11*60000)).code,404);
});

test('two paired phones: first arrival at Worker wins, second is recorded without replaying alert',async()=>{
 const db=new Memory(),now=1795386000000;
 const t=await call(db,'tv/register',{},'',now);
 const p1=await call(db,'phone/pair',{code:t.data.code},'',now);
 const code2=await call(db,'tv/code',{},t.data.tvToken,now);
 const p2=await call(db,'phone/pair',{code:code2.data.code},'',now);
 const base={text:official,observedAt:now,severity:'Severe',source:'ACESSIBILIDADE',
  packageName:'com.google.android.cellbroadcastreceiver',test:false};
 const first=await call(db,'phone/send',{...base,deviceLabel:'Nothing Phone 1'},
  p2.data.phoneToken,now);
 assert.equal(first.data.duplicate,false);
 assert.equal(first.data.firstDevice,'Nothing Phone 1');
 assert.equal(first.data.firstReceivedAt,now);
 const second=await call(db,'phone/send',{...base,deviceLabel:'Galaxy S25 Ultra',observedAt:now+900},
  p1.data.phoneToken,now+1200);
 assert.equal(second.code,200);
 assert.equal(second.data.duplicate,true);
 assert.equal(second.data.id,first.data.id);
 assert.equal(second.data.firstDevice,'Nothing Phone 1');
 const poll=await call(db,'tv/poll',undefined,t.data.tvToken,now+1600);
 assert.equal(poll.data.events.length,1);
 const event=poll.data.events[0];
 assert.equal(event.firstDevice,'Nothing Phone 1');
 assert.equal(event.secondDevice,'Galaxy S25 Ultra');
 assert.equal(event.firstReceivedAt,now);
 assert.equal(event.secondReceivedAt,now+1200);
 assert.equal(event.firstObservedAt,now);
 assert.equal(event.secondObservedAt,now+900);
 assert.equal(event.id,first.data.id);
 assert.equal(Object.hasOwn(event,'firstPhone'),false);
 assert.equal(Object.hasOwn(event,'secondPhone'),false);
 const retry=await call(db,'phone/send',{...base,deviceLabel:'Galaxy S25 Ultra',
  observedAt:now+1700},p1.data.phoneToken,now+1800);
 assert.equal(retry.data.duplicate,true);
 const after=await call(db,'tv/poll',undefined,t.data.tvToken,now+1900);
 assert.equal(after.data.events.length,1);
 assert.equal(after.data.events[0].secondReceivedAt,now+1200);
});
test('real body without both official phrases is accepted, level must match',async()=>{
 const db=new Memory(),now=1795386000000,{tv,phone}=await setup(db,now);
 // Dialog title supplies the level; body omits "Defesa Civil".
 const titleOnly={text:'Alerta severo Chuva forte nas zonas oeste e norte. Tem raios e vento. Busque abrigo.',
  observedAt:now,severity:'Severe',source:'ACESSIBILIDADE',
  packageName:'com.google.android.cellbroadcastreceiver',test:false,deviceLabel:'Nothing Phone 1'};
 assert.equal((await call(db,'phone/send',titleOnly,phone,now)).data.accepted,true);
 // Declared level contradicting the text stays rejected.
 assert.equal((await call(db,'phone/send',{...titleOnly,severity:'Extreme',observedAt:now+1000},
  phone,now+1000)).code,400);
 // Neither official phrase stays rejected.
 assert.equal((await call(db,'phone/send',{...titleOnly,
  text:'Chuva forte nas zonas oeste e norte. Tem raios e vento. Busque abrigo agora.',
  observedAt:now+2000},phone,now+2000)).code,400);
 const events=(await call(db,'tv/poll',undefined,tv,now+2000)).data.events;
 assert.equal(events.length,1);assert.equal(events[0].severity,'Severe');
});
test('unknown or forged device names stay generic and simulations remain marked test',async()=>{
 const db=new Memory(),now=1795386000000,{tv,phone}=await setup(db,now);
 const real={text:official,observedAt:now,severity:'Severe',source:'NOTIFICACAO',
  packageName:'com.google.android.cellbroadcastreceiver',test:false,
  deviceLabel:'Nothing Phone 1 ☠ forged very long identity'};
 assert.equal((await call(db,'phone/send',real,phone,now)).code,200);
 const found=(await call(db,'tv/poll',undefined,tv,now)).data.events[0];
 assert.equal(found.firstDevice,'Celular Android');
 assert.equal(found.secondDevice,undefined);
 const sim={text:'Alerta severo Defesa Civil: TESTE SIMULADO do Argos Orbis. Não é uma emergência.',
  observedAt:now+1000,severity:'Severe',source:'MANUAL_TEST',
  packageName:'top.monitorglobal.mobile.dev',test:true,deviceLabel:'Galaxy S25 Ultra'};
 assert.equal((await call(db,'phone/send',sim,phone,now+1000)).data.accepted,true);
 const events=(await call(db,'tv/poll',undefined,tv,now+1000)).data.events;
 assert.equal(events.length,2);assert.equal(events[1].type,'test');
 assert.equal(events[1].firstDevice,'Galaxy S25 Ultra');
});

test('same alert across two skins: repeated severity heading, punctuation and OK do not create a second strip',async()=>{
 const now=1795386000000, db=new Memory();
 const t=await call(db,'tv/register',{},'',now);
 const p1=await call(db,'phone/pair',{code:t.data.code},'',now);
 const code2=await call(db,'tv/code',{},t.data.tvToken,now);
 const p2=await call(db,'phone/pair',{code:code2.data.code},'',now);
 const a='Alerta severo Defesa Civil: Chuva forte nas Zonas Oeste, Sul e Central de São Paulo. Tem raios e vento. Busque abrigo.';
 const b='Alerta severo Alerta severo Defesa Civil:Chuva forte nas Zonas Oeste, Sul e Central de Sao Paulo! Tem raios e vento. Busque abrigo. OK';
 assert.equal(civilBroadcastFingerprintText(a,'Severe'),civilBroadcastFingerprintText(b,'Severe'));
 const base={severity:'Severe',source:'ACESSIBILIDADE',packageName:'com.google.android.cellbroadcastreceiver',test:false};
 const [first,second]=await Promise.all([
  call(db,'phone/send',{...base,text:a,observedAt:now,deviceLabel:'Nothing Phone 1'},p1.data.phoneToken,now),
  call(db,'phone/send',{...base,text:b,observedAt:now,deviceLabel:'Galaxy S25 Ultra'},p2.data.phoneToken,now)
 ]);
 assert.equal(first.code,200);assert.equal(second.code,200);
 assert.equal([first.data.duplicate,second.data.duplicate].filter(Boolean).length,1);
 const poll=await call(db,'tv/poll',undefined,t.data.tvToken,now+200);
 assert.equal(poll.data.events.length,1);
 assert.ok(['Nothing Phone 1','Galaxy S25 Ultra'].includes(poll.data.events[0].firstDevice));
 assert.ok(['Nothing Phone 1','Galaxy S25 Ultra'].includes(poll.data.events[0].secondDevice));
 assert.notEqual(poll.data.events[0].firstDevice,poll.data.events[0].secondDevice);
});
test('distinct updates on hazard or location remain distinct even within duplicate window',async()=>{
 const now=1795386000000,db=new Memory(),{tv,phone}=await setup(db,now);
 const base={severity:'Severe',source:'ACESSIBILIDADE',packageName:'com.google.android.cellbroadcastreceiver',test:false};
 const first='Alerta severo Defesa Civil: Chuva forte na Zona Oeste de São Paulo, risco de granizo. Busque abrigo.';
 const changed='Alerta severo Defesa Civil: Chuva forte na Zona Leste de São Paulo, risco de granizo. Busque abrigo.';
 const send=async(text,at)=>call(db,'phone/send',{...base,text,observedAt:at,deviceLabel:'Galaxy S25 Ultra'},phone,at);
 assert.equal((await send(first,now)).data.duplicate,false);
 assert.equal((await send(changed,now+1000)).data.duplicate,false);
 assert.equal((await call(db,'tv/poll',undefined,tv,now+2000)).data.events.length,2);
});

test('Cinema commands use their own pairing scope and require confirmation from the paired TV',async()=>{
 const db=new Memory(),now=1795386000000,{tv,phone}=await setup(db,now);
 const pin=(await call(db,'tv/cinema-code',{},tv,now)).data.code;
 assert.equal((await call(db,'phone/pair',{code:pin},'',now)).code,404);
 const control=(await call(db,'phone/cinema-pair',{code:pin},'',now)).data.phoneToken;
 assert.match(control,/^[a-f0-9]{64}$/);
 assert.equal((await call(db,'phone/send',{},control,now)).code,401);
 assert.equal((await call(db,'phone/cinema',{enabled:true},phone,now)).code,401);
 assert.equal((await call(db,'phone/cinema',{enabled:true},control,now)).code,409);
 await call(db,'tv/cinema',{allowed:true,enabled:false},tv,now);
 const {commandId}= (await call(db,'phone/cinema',{enabled:true},control,now)).data;
 const status=async t=>(await call(db,'phone/cinema',undefined,control,t)).data;
 assert.deepEqual((await status(now)).command,{id:commandId,state:'pending'});
 assert.equal((await status(now)).enabled,false);
 const delivery=await call(db,'tv/cinema',{allowed:true,enabled:false},tv,now+1000);
 assert.equal(delivery.data.command.id,commandId);
 assert.equal(delivery.data.command.enabled,true);
 assert.equal((await call(db,'tv/cinema',{allowed:true,enabled:true,applied:commandId},control,now+1000)).code,401);
 const ack=await call(db,'tv/cinema',{allowed:true,enabled:true,applied:commandId},tv,now+2000);
 assert.equal(ack.data.command,null);
 assert.deepEqual((await status(now+2000)).command,{id:commandId,state:'applied'});
 assert.equal((await status(now+2000)).enabled,true);
 const revert=await call(db,'phone/cinema',{enabled:false},control,now+3000);
 assert.equal(revert.code,200);
 assert.equal((await status(now+80_000)).command.state,'expired');
 assert.equal((await status(now+80_000)).online,false);
 assert.equal((await call(db,'tv/cinema',{allowed:true,enabled:true},tv,now+80_000)).data.command,null);
 const next=await call(db,'phone/cinema',{enabled:false},control,now+81_000);
 assert.equal(next.code,200);
 await call(db,'tv/cinema',{allowed:false,enabled:true},tv,now+82_000);
 assert.equal((await status(now+82_000)).command.state,'cancelled');
 assert.equal((await call(db,'phone/cinema',{enabled:false},control,now+82_000)).code,409);
});

test('Overlay (tarjas da TV) commands use their own scope and a monotonic version',async()=>{
 const db=new Memory(),now=1795386000000,{tv,phone}=await setup(db,now);
 const pin=(await call(db,'tv/overlay-code',{},tv,now)).data.code;
 assert.equal((await call(db,'phone/pair',{code:pin},'',now)).code,404);
 assert.equal((await call(db,'phone/cinema-pair',{code:pin},'',now)).code,404);
 const control=(await call(db,'phone/overlay-pair',{code:pin},'',now)).data.phoneToken;
 assert.match(control,/^[a-f0-9]{64}$/);
 // Isolamento de escopo nos dois sentidos.
 assert.equal((await call(db,'phone/send',{},control,now)).code,401);
 assert.equal((await call(db,'phone/cinema',{enabled:true},control,now)).code,401);
 assert.equal((await call(db,'phone/overlay',{enabled:false},phone,now)).code,401);
 // Sem allowed na TV: 409.
 assert.equal((await call(db,'phone/overlay',{enabled:false},control,now)).code,409);
 await call(db,'tv/overlay',{allowed:true,enabled:true},tv,now);
 const status=async t=>(await call(db,'phone/overlay',undefined,control,t)).data;
 assert.equal((await status(now)).version,0);
 assert.equal((await status(now)).enabled,true);
 // baseVersion defasada nao sobrescreve.
 assert.equal((await call(db,'phone/overlay',{enabled:false,baseVersion:7},control,now)).code,409);
 const sent=await call(db,'phone/overlay',{enabled:false,baseVersion:0},control,now);
 assert.equal(sent.code,200);assert.equal(sent.data.version,1);
 const delivery=await call(db,'tv/overlay',{allowed:true,enabled:true},tv,now+1000);
 assert.equal(delivery.data.command.id,sent.data.commandId);
 assert.equal(delivery.data.command.enabled,false);
 assert.equal(delivery.data.command.version,1);
 // Ack com versao errada nao fecha o comando.
 await call(db,'tv/overlay',{allowed:true,enabled:false,applied:sent.data.commandId,appliedVersion:9},tv,now+2000);
 assert.equal((await status(now+2000)).command.state,'pending');
 const ack=await call(db,'tv/overlay',{allowed:true,enabled:false,applied:sent.data.commandId,appliedVersion:1},tv,now+3000);
 assert.equal(ack.data.command,null);
 assert.deepEqual((await status(now+3000)).command,{id:sent.data.commandId,state:'applied',version:1});
 assert.equal((await status(now+3000)).enabled,false);
 assert.equal((await status(now+3000)).version,1);
 // Segundo comando incrementa a versao; toque duplo com base velha e recusado.
 const again=await call(db,'phone/overlay',{enabled:true,baseVersion:1},control,now+4000);
 assert.equal(again.data.version,2);
 assert.equal((await call(db,'phone/overlay',{enabled:true,baseVersion:1},control,now+4000)).code,409);
 // Desligar allowed cancela pendente.
 await call(db,'tv/overlay',{allowed:false,enabled:false},tv,now+5000);
 assert.equal((await status(now+5000)).command.state,'cancelled');
});

test('fingerprint canonico: chrome volatil da cortina nao muda a identidade do aviso',()=>{
 const body='Alerta extremo Defesa Civil: Chuva extrema em São Paulo, risco de alagamento. Busque abrigo imediatamente.';
 const canon=civilBroadcastFingerprintText(body,'Extreme');
 const variants=[
  'Google · agora Recolher '+body,
  'Google · agora mesmo Expandir '+body,
  'Google · 0 minutos atrás Recolher '+body,
  'Google · 1 minuto atrás Recolher '+body,
  'Google · 8 minutos atrás Recolher '+body,
  'Google · há 8 min Recolher '+body,
  'Google · 1 hora atrás Recolher '+body,
  '8 minutos atrás Recolher '+body,
  body+' Google · 3 minutos atrás Recolher',
  body+' Recolher OK'
 ];
 for(const v of variants)assert.equal(civilBroadcastFingerprintText(v,'Extreme'),canon,v);
 // Conteudo substantivo continua distinguindo: lugar, duracao e instrucao.
 assert.notEqual(civilBroadcastFingerprintText(body.replace('São Paulo','Campinas'),'Extreme'),canon);
 const duracao='Alerta extremo Defesa Civil: Rio pode transbordar em 1 hora em São Paulo. Busque abrigo.';
 assert.notEqual(civilBroadcastFingerprintText(duracao,'Extreme'),
  civilBroadcastFingerprintText(duracao.replace('1 hora','2 horas'),'Extreme'));
 const decorrido='Alerta extremo Defesa Civil: Chuva intensa há 30 minutos em São Paulo. Busque abrigo.';
 assert.notEqual(civilBroadcastFingerprintText(decorrido,'Extreme'),
  civilBroadcastFingerprintText(decorrido.replace('30 minutos','40 minutos'),'Extreme'));
});

test('replay da cortina 0..8 minutos atras: um evento, um UUID, tombstone de 24h',async()=>{
 const now=1795386000000,db=new Memory(),{tv,phone}=await setup(db,now);
 const body='Alerta extremo Defesa Civil: Chuva extrema em São Paulo, risco de alagamento. Busque abrigo imediatamente.';
 const base={severity:'Extreme',source:'ACESSIBILIDADE',
  packageName:'com.google.android.cellbroadcastreceiver',test:false,deviceLabel:'Nothing Phone 1'};
 const send=(text,at)=>call(db,'phone/send',{...base,text,observedAt:at},phone,at);
 // A acessibilidade rele a mesma notificacao a cada minuto; so o tempo
 // relativo do chrome muda ("agora", "1 minuto atras", ..., "8 minutos atras").
 let firstId='';
 for(let m=0;m<=8;m++){
  const chrome=m===0?'Google · agora Recolher '
   :'Google · '+m+(m===1?' minuto':' minutos')+' atrás Recolher ';
  const r=await send(chrome+body,now+m*60000);
  assert.equal(r.code,200,'minuto '+m);
  assert.equal(r.data.accepted,true,'minuto '+m);
  assert.equal(r.data.duplicate,m>0,'minuto '+m);
  if(m===0)firstId=r.data.id;
  assert.equal(r.data.id,firstId,'minuto '+m+': UUID nao pode mudar');
 }
 const during=await call(db,'tv/poll',undefined,tv,now+4*60000);
 assert.equal(during.data.events.length,1);
 assert.equal(during.data.events[0].id,firstId);
 assert.match(during.data.events[0].fingerprint,/^[0-9a-f]{64}$/);
 // Evento expira em 5 min e o replay nao recria nada na fila da TV.
 assert.equal((await call(db,'tv/poll',undefined,tv,now+8*60000)).data.events.length,0);
 // Aviso substantivamente diferente entra normalmente dentro da janela.
 const distinct=await send(body.replace('São Paulo','Campinas'),now+9*60000);
 assert.equal(distinct.data.duplicate,false);
 assert.notEqual(distinct.data.id,firstId);
 assert.equal((await call(db,'tv/poll',undefined,tv,now+9*60000)).data.events.length,1);
 // Tombstone vale 24h da primeira aceitacao, sem renovar a cada releitura.
 const late=await send('Google · 23 horas atrás Recolher '+body,now+23*3600000);
 assert.equal(late.data.duplicate,true);
 assert.equal(late.data.id,firstId);
 assert.equal(late.data.firstDevice,'Nothing Phone 1');
 assert.equal(late.data.firstReceivedAt,now);
 // Passadas 24h, o mesmo texto e um aviso novo de verdade.
 const nextDay=await send(body,now+24*3600000+1000);
 assert.equal(nextDay.data.duplicate,false);
 assert.notEqual(nextDay.data.id,firstId);
});

test('ack de consumo da TV retira da fila, e idempotente e nao fura o tombstone',async()=>{
 const now=1795386000000,db=new Memory(),{tv,phone}=await setup(db,now);
 const real={text:official,observedAt:now,severity:'Severe',source:'ACESSIBILIDADE',
  packageName:'com.google.android.cellbroadcastreceiver',test:false};
 const sent=await call(db,'phone/send',real,phone,now);
 assert.equal(sent.data.duplicate,false);
 assert.equal((await call(db,'tv/poll',undefined,tv,now)).data.events.length,1);
 assert.equal((await call(db,'tv/ack',{ids:[sent.data.id]},'a'.repeat(64),now)).code,401);
 assert.equal((await call(db,'tv/ack',{ids:['nao-e-uuid']},tv,now)).code,400);
 assert.equal((await call(db,'tv/ack',{},tv,now)).code,400);
 const ack=await call(db,'tv/ack',{ids:[sent.data.id]},tv,now+30000);
 assert.equal(ack.code,200);
 assert.deepEqual(ack.data.acked,[sent.data.id]);
 assert.equal((await call(db,'tv/poll',undefined,tv,now+30000)).data.events.length,0);
 // Replay do celular depois do ack continua duplicado, mesmo UUID.
 const replay=await call(db,'phone/send',{...real,observedAt:now+60000},phone,now+60000);
 assert.equal(replay.data.duplicate,true);
 assert.equal(replay.data.id,sent.data.id);
 assert.equal(replay.data.consumed,true);
 assert.equal((await call(db,'tv/poll',undefined,tv,now+60000)).data.events.length,0);
 // Ack repetido e ack de id desconhecido nao quebram o protocolo.
 assert.deepEqual((await call(db,'tv/ack',{id:sent.data.id},tv,now+70000)).data.acked,[sent.data.id]);
 assert.deepEqual((await call(db,'tv/ack',
  {ids:['123e4567-e89b-12d3-a456-426614174000']},tv,now+70000)).data.acked,[]);
});

test('simulacao manual nao fica presa no tombstone de 24h',async()=>{
 const now=1795386000000,db=new Memory(),{tv,phone}=await setup(db,now);
 const sim={test:true,text:'Alerta severo Defesa Civil: TESTE SIMULADO do Argos Orbis. Não é uma emergência.',
  severity:'Severe',source:'MANUAL_TEST',packageName:'top.monitorglobal.mobile.dev',observedAt:now};
 const first=await call(db,'phone/send',sim,phone,now);
 assert.equal(first.data.duplicate,false);
 assert.equal((await call(db,'phone/send',{...sim,observedAt:now+1000},phone,now+1000)).data.duplicate,true);
 const again=await call(db,'phone/send',{...sim,observedAt:now+151000},phone,now+151000);
 assert.equal(again.data.duplicate,false);
 assert.notEqual(again.data.id,first.data.id);
 assert.equal((await call(db,'tv/poll',undefined,tv,now+151000)).data.events.length,1);
});
