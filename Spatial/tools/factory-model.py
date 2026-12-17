#!/usr/bin/env python3
"""Rebuild the neutral reference model from the checked APK and PreviewSheet.factoryModel data."""
from pathlib import Path
from zipfile import ZipFile
from io import BytesIO
import struct
import json
import math
import hashlib
import os
import sys
from bake_shell import read_glb

ROOT=Path(__file__).resolve().parents[1]
SOURCE=ROOT/'app/build/factory/factory.zip'
OUT=ROOT/'creator/Smartype-系统默认.glb'
APK=ROOT/'app/build/outputs/apk/debug/app-debug.apk'
sys.path.insert(0,str(ROOT/'creator/smartype-skin/scripts'))
from skin import validate, parse


def build():
    with ZipFile(APK) as apk:
        shell=apk.read("assets/keyboard-cn.glb")
        layout=json.loads(apk.read("assets/layout.json"))["keys"]
    doc, body=read_glb(shell)
    data=bytearray(body)
    doc['asset']['generator']='Smartype CN · Factory'
    doc['extensionsUsed']=['KHR_materials_unlit']
    doc['materials']=[]
    doc['images']=[]
    doc['textures']=[]
    # Linear filtering keeps palette slots separate even across the thin bevels.
    doc['samplers']=[dict(magFilter=9729,minFilter=mode,wrapS=33071,wrapT=33071)
                     for mode in (9729,9987)]
    doc['nodes'][2].update(rotation=[math.sqrt(.5),0,0,math.sqrt(.5)],scale=[.01]*3)
    def view(blob,**args):
        data.extend(b'\0'*(-len(data)%4))
        idx=len(doc['bufferViews'])
        doc['bufferViews'].append(dict(buffer=0,byteOffset=len(data),byteLength=len(blob),**args))
        data.extend(blob)
        return idx
    def accessor(rows,typ):
        dims={'VEC3':3,'VEC2':2,'VEC4':4,'SCALAR':1}[typ]
        integer=typ=='SCALAR'
        fmt=struct.Struct('<'+str(dims)+('H' if integer else 'f'))
        blob=b''.join(fmt.pack(*row) for row in rows)
        idx=len(doc['accessors'])
        item=dict(bufferView=view(blob,target=34963 if integer else 34962),
            componentType=5123 if integer else 5126,type=typ,count=len(rows))
        if typ=='VEC3':
            item.update(min=list(map(min,zip(*rows))),max=list(map(max,zip(*rows))))
        doc['accessors'].append(item)
        return idx
    def primitive(pts,norm,uv,indices,mat,colors=None):
        assert len(pts)==len(norm)==len(uv) and min(indices)>=0 and max(indices)<len(pts)
        assert len(indices)%3==0
        attrs=dict(POSITION=accessor(pts,'VEC3'),NORMAL=accessor(norm,'VEC3'),
                   TEXCOORD_0=accessor(uv,'VEC2'))
        if colors is not None:
            attrs['COLOR_0']=accessor(colors,'VEC4')
        return dict(attributes=attrs,indices=accessor([(i,) for i in indices],'SCALAR'),material=mat)
    def mesh(name,prims,position=(0,0,0)):
        idx=len(doc['nodes'])
        doc['nodes'].append(dict(mesh=len(doc['meshes']),name=name,translation=position))
        doc['meshes'].append(dict(name=name,primitives=prims))
        return idx
    with ZipFile(SOURCE) as parts:
        assert parts.testzip() is None
        preview=parts.read('board.png')
        skin=validate(parse(parts.read('Factory.skin.json')))
        portable=validate(parse((ROOT/'creator/Factory.skin.json').read_bytes()))
        assert dict(skin,id=portable['id'],name=portable['name'])==portable
        assert not skin['keys'] and skin['backlight']['mode']==skin['padEffect']['mode']=='off'
        for i,(name,size) in enumerate([('shell',(128,16)),('caps',(1536,720)),('palm',(976,432))]):
            blob=parts.read(name+'.png')
            assert struct.unpack_from('>II',blob,16)==size
            doc['images'].append(dict(bufferView=view(blob),mimeType='image/png',name=name))
            doc['textures'].append(dict(source=i,sampler=0 if i==0 else 1))
            doc['materials'].append(dict(name=name,doubleSided=True,
                extensions={'KHR_materials_unlit':{}},pbrMetallicRoughness=dict(
                    baseColorTexture=dict(index=i),metallicFactor=0,roughnessFactor=.82)))
        caps=BytesIO(parts.read('caps.bin'))
    def get(fmt):
        s=struct.Struct('>'+fmt)
        return s.unpack(caps.read(s.size))
    keynodes=[]
    for key in layout:
        name=caps.read(get("H")[0]).decode('ascii')
        assert name==key['code']
        x,y,z,n,m=get("3f2i")
        expected=key['top']
        assert max(abs(a-b) for a,b in zip([x,y-.00006,z],expected))<.000001
        assert n==49 and m==240
        vertices=[get('9f') for unused in range(n)]
        ix=list(get(str(m)+'H'))
        pos=[v[:3] for v in vertices]
        normals=[v[3:6] for v in vertices]
        uv=[v[6:8] for v in vertices]
        colors=[(v[8],)*3+(1.,) for v in vertices]
        # In the live app square key walls share one instanced neutral material.
        # The inspection model keeps each key movable as a named node.
        if all(abs(side-.0159)<.00001 for side in key['size']):
            surface=[];wall=[]
            for i in range(0,m,3):
                tri=ix[i:i+3]
                (wall if min(tri)>=17 else surface).extend(tri)
            assert len(surface)==144 and len(wall)==96
            skirtuv=[(.93359375 if j<16 else .81640625,.5) for j in range(32)]
            prims=[primitive(pos[:33],normals[:33],uv[:33],surface,1,colors[:33]),
                   primitive(pos[17:],normals[17:],skirtuv,[i-17 for i in wall],0)]
        else:
            prims=[primitive(pos,normals,uv,ix,1,colors)]
        keynodes.append(mesh(name,prims,[x,y,z]))
    assert len(keynodes)==78 and not caps.read(1)
    # The print plane has the same 3 mm rounded corners and UVs as SkinLayer.
    w,d,r=.122,.054,.003
    pts=[(0,0,0)]
    for j,(cx,cz) in enumerate(((w-r,d-r),(-w+r,d-r),(-w+r,-d+r),(w-r,-d+r))):
        for i in range(5):
            angle=math.pi*(j+i/4)/2
            pts.append((cx+r*math.cos(angle),0,cz+r*math.sin(angle)))
    uv=[(.5+x/(2*w),.5+z/(2*d)) for x,_,z in pts]
    triangles=[v for i in range(20) for v in (0,1+(i+1)%20,1+i)]
    pad=mesh('PalmPrint',[primitive(pts,[(0,1,0)]*len(pts),uv,triangles,2)],(0,.00665,.06516))
    row=len(doc['nodes'])
    doc['nodes'].append(dict(name="Keycaps",children=keynodes))
    doc['nodes'].append(dict(name="Smartype CN",children=[2,row,pad]))
    doc['scenes'][0]['nodes']=[row+1]
    doc['scenes'][0]['name']='Smartype CN'
    data.extend(b'\0'*(-len(data)%4))
    doc['buffers']=[dict(byteLength=len(data))]
    spec=json.dumps(doc,separators=(',',':'),allow_nan=False).encode()
    spec+=b' '*(-len(spec)%4)
    glb=(struct.pack('<4sIII4s',b'glTF',2,28+len(spec)+len(data),len(spec),b'JSON')+spec+
        struct.pack('<I4s',len(data),b'BIN\0')+data)
    result,buf=read_glb(glb)
    assert all(v.get('byteOffset',0)+v['byteLength']<=len(buf) for v in result['bufferViews'])
    faces=sum(result['accessors'][p['indices']]['count']//3 for m in result['meshes'] for p in m['primitives'])
    assert faces==3560+6240+20
    for path,contents in [(OUT,glb),(ROOT/'evidence/factory.png',preview)]:
        pending=path.with_suffix('.pending')
        pending.write_bytes(contents)
        os.replace(pending,path)
    print(OUT,len(glb),'bytes',faces,'triangles, 78 named keys',hashlib.sha256(glb).hexdigest())


if __name__=='__main__':
    build()
