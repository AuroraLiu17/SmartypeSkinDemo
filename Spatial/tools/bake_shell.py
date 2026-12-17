#!/usr/bin/env python3
"""Bake the stock CN shell, keeping each anchor independent. Only a build-time source is accepted."""
from hashlib import sha256
from pathlib import Path
import json
import struct
import math
import zlib
import sys


def read_glb(data):
    magic, ver, total, length, kind = struct.unpack_from('<4sIII4s', data)
    assert (magic, ver, total, kind) == (b'glTF', 2, len(data), b'JSON')
    assert data[24 + length:28 + length] == b'BIN\0'
    return json.loads(data[20:20 + length]), memoryview(data)[28 + length:]


def stream(doc, data, index):
    attr = doc['accessors'][index]
    view = doc['bufferViews'][attr['bufferView']]
    base = view.get('byteOffset', 0) + attr.get('byteOffset', 0)
    count = {'VEC3': 3, 'VEC2': 2, 'SCALAR': 1}[attr['type']]
    st = struct.Struct('<' + str(count) + {5123: 'H', 5125: 'I', 5126: 'f'}[attr['componentType']])
    step = view.get('byteStride', st.size)
    return [st.unpack_from(data, base + i * step) for i in range(attr['count'])]


def bake(source):
    original, data = read_glb(source)
    nodes = {n['name']: n for n in original['nodes']}
    assert set(nodes) == {'JP_Grp', 'JP_Geo', 'RJ_Geo', 'CK_Geo', 'JM_Geo'}
    root = dict(nodes['JP_Grp'], children=[0, 1])
    assert abs(root['rotation'][0] - 2**-.5) < 1e-6 and abs(root['scale'][0] - .01) < 1e-8
    out = {
        'asset': {'version': '2.0', 'generator': 'Smartype CN shell',
                  'extras': {'sourceSha256': sha256(source).hexdigest()}},
        'scene': 0, 'scenes': [{'nodes': [2]}],
        'nodes': [{'mesh': 0, 'name': 'JP_Geo'}, {'mesh': 1, 'name': 'CK_Geo'}, root],
        'meshes': [], 'materials': [{'name': 'Shell', 'doubleSided': True}],
        'bufferViews': [], 'accessors': []
    }
    packed = bytearray()

    def append(values, fmt, typ):
        packed.extend(b'\0' * (-len(packed) % 4))
        offset = len(packed)
        st = struct.Struct('<' + fmt)
        for v in values:
            packed.extend(st.pack(*v))
        i = len(out['bufferViews'])
        out['bufferViews'].append({'buffer': 0, 'byteOffset': offset, 'byteLength': len(packed) - offset,
                                   'target': 34963 if typ == 'SCALAR' else 34962})
        out['accessors'].append({'bufferView': i, 'componentType': 5123 if fmt == 'H' else 5126,
                                 'count': len(values), 'type': typ,
                                 'min': list(map(min, zip(*values))), 'max': list(map(max, zip(*values)))})
        return i

    for group, expected in [(('JP_Geo', 'RJ_Geo'), 1948), (('CK_Geo',), 1612)]:
        positions, normals, uvs, indices = [], [], [], []
        for name in group:
            node = nodes[name]
            assert set(node) == {'name', 'mesh'}
            mesh = original['meshes'][node['mesh']]
            for j, prim in enumerate(mesh['primitives']):
                assert prim.get('mode', 4) == 4
                p = stream(original, data, prim['attributes']['POSITION'])
                n = stream(original, data, prim['attributes']['NORMAL'])
                # One palette gradient per 32 texels. The second axis encodes the rim and pull tab.
                # The model group's +90 degree X rotation maps local -Z to world up.
                slot = (1 + j) if name == 'CK_Geo' else 0
                remap = {}
                for index, in stream(original, data, prim['indices']):
                    if index not in remap:
                        remap[index] = len(positions)
                        positions.append(p[index])
                        normals.append(n[index])
                        y = min(1., max(0., -n[index][2]))
                        shade = y * (.62 if name == 'RJ_Geo' else 1.)
                        x, z, down = p[index]
                        relief = 0.
                        if name == 'JP_Geo':
                            relief = min(1., max(0., (-down-.532)/.118))
                        elif name == 'CK_Geo' and abs(x) < 2.812 and z > 12.29 and .39 < -down < .64 and y > .50:
                            relief = 1.
                        uvs.append(((slot * 32 + 8.5 + 15 * shade) / 128, .5 + relief*.46875))
                    indices.append((remap[index],))
        assert len(indices) == 3 * expected
        out['meshes'].append({'name': group[0], 'primitives': [{
            'attributes': {'POSITION': append(positions, '3f', 'VEC3'),
                           'NORMAL': append(normals, '3f', 'VEC3'),
                           'TEXCOORD_0': append(uvs, '2f', 'VEC2')},
            'indices': append(indices, 'H', 'SCALAR'), 'material': 0
        }]})
    packed.extend(b'\0' * (-len(packed) % 4))
    out['buffers'] = [{'byteLength': len(packed)}]
    spec = json.dumps(out, separators=(',', ':')).encode()
    spec += b' ' * (-len(spec) % 4)
    return (struct.pack('<4sIII4s', b'glTF', 2, 28 + len(spec) + len(packed), len(spec), b'JSON') +
            spec + struct.pack('<I4s', len(packed), b'BIN\0') + packed)


def studio_probe(width=256, height=128):
    """Tiny 2:1 light probe, with a neutral cyclorama and two soft studio lights."""
    def block(name, data):
        return struct.pack('>I', len(data)) + name + data + struct.pack('>I', zlib.crc32(name + data))
    scan = bytearray()
    for y in range(height):
        scan.append(0)
        h = math.sin(math.pi * (.5 - (y + .5) / height))
        for x in range(width):
            u = 2 * math.pi * (x + .5) / width
            w = math.sin(u) * (1 - h * h)**.5
            z = math.cos(u) * (1 - h * h)**.5
            key = math.exp(-8 * ((w + .65)**2 + (h - .62)**2 + (z + .44)**2))
            fill = math.exp(-6 * ((w - .72)**2 + (h - .53)**2 + (z - .47)**2))
            base = 42 + 56 * math.exp(-3 * abs(h + .16)) + 68 * max(0, h)
            for c in (base - 9 + 175 * key + 85 * fill,
                      base + 165 * key + 92 * fill, base + 14 + 146 * key + 100 * fill):
                scan.append(round(min(255., c)))
    return (b'\x89PNG\r\n\x1a\n' + block(b'IHDR', struct.pack('>2I5B', width,height,8,2,0,0,0)) +
            block(b'IDAT', zlib.compress(scan,9)) + block(b'IEND', b''))


if __name__ == '__main__':
    source, dest = map(Path, sys.argv[1:])
    assert source.resolve() != dest.resolve()
    data = bake(source.read_bytes())
    dest.parent.mkdir(parents=True, exist_ok=True)
    dest.write_bytes(data)
    dest.with_name('studio.png').write_bytes(studio_probe())
    print('CN shell • 3560 triangles • 2 anchor meshes •', len(data), 'bytes')
