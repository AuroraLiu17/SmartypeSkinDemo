// Local smoke test. No microphone, system clipboard, external network or PICO device.
const {chromium}=require(process.env.PLAYWRIGHT_MODULE || 'playwright');
const assert=require('node:assert/strict'),fs=require('fs'),path=require('path');
const {pathToFileURL}=require('url');
process.chdir(path.resolve(__dirname,'..'));
const out='app/build/showcase';
fs.mkdirSync(out,{recursive:true});
(async()=>{
  const browser=await chromium.launch({channel:'chrome',headless:true});
  try{
    const page=await browser.newPage({viewport:{width:1410,height:920}});
    const errors=[];
    page.on('pageerror',e=>errors.push(e.message));
    page.on('console',m=>{if(m.type()==='error')errors.push(m.text())});
    page.on('request',r=>{if(!r.url().startsWith('file:'))errors.push(r.url())});
    await page.addInitScript(()=>{
      // Exercise both copy paths without changing the user's clipboard.
      Object.defineProperty(navigator,'clipboard',{value:{writeText:async text=>{
        if(window.manualOnly)throw Error('Simulate file origin without permission');
        window.copied=text;
      }}});
      document.execCommand=()=>false;
    });
    const url=pathToFileURL(path.resolve('share/index.html')).href;
    await page.goto(url);
    page.setDefaultTimeout(5200);
    const waitMovie=async expect=>{
      await page.waitForFunction(d=>{
        const v=document.querySelector('video');
        return v.readyState>=2&&v.videoWidth===1080&&v.videoHeight===1350&&Math.abs(v.duration-d)<.05;
      },expect);
    };
    await waitMovie(40);
    assert.equal(await page.evaluate(()=>document.querySelector('video').paused),true);
    assert(await page.locator('#bar').isVisible());
    await page.locator('#toggle').click();
    await page.waitForFunction(()=>!document.querySelector('video').paused);
    await page.locator('#toggle').click();
    await page.waitForFunction(()=>document.querySelector('video').paused);
    await page.locator('#sound').click();
    assert(await page.evaluate(()=>document.querySelector('video').muted));
    await page.locator('#sound').click();
    await page.locator('#seek').evaluate(el=>{el.value=5.65;el.dispatchEvent(new Event('input'))});
    await page.waitForFunction(()=>Math.abs(document.querySelector('video').currentTime-5.65)<.02);
    await page.locator('#expand').click();
    await page.waitForFunction(()=>document.fullscreenElement?.id==='screen');
    await page.locator('#expand').click();
    await page.waitForFunction(()=>!document.fullscreenElement);
    await page.locator('#invitation').click();
    assert.equal(await page.evaluate(()=>window.copied),fs.readFileSync('share/分享文案.txt','utf8').trim());
    await page.locator('#notice').evaluate(n=>n.hidden=true);
    assert.equal(await page.locator('#picks button').count(),6);
    assert.equal(await page.locator('#choices button').count(),5);
    assert.equal(await page.locator('#save').getAttribute('download'),'Smartype-五款对比.mp4');
    assert.deepEqual(await page.locator('#jump button').evaluateAll(bs=>bs.map(b=>+b.dataset.time)),[0,6.5,13,19.5,26,32.5]);
    assert.deepEqual(await page.locator('#jump button').allTextContents(),['A 静音','B 字锤','C 雪铃','D 静轴','E 星晶','同屏']);
    for(const i of [1,2,3,4,5]){
      await page.locator('#jump button').nth(i).click();
      await page.waitForFunction(i=>{
        const v=document.querySelector('video');
        return !v.paused&&!v.seeking&&v.currentTime>6.5*i+.15&&v.currentTime<6.5*i+1.5
          &&document.querySelectorAll('#jump button')[i].getAttribute('aria-current')==='true';
      },i);
    }
    await page.evaluate(()=>document.querySelector('video').pause());
    await page.screenshot({path:out+'/desktop.png',fullPage:true});
    const files=[];
    for(const i of [2,3,4,5,1]){
      if([1,3,5].includes(i))await page.keyboard.press('0abcde'[i]);
      else await page.locator('#picks button').nth(i).click();
      await waitMovie(12.3);
      await page.waitForFunction(()=>!document.querySelector('video').paused);
      assert.equal(await page.locator('#sound').isHidden(),i===1);
      if(i!==2)await page.waitForFunction(()=>document.querySelector('video').currentTime>=4.42);
      await page.evaluate(()=>{const v=document.querySelector('video');v.pause();v.currentTime=4.48});
      await page.waitForFunction(()=>!document.querySelector('video').seeking);
      const info=await page.evaluate(()=>[decodeURIComponent(document.querySelector('video').currentSrc.split('/').pop()),document.querySelector('#save').download,document.querySelector('#picks button[aria-pressed=true]').dataset.id]);
      assert.equal(info[0],info[1]);assert.equal(+info[2],i);files.push(info[0]);
    }
    assert.equal(new Set(files).size,5);
    assert.equal(files.at(-1),'00-官方默认.mp4');
    assert.deepEqual(await page.locator('#jump button').allTextContents(),['按键行程','深灰外观','连打','空格与回车']);
    await page.locator('#jump button').nth(3).click();
    await page.waitForFunction(()=>document.querySelector('video').currentTime>10.94);
    await page.evaluate(()=>{const v=document.querySelector('video');v.pause();v.currentTime=10.55});
    await page.waitForFunction(()=>!document.querySelector('video').seeking);
    const guide=page.locator('#personalize');
    assert(await guide.locator('dl').isHidden());
    await guide.locator('summary').click();
    assert(await guide.locator('dl').isVisible());
    assert.deepEqual(await guide.locator('dt').allTextContents(),['背光','光迹','贴图','键音']);
    for(const width of [1440,1120,1024,895,851,768,430,390,360,320]){
      await page.setViewportSize({width,height:width>800?820:852});
      const size=await page.evaluate(()=>[document.documentElement.scrollWidth,...[...document.querySelectorAll('button,.current,.choices,summary,#personalize dd,#personalize p')].filter(el=>el.scrollWidth>el.clientWidth+2&&el.clientWidth>0).map(el=>el.innerText)]);
      assert(size[0]<=width&&size.length===1,JSON.stringify(size));
      if(width===390){
        await page.evaluate(()=>window.scrollTo(0,0));await page.waitForTimeout(120);
        await page.screenshot({path:out+'/mobile.png'});
        await page.evaluate(()=>window.scrollTo(0,document.documentElement.scrollHeight));await page.waitForTimeout(120);
        await page.screenshot({path:out+'/mobile-bottom.png'});
      }
    }
    await guide.locator('summary').click();
    assert(await guide.locator('dl').isHidden());
    await page.locator('#bank summary').click();
    await page.waitForFunction(()=>Math.abs(document.querySelector('#sampler').duration-24)<.02);
    assert.equal(await page.locator('#voices button').count(),8);
    for(const i of [7,0,1,2,3,4,5,6]){
      await page.locator('#voices button').nth(i).click();
      await page.waitForFunction(i=>{
        const a=document.querySelector('#sampler');
        return !a.paused&&a.currentTime>i*3+.14&&a.currentTime<i*3+2.8&&document.querySelector('video').paused;
      },i);
    }
    await page.waitForFunction(()=>document.querySelector('#sampler').paused);
    assert(await page.evaluate(()=>Math.abs(document.querySelector('#sampler').currentTime-21)<.13));
    await page.locator('#all').click();
    await page.waitForFunction(()=>!document.querySelector('#sampler').paused&&document.querySelector('#sampler').currentTime<1);
    await page.locator('#toggle').click();
    assert(await page.evaluate(()=>document.querySelector('#sampler').paused));
    await page.locator('#toggle').click();
    await page.locator('#bank summary').click();
    await page.locator('#choices button').nth(3).click();
    await page.locator('#note').fill('背光可以更柔和。');
    await page.locator('#copy').click();
    assert.equal(await page.evaluate(()=>window.copied),'我选 D，极光。背光可以更柔和。');
    await page.locator('#choices button').first().click();
    await page.locator('#note').fill('喜欢原厂外观。');
    await page.locator('#copy').click();
    assert.equal(await page.evaluate(()=>window.copied),'我选 A，官方默认。喜欢原厂外观。');
    await page.evaluate(()=>window.manualOnly=true);
    await page.locator('#copy').click();
    assert.equal(await page.locator('#manual').inputValue(),'我选 A，官方默认。喜欢原厂外观。');
    assert(await page.locator('#manual').isVisible());
    await page.locator('#picks button').first().click();
    await waitMovie(40);
    assert.deepEqual(errors,[]);
    console.log('PASS six MP4s, all 8 single auditions and continuous M4A playback, play, pause, mute, scrub, fullscreen, active clips, position, keyboard shortcuts, chapters, vote, copy and fallback, 10 viewports, no remote requests');
  }finally{await browser.close()}
})().catch(e=>{console.error(e);process.exitCode=1})
