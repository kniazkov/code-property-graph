"""Record C++03 and later-mode observations for #348 (compile only).

No compiler acceptance is treated as the normative definition of C++03.
"""
import argparse
import hashlib
import json
from pathlib import Path
import sys

from probe_cpp03_ucn import ROOT, run

FIXTURES = Path('src/test/resources/fixtures/cpp/03/declarators/research')
MODES = ('c++03', 'c++11')
CORPUS = Path('specifications/cpp/03/tests')
CORPUS_FILES = tuple(CORPUS / group / name for group, name in (
    ('7.1-2', 't_7_1_2_001.cpp'), ('7.1.3-7', 't_7_1_3_7_001.cpp'),
    ('8.3.2-1', 't_8_3_2_1_001.cpp')))


def inputs():
    return sorted([*(ROOT / FIXTURES).glob('*.cpp'), *(ROOT / path for path in CORPUS_FILES)])


def probe(compilers):
    records = []
    for compiler in compilers:
        rows = []
        for path in inputs():
            for mode in MODES:
                for pedantic in ('-pedantic', '-pedantic-errors'):
                    flags = [f'-std={mode}', pedantic, '-fsyntax-only', '-fdiagnostics-color=never']
                    source = path.relative_to(ROOT).as_posix()
                    result = run([compiler, *flags, source])
                    rows.append(dict(source=source, sourceSha256=hashlib.sha256(path.read_bytes()).hexdigest(),
                                     flags=flags, **result))
        records.append(dict(command=compiler, version=run([compiler, '--version']),
                            target=run([compiler, '-dumpmachine']), observations=rows))
    return dict(schema=1, locale='C', compilers=records)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--gcc', default='g++')
    parser.add_argument('--clang', default='clang++')
    parser.add_argument('--output', type=Path)
    args = parser.parse_args()
    report = probe([args.gcc, args.clang])
    data = json.dumps(report, ensure_ascii=False, indent=2) + '\n'
    if args.output:
        args.output.write_text(data, encoding='utf-8')
    else:
        print(data, end='')
    return int(any(row['executionError'] or row['exitStatus'] is None or row['exitStatus'] < 0
                   for record in report['compilers'] for row in record['observations']))


if __name__ == '__main__':
    sys.exit(main())
