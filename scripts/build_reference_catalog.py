#!/usr/bin/env python3
"""Build a reference-only index from downloaded, pinned public catalogs.
Run: python scripts/build_reference_catalog.py DIR
DIR contains daijisho/*.json, Papaya-presets.json, glazed-find.xml.
Only identifiers/names are extracted. Nothing is imported into ES-DE rules.
"""
import json,re,sys,xml.etree.ElementTree as ET
from pathlib import Path
src=Path(sys.argv[1])
root=Path(__file__).resolve().parents[1]
records={}
pkg_re=re.compile(r'[A-Za-z][A-Za-z0-9_]*(?:\.[A-Za-z][A-Za-z0-9_]*)+')
cls_re=re.compile(r'[A-Za-z_$][A-Za-z0-9_$]*(?:\.[A-Za-z_$][A-Za-z0-9_$]*)+')
def put(pkg,activity,label,source):
    if not pkg_re.fullmatch(pkg):return
    if activity.startswith('.'):activity=pkg+activity
    if activity and not cls_re.fullmatch(activity):return
    label=' '.join(label.split())[:100]
    if not label:return
    names,origins=records.setdefault((pkg,activity),(set(),set()))
    names.add(label);origins.add(source)
for f in sorted((src/'daijisho').glob('*.json')):
    if f.stem in {'BookReader','VideoPlayer','XboxGamePass','Steam'}:continue
    for player in json.loads(f.read_text()).get('playerList',[]):
        label=player['name'].split(' - ',1)[-1]
        for c in re.findall(r'(?:^|\s)-n\s+([A-Za-z][A-Za-z0-9_.]+/[A-Za-z0-9_.$]+)(?=\s|$)',player.get('amStartArguments','')):
            pkg,activity=c.split('/',1);put(pkg,activity,label,'Daijisho')
for app in json.loads((src/'Papaya-presets.json').read_text())['emulatorApps']:
    if app.get('flag')=='deprecated':continue
    put(app['packageName'],app.get('launchConfiguration',{}).get('explicitActivity',''),app['name'],'Papaya')
# Public additional community references. Package alone is never confirmation.
for em in ET.parse(src/'glazed-find.xml').findall('.//emulator'):
    for node in em.findall('./rule[@type="androidpackage"]/entry'):
        if not node.text or '/' not in node.text:continue
        pkg,activity=node.text.strip().split('/',1);put(pkg,activity,em.get('name',''),'GlazedBelmont')
# Four spoofed/package variants supplied as factual identifiers, not personal configuration.
# Require actual matching activity on device; package collisions are expected.
for pkg,activity,label in [
    ('emuready.nyushu.ABenchMark','org.yuzu.yuzu_emu.activities.EmulationActivity','nyushu'),
    ('com.futuremark.dmandroid.application','org.yuzu.yuzu_emu.activities.EmulationActivity','nyushu'),
    ('com.antutu.benchmark.full','org.suyu.suyu_emu.activities.EmulationActivity','nyushu'),
    ('com.antutu.benchmark.full','','nyushu'),
    ('dev.legacy.eden_emulator.nightly','org.yuzu.yuzu_emu.activities.EmulationActivity','Eden Legacy Nightly'),
]:
    put(pkg,activity,label,'Referencia de variantes')
path=root/'app/src/main/assets/catalog/emulator-references.tsv'
lines=[]
for (pkg,activity),(names,origins) in sorted(records.items()):
    # Multiple core names share RetroArch's component: keep a short searchable label.
    label=' / '.join(sorted(names,key=lambda x:(len(x),x))[:3])
    lines.append('\t'.join((pkg,activity,label,','.join(sorted(origins)))))
path.write_text('\n'.join(lines)+'\n')
print(f'{len(lines)} references, {len({x[0] for x in records})} distinct packages')
# Manifest fallback lists exact public reference package IDs; no cross-profile access.
manifest=root/'app/src/main/AndroidManifest.xml'
s=manifest.read_text()
s=re.sub(r'        <!-- Fallback visibility:.*?    </queries>', '    </queries>', s,flags=re.S)
official={e.text.strip().split('/')[0] for e in ET.parse(root/'app/src/main/assets/catalog/es_find_rules.xml').findall('.//rule[@type="androidpackage"]/entry') if e.text and pkg_re.fullmatch(e.text.strip().split('/')[0])}
allpackages=official|{x[0] for x in records}
s=s.replace('    </queries>','        <!-- Fallback visibility: official and public catalog package identifiers. -->\n'+''.join(f'        <package android:name="{pkg}"/>\n' for pkg in sorted(allpackages))+'    </queries>')
manifest.write_text(s)
print(f'{len(allpackages)} distinct package visibility declarations including official ES-DE')
