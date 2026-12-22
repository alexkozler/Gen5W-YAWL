"""apple_maps.py <status>: reads a vehicle status for Apple Maps back with a reader of its own and checks the
numbers and both models, for the made-up car Iap2EvTests writes: 49.0 of 70 kWh, 70 %, 310 km."""
import json
import struct
import sys

b = open(sys.argv[1], 'rb').read()
got, at = {}, 0
while at < len(b):
    n, i = struct.unpack_from('>HH', b, at)
    assert n >= 4 and at + n <= len(b) and i not in got
    got[i] = b[at + 4:at + n]
    at += n


def num(i):
    return int.from_bytes(got[i], 'big')


def text(i):
    assert got[i][-1] == 0 and b'\0' not in got[i][:-1] and len(got[i]) < 8192
    return json.loads(got[i][:-1].decode('ascii'))


assert sorted(got) == [3, 6, 11, 15, 21, 22, 23, 24, 26, 27, 30], sorted(got)
assert [len(got[i]) for i in (3, 6, 11, 15, 21, 22, 23, 24, 30)] == [2, 1, 2, 1, 4, 4, 4, 4, 2]
assert [num(i) for i in (3, 6, 11, 15, 21, 22, 23, 24)] == [310, 0, 310, 0, 0, 49000, 70000, 70000]
assert num(30) == 442  # 310 km at 70 %
c = text(26)
assert c['model_id'] == 12582922
c = c['vehicle_parameters']
wh, w = c['vehicle_energy_axis_wh'], c['vehicle_charge_axis_w']
assert wh == [7000 * i for i in range(11)] and len(w) == 11 and max(w) == 235000 and w[10] < 15000
assert c['energy_w_per_h'] == [3500 * i for i in range(21)] and c['efficiency_factor'] == 0.95


def power(e):
    i = min(int(e / 7000), 9)
    return w[i] + (w[i + 1] - w[i]) * (e / 7000 - i)


minutes = sum(100 / power(e) * 60 for e in range(7000, 56000, 100))
assert 15 < minutes < 20, minutes  # its maker says 18 for 10 to 80 %
u = text(27)
assert u['model_id'] == 12582921
u = u['vehicle_parameters']
use = u['vehicle_consumption_values_wh_per_m']
assert u['vehicle_auxiliary_power_w'] == 2600 and len(use) == 10
assert 0.13 < use[4] < 0.155 and 0.20 < use[8 - 1] < 0.23, use  # 90 and 120 km/h
assert use[4:] == sorted(use[4:]) and min(use) > 0.08
up, down = u['vehicle_altitude_gain_consumption_wh_per_m'], u['vehicle_altitude_loss_consumption_wh_per_m']
assert 5.7 < up < 7 and 4.5 < down < 5.7, (up, down)
print('Apple Maps status: all passed (10 to 80 %% in %.1f minutes; %d bytes)' % (minutes, len(b)))
