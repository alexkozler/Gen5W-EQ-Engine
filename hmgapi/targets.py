"""Build the HMG-API system list from independently checked stock trees."""
import hashlib
import json
import os
from pathlib import Path
import re
import sys

# The engine merges effects onto the installed file (stock: any). Restrict the
# builder to the stock layouts verified with this port.
EFFECTS_STOCK = '4d98c1b38bd1d9eaf929d9b616c0d118'


def digest(path):
    if path.is_file():
        return hashlib.md5(path.read_bytes()).hexdigest()
    if os.path.lexists(path):
        raise ValueError(f'{path} is not a regular file')
    return 'absent'


def validate(mod, maps, product, folder, stock):
    if not re.fullmatch(r'[A-Za-z0-9_-]+(?:\.[A-Za-z0-9_-]+){2,}', product):
        raise ValueError('expected ro.build.product')
    if not re.fullmatch(r'[A-Za-z0-9_-]+(?:/[A-Za-z0-9_-]+){3}', folder):
        raise ValueError('expected a map relative to SDK/maps')
    car = json.loads((maps / folder / 'car.json').read_text())
    firmware = product.rsplit('.', 1)[1]
    prefixes = [p for p in car['products'] if p and product.startswith(p)]
    if firmware != car['firmware'] or not prefixes:
        raise ValueError(f'{product} does not match {folder}')
    framework = stock / 'framework/framework.odex'
    if not framework.is_file() or digest(framework) != car['files']['/system/framework/framework.odex']:
        raise ValueError(f'{product} stock framework does not match {folder}')
    for change in json.loads((mod / 'patches.json').read_text())['changes']:
        path = change['path']
        expected = change['stock']
        if change['type'] == 'effects' and expected == 'any':
            expected = EFFECTS_STOCK
        actual = digest(stock / Path(path).relative_to('/system'))
        if actual != expected:
            raise ValueError(f'{product} {path} requires {expected}, found {actual}')
    print(f'ok    {product} framework, effects and library destinations')
    for line in (mod / 'conf/carplay.md5').read_text().splitlines():
        name, expected = line.split()
        if digest(stock / 'lib' / name) != expected:
            print(f'{product} CarPlay EQ unavailable. Runtime checks both libraries.')
            break
    # Some SDK maps distinguish variants beyond model and region.
    return firmware, max(prefixes, key=len)


def generate(mod, maps, work, primary, extra):
    rows = [primary]
    if extra:
        lines = Path(extra).read_text().splitlines()
        rows.extend(line.split('\t') for line in lines if line.strip())
        if len(rows) == 1:
            raise ValueError('empty EXTRA_TARGETS file')
    targets = {}
    plans = []
    for row in rows:
        if len(row) != 3 or not all(row) or any(re.search(r'[\r\n\t]', v) for v in row):
            raise ValueError('expected PRODUCT, CAR_MAP and STOCK separated by tabs')
        product, folder, stock = row
        root = Path(stock).resolve(strict=True)
        fw, prefix = validate(mod, maps, product, folder, root)
        targets.setdefault(fw, set()).add(prefix)
        plans.append(f'{product}\t{folder}\t{root}\n')
    manifest = json.loads((mod / 'mod.json').read_text())
    manifest['system'] = [dict(firmware=fw, product=sorted(prefixes))
                          for fw, prefixes in sorted(targets.items())]
    (work / 'target.json').write_text(json.dumps(manifest, indent=2) + '\n')
    (work / 'units.tsv').write_text(''.join(plans))


if __name__ == '__main__':
    try:
        generate(*map(Path, sys.argv[1:4]), sys.argv[4:7], sys.argv[7])
    except (ValueError, OSError, KeyError) as exc:
        sys.exit(f'Stock checks failed: {exc}')
