// Motor ASCII determinista; coordenadas y opacidad por carácter.
export const DURATION = 14100;
export const DISSOLVE_START = 7600;
export const DISSOLVE_END = 12300;
export const GLYPHS = " .:-=+*#%@";
export const COLORS = ["#190913","#45132d","#6c2043","#a83b69","#d15b92","#e97eaf","#f49cc5","#ffb9d9","#ffdbec","#fff1f8"];
export const CORE_COLORS = ["#241504","#523008","#84500c","#b67b15","#dca32a","#f3c34a","#ffdc74","#ffeda8","#fff5c9","#fffbe5"];
const PETAL_END = 10800;
const CORE_START = 11050;
const PETAL_ORDER = [0,2,4,1,3,5,7,9,6,8,10,12,11,13,14,16,15];
const petalGeometry = [];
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
   const id=petalGeometry.length;
   petalGeometry.push({x:ca*ring.r*.56,y:sa*ring.r*.56,z:ring.h+.18});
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
     points.push({x:r*ca-w*sa,y:r*sa+w*ca,z,bx,by,bz,light,u,k,a,id,cosLight:Math.cos(angle-.8),sinLight:Math.sin(angle-.8)});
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
 const owners=new Int8Array(cols*rows);owners.fill(-1);
 const alphas=new Float32Array(cols*rows);
 const t=Math.max(0,ms);
 const grow=ease((t-100)/1750);
 const opening=ease((t-2050)/3300);
 const scale=Math.min(cols*.37,rows*.64)*(.035+.965*grow);
 // La rotación nunca se detiene al terminar la apertura.
 const rotation=.12+t*(reduced ? .00020 : .00035);
 // Vista lateral al inicio, que se eleva gradualmente al abrirse.
 const tilt=(1-opening)*(reduced?1.08:1.20)+opening*(reduced ? .28 : .28+.045*Math.sin(t*.0011));
 const c=Math.cos(rotation),s=Math.sin(rotation),ct=Math.cos(tilt),st=Math.sin(tilt);
 const unfold=[0,1,2,3].map(k=>ease((t-2050-k*260)/2450));
 const aspect=.56;
 const departing=t>=DISSOLVE_START;
 // Cada pétalo recibe su propio instante, giro y trayectoria.
 const flights=departing?petalGeometry.map((g,id)=>{
  const order=PETAL_ORDER.indexOf(id);
  const q=clamp((t-DISSOLVE_START-order*115)/1360);
  const drift=q*(.28+.72*q);
  const noise=hash(id+721);
  const x=g.x*c-g.y*s,y=g.x*s+g.y*c;
  const d=y*st+g.z*ct, pr=4/(4-d);
  const px=(cols-1)/2+x*scale*pr;
  const py=(rows-1)/2+(y*ct-g.z*st)*scale*pr*aspect;
  const angle=(noise-.5)*1.35*q;
  return {q,px,py,cos:Math.cos(angle),sin:Math.sin(angle),
   dx:cols*drift*(.60+.24*noise)*(reduced ? .74 : 1),
   dy:-rows*drift*(.46+.30*hash(id+821))*(reduced ? .74 : 1),
   alpha:1-ease((q-.40)/.60)};
 }):null;
 for(const p of surface){
  const flight=flights?.[p.id];
  if(flight&&flight.alpha<=.015)continue;
  const o=unfold[p.k];
  const xx=p.bx+(p.x-p.bx)*o;
  const yy=p.by+(p.y-p.by)*o;
  const x=xx*c-yy*s,y=xx*s+yy*c;
  const z=p.bz+(p.z-p.bz)*o;
  const d=y*st+z*ct, perspective=4/(4-d);
  let px=(cols-1)/2+x*scale*perspective;
  let py=(rows-1)/2+(y*ct-z*st)*scale*perspective*aspect;
  if(flight&&flight.q>0){
   const dx=px-flight.px,dy=(py-flight.py)/aspect;
   px=flight.px+dx*flight.cos-dy*flight.sin+flight.dx;
   py=flight.py+(dx*flight.sin+dy*flight.cos)*aspect+flight.dy;
  }
  const col=Math.round(px),row=Math.round(py);
  if(col<0||row<0||col>=cols||row>=rows)continue;
  const idx=row*cols+col;
  if(d<=depth[idx])continue;
  depth[idx]=d;
  const light=clamp(p.light+.13*(p.cosLight*c-p.sinLight*s)+.06*d);
  shade[idx]=1+Math.round(light*(GLYPHS.length-2));
  owners[idx]=p.id;
  alphas[idx]=flight?.alpha??1;
 }
 const cells=[];
 for(let i=0;i<shade.length;i++){
  if(!shade[i])continue;
  cells.push({col:i%cols,row:Math.floor(i/cols),level:shade[i],alpha:alphas[i],petal:owners[i]});
 }
 return cells;
}
export function makeAsciiFrame(ms,cols,rows,reduced=false){
 if(ms>=DISSOLVE_END)return [];
 const petals=ms<PETAL_END?flowerFrame(ms,cols,rows,reduced):[];
 if(ms<DISSOLVE_START)return petals;
 const core=coreFrame(ms,cols,rows,reduced);
 if(!petals.length||!core.length)return core.concat(petals);
 // Los glifos ASCII son transparentes alrededor de sus trazos.
 // Dibujar una capa encima no basta: ocultamos las celdas del núcleo
 // cubiertas por la silueta de cada pétalo, incluso durante su desvanecimiento.
 const spans=new Map();
 const occupied=new Uint8Array(cols*rows);
 for(const p of petals){
  occupied[p.row*cols+p.col]=1;
  const key=p.petal*rows+p.row;
  const span=spans.get(key);
  if(span){span[0]=Math.min(span[0],p.col);span[1]=Math.max(span[1],p.col);}
  else spans.set(key,[p.col,p.col]);
 }
 // Cerrar pequeños huecos de muestreo dentro de un mismo pétalo.
 for(const [key,[left,right]] of spans){
  const row=key%rows;
  occupied.fill(1,row*cols+left,row*cols+right+1);
 }
 const exposed=core.filter(p=>{
  const col=Math.round(p.col),row=Math.round(p.row);
  return col<0||col>=cols||row<0||row>=rows||!occupied[row*cols+col];
 });
 return exposed.concat(petals);
}

 // El núcleo se revela al separarse los pétalos y conserva su propia geometría.
 // Su radio depende del mismo tamaño proyectado de la rosa.
function coreFrame(ms,cols,rows,reduced){
 const reveal=ease((ms-DISSOLVE_START)/1150);
 if(reveal<=0)return [];
 const progress=clamp((ms-CORE_START)/(DISSOLVE_END-CORE_START));
 const scale=Math.min(cols*.37,rows*.64);
 const radius=scale*.21;
 const turn=.12+Math.min(ms,CORE_START)*(reduced ? .00020 : .00035);
 const c=Math.cos(turn),s=Math.sin(turn);
 const cells=[];
 const cx=(cols-1)/2,cy=(rows-1)/2-scale*.04;
 // Sombreado de esfera: borde oscuro, centro iluminado y textura
 // giratoria sutil. Se calcula por celda para evitar un disco plano.
 const grid=new Map();
 for(let row=Math.max(0,Math.floor(cy-radius*.56));row<=Math.min(rows-1,Math.ceil(cy+radius*.56));row++){
  for(let col=Math.max(0,Math.floor(cx-radius));col<=Math.min(cols-1,Math.ceil(cx+radius));col++){
   const x=(col-cx)/radius,y=(row-cy)/(radius*.56);
   const q=Math.hypot(x,y);
   if(q>1)continue;
   const z=Math.sqrt(Math.max(0,1-q*q));
   const radial=Math.pow(z,.85);
   const lighting=clamp(.82*z-.28*x-.24*y);
   const texture=.25*Math.cos(15*(x*c+y*s))+ .20*Math.sin(19*(y*c-x*s));
   const level=Math.max(1,Math.min(9,Math.round(1+5.5*radial+2*lighting+texture)));
   grid.set(row*cols+col,level);
  }
 }
 for(const [key,level] of grid){
  const col=key%cols,row=Math.floor(key/cols),noise=hash(key+7921);
  // Estallido radial simultáneo, con velocidad alta al comienzo y
  // frenado posterior. Cada carácter conserva un rumbo y velocidad propios.
  const alpha=reveal*(1-ease((progress-.12)/.88));
  if(alpha<=.015)continue;
  const dx=col-cx,dy=(row-cy)/.56;
  const length=Math.hypot(dx,dy);
  const angle=(length>.1?Math.atan2(dy,dx):noise*Math.PI*2)+(hash(key+1543)-.5)*.65;
  const travel=(1-Math.pow(1-progress,3)) * Math.min(cols,rows/.56)*(.18+.27*noise)*(reduced ? .65 : 1);
  const glow=Math.sin(Math.PI*clamp(progress/.28));
  const brightness=Math.max(1,Math.min(9,Math.round(level+3*glow-3*ease(progress))));
  cells.push({col:col+Math.cos(angle)*travel,row:row+Math.sin(angle)*travel*.56,level:brightness,alpha,core:true});
  // Chispas secundarias, cortas y ligeras, nacidas del mismo núcleo.
  if(noise>.48&&progress>0){
   const sparkAlpha=alpha*ease(progress/.055)*(1-ease((progress-.35)/.65))*.68;
   if(sparkAlpha>.015){
    const a=angle+(hash(key+4517)-.5)*1.2;
    cells.push({col:col+Math.cos(a)*travel*1.35,row:row+Math.sin(a)*travel*.56*1.35,level:Math.max(2,Math.round(7-4*progress)),alpha:sparkAlpha,core:true});
   }
  }
 }
 return cells;
}
