// Standalone file:// page. Exercise real browser decoding, playback calls and the downloaded skin.
const {chromium}=require(process.env.PLAYWRIGHT_MODULE||'playwright');
const fs=require('node:fs'), path=require('node:path'),assert=require('node:assert/strict');
const {pathToFileURL}=require('node:url'), {execFileSync}=require('node:child_process');
process.chdir(path.resolve(__dirname,'..'));
const out='app/build/factory';
fs.mkdirSync(out,{recursive:true});
(async()=>{
 const browser=await chromium.launch({channel:'chrome',headless:true});
 try {
   const page=await browser.newPage({viewport:{width:1380,height:928},acceptDownloads:true});
   page.setDefaultTimeout(7000);
   const errors=[];
   page.on('pageerror',e=>errors.push(e.message));
   page.on('console',m=>{if(m.type()==='error')errors.push(m.text())});
   page.on('request',r=>{if(/^https?:/.test(r.url()))errors.push(r.url())});
   await page.addInitScript(()=>{
     window.plays=0;
     const original=AudioBufferSourceNode.prototype.start;
     AudioBufferSourceNode.prototype.start=function(...params){window.plays++;return original.apply(this,params)};
   });
   await page.goto(pathToFileURL(path.resolve('creator/KeySounds.html')).href);
   const l=id=>page.locator(id);
   const ready=async()=>page.waitForFunction(()=>!document.getElementById('example').disabled);
   const note=()=>l('#notice').innerText();
   const demo=JSON.parse(fs.readFileSync('creator/FactoryAudio.skin.json')).customSounds;
   assert.equal(await l('#board button').count(),78);
   assert(await l('#export').isDisabled());
   await l('#example').click();await ready();
   assert.equal(await l('#pool .sample').count(),8,await note());
   assert.equal(await l('#board .own').count(),3);
   await l('[data-code="KeyA"]').click();
   assert.match(await l('#source').innerText(),/随机/);
   await page.keyboard.down('a');await page.keyboard.down('a');await page.keyboard.up('a');
   assert.equal(await page.evaluate(()=>window.plays),2);
   for(const code of ['Space','Enter','Backspace']){
     await page.keyboard.press(code);
     assert.equal(await l('#target').inputValue(),code);
     assert.match(await l('#source').innerText(),/单键绑定/);
   }
   await page.keyboard.press('Enter');
   await page.mouse.move(0,0);
   await page.screenshot({path:out+'/browser.png',fullPage:true});
   for(const width of [1440,1024,810,768,460,390,320]){
     await page.setViewportSize({width,height:844});
     const issues=await page.evaluate(()=>{
       const bad=Array.from(document.querySelectorAll('button,select,#listen,.editor,section,.sample,.row,.preview,header,footer')).filter(n=>n.scrollWidth>n.clientWidth+2);
       if(document.documentElement.scrollWidth>window.innerWidth) bad.push(document.documentElement);
       return bad.map(n=>n.id||n.className||n.tagName);
     });
     assert.deepEqual(issues,[],'width '+width+' '+JSON.stringify(issues));
     if(width===390)await page.screenshot({path:out+'/browser-mobile.png',fullPage:true});
   }
   await page.setViewportSize({width:1380,height:928});
   await l('#unbind').click();await page.keyboard.press('Enter');
   assert.match(await l('#source').innerText(),/随机/);
   await l('#undo').click();await page.keyboard.press('Enter');
   assert.match(await l('#source').innerText(),/单键绑定/);
   await l('#reset').click();
   assert(await l('#export').isDisabled());
   async function drop(selector,uris) {
     await l(selector).evaluate((el,uris)=>{
       const dt=new DataTransfer();
       for(const [i,uri] of uris.entries()){
         const bytes=Uint8Array.from(atob(uri.split(',')[1]),v=>v.charCodeAt(0));
         dt.items.add(new File([bytes],'secret-path-'+i+'.wav',{type:'audio/wav'}));
       }
       el.dispatchEvent(new DragEvent('drop',{dataTransfer:dt,bubbles:true,cancelable:true}));
     },uris);
     await ready();
   }
   await drop('#add',demo.normal.slice(0,2));
   assert.equal(await l('#pool .sample').count(),2,await note());
   await drop('#add',demo.normal);
   assert.match(await note(),/最多 8/);
   assert.equal(await l('#pool .sample').count(),2);
   await l('[data-code="KeyX"]').click();
   await drop('#special',[demo.bindings.Enter,demo.bindings.Space]);
   assert.match(await note(),/一段/);
   await l('[data-code="KeyS"]').click();
   await drop('[data-code="KeyX"]',[demo.bindings.Enter]);
   assert.equal(await l('#target').inputValue(),'KeyX');
   assert.equal(await l('#board .own').count(),1,await note());
   await page.keyboard.press('x');
   assert.match(await l('#source').innerText(),/单键绑定/);
   await l('#normal').setInputFiles(['mp3','ogg','m4a','flac'].map(ext=>'app/src/androidTest/assets/audio-check/short.'+ext));
   await ready();
   assert.equal(await l('#pool .sample').count(),6,await note());
   await l('#target').selectOption('Space');
   const fileChooser=page.waitForEvent('filechooser');
   await l('#bind').click();
   const chosen=await fileChooser;
   assert(!chosen.isMultiple());
   await chosen.setFiles('app/src/androidTest/assets/audio-check/short.ogg');await ready();
   assert.equal(await l('#board .own').count(),2,await note());
   await l('#target').selectOption('Enter');
   await drop('#special',[demo.bindings.Enter]);
   assert.equal(await l('#board .own').count(),3,await note());
   await l('#normal').setInputFiles({name:'invalid.wav',mimeType:'audio/wav',buffer:Buffer.from('bad')});
   await ready();
   assert(await l('#notice').evaluate(e=>e.classList.contains('error')));
   assert.equal(await l('#pool .sample').count(),6);
   await l('#normal').setInputFiles(['mp3','flac'].map(ext=>'app/src/androidTest/assets/audio-check/short.'+ext));
   await ready();
   assert.equal(await l('#pool .sample').count(),8,await note());
   await l('#name').fill('试音 · 深灰');
   const download=page.waitForEvent('download');await l('#export').click();
   const result=await download;
   assert.equal(result.suggestedFilename(),'试音 · 深灰.skin.json');
   const skin=out+'/browser.skin.json';await result.saveAs(skin);
   const data=fs.readFileSync(skin,'utf8');
   assert(!data.includes('secret-path')&&!data.includes('short.')&&!data.includes('blob:'));
   const file=JSON.parse(data);
   assert.equal(file.customSounds.normal.length,8);
   assert(file.customSounds.normal[0]===demo.normal[0],'PCM WAV sample bytes changed');
   assert(file.customSounds.bindings.KeyX===demo.bindings.Enter,'PCM WAV binding changed');
   assert.deepEqual(Object.keys(file.customSounds.bindings),['KeyX','Space','Enter']);
   const stock=JSON.parse(fs.readFileSync('creator/Factory.skin.json'));
   assert.deepEqual(file,{...stock,name:'试音 · 深灰',id:file.id,customSounds:file.customSounds});
   execFileSync('python3',['-B','creator/smartype-skin/scripts/skin.py','check',skin],{stdio:'inherit'});
   assert.deepEqual(errors,[]);
   console.log('PASS offline audio page: 78 keys, 7 widths, 5 formats, browser playback, repeat suppression, bind/undo, limits, export and CLI validation');
 } finally {await browser.close()}
})().catch(e=>{console.error(e);process.exitCode=1});
