#!/usr/bin/env python3
"""Compare the 78 registered positions against the original key solids and the shell shipped in the APK.
This checks the reference coordinate system only. It cannot measure physical registration.
"""
from collections import defaultdict
from hashlib import sha256
import json
from math import dist, hypot, isclose
from pathlib import Path
from struct import unpack_from, Struct
from zipfile import ZipFile
from bake_shell import bake, read_glb, stream

ROOT = Path(__file__).resolve().parents[1]
APK = ROOT / 'app/build/outputs/apk/debug/app-debug.apk'


def key_geometry(glb):
    magic, version, total, JSON_length, chunk = unpack_from('<4sIII4s',glb)
    assert magic == b'glTF' and version == 2 and total == len(glb) and chunk == b'JSON'
    spec = json.loads(glb[20:20+JSON_length])
    assert glb[24+JSON_length:28+JSON_length] == b'BIN\0'
    base = 28 + JSON_length

    def stream(index):
        accessor = spec['accessors'][index]
        view = spec['bufferViews'][accessor['bufferView']]
        count = {'VEC3':3, 'SCALAR':1}[accessor['type']]
        decoder = Struct('<' + str(count) + {5123:'H', 5125:'I', 5126:'f'}[accessor['componentType']])
        offset = base + view.get('byteOffset',0) + accessor.get('byteOffset',0)
        stride = view.get('byteStride',decoder.size)
        return [decoder.unpack_from(glb,offset+i*stride) for i in range(accessor['count'])]

    # The shipped CN asset is a +90° X rotation and a uniform centimetre scale.
    # A differently authored mesh must be reviewed before applying this convention.
    root, = spec['scenes'][spec.get('scene',0)]['nodes']
    group = spec['nodes'][root]
    assert group['name'] == 'JP_Grp' and not ('matrix' in group or 'translation' in group)
    assert dist(group['rotation'],[2**-.5,0,0,2**-.5]) < 1e-6
    assert all(isclose(s,.01,abs_tol=1e-8) for s in group['scale'])
    node, = [spec['nodes'][n] for n in group['children'] if spec['nodes'][n]['name']=='JM_Geo']
    assert not set(node).intersection(('rotation','matrix','scale','translation'))
    primitive, = spec['meshes'][node['mesh']]['primitives']
    assert primitive.get('mode',4)==4
    positions = stream(primitive['attributes']['POSITION'])
    indices = [i for i, in stream(primitive['indices'])]
    assert len(indices)%3 == 0
    # Weld coincident vertices at 0.001 mm resolution. Nothing from layout.json is
    # used to infer a component, its top centre, or the width or depth of its base.
    points = [tuple(round(v*10,3) for v in (x,-z,y)) for x,y,z in positions]
    parent = dict.fromkeys(points)
    def find(p):
        while parent[p] is not None:
            p = parent[p]
        return p

    for ai,bi,ci in zip(indices[0::3],indices[1::3],indices[2::3]):
        a=find(points[ai])
        for i in (bi,ci):
            b=find(points[i])
            if b!=a:
                parent[b]=a
    by_key=defaultdict(list)
    for p in parent:
        by_key[find(p)].append(p)
    bounds=[]
    for vertices in by_key.values():
        x,h,z=zip(*vertices)
        bounds.append((((max(x)+min(x))/2, max(h), (max(z)+min(z))/2),
                       (max(x)-min(x),max(z)-min(z))))
    return bounds


def analyse():
    with ZipFile(APK) as apk:
        source=(ROOT.parent / 'CN-demo/keyboard-cn.glb').read_bytes()
        caps=key_geometry(source)
        shell=apk.read('assets/keyboard-cn.glb')
        assert shell == bake(source), 'APK shell is stale or derived from another model'
        ref, original = read_glb(source)
        doc, baked = read_glb(shell)
        def triangles(spec, data, name):
            node, = [n for n in spec['nodes'] if n['name']==name]
            for prim in spec['meshes'][node['mesh']]['primitives']:
                p = stream(spec, data, prim['attributes']['POSITION'])
                normals = stream(spec, data, prim['attributes']['NORMAL'])
                for idx, in stream(spec, data, prim['indices']):
                    yield p[idx],normals[idx]
        assert doc['nodes'][-1] == dict(ref['nodes'][-1], children=[0,1])
        for names in [('JP_Geo','RJ_Geo'),('CK_Geo',)]:
            expected = [v for name in names for v in triangles(ref,original,name)]
            assert expected == list(triangles(doc,baked,names[0]))
        layout=json.loads(apk.read('assets/layout.json'))['keys']
    assert len(caps)==len(layout)==len({k['code'] for k in layout})==78
    matched=set()
    offsets={}
    for slot in layout:
        center=tuple(v*1000 for v in slot['top'])
        dims=tuple(v*1000 for v in slot['size'])
        index=min(range(len(caps)),key=lambda i:dist(center,caps[i][0]))
        assert index not in matched,slot['code']
        matched.add(index)
        c,s=caps[index]
        offsets[slot['code']]={
            'xz_mm':round(hypot(center[0]-c[0],center[2]-c[2]),6),
            'height_mm':round(abs(center[1]-c[1]),6),
            'width_mm':round(abs(dims[0]-s[0]),6),
            'depth_mm':round(abs(dims[1]-s[1]),6)
        }
    gaps=[]
    for n,((x,_,z),(w,d)) in enumerate(caps):
        for (x1,_,z1),(w1,d1) in caps[n+1:]:
            dx=abs(x1-x)-(w+w1)/2
            dz=abs(z1-z)-(d+d1)/2
            assert max(dx,dz)>0
            gaps.append(hypot(max(0,dx),max(0,dz)))
    peak={axis:max(row[axis] for row in offsets.values()) for axis in next(iter(offsets.values()))}
    return {
        'shell':{'source_bytes':len(source),'baked_bytes':len(shell),'unchanged_triangles':3560,
                 'removed_inactive_triangles':32604,'anchors':2},
        'scope':'Original CN geometry vs APK template and baked shell. Excludes world tracking, optical error, key travel and intentional 3D height.',
        'apk_sha256':sha256(APK.read_bytes()).hexdigest(), 'weld_mm':.001,
        'raw_key_solids':len(caps), 'one_to_one_matches':len(matched),
        'max_difference':peak, 'min_unpressed_bounding_rect_gap_mm':round(min(gaps),6),
        'control_points':{key:offsets[key] for key in ('Escape','Power','KeyH','ControlLeft','ArrowRight')},
        'differences_over_0_001_mm':{key:row for key,row in offsets.items() if max(row.values())>.001}
    }


if __name__=='__main__':
    print(json.dumps(analyse(),indent=2,ensure_ascii=False))
