// Motor ASCII determinista; coordenadas y opacidad por carácter.
export const DURATION = 10200;
export const DISSOLVE_START = 7300;
export const DISSOLVE_END = 9600;
export const GLYPHS = " .:-=+*#%@";
export const COLORS = ["#190913","#45132d","#6c2043","#a83b69","#d15b92","#e97eaf","#f49cc5","#ffb9d9","#ffdbec","#fff1f8"];
function clamp(n){return Math.max(0,Math.min(1,n))}
function ease(n){const t=clamp(n);return t*t*(3-2*t)}
function hash(n){n=Math.imul(n^0x9e3779b9,0x85ebca6b);n=Math.imul(n^(n>>>13),0xc2b2ae35);return ((n^(n>>>16))>>>0)/4294967296}
function makeSurface(){
 const points=[];
 const rings=[{n:5,r:1,h:0,w:.59,offset:.1},{n:5,r:.76,h:.16,w:.52,offset:.72},{n:5,r:.51,h:.30,w:.43,offset:1.2},{n:4,r:.29,h:.42,w:.32,offset:1.6}];
 for(let k=0;k<rings.length;k++){
  const ring=rings[k];
  for(let p=0;p<ring.n;p++){
   const base=p*Math.PI*2/ring.n+ring.offset;
   for(let a=0;a<=52;a++){
    const u=a/52, angle=base+.32*u, ca=Math.cos(angle),sa=Math.sin(angle);
    for(let b=0;b<=30;b++){
     const v=b/15-1;
     const r=ring.r*(.10+.90*u-.16*v*v*u);
     const w=v*ring.w*Math.sin(Math.PI*u*.76)**.8*ring.r;
     const z=ring.h+.20*Math.sin(Math.PI*u)+.08*u*u+.35*v*v*u;
     const light=clamp(.23+.47*u+.24*v+.12*Math.cos(base-.7)+.12*v*v);
     points.push({x:r*ca-w*sa,y:r*sa+w*ca,z,light,u,k,angle});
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
 const grow=ease((t-150)/2100);
 const opening=ease((t-2300)/2700);
 const scale=Math.min(cols*.42,rows*.78)*(.035+.965*grow);
 const rotation=reduced?0.25:.12+t*.00044;
 const tilt=reduced?.38:.70-.34*opening+.12*Math.sin(t*.0011);
 const c=Math.cos(rotation),s=Math.sin(rotation),ct=Math.cos(tilt),st=Math.sin(tilt);
 const unfold=[0,1,2,3].map(k=>ease((t-2150-k*270)/2450));
 const aspect=.56;
 for(const p of surface){
  const o=unfold[p.k], spread=.32+.68*o;
  const twist=(1-o)*(.50+p.k*.1)*p.u;
  const tc=Math.cos(twist),ts=Math.sin(twist);
  const xx=p.x*tc-p.y*ts,yy=p.x*ts+p.y*tc;
  const x=(xx*c-yy*s)*spread,y=(xx*s+yy*c)*spread;
  const z=p.z+(1-o)*p.u*(.74-p.k*.10);
  const d=y*st+z*ct, perspective=4/(4-d);
  const col=Math.round((cols-1)/2+x*scale*perspective);
  const row=Math.round((rows-1)/2+(y*ct-z*st+.18*(1-opening))*scale*perspective*aspect);
  if(col<0||row<0||col>=cols||row>=rows)continue;
  const idx=row*cols+col;
  if(d<=depth[idx])continue;
  depth[idx]=d;
  const light=clamp(p.light+.19*Math.cos(p.angle+rotation-.8)+.14*d);
  shade[idx]=1+Math.round(light*(GLYPHS.length-2));
 }
 return shade;
}
export function makeAsciiFrame(ms,cols,rows,reduced=false){
 if(ms<DISSOLVE_START){
  const shade=flowerFrame(ms,cols,rows,reduced);
  return Array.from(shade,(level,i)=>level?{col:i%cols,row:Math.floor(i/cols),level,alpha:1}:null).filter(Boolean);
 }
 const frozen=flowerFrame(DISSOLVE_START,cols,rows,reduced);
 const progress=clamp((ms-DISSOLVE_START)/(DISSOLVE_END-DISSOLVE_START));
 if(progress>=1)return [];
 const cells=[];
 for(let i=0;i<frozen.length;i++){
  if(!frozen[i])continue;
  const col=i%cols,row=Math.floor(i/cols);
  const noise=hash(i+17);
  const front=.62*(col/Math.max(1,cols-1))+.38*noise;
  const start=.55*front;
  const local=clamp((progress-start)/Math.max(.1,1-start));
  const vanish=clamp((local-(.38+.25*noise))/.32);
  const alpha=(1-vanish)*(1-.35*local);
  if(alpha<=.015)continue;
  const drift=reduced?0:local*local;
  cells.push({col:col+drift*cols*(.12+.36*noise),row:row-drift*rows*(.06+.38*hash(i+9000)),level:Math.max(1,Math.round(frozen[i]*(1-.6*local))),alpha});
 }
 return cells;
}
