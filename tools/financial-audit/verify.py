"""Cross-check Kotlin output. No third-party dependencies. Use normal Python, without -O."""
import sys
from collections import Counter
from decimal import Decimal as D, ROUND_CEILING, ROUND_HALF_UP, getcontext

getcontext().prec = 60


def money(x):
    return x.quantize(D('0.01'), rounding=ROUND_HALF_UP)


def ceil(x):
    return x.to_integral_value(rounding=ROUND_CEILING)


def check(kind, args):
    if kind == 'days':
        days, feasible, units, profit = args
        contribution = 30 - D(days) / 10
        assert (feasible == 'true') == (contribution > 0)
        if contribution > 0:
            assert D(units) == ceil(30000 / contribution)
        assert D(profit) == money(100000 / (1 + D(days) / 1000) - 70000)
    elif kind == 'discount':
        discount, price, units, promo = map(D, args)
        factor = 1 - discount / 100
        assert (price - D('0.01')) * factor < 100 <= price * factor
        required = ceil(D('10.01') * 3000000 / (100 * factor - D('89.99')))
        assert units == promo == required
    elif kind == 'vat':
        country, share, vat, cash, inventory = args
        base, rate = {'DE': (114950, 19), 'PL': (114950, 23), 'US': (116480, 0)}[country]
        assert D(vat) == D(base) * rate / 100
        assert D(cash) == base + D(vat) + 2000
        assert D(inventory) == D(cash) - money(D(vat) * D(share) / 100)
    elif kind == 'loan':
        frequency, months, grace = map(int, args[:3])
        rows = args[3].split(';')
        assert len(rows) == ceil(D(months) * frequency / 12)
        balance = D('12345.67')
        for index, row in enumerate(rows):
            payment, principal, interest, rest = map(D, row.split(','))
            start = 12 * index
            end = min(start + 12, months * frequency)
            low = max(0, min(end, grace * frequency) - start)
            weighted = 3 * low + 12 * (end - start - low)
            expected = money(balance * weighted / (1200 * frequency))
            assert interest == expected, (index, interest, expected)
            assert payment == principal + interest and balance - principal == rest
            assert min(principal, rest) >= 0
            if end <= grace * frequency and end < months * frequency:
                assert principal == 0
            balance = rest
        assert balance == 0
    else:
        raise ValueError(kind)


if not __debug__:
    raise RuntimeError("Run without -O")
counts = Counter()
for line in sys.stdin:
    kind, *args = line.strip().split('\t')
    try:
        check(kind, args)
    except AssertionError as error:
        raise AssertionError((kind, args[:3])) from error
    counts[kind] += 1
assert counts == dict(days=365, discount=1000, vat=303, loan=5 * 135), counts
print(sum(counts.values()), 'scenarios passed', dict(counts))
