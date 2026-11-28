// National weather explanation: AI may order categories, never write or change weather facts.
// Finite catalogue; no location, timestamps, numerical measurements or free text cross this boundary.
export const NATIONAL_AI_POLICY='national-meteo-category-order-v1';
export const GROUPS=Object.freeze({
 comparison:Object.freeze(['coverage','spread','rain_members']),
 ensemble:Object.freeze(['quantiles','member_frequency','accumulation']),
 profile:Object.freeze(['cape','cin','lifted_index','shear'])
});
export function categoryRequest(kind,ids){
 if(!Object.hasOwn(GROUPS,kind)||!Array.isArray(ids)||!ids.length||ids.length>GROUPS[kind].length||
    new Set(ids).size!==ids.length||ids.some(id=>!GROUPS[kind].includes(id)))return null;
 return {kind,ids:GROUPS[kind].filter(id=>ids.includes(id))};
}
// Only a complete permutation is accepted. Missing and duplicate IDs are not permitted.
export function validateCategoryOrder(request,result){
 if(!request||!Array.isArray(result)||result.length!==request.ids.length||
    new Set(result).size!==result.length||result.some(id=>!request.ids.includes(id)))return null;
 return [...result];
}
export function orderVerifiedLines(kind,items,ordered){
 if(!Array.isArray(items)||items.some(x=>!x||typeof x.text!=='string'||!x.text))return null;
 const request=categoryRequest(kind,items.map(x=>x.id));
 if(!request)return null;
 const ids=validateCategoryOrder(request,ordered)||request.ids;
 return ids.map(id=>items.find(x=>x.id===id).text);
}
// Selection is optional; caller must supply an explicitly authorized, quota-protected provider.
// This pure contract is deliberately not a deployed endpoint.
export async function selectNationalOrder(kind,ids,{enabled=false,select}={}){
 const request=categoryRequest(kind,ids);
 if(!request)return null;
 const fallback={policy:NATIONAL_AI_POLICY,kind,ids:request.ids,mode:'rules-local'};
 if(!enabled||request.ids.length<2||typeof select!=='function')return fallback;
 try{
  const result=await select({kind,ids:[...request.ids]});
  if(!result||!['gemini','workers-ai'].includes(result.provider))return fallback;
  const order=validateCategoryOrder(request,result.ids);
  return order?{...fallback,ids:order,mode:result.provider}:fallback;
 }catch{return fallback;}
}
