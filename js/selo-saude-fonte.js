/* Selo de saúde e idade da fonte (maquete aprovada em 2026-12-20).
   Verde = saudável, amarelo = atrasada/parcial, vermelho = sem resposta.
   Sem resposta, a idade é "desconhecido": nunca fingir frescor.
   A saúde é da consulta ao catálogo (MonitorFreshness), não do evento. */
(function(root){
'use strict';
const SOURCES=['USGS','EMSC','USP'];
function ageText(ts,now=Date.now()){
  if(!ts||!Number.isFinite(Number(ts)))return 'desconhecido';
  const seconds=Math.max(0,Math.floor((now-Number(ts))/1000));
  if(seconds<45)return 'agora mesmo';
  if(seconds<3600)return 'há '+Math.max(1,Math.round(seconds/60))+' min';
  if(seconds<86400){const h=Math.floor(seconds/3600),m=Math.floor(seconds%3600/60);return 'há '+h+'h'+(m?' '+m+'min':'');}
  return 'há '+Math.floor(seconds/86400)+' d';
}
function durationText(ms){
  if(ms==null||!Number.isFinite(Number(ms))||Number(ms)<0)return 'desconhecido';
  const value=Number(ms);
  if(value<1000)return Math.round(value)+' ms';
  return (value/1000).toLocaleString('pt-BR',{minimumFractionDigits:1,maximumFractionDigits:1})+' segundos';
}
function nextCheckText(snap,now=Date.now()){
  if(!snap||!snap.lastAttempt||!snap.interval)return 'desconhecido';
  const at=snap.lastAttempt+snap.interval;
  if(at<=now)return 'a qualquer momento';
  const seconds=Math.ceil((at-now)/1000);
  return seconds<60?'em '+seconds+' s':'em '+Math.ceil(seconds/60)+' min';
}
function classify(snap,now=Date.now()){
  const s=snap||{},state=s.state||'waiting';
  if(state==='fresh')return{tone:'green',state,label:'Fonte saudável',detail:'resposta normal',age:ageText(s.lastOk,now),ageCaption:'ATUALIZADO'};
  if(state==='stale')return{tone:'yellow',state,label:'Fonte atrasada',detail:'último dado válido',age:ageText(s.lastOk,now),ageCaption:'ATUALIZADO'};
  if(state==='partial')return{tone:'yellow',state,label:'Consulta parcial',detail:'último dado válido',age:ageText(s.lastOk,now),ageCaption:'ATUALIZADO'};
  if(state==='waiting')return{tone:'yellow',state,label:'Aguardando consulta',detail:'sem resposta válida ainda',age:'desconhecido',ageCaption:'NÃO FINGIR FRESCOR'};
  if(state==='paused'||state==='disabled')return{tone:'yellow',state,label:'Integração pausada',detail:'sem consultas automáticas',age:'desconhecido',ageCaption:'NÃO FINGIR FRESCOR'};
  return{tone:'red',state,label:'Sem resposta',detail:'idade desconhecida',age:'desconhecido',ageCaption:'NÃO FINGIR FRESCOR'};
}
function permalink(item,loc){
  const id=item&&item.id!=null?String(item.id):'';
  if(!id)return '';
  const base=loc&&loc.origin&&loc.pathname?loc.origin+loc.pathname:'https://monitorglobal.top/';
  return base+'?evento='+encodeURIComponent(id);
}
root.SeloSaudeFonte={SOURCES,ageText,durationText,nextCheckText,classify,permalink};
if(typeof document==='undefined')return;

let currentItem=null,sheet=null,sheetSource=null,opener=null,timer=null;
const el=(tag,cls,text)=>{const n=document.createElement(tag);if(cls)n.className=cls;if(text!=null)n.textContent=text;return n;};
const snapshot=name=>root.MonitorFreshness?.snapshot?root.MonitorFreshness.snapshot(name):{name,state:'waiting'};
function reportedNames(item){
  try{return new Set((root.evidenciasFontes?root.evidenciasFontes(item).sources:[]).map(x=>String(x).toUpperCase()));}
  catch(e){return new Set();}
}
function sourceButton(name,reported){
  const snap=snapshot(name),info=classify(snap);
  const btn=el('button','selo-fonte-row');btn.type='button';btn.dataset.tone=info.tone;btn.dataset.source=name;
  btn.setAttribute('aria-label',name+': '+info.label+', atualizado '+info.age+'. Toque para detalhar.');
  const dot=el('span','selo-fonte-dot');dot.setAttribute('aria-hidden','true');
  const main=el('span','selo-fonte-main');
  main.append(el('strong',null,name),el('small',null,info.label+' · '+info.detail+(reported?' · reportou este evento':'')));
  const age=el('span','selo-fonte-age');
  age.append(el('strong',null,info.age),el('small',null,info.ageCaption));
  btn.append(dot,main,age);
  btn.addEventListener('click',()=>openSheet(name,btn));
  return btn;
}
function renderList(host){
  if(!host||!currentItem)return;
  const reported=reportedNames(currentItem);
  host.replaceChildren(...SOURCES.map(name=>sourceButton(name,reported.has(name))));
}
function tile(label,value){
  const box=el('div','selo-fonte-tile');
  box.append(el('small',null,label),el('strong',null,value));
  return box;
}
function renderSheet(){
  if(!sheet||!sheetSource)return;
  const snap=snapshot(sheetSource),info=classify(snap),now=Date.now();
  const body=sheet.querySelector('.selo-fonte-sheet-body');body.replaceChildren();
  const head=el('div','selo-fonte-sheet-head');
  const title=el('h3',null,sheetSource);title.id='selo-fonte-sheet-title';
  const status=el('p','selo-fonte-sheet-status');status.dataset.tone=info.tone;
  status.append(el('span','selo-fonte-dot'),document.createTextNode(info.label));
  head.append(title,status);body.append(head);
  const grid=el('div','selo-fonte-tiles');
  grid.append(
    tile('ÚLTIMA ATUALIZAÇÃO',info.tone==='red'?'desconhecido':ageText(snap.lastOk,now).replace(/^há /,'há ')),
    tile('ÚLTIMA RESPOSTA BOA',snap.lastOk?new Date(snap.lastOk).toLocaleTimeString('pt-BR',{hour:'2-digit',minute:'2-digit'}):'nenhuma nesta sessão'),
    tile('TEMPO DE RESPOSTA',durationText(snap.lastDurationMs)),
    tile('PRÓXIMA VERIFICAÇÃO',nextCheckText(snap,now))
  );
  body.append(grid);
  const note=info.tone==='red'
    ?'A última consulta não retornou dados válidos. A idade é desconhecida: o Argos não finge que o dado é novo. Isso não significa ausência de eventos.'
    :info.tone==='yellow'
      ?'O último dado válido continua visível, com o atraso declarado. Uma falha nunca renova o horário da última resposta boa.'
      :'Consulta dentro do prazo esperado. O horário é o da consulta ao catálogo, não o do evento.';
  body.append(el('p','selo-fonte-sheet-note',note));
  if(snap.error)body.append(el('p','selo-fonte-sheet-error',String(snap.error).slice(0,300)));
}
function openSheet(name,from){
  sheetSource=name;opener=from||document.activeElement;
  if(!sheet){
    sheet=el('dialog','selo-fonte-sheet');sheet.id='selo-fonte-sheet';
    sheet.setAttribute('aria-labelledby','selo-fonte-sheet-title');
    const close=el('button','selo-fonte-sheet-close','×');close.type='button';
    close.setAttribute('aria-label','Fechar detalhes da fonte');
    close.addEventListener('click',()=>sheet.close());
    sheet.append(close,el('div','selo-fonte-sheet-body'));
    sheet.addEventListener('click',event=>{
      if(event.target!==sheet)return;
      const r=sheet.getBoundingClientRect();
      if(event.clientX<r.left||event.clientX>r.right||event.clientY<r.top||event.clientY>r.bottom)sheet.close();
    });
    sheet.addEventListener('close',()=>{sheetSource=null;opener?.focus?.({preventScroll:true});});
    document.body.append(sheet);
  }
  renderSheet();
  if(!sheet.open)sheet.showModal();
}
async function copyPermalink(btn,url){
  const original='Copiar';
  try{
    if(root.navigator?.clipboard?.writeText)await root.navigator.clipboard.writeText(url);
    else{
      const ta=el('textarea');ta.value=url;ta.setAttribute('readonly','');
      ta.style.position='fixed';ta.style.opacity='0';document.body.append(ta);
      ta.select();document.execCommand('copy');ta.remove();
    }
    btn.textContent='Copiado ✓';
  }catch(e){btn.textContent='Copie o link acima';}
  setTimeout(()=>{if(btn.isConnected)btn.textContent=original;},2400);
}
function mount(item){
  const box=document.getElementById('pd-source-trust');
  if(!box||!item)return;
  currentItem=item;
  box.querySelector('.selo-fonte')?.remove();
  const section=el('section','selo-fonte');
  section.setAttribute('aria-label','Saúde e idade das fontes e link direto do evento');
  const url=permalink(item,root.location);
  if(url){
    const card=el('div','selo-fonte-permalink');
    card.append(el('strong',null,'Link direto deste evento'),el('small',null,'Abre o mesmo sismo, mapa, revisão e fontes.'));
    const row=el('div','selo-fonte-permalink-row');
    const input=el('input');input.type='text';input.readOnly=true;input.value=url;
    input.setAttribute('aria-label','Link direto deste evento');
    input.addEventListener('focus',()=>input.select());
    const copy=el('button','selo-fonte-copy','Copiar');copy.type='button';
    copy.addEventListener('click',()=>copyPermalink(copy,url));
    row.append(input,copy);card.append(row);section.append(card);
  }
  const head=el('div','selo-fonte-head');
  head.append(el('h4',null,'Fontes deste evento'),el('small',null,'toque para detalhar'));
  const list=el('div','selo-fonte-list');
  section.append(head,list);
  box.append(section);
  renderList(list);
  if(timer)clearInterval(timer);
  timer=setInterval(()=>{
    if(document.hidden||!section.isConnected)return;
    renderList(list);
    if(sheet?.open)renderSheet();
  },15000);
}
function openFromPermalink(){
  let id='';
  try{id=new URLSearchParams(root.location.search).get('evento')||'';}catch(e){}
  if(!id||id.length>200)return;
  const started=Date.now();
  const attempt=()=>{
    const item=root.EventStore?.getById?.(id);
    if(item){
      root.EventStore.setSelected(id);
      if(item.type==='earthquake'||(item.mag!=null&&!item.type)){
        const idx=Array.isArray(root.globalEvents)?root.globalEvents.findIndex(e=>e&&e.id===id):-1;
        if(idx>=0&&typeof root.showEventDetails==='function')root.showEventDetails(idx,false,true);
      }else if(typeof root.showAlertDetails==='function')root.showAlertDetails(item,false,true);
      return;
    }
    if(Date.now()-started<90000)setTimeout(attempt,500);
  };
  attempt();
}
function init(){
  if(typeof root.renderConsolidacaoFonte==='function'&&!root.renderConsolidacaoFonte.__seloSaudeFonte){
    const original=root.renderConsolidacaoFonte;
    const wrapped=function(item){original(item);mount(item);};
    wrapped.__seloSaudeFonte=true;
    root.renderConsolidacaoFonte=wrapped;
  }
  openFromPermalink();
}
if(document.readyState==='loading')document.addEventListener('DOMContentLoaded',init,{once:true});
else init();
})(typeof window!=='undefined'?window:globalThis);
