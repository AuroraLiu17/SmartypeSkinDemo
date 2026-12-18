// Original vector print, coordinates in mm relative to the CN deck origin.
// Both irises, the snout, the ear arches and the cheeks share one symmetry axis.
const render = part => {
  const canvas = document.createElement('canvas'), board = part === 'mural';
  const W=board?273.184:52, H=board?121.918:100, dpi=board?14:10;
  canvas.width=Math.round(W*dpi); canvas.height=Math.round(H*dpi);
  const c=canvas.getContext('2d');
  c.scale(canvas.width/W,canvas.height/H);
  c.translate(W/2,board?127.11:H/2);
  c.lineCap='round'; c.lineJoin='round';
  function path(p,fill,line,w) {
    const a=new Path2D(p);
    if(fill){ c.fillStyle=fill; c.fill(a); }
    if(line){ c.lineWidth=w; c.strokeStyle=line; c.stroke(a); }
  }
  function oval(x,y,w,h,color,angle=0) {
    c.beginPath(); c.ellipse(x,y,w,h,angle,0,2*Math.PI); c.fillStyle=color; c.fill();
  }
  function grad(y1,y2,...colors) {
    const g=c.createLinearGradient(0,y1,0,y2);
    colors.forEach((v,i)=>g.addColorStop(i/(colors.length-1),v));
    return g;
  }
  function glint(x,y,r,color) {
    c.save();c.translate(x,y);c.scale(r,r);
    path('M0 -1 Q.12 -.12 .85 0 Q.12 .12 0 1 Q-.12 .12 -.85 0 Q-.12 -.12 0 -1',color);
    c.restore();
  }
  const hair='#8797b2', dark='#090b14', pink='#ffb2bd';
  if(board){
    c.translate(.75,0);
    path('M0 -94 Q10 -94 16 -91 Q27 -101 30 -100 Q32 -99 33 -91 L39 -76 C50 -56 36 -39 0 -39 C-36 -39 -50 -56 -39 -76 L-36 -95 Q-36 -103 -31 -100 L-16 -91 Q-10 -94 0 -94Z',
       grad(-100,-39,'#303949','#111522','#090b12','#1b1e2c'),hair,1.05);
    for(const side of [-1,1]){
      c.save(); c.scale(side,1);
      path('M20 -88 Q27 -96 29 -96 Q30 -96 32 -84 Q26 -87 20 -88',grad(-96,-81,'#faabbc','#8b526e'));
      path('M23 -87 L26 -89 L26 -87 L30 -89 L29 -86 L32 -86 L32 -83','#252433');
      path('M32 -80 Q27 -85 22 -81',null,'#676b89',.8);
      path('M8 -93 L6 -86 Q10 -88 12 -92','#59627b');
      path('M16 -90 L13 -85 L19 -88','#525c76');
      path('M40 -75 Q37 -70 34 -70 L42 -71 M42 -67 L36 -65 L42 -64','#444b65');
      c.restore();
    }
    path('M-2.7 -93.4 L0 -86 L2.7 -93.4','#8095aa');
    for(const side of [-1,1]){
      c.save();c.translate(side*27.75,-73.55);
      const green=side<0;
      const color=green?'#71ffbc':'#76dfff';
      oval(0,0,7.15,6.6,dark);
      oval(0,0,6.04,5.66,grad(-6,6,...(green?['#11886d','#43eca5','#c5ffab']:['#2e5cca','#45afff','#a8faff'])));
      oval(.05,-.48,3.6,5.28,'#060a15');
      oval(-2.25,-2.55,1.62,1.62,'#ffffff');
      oval(.9,-3.8,.61,.61,'#eaffff');
      oval(2.67,2.56,.89,.89,color);
      path('M-4.2 3 Q0 6.8 4.35 2.6',null,'#deffff',.45);
      c.restore();
      c.save();c.scale(side,1);
      oval(19.1,-60.6,3.28,1.55,'#8e5367');
      for(let i=0;i<3;i++) path('M'+(17.2+i*1.6)+' -59.8 l1 -1.7',null,pink,.49);
      for(const [n,p] of ['M12 -56 Q31 -59 57 -58','M13 -54 Q36 -54 59 -53','M12 -52 Q30 -48 50 -40'].entries())
         path(p,null,n===1?'#c2cee3':'#a1aec7',.77);
      oval(8,-58,.61,.58,hair);oval(10,-57,.51,.51,hair);
      c.restore();
    }
    path('M-3.55 -59 Q-4.5 -61.6 0 -61 Q4.5 -61.6 3.55 -59 L1 -56.6 Q0 -55.9 -1 -56.6Z',grad(-61,-56,'#ffbec4','#f27e94'));
    oval(-1.3,-60,1,.38,'#fff1e6');
    path('M0 -56.6 L0 -54 M-3.9 -54 Q-3.3 -50 0 -54 Q3.3 -50 3.9 -54',null,'#f5e0e2',.91);
    for(const [x,y,r,col] of [[-61,-73,2.6,'#8decc0'],[64,-75,2,'#9cdaff'],[-51,-91,1.7,hair],[45,-92,2.1,hair],[-12,-73,1.3,'#ecdeab'],[12,-73,1.2,'#ecdeab']])
      glint(x,y,r,col);
  } else {
    const left=part==='left', tone=left?'#8ae9bf':'#87cbff';
    function paw(x,y,angle,s,color) {
      c.save(); c.translate(x,y); c.rotate(angle);c.scale(s,s);
      path('M-5 4 C-5 2 -3 1 -1.9 -.1 Q0 -2 1.9 -.1 C3 1 5 2 5 4 C5 7 2.4 6.6 0 5.9 C-2.4 6.6 -5 7 -5 4',color);
      for(const d of [-1,1]){
        oval(d*5.34,-1.76,1.66,2.48,color,d*.45);
        oval(d*2.06,-4.76,1.72,2.57,color,d*.12);
      }
      c.restore();
    }
    c.rotate(left?.31:-.31);
    paw(-6,17,-.23,.89,'#677790');
    paw(5,-1,.2,1.04,'#acbacf');
    paw(-5,-20,-.19,1.07,tone);
    glint(7,-19,2.3,'#fbeac4');glint(-10,4,1.68,tone);
    oval(11,-15,.7,.7,'#929bb6');oval(5,17,.76,.76,'#929bb6');
  }
  return canvas.toDataURL('image/png').split(',')[1];
}

const fs=require("node:fs"), path=require("node:path");
const {chromium}=require(process.env.PLAYWRIGHT_MODULE || "playwright");
(async () => {
  const browser=await chromium.launch({channel:"chrome",headless:true});
  try {
    const page=await browser.newPage();
    for (const name of ["mural","left","right"]) {
      const data=await page.evaluate(render,name);
      fs.writeFileSync(path.join(process.argv[2],name+".png"),Buffer.from(data,"base64"));
    }
  } finally { await browser.close(); }
})().catch(error=>{ console.error(error);process.exitCode=1; });
