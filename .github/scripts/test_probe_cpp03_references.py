"""Validate the historical observations without invoking a compiler on CI."""
import hashlib
import json
import unittest

from probe_cpp03_references import MODES, ROOT, inputs


class ReferenceProbeTest(unittest.TestCase):
    def test_archive_covers_all_fixtures_modes_and_diagnostics(self):
        report = json.loads((ROOT / 'docs/cpp03-reference-research.json').read_text(encoding='utf-8'))
        self.assertEqual(1, report['schema'])
        self.assertEqual('C', report['locale'])
        fixtures = {p.relative_to(ROOT).as_posix(): hashlib.sha256(p.read_bytes()).hexdigest()
                    for p in inputs()}
        self.assertEqual(17, len(fixtures))
        keys = {(source, f'-std={mode}', pedantic) for source in fixtures for mode in MODES
                for pedantic in ('-pedantic', '-pedantic-errors')}
        self.assertEqual(['g++', 'clang++'], [c['command'] for c in report['compilers']])
        for compiler in report['compilers']:
            self.assertEqual(0, compiler['version']['exitStatus'])
            self.assertEqual(0, compiler['target']['exitStatus'])
            observed = {(r['source'], *r['flags'][:2]): r for r in compiler['observations']}
            self.assertEqual(len(observed), len(compiler['observations']))
            self.assertEqual(keys, observed.keys())
            for (source, mode, pedantic), row in observed.items():
                with self.subTest(compiler=compiler['command'], source=source, mode=mode, pedantic=pedantic):
                    self.assertEqual(fixtures[source], row['sourceSha256'])
                    self.assertEqual([mode, pedantic, '-fsyntax-only', '-fdiagnostics-color=never'], row['flags'])
                    self.assertIsNone(row['executionError'])
                    name = source.rsplit('/', 1)[-1]
                    gcc = compiler['command'] == 'g++'
                    rejected = name in ('direct_bad.cpp', 'direct_mutate.cpp', 'pc_reassign.cpp')
                    rejected |= name == 'pc_missing.cpp' and (gcc or pedantic == '-pedantic-errors')
                    rejected |= gcc and mode == '-std=c++03' and name in (
                        'ri_ref.cpp', 'ri_const_ref.cpp', 'ri_const_ref_mutate.cpp')
                    self.assertEqual(int(rejected), row['exitStatus'])
                    self.assertEqual('', row['stdout'])
                    if rejected:
                        self.assertIn('error:', row['stderr'])
                    else:
                        self.assertNotIn('error:', row['stderr'])
                        if not gcc and name in ('ri_const.cpp', 'ri_mutate.cpp', 'ri_const_ref.cpp',
                                                'ri_const_ref_mutate.cpp'):
                            self.assertIn('ignored-reference-qualifiers', row['stderr'])
                        elif not gcc and name == 'pc_missing.cpp':
                            self.assertIn('warning:', row['stderr'])
                        else:
                            self.assertEqual('', row['stderr'])
