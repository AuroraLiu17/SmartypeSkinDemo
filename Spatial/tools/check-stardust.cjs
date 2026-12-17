// Offline browser export regression. Run after ./gradlew assembleDebug with JDK 21 on PATH.
const {chromium}=require(process.env.PLAYWRIGHT_MODULE || 'playwright');
const assert=require("node:assert/strict"),fs=require('fs'),path=require('path'),cp=require('child_process');
const os=require('node:os');
process.chdir(path.resolve(__dirname,'..'));
function gradleJar(group,name,version) {
  const root=path.join(process.env.GRADLE_USER_HOME||path.join(os.homedir(),'.gradle'),
                       'caches','modules-2','files-2.1',group,name,version);
  const matches=fs.readdirSync(root).map(key=>path.join(root,key,name+'-'+version+'.jar')).filter(f=>fs.existsSync(f));
  assert.equal(matches.length,1,'Expected one cached '+name+' '+version);
  return matches[0];
}
(async()=>{
 const browser=await chromium.launch({channel:'chrome',headless:true});
 const folder='app/build/preview-checks';fs.mkdirSync(folder,{recursive:true});
 try {
 const page=await browser.newPage({viewport:{width:1336,height:880},reducedMotion:"no-preference",acceptDownloads:true,hasTouch:true});
 const errors=[],requests=[];
 page.on('pageerror',e=>errors.push(String(e)));page.on('console',m=>{if(m.type()==='error')errors.push(m.text())});
 page.on('request',r=>{if(/^https?:/.test(r.url()))requests.push(r.url())});
 page.setDefaultTimeout(4800);
 await page.goto(require('url').pathToFileURL(path.resolve('creator/Stardust.html')).href);
 assert.equal(await page.locator('.key').count(),78);
 const draw=async()=>page.evaluate(()=>{let c=document.getElementById('field');let pixels=c.getContext('2d').getImageData(0,0,c.width,c.height).data;let count=0;for(let i=3;i<pixels.length;i+=4)if(pixels[i]>20)count++;return count});
 const color=async key=>+await page.locator('#k-Key'+key).evaluate(n=>n.style.getPropertyValue('--edge'));
 const checkSize=async w=>{const metrics=await page.evaluate(()=>({width:document.documentElement.scrollWidth,height:document.documentElement.scrollHeight,overflows:[...document.querySelectorAll('.key,.key span,.swatch,button,.line')].filter(el=>el.scrollWidth>el.clientWidth+2&&el.clientWidth>0).map(el=>el.id||el.innerText)}));console.log(w,metrics);assert(metrics.width<=w);assert.deepEqual(metrics.overflows,[]);return metrics};
 const fill=async (id,v)=>{await page.locator('#'+id).evaluate((e,v)=>{e.value=v;e.dispatchEvent(new Event('input',{bubbles:true}));e.dispatchEvent(new Event('change',{bubbles:true}))},v)};
 const exportSkin=async label=>{
  const [down]=await Promise.all([page.waitForEvent('download'),page.locator('#export').click()]);
  let name=down.suggestedFilename();assert(name.endsWith('.skin.json'));const file=path.join(folder,label+'.skin.json');
  await down.saveAs(file);const doc=JSON.parse(fs.readFileSync(file,'utf8')),orig=JSON.parse(fs.readFileSync('examples/Stardust.skin.json','utf8'));
  for(const k in orig)if(!['id','name','padEffect','backlight'].includes(k))assert.deepEqual(doc[k],orig[k]);
  assert.notEqual(doc.id,orig.id);
  cp.execFileSync('python3',['-B','creator/smartype-skin/scripts/skin.py','check',file]);
  console.log(name,doc.backlight,doc.padEffect);return doc;
 };
 await page.locator('#drawDemo').click();await page.locator('#typeDemo').click();
 await page.waitForTimeout(1120);console.log('drawing pixels',await draw());assert(await draw()>120);
 await page.screenshot({path:folder+'/preview.png',fullPage:true});
 await checkSize(1336);await page.locator('#restore').click();
 await page.waitForTimeout(50);assert.equal(await draw(),0);
 await page.keyboard.down('w');await page.keyboard.down('a');await page.waitForTimeout(60);
 assert(await color('A')>.89);assert(await color('W')>.89);assert.equal(await color('J'),0);
 await page.keyboard.up('w');await page.waitForTimeout(780);assert.equal(await color('W'),0);assert(await color('A')>.89);
 await page.keyboard.up('a');console.log('independent W+A OK');
 const box=await page.locator('#field').boundingBox();
 const slide=async()=>{await page.mouse.move(box.x+box.width*.15,box.y+box.height*.52);await page.mouse.down();await page.mouse.move(box.x+box.width*.72,box.y+box.height*.32,{steps:18});await page.waitForTimeout(70);console.log('drag pixels',await draw());assert(await draw()>300);await page.mouse.up()};
 await slide();await page.waitForTimeout(1370);assert.equal(await draw(),0);
 const initial=await exportSkin('initial');assert.equal(initial.backlight.color,'#FF75BF');assert.deepEqual(initial.padEffect,{mode:'stars',fadeMs:1200,color:'#57E7FF'});
 await page.locator('#lights [data-key="#FFB845"]').click();
 await page.locator('#follow').check();await page.locator('#kind [data-key="silk"]').click();
 await fill('fade',450);await fill('decay',800);await fill('brightness',67);
 await page.locator('#zone').selectOption('edge');
 const changed=await exportSkin('silk');assert.equal(changed.backlight.color,'#FFB845');
 assert.equal(changed.backlight.zone,'edge');assert.equal(changed.backlight.brightness,.67);assert.equal(changed.backlight.decayMs,800);
 assert.deepEqual(changed.padEffect,{mode:'silk',fadeMs:450});await slide();await page.waitForTimeout(660);assert.equal(await draw(),0);
 await fill('trail','#a2be33');await fill('lamp','#dd0045');assert(!await page.locator('#follow').isChecked());
 await page.locator('#mode [data-key="breathe"]').click();await fill('period',4200);
 await page.locator('#skinName').fill('薄荷与晚星');const custom=await exportSkin('rgb');assert.equal(custom.name,'薄荷与晚星');assert.equal(custom.backlight.color,'#DD0045');assert.equal(custom.backlight.periodMs,4200);assert.equal(custom.padEffect.color,'#A2BE33');
 await page.locator('#kind [data-key="off"]').click();await page.locator('#mode [data-key="off"]').click();
 await page.locator('#drawDemo').click();await page.waitForTimeout(50);assert.equal(await draw(),0);
 const off=await exportSkin('off');assert.equal(off.padEffect.mode,'off');assert.equal(off.backlight.mode,'off');
 for(const w of [970,916,690,390,320]){
   await page.setViewportSize({width:w,height:844});await checkSize(w);
   if(w===390){
     await page.locator('#restore').click();await page.locator('#drawDemo').click();await page.waitForTimeout(1020);
     await page.screenshot({path:folder+'/mobile.png',fullPage:true});
     await page.locator('#restore').click();await page.locator('#field').tap();await page.waitForTimeout(55);
     assert(await draw()>5);await page.waitForTimeout(1300);assert.equal(await draw(),0);
   }
 }
 assert.deepEqual(errors,[]);assert.deepEqual(requests,[]);
 const version=fs.readFileSync('gradle/libs.versions.toml','utf8').match(/^kotlin = "([^"]+)"/m)[1];
 const gson=fs.readFileSync('app/build.gradle.kts','utf8').match(/com.google.code.gson:gson:([^"]+)"/)[1];
 const cpv=[path.resolve('app/build/tmp/kotlin-classes/debug'),gradleJar('com.google.code.gson','gson',gson),
             gradleJar('org.jetbrains.kotlin','kotlin-stdlib',version)].join(path.delimiter);
 cp.execFileSync('java',['-cp',cpv,'tools/CheckStardust.java',...['initial','silk','rgb','off'].map(label=>path.join(folder,label+'.skin.json'))],{stdio:'inherit'});
 console.log('full check passed, zero external requests or console errors')
 } finally {await browser.close()}
})().catch(e=>{console.error(e);process.exitCode=1})
