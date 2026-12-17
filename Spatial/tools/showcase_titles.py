"""Title graphics for the movies. No key, lamp or touchpad response is drawn here."""
from functools import lru_cache
from pathlib import Path
from PIL import Image,ImageDraw,ImageFont
import numpy as np
from showcase_media import W,H,TOP,CONTENT,FPS,RATE,DURATION,CHAPTER,CODA,THEMES,TILE

# letter, public title, switch, light, trail, typographic accent, background tint
LOOK={
    'stock':    ('A','官方默认','静音','','','#BED6F2','#111821'),
    'folio':    ('B','复古打字机','字锤','琥珀','金色流光','#FFD091','#141512'),
    'noel':     ('C','圣诞小屋','雪铃','暖金','金色星尘','#FFA79A','#1A1218'),
    'aurora':   ('D','极光','静轴','冰蓝','薄荷流光','#78F4D6','#091819'),
    'stardust': ('E','星尘','星晶','玫粉','冰蓝星尘','#D4B2FF','#161125'),
}
WHITE='#FBFCFF'
SUB='#BFC7D1'
FONTS=Path('/System/Library/Fonts')


@lru_cache(None)
def font(size,style):
    file,index={
        'cn':('Hiragino Sans GB.ttc',2),'light':('Hiragino Sans GB.ttc',0),
        'bold':('Avenir Next.ttc',0),'heavy':('Avenir Next.ttc',8),
        'demi':('Avenir Next.ttc',2),'regular':('Avenir Next.ttc',5),
    }[style]
    return ImageFont.truetype(str(FONTS/file),size,index)


def rgb(c):
    if isinstance(c,str):
        return tuple(bytes.fromhex(c.lstrip('#')))
    if isinstance(c,int):return ((c>>16)&255,(c>>8)&255,c&255)
    return c


def blend(a,b,t):
    return tuple(round(u+(v-u)*t) for u,v in zip(rgb(a),rgb(b)))


def write(d,x,y,label,sz,color=WHITE,face='cn',anchor='l',offset=0):
    f=font(sz,face)
    left,top,right,bottom=d.textbbox((0,0),label,font=f)
    x-=left+{'l':0,'r':(right-left),'c':(right-left)/2}[anchor]
    d.text((round(x),round(y-(bottom+top)/2+offset)),label,font=f,fill=color)
    return right-left


def mark(d,x,y,c):
    # Stepped keycaps, drawn from the same 3x2 grid at both sizes.
    for j in range(2):
        for i in range(3):
            if j==1 and i==2:continue
            a=x+i*15+(3 if j else 0)
            b=y+j*15
            d.rounded_rectangle((a,b,a+(26 if j==1 and i else 10),b+10),3,
                                fill=c if (i==1 and j==1) or (i==2 and j==0) else WHITE)


def speaker(d,x,y,c):
    d.polygon([(x,y-5),(x+7,y-5),(x+16,y-13),(x+16,y+13),(x+7,y+5),(x,y+5)],fill=c)
    d.arc((x+4,y-11,x+26,y+11),311,49,fill=c,width=3)
    d.arc((x-3,y-18,x+33,y+18),311,49,fill=c,width=3)


def brand(d,c,flag='打开声音',audible=True):
    mark(d,56,46,c)
    write(d,113,60,'Smartype',38,WHITE,'bold')
    d.line((308,46,308,72),fill='#747A83',width=2)
    write(d,336,59,'键盘皮肤实验',27,SUB,'cn')
    w=write(d,1024,59,flag,27,WHITE,'cn','r')
    if audible:speaker(d,1024-w-48,59,c)


def letter(d,x,y,txt,c,size):
    r=round(size*.21)
    d.rounded_rectangle([x,y+6,x+size,y+size+6],r,fill=blend(c,'#171420',.41))
    d.rounded_rectangle([x,y,x+size,y+size],r,fill=c)
    write(d,x+size/2,y+size/2,txt,round(size*.7),'#171B22','bold','c')


def background(clip,tint):
    # Extend only the neutral studio margin into two title bands.
    mat=np.asarray(clip)
    def band(edge,reverse):
        t=np.linspace(0,1,TOP)[:,None,None]
        if reverse:t=1-t
        end=np.mean(edge.astype(float),axis=0,keepdims=True)
        p=t*t*(3-2*t)
        a=np.array(rgb(tint))[None,None,:]*.84
        return np.uint8(np.round(a*(1-p)+end*p))
    img=Image.new('RGB',(W,H))
    img.paste(Image.fromarray(band(mat[:6],False)),(0,0))
    img.paste(Image.fromarray(band(mat[-6:],True)),(0,H-TOP))
    return img


def underline(d,y,progress,nth,c):
    count=1 if nth is None else len(THEMES)
    start=56
    width=(968-12*(count-1))//count
    for i in range(count):
        x=start+i*(width+12)
        d.rounded_rectangle([x,y,x+width,y+5],3,fill='#4C5159')
        t=progress if nth is None or nth==i else int(i<nth)
        if t>.001:
            color=c if nth is None or nth==i else LOOK[THEMES[i]][5]
            d.rounded_rectangle([x,y,x+round(width*t),y+5],3,fill=color)


def wave_envelope(pcm):
    # Centred 9 ms bins. A measured scrolling signal rather than a random visualizer.
    pcm=np.mean(pcm,axis=1)
    w=432
    y=np.pad(pcm,(w//2,w-w//2+(-len(pcm))%w)).reshape(-1,w)
    peak=np.max(np.abs(y),axis=1)
    peak=np.clip((peak-.002)/.69,0,1)**.57
    # Idle sound icon makes the last 0.2 s clear when a long note dies away.
    return peak


def waveform(d,level,t,c):
    end=round(t*RATE/432)
    for i in range(25):
        sample=end-23+i
        h=level[sample] if 0<=sample<len(level) else 0
        h=round(3+25*h)
        color=blend(c,'#E9ECF3',.22) if h>4 else blend(c,'#434653',.28)
        x=706+i*8
        d.rounded_rectangle((x,159-h,x+5,159+h),3,fill=color)


def labels(cues):
    rows=[]
    for n in cues:
        if n.down:rows.append([n.key,n.at/1000,None])
        else:next(r for r in rows if r[0]==n.key and r[2] is None)[2]=n.at/1000
    assert len(rows)==32 and all(r[2] is not None for r in rows)
    return (rows[:10],None,rows[10:15],rows[15:26],rows[26:])


def rail(d,group,t,c):
    gap=7
    widths=[66 if key=='Space' else 45 for key,_,_ in group]
    x=1023-sum(widths)-gap*(len(group)-1)
    for (key,on,off),w in zip(group,widths):
        moment=t+.5/FPS
        down=on<=moment<=off
        active=moment>off
        release=max(0,1-(moment-off)/.17)**2 if active else 0
        p=1 if down else release
        y=1173+round(3*p)
        ink=('#12191E' if p>.49 else (WHITE if active else '#ADB5BF'))
        fill=blend('#474C54' if active else '#2B2E36',c,p)
        edge=blend('#747A80' if active else '#5C646F',c,p)
        d.rounded_rectangle([x,y-24,x+w,y+24],10,fill=fill,outline=edge,width=2)
        mid=x+w//2
        if key=='Space':
            d.line([(mid-17,y-4),(mid-17,y+5),(mid+17,y+5),(mid+17,y-4)],fill=ink,width=3)
        elif key=='Enter':
            d.line([(mid+10,y-8),(mid+10,y+4),(mid-11,y+4)],fill=ink,width=3)
            d.line([(mid-3,y-4),(mid-11,y+4),(mid-3,y+12)],fill=ink,width=3)
        else:write(d,mid,y,key,25,ink,'bold','c')
        x+=w+gap


def light(d,x,y,c):
    d.ellipse((x-9,y-9,x+9,y+9),fill=c)
    for i in range(8):
        theta=i*np.pi/4
        dx,dy=np.cos(theta),np.sin(theta)
        d.line([round(x+14*dx),round(y+14*dy),round(x+20*dx),round(y+20*dy)],fill=c,width=3)


def sparkle(d,x,y,c):
    for x0,y0,r in [(x-4,y+2,17),(x+12,y-10,7),(x+12,y+12,5)]:
        d.polygon([(x0-r,y0),(x0-r//4,y0-r//4),(x0,y0-r),(x0+r//4,y0-r//4),
                   (x0+r,y0),(x0+r//4,y0+r//4),(x0,y0+r),(x0-r//4,y0+r//4)],fill=c)

class Title:
    def __init__(self,s,clip,reel):
        self.s=s
        self.reel=reel
        self.idx=THEMES.index(s['ident'])
        self.groups=labels(s['notes'])
        self.stock=s['ident']=='stock'
        self.env=None if self.stock else wave_envelope(s['master'])
        a,name,sound,lamp,trail,c,tint=LOOK[s['ident']]
        self.c=c
        self.stack=background(clip,tint)
        d=ImageDraw.Draw(self.stack)
        if self.stock:brand(d,c,'下一款起有声' if reel else '无附加键音',False)
        else:brand(d,c)
        letter(d,56,118,a,c,79)
        write(d,166,159,name,74,WHITE)
        write(d,1023,159,sound,44,c,'cn','r')
        source='PICO 模拟器  ·  预设试打'+('' if self.stock else '与试画')
        write(d,56,1284,source,27,SUB,'light')
        feedback=['你喜欢这种简洁外观吗？','纸车回位的声音够清楚吗？','雪铃的余音会分心吗？','你喜欢这种低沉的键音吗？','星光的亮度合适吗？']
        write(d,1027,1284,'日常打字，你会选哪款？' if reel else feedback[self.idx],30,WHITE,'cn','r')
        if self.stock:
            self.items=['原厂深灰','原厂深灰','连续敲击','横排连打','按键行程']
        else:
            self.items=[lamp+'色逐键背光','触控板 · '+trail,'连续敲击','横排连打',
                        ('呼吸背光' if s['ending']=='BREATHE' else '常亮背光')+' · '+trail]
        pause=3.14 if self.stock else s['trace'][0]/1000-.06
        self.starts=[0,pause,self.groups[2][0][1]-.13,self.groups[3][0][1]-.11,9.03]

    def draw(self,clip,frame):
        t=frame/FPS
        s=self.s
        c=self.c
        out=self.stack.copy()
        out.paste(clip,(0,TOP))
        d=ImageDraw.Draw(out)
        if not self.stock:waveform(d,self.env,t,c)
        # Visual progress follows the exact frames in the shared cut.
        progress=(frame-3+1)/CHAPTER if self.reel else (frame+1)/DURATION
        underline(d,1233,progress,self.idx if self.reel else None,c)
        step=max(j for j,a in enumerate(self.starts) if a<=t)
        center=1173
        accent=rgb(s['pad'] if step==1 else s['lamp'])
        if self.stock:
            mark(d,56,center-13,c)
        else:(sparkle if step==1 else light)(d,77,center,accent)
        w=write(d,116,center,self.items[step],38,WHITE)
        if step==1 and self.stock:
            write(d,1023,center,'无背光  ·  无触控板特效',36,c,'cn','r')
        elif step==1:
            # Actual configured per-point decay, independent of trial duration.
            msg=('%0.2f'%(s['fade']/1000.)).rstrip('0').rstrip('.')+' 秒渐隐'
            right=write(d,1023,center,msg,36,blend(accent,WHITE,.26),'cn','r')
            assert 130+w<1023-right
        else:
            rail(d,self.groups[step],t,c)
        return out


def position(index):
    return (86+index%2*488,105+index//2*407)


def coda(skins,feeds):
    """Five live crops. Highlight only the keyboard that can be heard."""
    assert len(skins)==len(feeds)==5
    a=np.linspace(0,1,H)[:,None,None]
    mobile=np.array([18,23,32])*(1-a)+np.array([10,13,19])*a
    card=Image.fromarray(np.uint8(np.tile(mobile,(1,W,1))))
    d=ImageDraw.Draw(card)
    assert list(LOOK)==THEMES and THEMES[0]=='stock'
    w,h=TILE
    box=Image.new('L',TILE)
    ImageDraw.Draw(box).rounded_rectangle([0,0,w-1,h-1],19,fill=255)
    for i,s in enumerate(skins):
        x,y=position(i)
        a,name,sound,_,_,c,_=LOOK[s['ident']]
        letter(d,x+1,y+h+13,a,c,39)
        write(d,x+54,y+h+34,name,34,WHITE)
        write(d,x+w-2,y+h+34,sound,30,c,'cn','r')
    x,y=position(5)
    d.rounded_rectangle([x-1,y-1,x+w,y+h],19,fill='#171F2C',outline='#344255',width=2)
    write(d,x+34,y+63,'日常打字，',50,WHITE)
    write(d,x+34,y+129,'你会选哪款？',50,WHITE)
    for i,key in enumerate(THEMES):
        letter(d,x+32+i*76,y+187,LOOK[key][0],LOOK[key][5],51)
    write(d,x+w//2,y+286,'外观和键音可以分开选',31,'#CFDAE9','cn','c')
    for j,clips in enumerate(zip(*feeds)):
        out=card.copy()
        d=ImageDraw.Draw(out)
        active=focus(j/FPS)
        if active==0:brand(d,LOOK['stock'][5],'A 静音，下一款起有声',False)
        else:brand(d,'#AEEDE6','跟着彩框听键音')
        for i,clip in enumerate(clips):
            x,y=position(i)
            c=LOOK[THEMES[i]][5]
            out.paste(clip,(x,y),box)
            if i==active:
                d.rounded_rectangle([x-4,y-4,x+w+3,y+h+3],23,outline=c,width=5)
                if active!=0:speaker(d,x+w-108,y+h+34,c)
            else:
                d.rounded_rectangle([x-1,y-1,x+w,y+h],19,outline='#575C66',width=2)
        yield out


# t0=4.8 s. Exchange focus between strokes, on output frame boundaries.
CUTS=tuple(n/FPS for n in (0,56,100,140,179,CODA))


def focus(t):
    return max(i for i,start in enumerate(CUTS[:-1]) if start<=t)
