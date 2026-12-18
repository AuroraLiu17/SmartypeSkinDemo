"""CN millimetre layout shared by whole-board print slicing and offline proofs."""
import base64
import io
import math
import os
from pathlib import Path
import re
import tempfile

from PIL import Image, ImageColor, ImageDraw, ImageFont, ImageOps

# Match Template, ArtworkMaker and Proof in the Spatial app.
WIDTH, DECK, TOP, TOTAL = 273.184, 121.918, -127.110, 253.249
PITCH = 2048 / WIDTH


def bounds(key):
    x, _, z = key['top']
    w, h = key['size']
    x, y = x*1000 + WIDTH/2, z*1000 - TOP
    return x-w*500, y-h*500, x+w*500, y+h*500


def slice_mural(data, layout, rules, legend):
    with Image.open(io.BytesIO(data), formats=['PNG']) as src:
        if src.width * src.height > 20_000_000 or abs(src.width/src.height*DECK/WIDTH-1) > .005:
            raise ValueError('整张键盘 PNG 请按 273.184:121.918 绘制，例如 3278×1463，最多 2000 万像素')
        sheet = src.convert('RGBA')
    selected=[]
    for key in layout:
        x,y,r,b = bounds(key)
        box=(x*sheet.width/WIDTH,y*sheet.height/DECK,r*sheet.width/WIDTH,b*sheet.height/DECK)
        art=sheet.crop(tuple(map(round,box)))
        if not art.getchannel('A').getbbox():
            continue
        # Keep the aspect ratio on long keys. Never exceed the per-key PNG budget.
        for edge in (320,256,192,160):
            art.thumbnail((edge,edge),Image.Resampling.LANCZOS)
            buf=io.BytesIO()
            art.save(buf,format='PNG',optimize=True)
            uri='data:image/png;base64,'+base64.b64encode(buf.getvalue()).decode()
            if len(uri)<200000:
                break
        code=key['code']
        rules[code]['background']=uri
        if legend=='corner':
            rules[code]['legend']='corner'
        selected.append(code)
    if not selected:
        raise ValueError('插画没有覆盖任何键面，请检查透明度和坐标')
    print('裁切',len(selected),'键',*selected)


def picture(uri):
    with Image.open(io.BytesIO(base64.b64decode(uri.split(',',1)[1]))) as im:
        return im.convert('RGBA')


def mix(a,b,t):
    return tuple(round(i*(1-t)+j*t) for i,j in zip(a,b))


def font_paths(style,override):
    if override:
        return str(override),str(override)
    def pick(names):
        return next((n for n in names if Path(n).is_file()),None)
    han=pick(['/System/Library/Fonts/STHeiti Medium.ttc','C:/Windows/Fonts/msyhbd.ttc',
              '/usr/share/fonts/opentype/noto/NotoSansCJK-Bold.ttc','/usr/share/fonts/truetype/wqy/wqy-zenhei.ttc'])
    family=style.get('font','sans')
    name={'mono':'Courier New','serif':'Times New Roman','sans':'Arial'}[family]
    latin=pick(['/System/Library/Fonts/Supplemental/'+name+' Bold.ttf',
                '/usr/share/fonts/truetype/dejavu/DejaVu'+{'mono':'SansMono','serif':'Serif','sans':'Sans'}[family]+'-Bold.ttf',
                'C:/Windows/Fonts/arialbd.ttf'])
    if not han:
        print('提示：未找到中文字体，可用 --font-file 指定本地中文字体')
    return latin or han or 'DejaVuSans.ttf',han or latin or 'DejaVuSans.ttf'


def resolve(k,rule,skin,args):
    code=k['code']
    aliases={'ControlLeft':'Command','MetaLeft':'Control','AltLeft':'Option','AltRight':'Option'} if args.mac else {'MetaLeft':'Win'}
    aliases['F2']=args.f2
    label=aliases.get(code,k['label'])
    dynamic=re.fullmatch(r'F\d+|(?:Control|Shift|Meta|Alt).*',code)
    exact=rule.get('variants',{}).get(label) if dynamic else rule.get('full')
    icon=skin['semantic'].get(label) if dynamic and not exact else None
    text={'Screenshot':'截图','Volume':'音量','Command':'Cmd','Control':'Ctrl','Option':'Opt',
          'Power':'电源','～':'~','＼':chr(92),'’':"'"}.get(label,label)
    return exact,icon,text


def stamp(d,kind,x,y,r,color):
    def pt(u,v):
        return x+u*r,y+v*r
    line=max(1,round(.11*r))
    if kind=='bolt':
        d.polygon([pt(*p) for p in [(-.12,-1),(.67,-1),(.08,-.13),(.64,-.13),(-.54,1.1),(-.18,.18),(-.72,.18)]],color)
    elif kind=='orbit':
        d.ellipse([pt(-.63,-.63),pt(.63,.63)],outline=color,width=line)
        d.line([pt(1.1*math.cos(i/20)+.16*math.sin(i/20),-.69*math.cos(i/20)+.25*math.sin(i/20)) for i in range(128)],color,line)
    elif kind=='snow':
        for i in range(6):
            a=i*math.pi/3
            def turn(u,v):
                return pt(u*math.cos(a)-v*math.sin(a),v*math.cos(a)+u*math.sin(a))
            d.line([pt(0,0),turn(0,1)],color,line)
            d.line([turn(-.22,.52),turn(0,.74),turn(.22,.52)],color,line)
    elif kind=='ribbon':
        d.polygon([pt(0,-.72),pt(.57,0),pt(0,.72),pt(-.57,0)],color)
        for i in (-1,1):
            d.line([pt(i*.83,0),pt(i*1.8,0)],color,line)


def preview(s,layout,args):
    style=s.get('style',{})
    fonts=font_paths(style,args.font_file)
    profile=s.get('geometry',{}).get('profile','soft')
    hardware=profile=='factory' or s['type']=='2D'
    mark=style.get('mark','none')
    rgb=ImageColor.getrgb
    black,white=rgb('#000000'),rgb('#ffffff')
    ink=rgb(style.get('color','#FAFBFC'))
    pad=s.get('touchpad',{})
    palm=rgb(pad.get('color','#3D444F'))
    body=rgb(s.get('body',{}).get('color','#393F49'))
    rim=rgb(style['rim']) if 'rim' in style else None
    # Draw at 2x, with transparent corners like the native proof.
    px=lambda mm:round(mm*PITCH*2)
    board=Image.new('RGBA',(4096,px(TOTAL)))
    d=ImageDraw.Draw(board)
    split=px(DECK)
    below=px(4.187-TOP)
    d.rectangle((114,split-52,3982,below+52),mix(body,black,.55))
    d.rounded_rectangle((0,0,4095,split+14),148,mix(body,black,.55))
    d.rounded_rectangle((0,0,4095,split),148,mix(body,white,.12))
    d.rounded_rectangle((0,12,4095,split),148,body)
    d.rounded_rectangle((0,below,4095,board.height-1),154,mix(palm,black,.37))
    d.rounded_rectangle((0,below,4095,board.height-26),154,palm)
    cx,cy=px(WIDTH/2+.57),px(65.16-TOP)
    factory=hardware and not pad.get('art')
    w,h=(px(130),px(90)) if factory else (px(128.4),px(102.2))
    face=Image.new('RGBA',(w,h),mix(palm,black,.18))
    if pad.get('art'):
        image=picture(pad['art'])
        face.paste(image.getpixel((0,0)),(0,0,w,h))
        image=ImageOps.contain(image,(w,h))
        face.alpha_composite(image,((w-image.width)//2,(h-image.height)//2))
    elif not factory:
        stamp(ImageDraw.Draw(face),mark,w/2,h/2,px(26),ink)
    mask=Image.new('L',(w,h))
    ImageDraw.Draw(mask).rounded_rectangle((0,0,w-1,h-1),px(5),255)
    board.paste(face,(cx-w//2,cy-h//2),mask)
    d.rounded_rectangle((cx-w//2,cy-h//2,cx+w//2,cy+h//2),px(5),outline=rim or mix(palm,white,.25),width=px(.58))
    for sign,field in [(-1,'leftArt'),(1,'rightArt')]:
        x=cx+sign*px(92)
        if field in pad:
            image=ImageOps.contain(picture(pad[field]),(px(52),px(100)))
            board.alpha_composite(image,(x-image.width//2,cy-image.height//2))
        elif not factory:
            stamp(d,mark,x,cy,px(9),rim or ink)

    for k in layout:
        x,y,r,b=map(px,bounds(k))
        w,h=r-x,b-y
        code=k['code']
        rule=s['keys'].get(code,{})
        exact,icon,text=resolve(k,rule,s,args)
        bg=exact or rule.get('background')
        z=k['top'][2]
        default=('#858C96' if z<-.102 else '#595F69' if z<-.084 else '#535A64' if z<-.05 else '#49515C')
        color=rgb(rule.get('backgroundColor',default if hardware else '#292523'))
        original=hardware and not (bg or icon or (profile!='factory' and rule.get('backgroundColor')))
        radius=round(min(w,h)*.49) if profile=='typewriter' else min(px(4.25 if hardware else 2.55),round(h*(.48 if hardware else .23)))
        d.rounded_rectangle((x-4,y+10,r+4,b+18),radius,mix(body,black,.65))
        cap=Image.new('RGBA',(w,h),color)
        pen=ImageDraw.Draw(cap)
        for row in range(h):
            t=row/h
            shade=mix(color,white,(.064 if original else .13)*(1-t/.35)) if t<.35 else mix(color,black,.08*(t-.35)/.65)
            pen.line((0,row,w,row),shade)
        if bg:
            cap.alpha_composite(picture(bg).resize((w,h),Image.Resampling.LANCZOS))
        edge=rim or mix(color,white,.19)
        pen.rounded_rectangle((0,0,w-1,h-1),radius,outline=mix(edge,black,.18),width=7)
        pen.rounded_rectangle((3,3,w-4,h-4),radius-3,outline=mix(edge,white,.45),width=3)
        if icon:
            cap.alpha_composite(picture(icon).resize((w,h)))
        if not (exact or icon):
            if original and code=='Space':
                text=''
            corner=rule.get('legend')=='corner' and profile!='typewriter' and not original
            size=min(106,h*.49)*style.get('size',16)/16
            if original:
                size=54
            if corner:
                size=min(size,64,h*.34)
            path=fonts[int(not text.isascii())]
            font=ImageFont.truetype(path,round(size))
            target=w*(.74 if profile=='typewriter' else .84)
            if font.getlength(text)>target:
                font=ImageFont.truetype(path,max(1,int(size*target/font.getlength(text))))
            pos=(20+font.getlength(text)/2,16+font.size*.54) if corner else (w/2,h/2)
            primary=rgb('#D4D9DF') if original and profile!='factory' else ink
            def lum(c):
                vals=[v/255 for v in c]
                return .05+sum(t*(v/12.92 if v<=.04045 else ((v+.055)/1.055)**2.4) for t,v in zip((.2126,.7152,.0722),vals))
            if not bg and not original and max(lum(color),lum(primary))/min(lum(color),lum(primary))<3.5:
                primary=rgb('#1D1920' if lum(color)>.23 else '#FFF9EA')
            pen.text(pos,text,primary,font,anchor='mm',stroke_width=4 if corner else 0,stroke_fill='#080C15' if lum(primary)>.23 else '#FFF9EA')
            if code in ('KeyF','KeyJ'):
                pen.line((w*.42,h*.823,w*.58,h*.823),primary,6)
            if code=='Space' and not original:
                for t in (.18,.82):
                    stamp(pen,mark,w*t,h/2,h*.25,primary)
        mask=Image.new('L',(w,h))
        ImageDraw.Draw(mask).rounded_rectangle((0,0,w-1,h-1),radius,255)
        board.paste(cap,(x,y),mask)
    out=args.out
    out.parent.mkdir(exist_ok=True,parents=True)
    with tempfile.NamedTemporaryFile(dir=out.parent,delete=False) as f:
        temp=Path(f.name)
    try:
        board.resize((1536,round(1536*TOTAL/WIDTH)),Image.Resampling.LANCZOS).save(temp,'PNG')
        temp.chmod(0o644)
        os.replace(temp,out)
    finally:
        temp.unlink(missing_ok=True)
