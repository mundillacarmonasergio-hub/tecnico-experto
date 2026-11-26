// Motor ASCII determinista; coordenadas y opacidad por carácter.
export const DURATION = 13500;
export const DISSOLVE_START = 7600;
export const DISSOLVE_END = 11700;
export const GLYPHS = " .:-=+*#%@";
export const COLORS = ["#190913","#45132d","#6c2043","#a83b69","#d15b92","#e97eaf","#f49cc5","#ffb9d9","#ffdbec","#fff1f8"];
export const CORE_COLORS = ["#241504","#523008","#84500c","#b67b15","#dca32a","#f3c34a","#ffdc74","#ffeda8","#fff5c9","#fffbe5"];
const PETAL_END = 10100;
const CORE_START = 10450;
function clamp(n){return Math.max(0,Math.min(1,n))}
function ease(n){const t=clamp(n);return t*t*(3-2*t)}
function hash(n){n=Math.imul(n^0x9e3779b9,0x85ebca6b);n=Math.imul(n^(n>>>13),0xc2b2ae35);return ((n^(n>>>16))>>>0)/4294967296}
function makeSurface(){
 const points=[];
 // Pétalos redondeados y cóncavos, escalonados hacia el centro.
 const rings=[
  {n:5,r:1,root:.08,h:.01,w:.43,offset:.1,rim:.25},
  {n:5,r:.73,root:.06,h:.13,w:.32,offset:.73,rim:.25},
  {n:4,r:.46,root:.035,h:.26,w:.22,offset:1.36,rim:.27},
  {n:3,r:.23,root:.015,h:.37,w:.115,offset:1.95,rim:.22}
 ];
 for(let k=0;k<rings.length;k++){
  const ring=rings[k];
  for(let p=0;p<ring.n;p++){
   const base=p*Math.PI*2/ring.n+ring.offset,ca=Math.cos(base),sa=Math.sin(base);
   for(let a=0;a<=52;a++){
    const u=a/52, envelope=Math.sin(Math.PI*u)**.54;
    for(let b=0;b<=34;b++){
     const v=b/17-1;
     const r=ring.root+(ring.r-ring.root)*u-.075*ring.r*v*v*Math.sin(Math.PI*u);
     const w=v*ring.w*envelope;
     const z=ring.h+.10*u+ring.rim*u**3+.19*ring.r*v*v*envelope+.065*ring.r*Math.sin(Math.PI*u);
     const rim=Math.exp(-(((u-.88)/.14)**2));
     const fold=Math.cos(v*7+u*2.1);
     const light=clamp(.12+.34*u+.20*rim+.15*Math.abs(v)+.10*fold+.09*Math.cos(base-.7));
     const angle=base+v*.35;
     // Capullo vertical: pétalos envolventes, anchos en la mitad y
     // estrechos en los extremos. Cada punto tiene una posición cerrada
     // y otra abierta; no se sustituye una figura por otra.
     const budRadius=(.065+(.29-k*.035)*Math.sin(Math.PI*u)**.75)*(1-.09*v*v);
     const budAngle=base+v*.72+u*.55;
     const bx=budRadius*Math.cos(budAngle);
     const by=budRadius*Math.sin(budAngle);
     const bz=-.72+(1.45-k*.09)*u+.065*k+.08*v*v*Math.sin(Math.PI*u);
     points.push({x:r*ca-w*sa,y:r*sa+w*ca,z,bx,by,bz,light,u,k,a,cosLight:Math.cos(angle-.8),sinLight:Math.sin(angle-.8)});
    }
   }
  }
 }
 return points;
}
const surface = makeSurface();
function flowerFrame(ms,cols,rows,reduced=false){
 const depth=new Float32Array(cols*rows);depth.fill(-Infinity);
 const shade=new Uint8Array(cols*rows);
 const t=Math.max(0,ms);
 const grow=ease((t-100)/1750);
 const opening=ease((t-2050)/3300);
 const scale=Math.min(cols*.37,rows*.64)*(.035+.965*grow);
 // La rotación nunca se detiene al terminar la apertura.
 const rotation=.12+t*(reduced?.00020:.00035);
 // Vista lateral al inicio, que se eleva gradualmente al abrirse.
 const tilt=(1-opening)*(reduced?1.08:1.20)+opening*(reduced?.28:.28+.045*Math.sin(t*.0011));
 const c=Math.cos(rotation),s=Math.sin(rotation),ct=Math.cos(tilt),st=Math.sin(tilt);
 const unfold=[0,1,2,3].map(k=>ease((t-2050-k*260)/2450));
 const aspect=.56;
 for(const p of surface){
  const o=unfold[p.k];
  const xx=p.bx+(p.x-p.bx)*o;
  const yy=p.by+(p.y-p.by)*o;
  const x=xx*c-yy*s,y=xx*s+yy*c;
  const z=p.bz+(p.z-p.bz)*o;
  const d=y*st+z*ct, perspective=4/(4-d);
  const col=Math.round((cols-1)/2+x*scale*perspective);
  const row=Math.round((rows-1)/2+(y*ct-z*st)*scale*perspective*aspect);
  if(col<0||row<0||col>=cols||row>=rows)continue;
  const idx=row*cols+col;
  if(d<=depth[idx])continue;
  depth[idx]=d;
  const light=clamp(p.light+.13*(p.cosLight*c-p.sinLight*s)+.06*d);
  shade[idx]=1+Math.round(light*(GLYPHS.length-2));
 }
 return shade;
}
let dissolveCache=null;
export function makeAsciiFrame(ms,cols,rows,reduced=false){
 if(ms<DISSOLVE_START){
  const shade=flowerFrame(ms,cols,rows,reduced);
  return Array.from(shade,(level,i)=>level?{col:i%cols,row:Math.floor(i/cols),level,alpha:1}:null).filter(Boolean);
 }
 const progress=clamp((ms-DISSOLVE_START)/(PETAL_END-DISSOLVE_START));
 if(ms>=DISSOLVE_END)return [];
 // Solo se calcula una vez la silueta de partida de la disolución.
 if(!dissolveCache||dissolveCache.cols!==cols||dissolveCache.rows!==rows||dissolveCache.reduced!==reduced){
  dissolveCache={cols,rows,reduced,frozen:flowerFrame(DISSOLVE_START,cols,rows,reduced)};
 }
 const frozen=dissolveCache.frozen;
 const rotation=(ms-DISSOLVE_START)*(reduced?.00020:.00035);
 const c=Math.cos(rotation),s=Math.sin(rotation);
 const cells=[];
 for(let i=0;i<frozen.length;i++){
  if(!frozen[i]||progress>=1)continue;
  const col=i%cols,row=Math.floor(i/cols);
  const noise=hash(i+17);
  const front=.62*(col/Math.max(1,cols-1))+.38*noise;
  const start=.34*front;
  const local=clamp((progress-start)/Math.max(.1,1-start));
  const vanish=ease(local/(.78+.22*noise));
  const alpha=(1-vanish)*(1-.12*progress);
  if(alpha<=.015)continue;
  const drift=local*local*(reduced?.55:1);
  // Continuar la rotación durante la dispersión, sin congelar el fotograma.
  const x=col-(cols-1)/2,y=(row-(rows-1)/2)/.56;
  cells.push({col:(cols-1)/2+x*c-y*s+drift*cols*(.12+.36*noise),row:(rows-1)/2+(x*s+y*c)*.56-drift*rows*(.06+.38*hash(i+9000)),level:Math.max(1,Math.round(frozen[i]*(1-.6*local))),alpha});
 }
 return cells.concat(coreFrame(ms,cols,rows,reduced));
}

 // El núcleo se revela al separarse los pétalos y conserva su propia geometría.
 // Su radio depende del mismo tamaño proyectado de la rosa.
function coreFrame(ms,cols,rows,reduced){
 const reveal=ease((ms-DISSOLVE_START)/1150);
 if(reveal<=0)return [];
 const progress=clamp((ms-CORE_START)/(DISSOLVE_END-CORE_START));
 const scale=Math.min(cols*.37,rows*.64);
 const radius=scale*.21;
 const turn=.12+ms*(reduced?.00020:.00035);
 const c=Math.cos(turn),s=Math.sin(turn);
 const cells=[];
 const cx=(cols-1)/2,cy=(rows-1)/2-scale*.04;
 const grid=new Map();
 for(let i=0;i<1100;i++){
  const angle=i*2.399963229728653;
  const q=Math.sqrt((i+.5)/1100);
  const r=radius*q*(.93+.07*Math.cos(angle*5));
  const x=r*Math.cos(angle),y=r*Math.sin(angle);
  const col=Math.round(cx+x*c-y*s);
  const row=Math.round(cy+(x*s+y*c)*.56);
  if(col<0||col>=cols||row<0||row>=rows)continue;
  const level=Math.min(9,Math.max(3,Math.round(5+2*(1-q)+2*Math.cos(angle+turn)*q)));
  const key=row*cols+col;
  if(!grid.has(key)||grid.get(key)<level)grid.set(key,level);
 }
 for(const [key,level] of grid){
  const col=key%cols,row=Math.floor(key/cols),noise=hash(key+7921);
  const local=clamp((progress-.20*noise)/(1-.20*noise));
  const alpha=reveal*(1-ease(local));
  if(alpha<=.015)continue;
  const drift=local*local*(reduced?.55:1);
  const dx=col-cx,dy=(row-cy)/.56;
  const length=Math.hypot(dx,dy)||1;
  cells.push({col:col+dx/length*radius*drift*2+drift*cols*.10,row:row+dy/length*radius*.56*drift*2-drift*rows*.15,level:Math.max(2,Math.round(level*(1-.35*local))),alpha,core:true});
 }
 return cells;
}
