#!/usr/bin/env python3
"""Regenerate direct SDK bindings from the same physical template used by the app and authoring tool."""
import json
import re
from pathlib import Path

root=Path(__file__).resolve().parents[1]
layout=json.loads((root/'creator/smartype-skin/assets/layout.json').read_text())
codes=[k['code'] for k in layout['keys']]
assert len(codes)==len(set(codes))==78 and all(re.fullmatch('[A-Za-z0-9]+',s) for s in codes)
target=root/'app/src/main/java/com/smartype/skinlab/render/KeySemantics.kt'
prefix=target.read_text().split('    // BEGIN generated bindings')[0]
cases='\n'.join(f'        "{key}" -> content.setAccessibilityActions(entity, "smartype.key.{key}") {{ onClick(label = "试按") {{ press(key.code) }} }}'
                for key in codes)
output=prefix+'''    // BEGIN generated bindings — tools/key-bindings.py. Stable owner IDs are literal for SDK indexing.
    when (key.code) {
'''+cases+'''
        else -> error("Missing keyboard accessibility binding")
    }
}
'''
if output!=target.read_text(): target.write_text(output)
