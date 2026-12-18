package top.monitorglobal.tv;

/**
 * Encaixe do titulo longo da tarja, sem clip silencioso:
 * 1) encolhe a fonte da linha unica ate o piso (31 -> 22 no
 *    headline sismico; os titulos da foto das Curilas cabem
 *    ~29 e ~25,5 sem rolar);
 * 2) se ainda nao couber, quebra em duas linhas como o
 *    regional ja fazia (19, piso 16), preferindo o corte no
 *    " · " e balanceando as linhas;
 * 3) so entao reticencias avisadas na segunda linha.
 * Nunca marquee cortando dos dois lados, nunca clip sem aviso.
 * Matematica pura: a medicao real (Paint) entra injetada.
 */
final class HeadlineFit {
 private HeadlineFit(){}

 interface Measure{float width(String text,float size);}

 static final int ONE_LINE=0,TWO_LINES=1,ELLIPSIS=2;
 /** Piso da linha unica do headline e das duas linhas. */
 static final float HEADLINE_FLOOR=22f,TWO_LINE_SIZE=19f,TWO_LINE_FLOOR=16f;

 static final class Plan{
  final int mode;final float size;final String line1,line2;
  Plan(int mode,float size,String line1,String line2){
   this.mode=mode;this.size=size;this.line1=line1;this.line2=line2;
  }
 }

 /** Maior fonte (passos de 0,5) entre size e floor que cabe;
  *  devolve floor se nem no piso couber. */
 static float fitSize(String text,float size,float floor,float width,
                      Measure measure){
  float chosen=size;
  while(chosen>floor&&measure.width(text,chosen)>width)chosen-=.5f;
  return Math.max(floor,chosen);
 }

 static Plan plan(String raw,float size,float floor,float width,
                  Measure measure){
  String text=raw==null?"":raw.trim();
  float one=fitSize(text,size,floor,width,measure);
  if(measure.width(text,one)<=width)
   return new Plan(ONE_LINE,one,text,"");
  // Duas linhas: melhor corte (menor linha mais larga),
  // preferindo o separador " · " quando empatar de perto.
  int best=-1;float bestScore=Float.MAX_VALUE;
  for(int i=0;i<text.length();i++){
   if(text.charAt(i)!=' ')continue;
   String a=text.substring(0,i).trim(),b=text.substring(i+1).trim();
   if(a.isEmpty()||b.isEmpty())continue;
   float score=Math.max(measure.width(a,TWO_LINE_SIZE),
                        measure.width(b,TWO_LINE_SIZE));
   boolean separator=a.endsWith("·")||b.startsWith("·");
   if(separator)score*=.92f;
   if(score<bestScore){bestScore=score;best=i;}
  }
  if(best>0){
   String a=text.substring(0,best).trim(),b=text.substring(best+1).trim();
   float two=Math.min(fitSize(a,TWO_LINE_SIZE,TWO_LINE_FLOOR,width,measure),
                      fitSize(b,TWO_LINE_SIZE,TWO_LINE_FLOOR,width,measure));
   if(measure.width(a,two)<=width&&measure.width(b,two)<=width)
    return new Plan(TWO_LINES,two,a,b);
   // Ultimo recurso: reticencias AVISADAS, nunca clip mudo.
   return new Plan(ELLIPSIS,TWO_LINE_FLOOR,
    ellipsize(a,TWO_LINE_FLOOR,width,measure),
    ellipsize(b,TWO_LINE_FLOOR,width,measure));
  }
  return new Plan(ELLIPSIS,floor,ellipsize(text,floor,width,measure),"");
 }

 static String ellipsize(String text,float size,float width,Measure measure){
  if(measure.width(text,size)<=width)return text;
  String shown=text;
  while(!shown.isEmpty()&&measure.width(shown+"…",size)>width)
   shown=shown.substring(0,shown.offsetByCodePoints(shown.length(),-1));
  return shown.trim()+"…";
 }
}
