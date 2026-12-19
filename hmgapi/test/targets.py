"""Synthetic stock fixtures only. Verify that additional targets cannot bypass stock checks."""
from contextlib import redirect_stdout
import io
import json
from pathlib import Path
import sys
from tempfile import TemporaryDirectory
import unittest

hmgapi = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(hmgapi))
import targets


class Targets(unittest.TestCase):
    def setUp(self):
        tmp = TemporaryDirectory()
        self.addCleanup(tmp.cleanup)
        self.root = Path(tmp.name)
        self.extra = self.root / 'targets.tsv'
        self.primary = self.fixture('AAA', '260902', 'AAA.IND.')
        self.second = self.fixture('BBB', '260430', 'BBB.IND.0000.V102.')
        self.second_stock = Path(self.second[2])
        self.extra.write_text('\t'.join(self.second) + '\n')
        self.saved = targets.EFFECTS_STOCK
        self.addCleanup(setattr, targets, 'EFFECTS_STOCK', self.saved)
        targets.EFFECTS_STOCK = targets.digest(self.second_stock / 'etc/audio_effects.conf')

    def fixture(self, model, fw, prefix):
        stock = self.root / ('stock ' + model)
        for folder in ('framework', 'lib', 'etc'):
            (stock / folder).mkdir(parents=True)
        (stock / 'etc/audio_effects.conf').write_text('fixture')
        framework = stock / 'framework/framework.odex'
        framework.write_text(model)
        folder = f'make/{model}/ind/{fw}'
        m = self.root / folder
        m.mkdir(parents=True)
        car = dict(firmware=fw, products=[prefix],
                   files={'/system/framework/framework.odex': targets.digest(framework)})
        (m / 'car.json').write_text(json.dumps(car))
        return [model + '.IND.0000.V102.001.' + fw, folder, str(stock)]

    def generate(self, extra=True):
        self.log = io.StringIO()
        with redirect_stdout(self.log):
            targets.generate(hmgapi / 'mod', self.root, self.root,
                             self.primary, self.extra if extra else None)
        manifest = json.loads((self.root / 'target.json').read_text())
        self.assertNotIn(str(self.root), str(manifest))
        return manifest['system']

    def test_union(self):
        first = dict(firmware='260902', product=['AAA.IND.'])
        self.assertEqual(self.generate(False), [first])
        self.assertEqual(self.generate(), [dict(firmware='260430', product=['BBB.IND.0000.V102.']), first])
        self.assertEqual(self.log.getvalue().count('CarPlay EQ unavailable'), 2)
        rows = (self.root / 'units.tsv').read_text().splitlines()
        self.assertEqual([r.split('\t') for r in rows], [self.primary, self.second])

    def test_bad_extra(self):
        for row in ('', 'bad', '\t'.join(self.second).replace('V102.', 'V101.'),
                    '\t'.join(self.second).replace('001.260430', '001.260902')):
            with self.subTest(row=row), self.assertRaises(ValueError):
                self.extra.write_text(row)
                self.generate()

    def test_missing_framework(self):
        (self.second_stock / 'framework/framework.odex').unlink()
        path = self.root / self.second[1] / 'car.json'
        car = json.loads(path.read_text())
        car['files']['/system/framework/framework.odex'] = 'absent'
        path.write_text(json.dumps(car))
        with self.assertRaises(ValueError):
            self.generate()

    def test_mod_libraries_do_not_claim_system_paths(self):
        for name in ('libaudio-resampler.so', 'eqe_cpwatch.so'):
            (self.second_stock / 'lib' / name).write_text('factory file')
        self.generate()
        changes = json.loads((hmgapi / 'mod/patches.json').read_text())['changes']
        self.assertCountEqual([c['path'] for c in changes],
                              ['/system/lib/soundfx/libeqengine.so', '/system/etc/audio_effects.conf'])

    def test_stock_checks(self):
        for name in ('framework/framework.odex', 'etc/audio_effects.conf',
                     'lib/soundfx/libeqengine.so'):
            file = self.second_stock / name
            file.parent.mkdir(exist_ok=True)
            saved = file.read_bytes() if file.exists() else None
            file.write_text('wrong')
            with self.subTest(name=name), self.assertRaises(ValueError):
                self.generate()
            if saved is None:
                file.unlink()
            else:
                file.write_bytes(saved)


if __name__ == '__main__':
    unittest.main()
