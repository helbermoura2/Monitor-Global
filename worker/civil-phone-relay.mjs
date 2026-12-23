// Private, opt-in Cell Broadcast SCREEN relay: Android phone -> paired Android TV.
// A phone-observed notification is never presented as an independently verified CAP source.
// Uses the EXISTING Durable Object class in a dedicated instance; no KV, paid service or extra binding.
const PREFIX='argos-phone-civil-v1:', PAIR_MS=10*60_000, DEVICE_MS=90*86400_000, EVENT_MS=5*60_000;
// Tombstone anti-replay: a notificacao do cell broadcast continua na cortina
// e a acessibilidade a rele a cada minuto; o mesmo conteudo substantivo nao
// pode gerar evento nem UUID novos por 24h (contadas da primeira aceitacao,
// sem renovar a cada releitura). Simulacao manual mantem a janela curta,
// senao o botao de teste ficaria bloqueado por um dia.
const TOMBSTONE_MS=24*3600_000, TEST_DEDUPE_MS=150_000, TOMBSTONE_MAX=128;
// Variante de captura do MESMO aviso (corpo truncado na cortina, corpo
// inteiro no dialogo, residuo de outras notificacoes antes/depois) tem
// hash exato diferente e furava o tombstone: em 2026-12-22 o mesmo
// SEVERO disparou 5 vezes, 1 por variante da cortina. Contencao de
// core (um texto contem o outro como sequencia de palavras) segura a
// rajada; localidade/instrucao diferentes quebram a contencao. Janela
// curta: passado ela, texto contido e aviso novo de verdade.
const CONTAINMENT_MS=2*3600_000;
const CINEMA_ONLINE_MS=60_000, CINEMA_COMMAND_MS=75_000;
// Fase 2 Argos no Mosaico: escopo 'overlay' (tarjas da TV ligadas/desligadas
// pelo celular). Mesmo trilho do Cinema, com versao monotonica do estado.
// Vinculo unico (2026-12-23, ordem do Helber): UM codigo de 8 digitos
// (escopo 'all', rotas tv/link-code + phone/link-pair) vincula o celular
// aos quatro escopos de uma vez (civil, Cinema, tarjas e painel): um so
// token, membro das quatro listas. Os codigos e tokens por escopo de
// antes continuam valendo (apps antigos e vinculos existentes nao
// quebram); token de escopo unico continua isolado no seu escopo, e as
// travas de controle de cada escopo (allowed) seguem separadas na TV.
const SCOPES={civil:{codeField:'currentCode',members:'phones'},
 cinema:{codeField:'cinemaCode',members:'cinemaPhones'},
 overlay:{codeField:'overlayCode',members:'overlayPhones'},
 panel:{codeField:'panelCode',members:'panelPhones'},
 all:{codeField:'linkCode',members:null}};
const LINK_SCOPES=['civil','cinema','overlay','panel'];
const enc=new TextEncoder();
const reply=(value,status=200)=>new Response(JSON.stringify(value),{status,headers:{
 'content-type':'application/json; charset=utf-8','cache-control':'no-store, private',
 'pragma':'no-cache','x-content-type-options':'nosniff'}});
const secret=()=>Array.from(crypto.getRandomValues(new Uint8Array(32)),x=>x.toString(16).padStart(2,'0')).join('');
const code=()=>String(crypto.getRandomValues(new Uint32Array(1))[0]%100000000).padStart(8,'0');
const sha=async s=>Array.from(new Uint8Array(await crypto.subtle.digest('SHA-256',enc.encode(s))),x=>x.toString(16).padStart(2,'0')).join('');
const key2=(type,id)=>PREFIX+type+':'+id;const key=key2;
const token=r=>{const raw=r.headers.get('authorization')||'';return /^Bearer [a-f0-9]{64}$/i.test(raw)?raw.slice(7).toLowerCase():'';};
async function readBody(req,limit=1800){
 if(Number(req.headers.get('content-length')||0)>limit)throw Error('invalid');
 const reader=req.body?.getReader();if(!reader)throw Error('invalid');
 let size=0;const pieces=[];
 try{
  for(;;){
   const {done,value}=await reader.read();if(done)break;
   size+=value.byteLength;if(size>limit)throw Error('invalid');
   pieces.push(value);
  }
 }finally{reader.releaseLock();}
 const bytes=new Uint8Array(size);let offset=0;
 for(const part of pieces){bytes.set(part,offset);offset+=part.byteLength;}
 const body=JSON.parse(new TextDecoder('utf-8',{fatal:true}).decode(bytes));
 if(!body||Array.isArray(body)||typeof body!=='object')throw Error('invalid');
 return body;
}
async function budget(storage,request,category,limit,now){
 const ip=request.headers.get('cf-connecting-ip')||'unknown';
 const k=key('budget',await sha(category+':'+ip));
 const record=await storage.get(k),active=record&&record.until>now?record:{until:now+600_000,count:0};
 if(active.count>=limit)return false;
 await storage.put(k,{until:active.until,count:active.count+1});return true;
}
const allowedSource=p=>[
 'com.android.systemui','com.samsung.android.cellbroadcastreceiver','com.sec.android.cellbroadcastreceiver',
 'com.android.cellbroadcastreceiver','com.google.android.cellbroadcastreceiver'
].includes(p)||/^com\.(?:android|google)\.cellbroadcastreceiver\.[a-z0-9_.]+$/.test(p);
const normalize=s=>s.normalize('NFD').replace(/[\u0300-\u036f]/g,'').toLowerCase().replace(/\s+/g,' ').trim();
// Remove UI-only differences between the same Cell Broadcast shown by Android
// notification and accessibility services. Never ignore locations, hazard
// words or warning instructions: different substantive text stays distinct.
// Volatile notification-shade chrome is NOT substantive: the accessibility
// reread of the same warning carries "Google · N minutos atras" (N grows
// every minute) plus action labels such as "Recolher", and that moving text
// used to change the hash and replay an EXTREMO on the TV every minute.
export function civilBroadcastFingerprintText(text,severity){
 let core=normalize(text).replace(/[^a-z0-9 ]+/g,' ').replace(/\s+/g,' ').trim();
 core=core
  // App label + relative time from the shade header, in every shape seen:
  // "google agora", "google agora mesmo", "google 8 minutos atras",
  // "google ha 8 min", "google 1 hora atras".
  .replace(/\bgoogle (?:agora(?: mesmo)?|(?:ha )?\d+ (?:segundos?|minutos?|min|horas?|dias?)(?: atras)?)\b/g,' ')
  // Same relative time without the app label (other skins/locales). The
  // trailing "atras" keeps substantive durations ("chuva ha 30 minutos",
  // "em 1 hora") inside the fingerprint.
  .replace(/\b\d+ (?:segundos?|minutos?|min|horas?|dias?) atras\b/g,' ')
  // Shade/dialog action labels read together with the warning body.
  .replace(/\b(?:recolher|expandir|ok)\b/g,' ')
  .replace(/\s+/g,' ').trim()
  // Leftover app label when the relative time arrived in a separate node.
  .replace(/^google /,'').replace(/ google$/,'').trim();
 const level=severity==='Extreme'?'extremo':'severo';
 // Different Android skins sometimes repeat the entire severity heading.
 const prefix=new RegExp('^(?:(?:alerta '+level+'|defesa civil) )+');
 core=core.replace(prefix,'').trim();
 return core;
}
// The device display name is volunteered by the paired app; it is not a hardware attestation.
// Only these short, fixed labels can be shown to the owner on the paired TV.
export function civilBroadcastSameWarning(coreA,coreB){
 if(!coreA||!coreB)return false;
 const shorter=coreA.length<=coreB.length?coreA:coreB;
 const longer=shorter===coreA?coreB:coreA;
 if(shorter.split(' ').length<8)return shorter===longer;
 return (' '+longer+' ').includes(' '+shorter+' ');
}
const deviceLabel=s=>s==='Galaxy S25 Ultra'||s==='Nothing Phone 1'?s:'Celular Android';
function validatedNotice(body,now){
 if(typeof body.text!=='string'||body.text.length<28||body.text.length>500||
    /[\x00-\x08\x0b\x0e-\x1f]/.test(body.text))return null;
 const text=body.text.replace(/\s+/g,' ').trim();
 const test=body.test===true;
 if(typeof body.observedAt!=='number'||body.observedAt<now-120_000||body.observedAt>now+15_000)return null;
 const level=body.severity,source=body.source,origin=body.packageName;
 if(!['Severe','Extreme'].includes(level))return null;
 if(test){
  if(source!=='MANUAL_TEST'&&source!=='ACESSIBILIDADE')return null;
  if(origin!=='top.monitorglobal.mobile.dev'||!normalize(text).includes('teste'))return null;
 }else{
  if(!['ACESSIBILIDADE','NOTIFICACAO'].includes(source)||!allowedSource(origin))return null;
  const n=normalize(text);
  // Real bodies do not always carry both phrases: the Android dialog
  // title supplies "Alerta severo/extremo" while the body may omit
  // "Defesa Civil" (and vice versa). Trusted package is provenance;
  // the declared level must still match a level word in the text.
  const levelPhrase=n.includes(level==='Severe'?'alerta severo':'alerta extremo');
  const civilLevel=n.includes('defesa civil')
    &&n.includes(level==='Severe'?'severo':'extremo');
  if((!levelPhrase&&!civilLevel)||
     n.includes('teste simulado')||n.includes('nao e um aviso real'))return null;
 }
 // No id yet: the UUID is minted only when the tombstone check accepts the
 // warning as new, so a replayed duplicate never creates a fresh identity.
 return {type:test?'test':'phone',severity:level,text,observedAt:body.observedAt,
   receivedAt:now,source:source,packageName:origin,expiresAt:now+(test?120000:EVENT_MS)};
}
async function activeTV(storage,request,now){
 const t=token(request);if(!t)return null;const id=await sha(t);const row=await storage.get(key('tv',id));
 return row&&row.expiresAt>now?{id,row}:null;
}
async function activePhone(storage,request,now,scope="civil"){
 const t=token(request);if(!t)return null;const id=await sha(t);const row=await storage.get(key('phone',id));
 if(!row||row.expiresAt<=now||((row.scope||'civil')!==scope&&row.scope!=='all'))return null;
 const tv=await storage.get(key('tv',row.tvId));
 const members=tv?.[SCOPES[scope].members];
 return tv&&tv.expiresAt>now&&members?.includes(id)?{id,row,tv}:null;
}
async function issueCode(storage,tvId,previous,now,scope='civil'){
 if(previous)await storage.delete(key('pair',previous));
 for(let i=0;i<4;i++){
  const fresh=code();if(await storage.get(key('pair',fresh)))continue;
  await storage.put(key('pair',fresh),{tvId,expiresAt:now+PAIR_MS,scope});
  return fresh;
 }
 throw Error('pair_codes_busy');
}
function controlStatus(tv,now,key){
 const state=tv[key],online=!!state&&now-state.at<=CINEMA_ONLINE_MS;
 const command=state?.command;
 const status={online,allowed:state?.allowed===true,enabled:online?state.enabled:null,
  command:command?{id:command.id,state:command.state==='pending'&&command.expiresAt<=now?'expired':command.state}:null};
 if(key==='overlay'){status.version=state?.version||0;
  if(status.command)status.command.version=command.version||0;}
 return status;
}
async function controlSync(request,storage,now,key){
 const tv=await activeTV(storage,request,now);if(!tv)return reply({error:'not_paired'},401);
 const body=await readBody(request);
 if(typeof body.allowed!=='boolean'||typeof body.enabled!=='boolean'||
   (body.applied!==undefined&&(!/^[a-f0-9-]{36}$/.test(body.applied)||typeof body.applied!=='string'))||
   (body.appliedVersion!==undefined&&(!Number.isInteger(body.appliedVersion)||body.appliedVersion<0)))
  return reply({error:'invalid_state'},400);
 const result=await storage.transaction(async tx=>{
  const before=await tx.get(key2('tv',tv.id));if(!before||before.expiresAt<=now)return null;
  let command=before[key]?.command;
  if(command?.state==='pending'){
   if(!body.allowed)command={...command,state:'cancelled'};
   else if(body.applied===command.id&&
     (key!=='overlay'||body.appliedVersion===command.version))
    command={...command,state:body.enabled===command.enabled?'applied':'cancelled'};
   else if(command.expiresAt<=now)command={...command,state:'expired'};
  }
  const version=key==='overlay'?Math.max(before[key]?.version||0,command?.version||0):undefined;
  const next={allowed:body.allowed,enabled:body.enabled,at:now,command:command??null};
  if(key==='overlay')next.version=version;
  await tx.put(key2('tv',tv.id),{...before,[key]:next});
  const pending=command?.state==='pending'
   ?{id:command.id,enabled:command.enabled,expiresAt:command.expiresAt}:null;
  if(pending&&key==='overlay')pending.version=command.version;
  return {command:pending};
 });
 return result?reply(result):reply({error:'not_paired'},401);
}
async function controlPhone(request,storage,now,scope){
 const phone=await activePhone(storage,request,now,scope);if(!phone)return reply({error:'not_paired'},401);
 const members=SCOPES[scope].members;
 if(request.method==='GET'){
  const tv=await storage.get(key2('tv',phone.row.tvId));
  return tv?.[members]?.includes(phone.id)?reply(controlStatus(tv,now,scope)):reply({error:'not_paired'},401);
 }
 const body=await readBody(request);
 if(typeof body.enabled!=='boolean'||
   (body.baseVersion!==undefined&&(!Number.isInteger(body.baseVersion)||body.baseVersion<0)))
  return reply({error:'invalid_state'},400);
 if(!await budget(storage,request,scope+'-command',20,now))return reply({error:'rate_limited'},429);
 const result=await storage.transaction(async tx=>{
  const tv=await tx.get(key2('tv',phone.row.tvId));
  if(!tv||tv.expiresAt<=now||!tv[members]?.includes(phone.id))return {error:'not_paired',status:401};
  const state=controlStatus(tv,now,scope);
  if(!state.online||!state.allowed)return {error:'tv_unavailable',status:409};
  if(scope==='overlay'&&body.baseVersion!==undefined&&body.baseVersion!==state.version)
   return {error:'stale_version',status:409,version:state.version};
  const command={id:crypto.randomUUID(),enabled:body.enabled,state:'pending',expiresAt:now+CINEMA_COMMAND_MS};
  const next={...tv[scope],command};
  if(scope==='overlay'){command.version=(tv.overlay?.version||0)+1;next.version=command.version;}
  await tx.put(key2('tv',phone.row.tvId),{...tv,[scope]:next});
  const out={commandId:command.id};
  if(scope==='overlay')out.version=command.version;
  return out;
 });
 return reply(result,result.status||200);
}
// Painel Argos TV no celular: escopo 'panel'. A TV sincroniza o snapshot
// completo das opcoes (objeto plano chave->bool|number|string, mais infos
// read-only 'info:*' e areas M5+ como 'targetArea:<nome>' bool) e recebe no
// maximo um comando pendente; o celular pareado le o snapshot e manda um
// comando por vez (o pendente anterior e substituido). Allowlist estrita:
// chave fora dela, ou valor fora do tipo/faixa/enum, e 400 invalid_command;
// nao existe escrita livre de preferencia. Chaves/acoes = mapa das 92 opcoes
// da TV (mapa-opcoes-tv.md) + panelRemote, rainAlarmEnabled e as 6 chaves
// de narracao por tipo (novas).
const PANEL_BODY_LIMIT=65536;
const PANEL_SOUND_CATEGORIES=['CIVIL_SEVERE','CIVIL_EXTREME','EARTHQUAKE','REGIONAL',
 'TSUNAMI','TSUNAMI_END','SUMMARY','RAIN','WEATHER','MARKET'];
const PANEL_VOICES=['thiago','miro','razo'];
// Nomes exatos de TargetAreaNames.ALL na TV (60 areas M5+).
const PANEL_TARGET_AREAS=[
 'Istambul / Mármara · Turquia','Izmir · Turquia','Gaziantep / Aleppo · Turquia e Síria',
 'Teerã · Irã','Tabriz · Irã','Cabul / Hindu Kush · Afeganistão','Herat · Afeganistão',
 'Katmandu · Nepal','Islamabad / Caxemira · Paquistão','Porto Príncipe · Haiti',
 'Jacarta / Bandung · Indonésia','Yogyakarta · Indonésia','Padang · Indonésia',
 'Banda Aceh · Indonésia','Manila · Filipinas','Cebu · Filipinas','Davao · Filipinas',
 'Tóquio · Japão','Osaka / Kobe · Japão','Taipei / Hualien · Taiwan',
 'Santiago / Valparaíso · Chile','Concepción · Chile','Port Vila · Vanuatu',
 'Luganville · Vanuatu','Cidade do México / Puebla · México','Oaxaca · México',
 'Lima · Peru','Arequipa · Peru','Quito · Equador','Mandalay · Myanmar',
 'Wellington · Nova Zelândia','Christchurch · Nova Zelândia',
 'São Francisco · Estados Unidos','Los Angeles · Estados Unidos',
 'Seattle / Vancouver · Estados Unidos e Canadá','Anchorage · Alasca','Atenas · Grécia',
 'Creta · Grécia','Itália central','Sicília / Calábria · Itália',
 'Guatemala / San Salvador · América Central','Manágua / San José · Nicarágua e Costa Rica',
 'Santo Domingo · República Dominicana','San Juan · Porto Rico','Guayaquil · Equador',
 'Iquique / Antofagasta · Chile','Sendai · Japão','Sapporo / Hokkaido · Japão',
 'Chengdu / Sichuan · China','Kunming / Yunnan · China','Port Moresby · Papua-Nova Guiné',
 'Lae · Papua-Nova Guiné','Rabaul / Kokopo · Papua-Nova Guiné','Honiara · Ilhas Salomão',
 "Nuku'alofa · Tonga",'Lisboa · Portugal','São Miguel / Terceira · Açores',
 'Faial / Flores · Açores','Marrakech / Agadir · Marrocos','Argel · Argélia'];
const PANEL_BOOL_KEYS=['enabled','cinemaMode','cinemaRemote','overlayEnabled','overlayRemote',
 'panelRemote','rainAlarmEnabled','globalM6IntroEnabled','targetAlerts','dailyAuto',
 'weatherHourly','weatherSatellite','brentHourly','sound',
 ...PANEL_SOUND_CATEGORIES.map(c=>'soundCue_'+c),
 'newsNarration','newsNarrationReplay','newsNarrationSummary','narrationSummaryServer',
 'narrationTypeSevereExtreme','narrationTypeEarthquake','narrationTypeTsunami',
 'narrationTypeTemperature','narrationTypeMarket','narrationTypeRainStorm'];
const PANEL_INT_RANGES={soundVolume:[0,100],previewRainStyle:[0,2],previewRainLevel:[0,3],
 narrationSummarySpeed:[70,110],
 ...Object.fromEntries(PANEL_VOICES.map(v=>['narrationSpeed_'+v,[70,130]])),
 ...Object.fromEntries(PANEL_VOICES.map(v=>['narrationVolume_'+v,[0,100]]))};
const PANEL_INT_ENUMS={seconds:[15,20,30,60,90,120],rainMode:[0,1,2],brazilBannerModel:[1,2]};
const PANEL_STRING_ENUMS={tvEffectsMode:['FULL','SOFT','OFF'],newsNarrationVoice:PANEL_VOICES};
// Acoes sem parametro: value tem que ser exatamente true.
const PANEL_TRUE_ACTIONS=[
 'overlayPermissionHelp','pairCinema','pairOverlay','pairCivil','unlinkCivilReceiver',
 'replayLastCivil','replayLastSevereOfficial','replayLastExtremeOfficial',
 'replayLastSeverePhone','replayLastExtremePhone','testCivilSevere','testCivilExtreme',
 'testAllEffects','cancelEffectsTest',
 'replayRegionalM5','testRegionalM5','replayTsunami','replayM6','replayBrazilQuake',
 'biggestToday','replayYesterdaySummary','testMapYelizovo','testM6Intro','testBrazilBanner',
 'testTsunamiRed','testTsunamiOrange','testTsunamiYellow','testTsunamiInfo','testTsunamiAll',
 'testQuakeTsunamiIndication','testRevisionM72M69','testTsunamiWarning','testTsunamiEnd',
 'testTsunamiNoThreat','testTsunamiFullSequence',
 'weatherNow','openSatelliteMap','openSupercell','weatherAiNow',
 'testRainFullscreen','testRainCard','testBrentCard','brentNow',
 'restoreSoundVolume','restoreNarrationDefaults','stopPhraseTest',
 'alexaCode','googleHomeCode','checkGoogleHome','testSpeechRecognition','checkUpdate'
].map(name=>'action:'+name);
// Acoes com parametro: value e string curta validada contra a lista.
const PANEL_VALUE_ACTIONS={
 'action:listenSound':PANEL_SOUND_CATEGORIES,
 'action:listenPhrase':Array.from({length:22},(_,i)=>String(i)),
 'action:targetAreaOn':PANEL_TARGET_AREAS,
 'action:targetAreaOff':PANEL_TARGET_AREAS};
export const PANEL_ALLOWLIST={boolean:PANEL_BOOL_KEYS,integerRanges:PANEL_INT_RANGES,
 integerEnums:PANEL_INT_ENUMS,stringEnums:PANEL_STRING_ENUMS,trueActions:PANEL_TRUE_ACTIONS,
 valueActions:PANEL_VALUE_ACTIONS,targetAreas:PANEL_TARGET_AREAS,
 soundCategories:PANEL_SOUND_CATEGORIES};
const PANEL_STATE_KEYS=new Set([...PANEL_BOOL_KEYS,...Object.keys(PANEL_INT_RANGES),
 ...Object.keys(PANEL_INT_ENUMS),...Object.keys(PANEL_STRING_ENUMS),
 ...PANEL_TARGET_AREAS.map(a=>'targetArea:'+a)]);
function validPanelCommand(key,value){
 if(typeof key!=='string')return false;
 if(PANEL_BOOL_KEYS.includes(key))return typeof value==='boolean';
 if(Object.hasOwn(PANEL_INT_RANGES,key)){
  const [min,max]=PANEL_INT_RANGES[key];
  return Number.isInteger(value)&&value>=min&&value<=max;
 }
 if(Object.hasOwn(PANEL_INT_ENUMS,key))return PANEL_INT_ENUMS[key].includes(value);
 if(Object.hasOwn(PANEL_STRING_ENUMS,key))return PANEL_STRING_ENUMS[key].includes(value);
 if(PANEL_TRUE_ACTIONS.includes(key))return value===true;
 if(Object.hasOwn(PANEL_VALUE_ACTIONS,key))return PANEL_VALUE_ACTIONS[key].includes(value);
 return false;
}
// Snapshot da TV: so chaves conhecidas (+ 'info:*' read-only), valores
// planos. Faixa/enum nao sao conferidos aqui: o snapshot e a verdade da TV
// (valor legado nao pode derrubar a sincronizacao inteira); a allowlist
// estrita de tipo/faixa/enum vale para o comando do celular.
function validPanelState(state){
 if(!state||Array.isArray(state)||typeof state!=='object')return false;
 const entries=Object.entries(state);
 if(entries.length>512)return false;
 return entries.every(([key,value])=>
  (PANEL_STATE_KEYS.has(key)||/^info:[A-Za-z0-9_.-]{1,64}$/.test(key))&&
  (typeof value==='boolean'||(typeof value==='number'&&Number.isFinite(value))||
   (typeof value==='string'&&value.length<=4096)));
}
async function panelSync(request,storage,now){
 const tv=await activeTV(storage,request,now);if(!tv)return reply({error:'not_paired'},401);
 const body=await readBody(request,PANEL_BODY_LIMIT);
 if(typeof body.allowed!=='boolean'||!validPanelState(body.state)||
   (body.applied!==undefined&&
    (typeof body.applied!=='string'||!/^[a-f0-9-]{36}$/i.test(body.applied)||
     typeof body.appliedOk!=='boolean'))||
   (body.applied===undefined&&body.appliedOk!==undefined))
  return reply({error:'invalid_state'},400);
 const result=await storage.transaction(async tx=>{
  const before=await tx.get(key2('tv',tv.id));if(!before||before.expiresAt<=now)return null;
  let command=before.panel?.command??null;
  if(command?.state==='pending'){
   // Confirmacao da TV vale mesmo quando o comando foi desligar a trava
   // (allowed=false no mesmo sync): applied/failed, nunca cancelled.
   if(body.applied===command.id)
    command={...command,state:body.appliedOk?'applied':'failed'};
   else if(!body.allowed)command={...command,state:'cancelled'};
   else if(command.expiresAt<=now)command={...command,state:'expired'};
  }
  await tx.put(key2('tv',tv.id),{...before,
   panel:{allowed:body.allowed,state:body.state,at:now,command}});
  const pending=command?.state==='pending'
   ?{id:command.id,key:command.key,value:command.value,expiresAt:command.expiresAt}:null;
  return {command:pending};
 });
 return result?reply(result):reply({error:'not_paired'},401);
}
async function panelPhone(request,storage,now){
 const phone=await activePhone(storage,request,now,'panel');
 if(!phone)return reply({error:'not_paired'},401);
 if(request.method==='GET'){
  const tv=await storage.get(key2('tv',phone.row.tvId));
  if(!tv?.panelPhones?.includes(phone.id))return reply({error:'not_paired'},401);
  const panel=tv.panel,command=panel?.command;
  return reply({online:!!panel&&now-panel.at<=CINEMA_ONLINE_MS,
   allowed:panel?.allowed===true,state:panel?.state??{},
   command:command?{id:command.id,key:command.key,value:command.value,
    state:command.state==='pending'&&command.expiresAt<=now?'expired':command.state}:null,
   at:panel?.at??null});
 }
 const body=await readBody(request,PANEL_BODY_LIMIT);
 if(!Object.hasOwn(body,'value')||!validPanelCommand(body.key,body.value))
  return reply({error:'invalid_command'},400);
 if(!await budget(storage,request,'panel-command',60,now))
  return reply({error:'rate_limited'},429);
 const result=await storage.transaction(async tx=>{
  const tv=await tx.get(key2('tv',phone.row.tvId));
  if(!tv||tv.expiresAt<=now||!tv.panelPhones?.includes(phone.id))
   return {error:'not_paired',status:401};
  const panel=tv.panel;
  if(!panel||now-panel.at>CINEMA_ONLINE_MS||panel.allowed!==true)
   return {error:'tv_unavailable',status:409};
  // Um comando por vez: o pendente anterior e substituido por este.
  const command={id:crypto.randomUUID(),key:body.key,value:body.value,
   state:'pending',expiresAt:now+CINEMA_COMMAND_MS};
  await tx.put(key2('tv',phone.row.tvId),{...tv,panel:{...panel,command}});
  return {commandId:command.id};
 });
 return reply(result,result.status||200);
}
export async function handleCivilPhoneRelay(request,storage,{now=Date.now()}={}){
 const path=new URL(request.url).pathname;
 const methods={
  '/civil-relay/v1/tv/register':'POST','/civil-relay/v1/tv/code':'POST','/civil-relay/v1/tv/poll':'GET',
  '/civil-relay/v1/tv/ack':'POST',
  '/civil-relay/v1/phone/pair':'POST','/civil-relay/v1/phone/send':'POST',
  '/civil-relay/v1/tv/cinema-code':'POST','/civil-relay/v1/tv/cinema':'POST','/civil-relay/v1/phone/cinema-pair':'POST',
  '/civil-relay/v1/tv/overlay-code':'POST','/civil-relay/v1/tv/overlay':'POST','/civil-relay/v1/phone/overlay-pair':'POST',
  '/civil-relay/v1/tv/panel-code':'POST','/civil-relay/v1/tv/panel':'POST','/civil-relay/v1/phone/panel-pair':'POST',
  '/civil-relay/v1/tv/link-code':'POST','/civil-relay/v1/phone/link-pair':'POST'
 };
 const cinemaControl=path==='/civil-relay/v1/phone/cinema';
 const overlayControl=path==='/civil-relay/v1/phone/overlay';
 const panelControl=path==='/civil-relay/v1/phone/panel';
 if(!methods[path]&&!cinemaControl&&!overlayControl&&!panelControl)return reply({error:'not_found'},404);
 if(cinemaControl||overlayControl||panelControl?!['GET','POST'].includes(request.method):request.method!==methods[path])return reply({error:'method_not_allowed'},405);
 try{
  if(cinemaControl)return await controlPhone(request,storage,now,'cinema');
  if(overlayControl)return await controlPhone(request,storage,now,'overlay');
  if(panelControl)return await panelPhone(request,storage,now);
  if(path.endsWith('/tv/cinema'))return await controlSync(request,storage,now,'cinema');
  if(path.endsWith('/tv/overlay'))return await controlSync(request,storage,now,'overlay');
  if(path.endsWith('/tv/panel'))return await panelSync(request,storage,now);
  if(path.endsWith('/tv/register')){
   if(!await budget(storage,request,'register',6,now))return reply({error:'rate_limited'},429);
   const tvToken=secret(),id=await sha(tvToken);
   const pairCode=await issueCode(storage,id,null,now);
   await storage.put(key('tv',id),{createdAt:now,expiresAt:now+DEVICE_MS,phones:[],currentCode:pairCode,events:[],recent:[]});
   return reply({tvToken,code:pairCode,codeExpiresAt:now+PAIR_MS});
  }
  if(path.endsWith('/tv/code')||path.endsWith('/tv/cinema-code')||path.endsWith('/tv/overlay-code')||path.endsWith('/tv/panel-code')||path.endsWith('/tv/link-code')){
   const tv=await activeTV(storage,request,now);if(!tv)return reply({error:'not_paired'},401);
   if(!await budget(storage,request,'code',12,now))return reply({error:'rate_limited'},429);
   const scope=path.endsWith('/tv/link-code')?'all':path.endsWith('/tv/cinema-code')?'cinema':path.endsWith('/tv/overlay-code')?'overlay':path.endsWith('/tv/panel-code')?'panel':'civil';
   const field=SCOPES[scope].codeField;
   const pairCode=await storage.transaction(async tx=>{
    const current=await tx.get(key('tv',tv.id));
    const pin=await issueCode(tx,tv.id,current[field],now,scope);
    await tx.put(key('tv',tv.id),{...current,[field]:pin});
    return pin;
   });
   return reply({code:pairCode,codeExpiresAt:now+PAIR_MS});
  }
  if(path.endsWith('/phone/pair')||path.endsWith('/phone/cinema-pair')||path.endsWith('/phone/overlay-pair')||path.endsWith('/phone/panel-pair')||path.endsWith('/phone/link-pair')){
   if(!await budget(storage,request,'pair',12,now))return reply({error:'rate_limited'},429);
   const data=await readBody(request),pin=String(data.code||'');
   if(!/^[0-9]{8}$/.test(pin))return reply({error:'invalid_code'},400);
   const scope=path.endsWith('/phone/link-pair')?'all':path.endsWith('/phone/cinema-pair')?'cinema':path.endsWith('/phone/overlay-pair')?'overlay':path.endsWith('/phone/panel-pair')?'panel':'civil';
   const field=SCOPES[scope].codeField;
   const phoneToken=secret(),phoneId=await sha(phoneToken);
   const count=await storage.transaction(async tx=>{
    const pending=await tx.get(key('pair',pin));
    if(!pending||pending.expiresAt<=now||(pending.scope||'civil')!==scope)return 0;
    const tv=await tx.get(key('tv',pending.tvId));
    if(!tv||tv.expiresAt<=now||tv[field]!==pin)return 0;
    // Vinculo unico entra nas quatro listas de membros (mesmo teto de
    // dois celulares por lista); escopo antigo entra so na sua.
    const next={...tv,[field]:''};
    let phones=null;
    for(const name of scope==='all'?LINK_SCOPES:[scope]){
     const members=SCOPES[name].members;
     phones=[...(tv[members]||[]).filter(id=>id!==phoneId).slice(-1),phoneId];
     next[members]=phones;
    }
    await tx.delete(key('pair',pin));
    await tx.put(key('tv',pending.tvId),next);
    await tx.put(key('phone',phoneId),{tvId:pending.tvId,scope,expiresAt:now+DEVICE_MS,lastSend:0,count:0,windowAt:now});
    return phones.length;
   });
   return count?reply(scope==='all'
    ?{phoneToken,paired:true,phones:count,scopes:LINK_SCOPES}
    :{phoneToken,paired:true,phones:count}):reply({error:'expired'},404);
  }
  if(path.endsWith('/phone/send')){
   const phone=await activePhone(storage,request,now);if(!phone)return reply({error:'not_paired'},401);
   const body=await readBody(request);
   const alert=validatedNotice(body,now);if(!alert)return reply({error:'invalid_notice'},400);
   const row=phone.row;
   const recent=now-row.windowAt<600000?row:{...row,windowAt:now,count:0};
   if(recent.count>=20)return reply({error:'rate_limited'},429);
   await storage.put(key('phone',phone.id),{...recent,count:recent.count+1,lastSend:now});
   // Clock-independent identifier for the SAME substantive warning, including
   // text coming from the notification vs accessibility UI. Do not use a
   // coarse time/geographic heuristic that could hide a second real warning.
   const core=civilBroadcastFingerprintText(alert.text,alert.severity);
   const fingerprint=await sha(alert.type+':'+alert.severity+':'+core);
   const label=deviceLabel(body.deviceLabel);
   // Read the TV record INSIDE its transaction. Two phones can POST together;
   // stale copies of the TV state could otherwise each create a separate ID.
   const decision=await storage.transaction(async tx=>{
    const tv=await tx.get(key('tv',phone.row.tvId));
    if(!tv||tv.expiresAt<=now||!tv.phones?.includes(phone.id))
     return {error:'not_paired'};
    // Tombstones (tv.recent) outlive the 5-minute event: real warnings are
    // remembered for 24h, manual tests only for the old short window. The
    // fingerprint already encodes the type, so the incoming type picks the
    // window. Entries are pruned here, on the next send.
    const windowMs=alert.type==='test'?TEST_DEDUPE_MS:TOMBSTONE_MS;
    const previous=(tv.recent||[]).filter(x=>
     now-x.at<(x.type==='test'?TEST_DEDUPE_MS:TOMBSTONE_MS));
    const events=(tv.events||[]).filter(x=>x.expiresAt>now).slice(-9);
    const repeated=previous.find(x=>now-x.at<windowMs&&
     (x.hash===fingerprint||
      (x.type===alert.type&&x.severity===alert.severity&&now-x.at<CONTAINMENT_MS&&
       civilBroadcastSameWarning(core,x.core))));
    if(repeated){
     const prior=events.find(x=>x.id===repeated.id);
     if(prior&&phone.id!==prior.firstPhone&&!prior.secondPhone){
      prior.secondPhone=phone.id;
      prior.secondDevice=label;
      prior.secondReceivedAt=now;
      prior.secondObservedAt=alert.observedAt;
      await tx.put(key('tv',phone.row.tvId),{...tv,events});
     }
     // Same id as the first acceptance, no new event, tombstone not renewed.
     return {accepted:true,duplicate:true,id:prior?.id||repeated.id||'',
      firstDevice:prior?.firstDevice||repeated.firstDevice||'Celular sem identificação',
      firstReceivedAt:prior?.firstReceivedAt||repeated.firstReceivedAt||0,
      consumed:!!repeated.ackedAt};
    }
    alert.id=crypto.randomUUID();
    alert.fingerprint=fingerprint; // lets the TV dedupe by content, not only UUID
    alert.firstPhone=phone.id; // internal; redacted from the TV poll
    alert.firstDevice=label;
    alert.firstReceivedAt=now; // Worker server clock, not phone detection clock
    alert.firstObservedAt=alert.observedAt;
    events.push(alert);
    await tx.put(key('tv',phone.row.tvId),
      {...tv,events,recent:[...previous.filter(x=>x.hash!==fingerprint),
       {hash:fingerprint,id:alert.id,at:now,type:alert.type,severity:alert.severity,
        core,firstDevice:label,firstReceivedAt:now}]
       .slice(-TOMBSTONE_MAX)});
    return {accepted:true,duplicate:false,id:alert.id,firstDevice:label,
      firstReceivedAt:now,expiresAt:alert.expiresAt};
   });
   return decision.error==='not_paired'?reply({error:'not_paired'},401):reply(decision);
  }
  if(path.endsWith('/tv/ack')){
   // Optional consumption ack: a TV that already displayed the warning can
   // retire it from the poll queue immediately instead of waiting for the
   // 5-minute expiry. The tombstone stays, so a phone replay after the ack
   // is still a duplicate. Older TVs never call this and are unaffected.
   // The TV must ack only AFTER confirmed display: acking on receipt and
   // then crashing would retire a warning nobody saw.
   const tv=await activeTV(storage,request,now);if(!tv)return reply({error:'not_paired'},401);
   const body=await readBody(request);
   const ids=Array.isArray(body.ids)?body.ids:(typeof body.id==='string'?[body.id]:null);
   if(!ids||!ids.length||ids.length>20||
     ids.some(id=>typeof id!=='string'||!/^[a-f0-9-]{36}$/i.test(id)))
    return reply({error:'invalid_ack'},400);
   const wanted=new Set(ids.map(id=>id.toLowerCase()));
   const acked=await storage.transaction(async tx=>{
    const current=await tx.get(key('tv',tv.id));
    if(!current||current.expiresAt<=now)return null;
    const recognized=new Set();
    const events=(current.events||[]).filter(e=>{
     if(wanted.has(String(e.id||'').toLowerCase())){recognized.add(e.id);return false;}
     return e.expiresAt>now;
    });
    const recent=(current.recent||[]).map(x=>{
     if(!wanted.has(String(x.id||'').toLowerCase()))return x;
     recognized.add(x.id);
     return x.ackedAt?x:{...x,ackedAt:now};
    });
    if(recognized.size)await tx.put(key('tv',tv.id),{...current,events,recent});
    return [...recognized];
   });
   return acked?reply({acked,at:now}):reply({error:'not_paired'},401);
  }
  if(path.endsWith('/tv/poll')){
   const tv=await activeTV(storage,request,now);if(!tv)return reply({error:'not_paired'},401);
   const events=(tv.row.events||[]).filter(e=>e.expiresAt>now&&e.receivedAt<=now+15000)
    .slice(-10).map(({firstPhone,secondPhone,...visible})=>visible);
   return reply({events,pairedPhones:(tv.row.phones||[]).length,at:now});
  }
 }catch(e){
  if(e instanceof SyntaxError||e?.message==='invalid')return reply({error:'invalid_body'},400);
  return reply({error:'temporarily_unavailable'},503);
 }
 return reply({error:'not_found'},404);
}
