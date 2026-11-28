import {KEY,PREF,loadRecords,saveRecords,sanitizeRecord,describe} from './phone-meteo-history.mjs';
const $=id=>document.getElementById(id),panel=$('meteo-history-panel'),enabled=$('meteo-history-enabled'),status=$('meteo-history-status'),list=$('meteo-history-list'),filter=$('meteo-history-filter');
let memory=[],storageAvailable=true;
try{enabled.checked=localStorage.getItem(PREF)==='yes';memory=loadRecords(localStorage);}catch{storageAvailable=false;enabled.disabled=true;}
const br=t=>new Date(t).toLocaleString('pt-BR',{timeZone:'America/Sao_Paulo',day:'2-digit',month:'2-digit',year:'numeric',hour:'2-digit',minute:'2-digit'})+' BRT';
function text(parent,tag,value){const n=document.createElement(tag);n.textContent=value;parent.append(n);return n;}
function persist(){try{memory=saveRecords(localStorage,memory);return true;}catch{storageAvailable=false;status.textContent='Armazenamento local indisponível; registros não foram gravados.';return false;}}
function render(){
 list.replaceChildren();if(!storageAvailable){status.textContent='Armazenamento local indisponível.';return;}
 if(enabled.checked)persist();
 if(!storageAvailable)return;
 status.textContent=memory.length+' registro(s) · '+(enabled.checked?'histórico ativo':'histórico pausado');
 const selected=memory.filter(r=>filter.value==='all'||r.kind===filter.value);
 if(!selected.length)text(list,'p','Nenhum registro neste filtro.');
 for(const r of selected){
  const card=document.createElement('article');card.style.cssText='border-top:1px solid #333;padding:8px 0;overflow-wrap:anywhere';const d=describe(r);
  text(card,'strong',d.title);text(card,'p',(r.kind==='forecast'?'Consulta: ':'Observação: ')+br(r.time));text(card,'p',d.source+' · '+d.details);
  if(r.kind==='forecast')text(card,'small','Janela prevista: '+br(r.from)+' → '+br(r.to)+' · ponto não armazenado');
  if(r.previousTime)text(card,'small','Quadro anterior: '+br(r.previousTime));
  list.append(card);
 }
}
function close(){panel.hidden=true;}
$('meteo-history-toggle').addEventListener('click',()=>{window.MonitorMap?.closeStationMenu?.();panel.hidden=false;memory=loadRecords(localStorage);render();panel.scrollIntoView({block:'start'});});
$('meteo-history-close').addEventListener('click',close);window.addEventListener('argos-history-pause',close);
enabled.addEventListener('change',()=>{
 try{localStorage.setItem(PREF,enabled.checked?'yes':'no');if(!enabled.checked)memory=loadRecords(localStorage);render();}catch{storageAvailable=false;enabled.checked=false;status.textContent='Não foi possível salvar a preferência local.';}
});
filter.addEventListener('change',render);
$('meteo-history-clear').addEventListener('click',()=>{try{localStorage.removeItem(KEY);memory=[];render();}catch{status.textContent='Não foi possível apagar o armazenamento.';}});
window.addEventListener('argos-meteo-history',e=>{
 if(!enabled.checked||!storageAvailable)return;
 const r=sanitizeRecord(e.detail);if(!r)return;
 memory=[r,...memory];if(persist()&&!panel.hidden)render();
});
