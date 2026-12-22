"""model_fields.py <message>: reads the filled-in energy model back with a reader of its own and checks it
field by field: the numbers, their wire types and what they say, as Model writes them."""
import struct
import sys


def read(b):
    out, i = [], 0

    def varint():
        nonlocal i
        v = s = 0
        while True:
            c = b[i]
            i += 1
            v |= (c & 127) << s
            s += 7
            if c < 128:
                return v
    while i < len(b):
        t = varint()
        f, w = t >> 3, t & 7
        if w == 0:
            out.append((f, 'n', varint()))
        elif w == 5:
            out.append((f, 'f', round(struct.unpack('<f', b[i:i + 4])[0], 3)))
            i += 4
        elif w == 2:
            n = varint()
            out.append((f, 'm', b[i:i + n]))
            i += n
            assert i <= len(b), 'cut short'
        else:
            raise AssertionError('wire type %d' % w)
    return out


def at(b, *path):
    """The values at a path of field numbers, each step through every part with that number."""
    parts = [b]
    for f in path[:-1]:
        parts = [v for p in parts for g, k, v in read(p) if g == f and k == 'm']
    return [v for p in parts for g, k, v in read(p) if g == path[-1]]


bad = 0


def eq(what, want, got):
    global bad
    if want != got:
        bad += 1
        print('  FAIL model %s: want %r, got %r' % (what, want, got))


m, = at(open(sys.argv[1], 'rb').read(), 23)
eq('blocks', [1, 2, 6, 7, 7, 7, 8], [f for f, _, _ in read(m)])
eq('battery fields', [2, 3, 4, 5, 7, 8, 9, 10, 11], [f for f, _, _ in read(at(m, 1)[0])])
eq('weight, now, full', [2100, 50000, 77400], at(m, 1, 2, 1) + at(m, 1, 3, 1) + at(m, 1, 4, 1))
eq('climate, outside, battery', [2, 2.0, 1.0], at(m, 1, 5) + at(m, 1, 7) + at(m, 1, 8))
eq('motor, charging, heat pump', [168000, 235000, 1], at(m, 1, 9) + at(m, 1, 10) + at(m, 1, 11))
eq('A, C', [150.0, 0.4], at(m, 2, 1, 1) + at(m, 2, 3, 1))
eq('draw now', [0, 2600], at(m, 6, 1) + at(m, 6, 3, 1))
eq('draw by temperature', [(-10.0, 3500), (0.0, 2500), (20.0, 500)], list(zip(at(m, 7, 1), at(m, 7, 4, 1))))
eq('chargers', [350000, 250000, 150000, 100000, 50000], at(m, 8, 1, 1))
first = at(m, 8, 1)[0]
wh, sec = at(first, 2, 1), at(first, 2, 2)
eq('charging: from empty up, less to go and less time', (77400, True, True), (wh[0], wh == sorted(wh, reverse=True), sec == sorted(sec, reverse=True)))
print('model fields: %s' % ('FAILED' if bad else 'passed'))
sys.exit(1 if bad else 0)
