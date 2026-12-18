# koob · Methods note

This note describes, without simplification, how koob goes from ERP extracts to target parameters and the gains it
reports: data used, formulas, default values, assumptions, and what koob cannot do.
It is there to check the figures, and to challenge them.

Every figure can be checked in two ways:

- **in the application**: an item's drawer (click a row of the dashboard) contains a
  “Calculation details” section where each formula is applied to the item's values;
- **in a spreadsheet**: the “Export the analysis (Excel)” button produces a CSV file, one row per item, which
  contains every intermediate value (σ, z, lead time, economic order quantity, simulation results…) and the
  global parameters. Each row can be recalculated on its own.

Notation used throughout this note:

| Symbol | Meaning | Unit |
|---|---|---|
| `J` | working days in the analysed period: Monday to Friday, excluding public holidays and shutdowns (§1) | days |
| `C` | consumption of the item over the period | units |
| `d` | average demand per working day = `C / J` | units / working day |
| `D` | annual demand = `d × 250` | units / year |
| `p` | unit price (valuation from the extract) | € / unit |
| `t` | annual holding rate (default 20%) | % of value / year |
| `K` | cost of placing an order or a production run (default €60) | € / order |
| `L` | lead time in working days | working days |
| `α` | target service level of the segment | probability |

---

## 1. Input data {#1-donnees-d-entree}

koob reads two ERP extracts, through a column mapping (SAP MB51, SAP tables, or a user-defined mapping):

- **items**: code, site, description, family, unit, unit price; optional: current stock, lead time, lot size and
  safety stock set in the ERP, packaging (quantity per pallet or unit volume);
- **stock movements**: date, item, site, storage location, type (consumption, receipt, transfer, adjustment…),
  signed quantity.

ERP movement codes are mapped to internal types by the mapping. Only *consumption* movements count as demand; only
*receipt* movements count as supply.

### Rebuilding the stock day by day {#reconstitution-du-stock-jour-par-jour}

```
stock(day) = final stock − Σ net movements after that day
```

The final stock is the one in the extract. If it is missing, koob picks the final stock so that the lowest point of
the history is exactly zero (it assumes stock never went below zero). This case is flagged (“estimated stock”): it
underestimates the real stock if the item never reached zero.

### Analysed period {#periode-analysee}

By default, from the first to the last movement in the extract. It can be narrowed in the settings.
`J` counts days from Monday to Friday, minus:

- the **national public holidays** of the country chosen in the settings (France by default; also Belgium,
  Luxembourg, Germany, Spain, Italy, United Kingdom), with Easter computed by Meeus's algorithm;
- the **company shutdowns** entered in the settings (summer holidays, bridge days, stock count), both ends included.

Regional holidays (Alsace-Moselle, German Länder, Spanish autonomous communities…) are not removed: enter them as
shutdowns. The same calendar counts the stock availability days and dates the projections (replenishment plan,
rescheduling of open orders).
Annual values are based on **250 working days**.

### Excel template: monthly consumption {#modele-excel-consommations-mensuelles}

Without an ERP extract, koob's **Excel template** (Import page) is filled with an *Articles* sheet and a
*Consommations* sheet: one row per item, one column per month. The workbook is read in the browser and turned into
movements in the koob template format before it is sent:

```
for each item and each month m entered:
  consumption = − quantity(m), dated the 1st of the month (the last day for the last month entered)
  receipt     = quantity received(m) if the Réceptions sheet is filled, otherwise quantity(m), on the same day
```

- The last month is dated its last day so that the analysed period covers **all** the months entered.
- **Without a Réceptions sheet, stock is assumed stable**: each month the item receives what it consumes, and the
  rebuilt stock stays at the *Stock actuel* level over the whole period. The current situation is therefore today's
  stock; the lead time and its variability come from the *Délai (jours)* column, as there are no dated receipts.
- A blank site becomes `PRINCIPAL`. A blank cell means “nothing that month”. A value that is not a number is
  rejected, with the sheet, row and month.
- Demand is only known by month: keep the **monthly bucket** (a weekly bucket would see a single busy week per
  month). The simulation (§4) replays one issue per month: read its service level as an order of magnitude.

---

## 2. ABC / XYZ segmentation {#2-segmentation-abc-xyz}

### ABC {#abc}

Items (code × site pairs) are sorted by decreasing criterion: by default the **consumed value** `C × p`, otherwise
the consumed quantity or the number of issues. The class depends on the cumulative share of the criterion,
**including the item itself**:

| Class | Cumulative share (default) |
|---|---|
| A | ≤ 80% |
| B | ≤ 95% |
| C | rest |

The first item is always in A; an item with no consumption is always in the last class.

### XYZ {#xyz}

Consumption is aggregated by **bucket** (month by default, or week), **including buckets with no consumption**.
Over these `n` values:

```
CV = σ bucket / mean bucket        (σ: sample standard deviation, divisor n − 1)
```

| Class | CV (default) |
|---|---|
| X | ≤ 0.5 |
| Y | ≤ 1 |
| Z | rest, and items with no consumption |

koob also computes the **average demand interval** (ADI, Syntetos and Boylan):

```
ADI = n / number of buckets with consumption
```

**Other second axis: price bands.** In the settings, the XYZ axis can rank items by **unit price** instead of
regularity: X up to the first threshold (€5 by default), Y up to the second (€50), Z above. Crossed with the ABC on
the number of issues, it links handling frequency to the size or weight of parts. The segment policies must be
adapted to this new meaning of the columns; demand regularity is still measured to flag irregular demand.

An item is flagged **“irregular demand”** if `ADI > 1.32` (intermittent demand) or `CV > 1` (erratic demand).
For these items, the normal distribution assumption of §3 is fragile: see §4 and §8.

### Target policy by segment {#politique-cible-par-segment}

Each segment gets a policy, fully editable in the analysis settings. Default values:

| Segment | Policy | Lot sizing method | Service level α | Location |
|---|---|---|---|---|
| AX | Kanban, weekly pull flow | 5 d coverage | 97% | line side |
| AY | Twice-monthly replenishment on forecast | 10 d coverage | 95% | line side |
| AZ | Order on demand (MRP) | lot for lot | 90% | warehouse |
| BX | Economic quantity, reorder point | Wilson | 97% | line side |
| BY | Economic quantity + safety stock | Wilson | 95% | warehouse |
| BZ | MRP, reduced safety stock | lot for lot | 90% | warehouse |
| CX | Large economic lots | Wilson | 99% | warehouse |
| CY | Two-bin | 40 d coverage | 98% | warehouse |
| CZ | Economic lot, obsolescence review | Wilson | 90% | warehouse |

These values are a common starting point, not a universal recommendation: they should be reviewed with the company.

---

## 3. Target parameters {#3-parametres-cibles}

### Daily standard deviation of demand {#ecart-type-journalier-de-la-demande}

The standard deviation per bucket is converted to a working day **assuming days are independent and identically
distributed**:

```
σ day = σ bucket / √(J / n)
```

(`J / n` = average number of working days per bucket.) With fewer than two buckets, `σ day = 0`.

### Lead time {#delai}

```
L = calendar lead time × 5 / 7
```

The calendar lead time is the item's in the extract, otherwise the **default lead time** (14 days). The lead time is
assumed **fixed**, unless purchase order receipts are loaded (see below and §8).

### Safety stock {#stock-de-securite}

```
z  = quantile of the standard normal distribution for α      (α = 95% → z = 1.645)
SS = z × σ day × √L                        (fixed lead time)
SS = z × √(L × σ day² + d² × σL²)           (random lead time, with receipts loaded)
```

α is the one chosen for the item if there is one, otherwise the one of its segment's policy.

**Irregular demand** (option on by default): for an item flagged “irregular demand” (§2), koob also computes the
demand actually observed over each window of `calendar lead time` consecutive days in the period (rolling windows, at
least 30) and keeps

```
empirical SS = α quantile of these demands − their mean  (+ part due to supplier irregularity)
SS = max(normal SS, empirical SS)
```

This is a bootstrap on the history: no distribution assumption, but peaks must have been observed in the period.
Protection never drops below the normal distribution's.

If purchase order receipts are loaded and the “supplier variability” option is on, the lead time L is the item's
**average observed lead time** (at least 3 deliveries) and σL the standard deviation of those lead times, in working
days. The part `z × (σ total − σ demand only)` is shown as the safety stock required by the supplier's
irregularity. The theoretical fill rate `β = 1 − σ × G(SS / σ) / Q` is given next to the simulated β.

The first one is the classic formula for normal demand and a fixed lead time. **α is a cycle service level**: the
probability of not running out during a replenishment cycle. It is **not** a fill rate (share of demand served from
stock, often written β). For large lots, a given α produces a much higher β, since the risk of stock-out only exists
at the end of the cycle. The simulation (§4) measures the β obtained.

The quantile is computed with Acklam's algorithm (relative error < 1.2 × 10⁻⁹).

### Lot size {#taille-de-lot}

Depending on the segment's method:

| Method | Lot before adjustments |
|---|---|
| Wilson (economic order quantity) | `Q* = √(2 × D × K / (t × p))`; without a price or ordering cost: 20 days of demand |
| Coverage | `d × number of working days of coverage` |
| Lot for lot | average consumption on a day with consumption: `C / number of days with consumption` |

Then, in this order:

1. **Economic floor** (option on by default): `lot = max(lot, Q*)`. Ordering more often than the economic
   quantity would cost more in orders than it saves in holding. Turn the option off to apply the method strictly
   (a 5-day kanban, for example).
2. `lot = max(lot, d)`: at least one day of demand.
3. **Minimum order quantity** of the supplier, if it is in the items extract: `lot = max(lot, minimum)`.
4. **Order multiple** (rounding value: carton, pallet, reel…), if it is in the extract:
   `lot = ⌈lot / multiple⌉ × multiple`.
5. **Rounding**: up to the next whole number, except for continuous units (kg, g, t, l, ml, m, m², m³, cm, mm, km,
   h). The safety stock is rounded the same way.

**Capacities** (production, transport) and **quantity discounts** are **not** taken into account (§8).

### Derived parameters {#parametres-derives}

```
Reorder point         ROP   = d × L + SS
Maximum stock         Smax  = SS + lot
Theoretical average stock   = SS + lot / 2
Orders per year             = D / lot
```

---

## 4. Simulating the target policy {#4-simulation-de-la-politique-cible}

The theoretical average stock `SS + lot / 2` is the stock of an ideal model (steady demand, on-time deliveries, no
stock-out). Compared with the **real** stock, it inflates the gains: reality is never ideal. So koob does not compare
reality with the formula, but with a **simulation** of the target policy **on the real consumption of the period**.

Simulation rules, calendar day by calendar day:

1. orders whose delivery date has been reached go into stock;
2. the day's real consumption is served from available stock; whatever cannot be served is **lost** and the day
   counts as a **stock-out day**;
3. while the position (physical stock + open orders) is less than or equal to the reorder point, a lot is ordered,
   delivered `calendar lead time` days later;
4. the end-of-day stock is recorded.

**Steady-state start**: initial physical stock = `SS + lot / 2` and, during the first lead time, regular receipts
equal to the average consumption expected over that lead time (what would already be on order). Without this, the
simulation would create start-up stock-outs or overstock.

The simulation produces:

| Value | Definition |
|---|---|
| Simulated average stock | average of end-of-day stocks, calendar days |
| Simulated fill rate (β) | consumption served / total consumption |
| Simulated stock-out days | days when consumption was not fully served |
| Simulated orders | number of lots ordered |

**The simulated average stock is used as the target average stock** in every gain, decision, scenario and area
calculation. The theoretical stock is still shown for comparison.

What the simulation corrects: differences due to the real shape of demand (peaks, empty buckets, seasonality) and to
rounding. What it does not correct: it is **calibrated and tested on the same period** (see §8), and it assumes the
supplier always delivers on time, the quantity ordered.

A simulated stock-out on an item flagged “irregular demand” usually means the normal distribution underestimates the
need: raise the segment's service level or handle the item separately.

---

## 5. Current situation {#5-situation-actuelle}

| Parameter | Source |
|---|---|
| Current average stock | average of the rebuilt stock, calendar days of the period |
| Final stock | stock in the extract (or estimated, §1) |
| Current lot size | ERP if filled in, otherwise **observed**: quantity received / number of receipts |
| Current safety stock | ERP if filled in, otherwise **observed**: average stock on the day before receipts |
| Current orders per year | receipts in the period × 250 / `J` |

The source (“ERP” or “observed”) is shown next to each value.

---

## 6. Costs and gains {#6-couts-et-gains}

```
Holding cost    = average stock × p × t
Ordering cost   = orders per year × K
```

**Current** side: real average stock and orders actually received. **Target** side: **simulated** average stock and
`D / lot` orders per year.

| Indicator | Formula | Nature |
|---|---|---|
| Holding saving | current holding cost − target | €/year, can be negative |
| Ordering saving | current ordering cost − target | €/year, can be negative |
| **Annual gain** | holding saving + ordering saving | €/year |
| **Cash released** | `max(0, current average stock − simulated average stock) × p` | €, one-off |
| **Overstock** | `max(0, final stock − Smax) × p` | €, at a date |
| Cost of overstock | overstock × `t` | €/year |
| **Dead stock** | final stock of an item with no consumption at all over the period (all of it is overstock) | € |

How to read them:

- the **annual gain** and the **cash released** do not add up: cash is the drop in stock value (one-off), the annual
  gain is the holding and ordering cost saved every year;
- **overstock** is measured **at the date of the final stock**: it depends on the day of the extract (for example
  just after a large receipt);
- an item is **“to reset”** if its overstock exceeds €500 or its annual gain €100/year (materiality thresholds);
- values use the **price from the extract**, assumed constant over the period;
- `t` (default 20%) and `K` (default €60) are **the same for every item**. They weigh directly on `Q*` and on all
  gains: set them with management control.

---

## 7. Additional modules {#7-modules-complementaires}

### Multi-site pooling {#mutualisation-multi-sites}

For each code consumed on at least two sites:

- **decentralised**: sum, site by site, of `SS = z × σ day × √L` and of the cycle stock `Q* / 2`;
- **centralised**: a single stock, with the **combined** consumption series of the sites (real correlations between
  sites are therefore taken as they are, with no independence assumption), the most demanding `z` among the sites,
  the demand-weighted average lead time, and `Q*` computed on total demand at the weighted average price.

Gain = (decentralised safety + cycle) − (centralised safety + cycle), in value, and × `t` per year.
This calculation is **theoretical** (formulas, no simulation) and **uses Wilson for every item**, whatever its
segment's policy. It does not count the extra transport cost to the sites served: that is entered in network
scenarios.

### Areas {#surfaces}

Stock is converted into pallet positions using the packaging (quantity per pallet, or unit volume / usable volume of
a pallet × fill rate), then into floor m² according to the number of storage levels. Two bases: average stock
(shared locations) or maximum stock (dedicated locations: highest stock of the period on the current side, `Smax`
on the target side). Items without packaging are not sized; their value is shown separately.

### Network scenarios {#scenarios-de-reseau}

Volumes are projected (growth by site and/or family applied to consumption day by day), sites are grouped (stocks and
flows merged day by day), then **the whole analysis above** is run again on this transformed data. Total annual cost
= target management cost + area × cost per m² + transport + other costs entered; the payback (in years) = extra
investment / annual saving, compared with the first ticked scenario, which is the reference.

### Measuring realised gains {#mesure-des-gains-realises}

A decision freezes the target parameters, the average stock before and the target (simulated) average stock of each
item, at the price of the day. On an extract imported later, koob measures the real average stock since the date of
application, at the **frozen price**, and compares it with what was expected. It also checks that the ERP settings
match the target (within 10%). A warning appears with less than a month of hindsight, or if the measured period
overlaps the analysis period.

### Rescheduling open orders {#reechelonnement-des-commandes-ouvertes}

With the extract of open purchase orders (schedule line, planned delivery date, quantity left to deliver), koob
projects each item's stock **working day by working day** from the end of the analysed period:
`stock(j) = stock(j − 1) + deliveries(j) − d`, where `d` is the analysis's average consumption per working day and
the starting point is the final stock.

1. Late schedule lines and those in the **frozen zone** (5 working days by default) do not move.
2. The others are moved one by one, in their current order: each arrives on the first day when, without it, the
   projected stock would end below the **target safety stock**. A gap smaller than the **tolerance** (2 working
   days) does not bother the supplier.
3. Its quantity is reduced to what the stock can absorb that day without exceeding the **target maximum stock**
   (safety + lot), rounded to the unit for items counted in whole units, then raised to the supplier's minimum order
   quantity and order multiple if they are known (never above the initial quantity).
4. A schedule line whose need does not appear within the **horizon** (260 working days) is cancelled, or pushed to
   the end of the horizon if cancelling is not allowed.

Before and after are compared over the period the new schedule covers: average stock (and its value, hence the cash
released), peak, days below safety stock, stock-out days. Beyond that, stock falls below safety stock again and koob
gives the date by which a new order must have arrived. Proposals can be corrected by hand (date, quantity); the curve
and indicators are then recalculated.

Limits: future consumption is assumed equal to the past average (no seasonality or forecast); the reduction ignores
the supplier's minimum order and multiple only if they are in the items extract; bringing a delivery forward still has to be negotiated.

### Service level / stock trade-off {#arbitrage-taux-de-service-stock}

For each ABC class (and for all items), koob applies in turn the same service level `α` to every consumed item of the
class — 80, 85, 90, 92, 94, 95, 96, 97, 98, 99, 99.5 and 99.9 % — keeping everything else from the analysis (standard
deviation of demand over the lead time `σ_L`, supplier variability included, lot size `Q`):

```
safety stock(α)  = Σ z(α) × σ_L × price
average stock(α) = Σ (z(α) × σ_L + Q / 2) × price            annual cost = average stock × holding rate
fill rate β(α)   = 1 − σ_L × G(z(α)) / Q                       average weighted by consumption value
marginal cost    = (safety stock(αᵢ) − safety stock(αᵢ₋₁)) / (100 × (αᵢ − αᵢ₋₁))   in € per point
```

Since `z` is convex, each point of service costs more than the previous one: that is what the curve shows. A class's
current rate is the average of its target rates weighted by consumption value; the stock change for a target rate is
read on the curve (linear interpolation between two tried rates). The curve includes neither rounding to the unit nor
the empirical floor for irregular demand (§3): the safety stock shown for the current settings, which includes them,
can therefore be slightly higher. The rate chosen for a class then applies to the policies of all its segments; rates
chosen item by item do not change.

### Order proposal {#proposition-de-commandes}

The proposal (`/commandes.html`) lists the items whose **stock position** has fallen below the target reorder point
`R`, at the data date:

```
position = on-hand stock + quantities still to be delivered on open purchase orders
```

Open orders only count if they are loaded (and the option is on); a schedule line whose planned date has passed is
flagged “late” but still counted. With a **look-ahead horizon** of `H` working days (0 by default), an item still
above `R` is also proposed if it reaches it within the horizon at the average rate: `(position − R) / d ≤ H`, to be
ordered on that day, so that a supplier's shipments can be grouped.

The quantity starts from the **need** in whole target lots `Q` (the smallest number of lots that brings the position
back above `R`):

```
need = Q × (⌊(R − position) / Q⌋ + 1)       (one lot Q for an item ordered ahead)
```

then the supplier's constraints apply, in this order:

1. **minimum order quantity**: `q = max(need, MOQ)`;
2. **order multiple**: `q` rounded up to the multiple;
3. **full pallet** (on by default): if the quantity per pallet `P` is known, `q` becomes `⌈q / P⌉ × P` when the extra
   stays below the **tolerance** (10 % of `q` by default) and the full pallet is still an order multiple;
4. **rounding** up to the unit for items counted in whole units, to the thousandth for the others (kg, m, l...).

Example: need 130, minimum 200, multiple 48 → 200 → 240; with pallets of 288 (6 × 48) and a 25 % tolerance, 48 added
for 60 allowed → 288. The line is **urgent** if the position is below the target safety stock. The delivery date to
request is the order date plus the lead time used by the analysis, in working days.

The buyer can correct a quantity or remove a line; the exported file uses the column names (item, site, unit, price),
decimal separator and date format of the chosen **mapping**, so it loads into the ERP like the extract. The
operations view's suggestions (buyer view) reason on the same position.

### Supplier reliability {#fiabilite-fournisseurs}

From purchase order receipts, each item has an average actual lead time L_actual and a standard deviation σ_L
(calendar days), compared with the ERP lead time L_ERP. At the target service level (quantile z), with σ_d the daily
standard deviation of demand and d the demand per working day, lead times converted to working days (× 5/7):

- safety stock if the ERP lead time were met without variation: SS_ERP = z × σ_d × √L_ERP;
- safety stock with the actual lead time: SS_actual = z × √(L_actual × σ_d² + d² × σ_L²);
- extra cost of the gap: (SS_actual − SS_ERP) × price.

This is the analysis' normal approximation (§3); for irregular demand the safety stock used can be higher
(empirical floor). From three deliveries on, an ERP lead time at least two days away from the actual one (or a
missing one) is to be corrected: the actual lead time rounded to the day is exported in the chosen mapping's format.
By supplier: punctuality (share of deliveries received no later than the planned date), average delay and average
gap actual − ERP lead time, weighted by deliveries.

### Change from one analysis to the next {#evolution-d-une-analyse-a-l-autre}

Each import saves, next to its key indicators, the state of every item as seen by the analysis **with the default
settings** (ABC and XYZ classes, annual consumption in units and in euros, final stock, dormant), so that two imports
stay comparable whatever the current settings. Two imports are compared on the items present in both (same code,
same site):

- **class change**: different ABC or XYZ class; the transition matrix counts the items of each class before against
  each class after;
- **consumption drift**: change in annual consumption Δ = C_after / C_before − 1 with |Δ| > 30%, only if the annual
  consumption exceeds €100 before or after (below that the change is negligible) and C_before > 0;
- **new dormant item**: consumed before, dormant now (it is not counted as a drift); **dormant item moving again**:
  dormant before, consumed now;
- **new or missing items**: present in only one of the two imports.

Class changes are sorted by annual consumption in euros, drifts by consumption change in euros, new dormant and
missing items by stock value. Each list shows the first 200 items with the total count. An import saved before this
feature has no item-level state: import its extract again to compare it.

### Consumption forecast {#prevision-de-la-consommation}

Each item's consumption is aggregated by month (edge months covered less than 80% are dropped). Four methods
forecast the next month from months y₁ … yₜ₋₁:

- **average of the history**: mean of all available months, the benchmark to beat;
- **moving average**: mean of the last three months;
- **exponential smoothing**: level ℓ = 0.3 × y + 0.7 × ℓ, starting from the mean of the first three months;
- **smoothing with seasonality** (at least two years of history): index of each calendar month
  sᵢ = mean of that month / overall mean over the last complete years; exponential smoothing of y / s, then
  forecast = level × s of the forecast month.

**Backtest.** Each method is replayed from the 7th month on: month t is forecast with only the earlier months, then
compared with actual consumption. For an item (at least three months checked), the method's mean absolute error is
divided by the average's over the same months. A method is kept only if this ratio is at most 0.9 (error reduced by
at least 10%); the best one wins, otherwise the average stays. Overall: error = Σ |forecast − actual| × price /
Σ actual × price, bias = Σ (forecast − actual) × price / Σ actual × price.

Forecasts are indicative: they change neither the safety stock nor the reorder point, which rely on average demand
and its dispersion (§3). They show whether recent consumption is drifting lastingly away from the average.

### Action plan and meetings {#plan-d-actions-et-rituels}

Actions decided in meetings (daily meeting, weekly review, monthly review, gemba walk) make up a single plan: what,
who, by when, and the item concerned if any. An action is **open** while it is "to do" or "in progress". Day D is
today's date, not the data date.

- **Overdue**: open action whose due date is before D.
- **Due this week**: open action whose due date falls between D and D + 6.
- **Deadlines met** = actions done on time / actions done with a due date, over the last 30 days (D − 29 to D). An
  action is done on time if the day it is set to "done" is no later than its due date; that day is kept while it
  stays done, and cleared if it is reopened. Actions without a due date are left out of the rate; with no action
  done with a due date, it is not measured.
- **Workload per owner**: open and overdue actions of each person, the most overdue first.

The meetings read the same calculations as the other screens, at the data date:

- **Daily meeting**: threatened stockouts = urgent lines of the order proposal (position below safety stock);
  deliveries to chase = open-order deliveries whose due date is before the data date, or that rescheduling proposes
  to bring forward; actions overdue or due by tomorrow at the latest.
- **Weekly review**: indicators and change since the previous import (as in the monthly review), orders to place by
  supplier, suppliers to address, items where rescheduling changes at least one delivery, consumption drifts,
  proposed or approved decisions, open actions.

Safety, quality and participants are entered on the page and stay in the browser.

**Take-away kit.** The Excel workbook and the PowerPoint deck are written in the browser from the same figures,
without sending anything. The workbook holds the meeting calendar, their agendas (the monthly review in 1 h 15:
results, changes, decisions, A3, escalations, plan), a twenty-working-day grid for the daily meeting whose first row
is filled in (S and Q entered on the page, C = stock value, D = threatened stockouts and deliveries to chase,
P = overdue actions), a weekly grid (ISO week, Monday) with the last twelve imports, the current week and twelve
blank weeks, the action plan (open ones by due date, then those without a due date, closed ones last), the A3 sheets
and the escalations. Amounts stay numbers there, in rounded euros; service and deadlines met are percentages with
one decimal. The deck follows the weekly review: one slide per item, with at most twelve table rows (fewer if space
runs out) and the number of rows not shown.

### A3 problem solving {#resolution-de-probleme-a3}

A recurring problem (repeated stock-outs, stock count gaps, missed lead times) is handled on an A3 sheet: context,
current situation, measurable target, cause analysis with the “5 whys” down to the root cause, countermeasures,
check, standardisation. Opened from an item's sheet, the A3 picks up the analysis figures: stock, coverage,
consumption, stock-outs, observed service level, current and target average stock. The suggested target is
“stock-outs over the period → 0” if the item ran out, otherwise “current average stock → target average stock”.

Countermeasures are actions of the action plan (weekly review by default, item of the sheet): they are followed in
the meetings like the others. The **PDCA phase** is not entered; it is read as follows:

1. verdict “effective”: **closed** if the standardisation is written, otherwise **Act** (spread it);
2. at least one open countermeasure (to do or in progress): **Do**;
3. at least one countermeasure done and no verdict: **Check** (measure the indicator, conclude);
4. otherwise (no countermeasure, all abandoned, or verdict “not effective”): **Plan**.

After a “not effective” verdict, the first new countermeasure clears the verdict: a new round starts and the result
must be checked again. An action deleted from the plan disappears from the sheet; deleting the sheet or removing a
countermeasure from it leaves the action in the plan. In the Plan phase, the sheet shows what is missing: situation,
target with indicator and value, at least two “whys”, root cause, countermeasures. Five “whys” at most.

### Quick estimate {#estimation-express}

Before any data extract, five figures the manager knows off the top of their head: revenue, stock value, number of
items, average supplier lead time and, if known, their service level. Two assumptions can be changed: the share of
purchases consumed in revenue (55% by default) and the holding cost (20% per year).

- **Annual consumption** = revenue × purchases share; daily consumption = consumption / 365.
- **Coverage** = stock value / daily consumption, in days; **turnover** = consumption / stock.
- **Reference coverage** = supplier lead time × 1.5 + 10 days: deliberately generous (one lead time of cycle and
  safety stock, plus a margin).
- **Excess** = max(0, coverage − reference) × daily consumption.
- **Recoverable cash**: 30% to 60% of the excess, never more than 35% of stock (the low end never exceeds the high
  end). Annual gain = cash × holding cost.
- **Items to look at first** = 20% of items, rounded up (Pareto rule, shown as such).
- **Findings**: coverage above the reference or already tight; a service level below 95% points to badly distributed
  stock (high coverage) or missing replenishment settings (tight coverage); a supplier lead time over 30 days is
  flagged.

Amounts are shown rounded to two significant digits. It is an order of magnitude to start the conversation, not a
diagnosis: analysing the extracts (sections 3 to 6) replaces it as soon as possible.

### Maturity self-assessment {#auto-evaluation-de-maturite}

Twenty statements, four per area (data and settings, inventory management, purchasing and suppliers, routines and
visual management, shop floor and flow), rated from 0 (“no”) to 4 (“yes, systematically and measured”). A statement
may be left unanswered; at least one answer is needed.

- **Area score** = average of the ratings given in the area / 4 × 100. With no answer in the area, it is not
  calculated.
- **Overall score** = average of the calculated area scores (each area weighs the same, whatever its number of
  answers).
- **Level** from the overall score: Initial (below 20), Reactive (20 to below 40), Structured (40 to below 60),
  Managed (60 to below 80), Exemplary (80 and above).
- **Priorities**: areas below 60, weakest first (ties in questionnaire order), three at most.
- **Progress**: comparison with the previous assessment of the same company (name compared ignoring case and repeated
  spaces), the most recent by assessment date, then by entry time.

These scores are self-declared: they say how the company sees itself, not what its data measures. The
pre-assessment puts both side by side.

**Remotely.** The questionnaire can be sent as a standalone HTML file, which opens offline and sends nothing by
itself. It calculates the same result as above and produces an **answer code** that the respondent sends back by
email: `KOOB1.<data>.<check>.FIN`, where the data are the lines `e=` (company), `r=` (respondent), `d=` (date), `n=`
(ratings `D1:3,P2:0,…`) and `c=` (comment), URL-encoded, in UTF-8 then URL-safe Base64, and the check is the CRC-32 of
the data. On import, koob finds the code in the email (wrapped lines and “>” quotes included), rejects a code whose
check no longer matches, validates the ratings like an on-screen entry and recalculates. A code already imported (same
company, respondent, date, ratings and comment) creates no duplicate.

### Pre-assessment {#pre-diagnostic}

A page to leave with the manager before the demo, with no new calculation: using the dashboard settings, it shows the
cash released and the annual gain (section 6), dead stock and its share of stock value, the number of items out of
stock during the period and the observed service level, the items at risk today (urgent lines of the order
proposal), the share of items making up 80% of consumed value (first point of the Pareto curve reaching 80%),
overstock and its share of stock, items with changed settings, the on-time delivery rate weighted by each supplier's
number of deliveries, the data quality score, the ABC/XYZ matrix (stock and overstock per cell) and the latest
self-assessment.

### Support proposal and return on investment {#proposition-d-accompagnement-et-retour-sur-investissement}

The proposal reuses the pre-assessment figures and prices the selected services.

- **Cost of a service** = days × daily rate + monthly fee × number of months. Total cost = sum of the selected
  services (30 at most).
- **Retained gain** = annual gain (section 6) × achievement rate (50% by default), since not all the potential is
  achieved. The retained cash follows the same rule.
- **Cumulative gains at month k** = max(0, k − start delay) × retained gain / 12: nothing during the delay (3 months by
  default), then one twelfth per month.
- **Cumulative costs at month k** = sum of the one-off parts (days × rate, due at the start) + monthly fee × min(k,
  number of months).
- **Payback month** = first month where cumulative gains, if positive, reach cumulative costs (month 0 with no cost),
  searched up to 120 months or up to the horizon if longer; beyond that, none is stated.
- **At the horizon** (36 months by default): net gain = cumulative gains − cumulative costs; multiple = cumulative
  gains / cumulative costs (not calculated with no cost).
- **Cash coverage** = retained cash / total cost (not calculated with no cost).

Released cash is not added to the gains: it is a balance-sheet amount, whose holding cost is already counted in the
annual gain. It is shown alongside, to say how many times it pays for the support.

### Engagement follow-up {#suivi-d-accompagnement}

The monthly follow-up measures the engagement on the import history (indicators computed with the default
parameters, so comparable from one month to the next): stock value, overstock and dormant stock, to bring down;
service achieved, to bring up.

- **Baseline**: the four indicators at the start, frozen in the commitment. By default, the latest import; it can be
  corrected from the client's figures if the engagement started before koob.
- **Proposed targets** (editable): stock value = baseline − cash releasable at the latest import × achievement rate of
  the proposal (50% by default); overstock = baseline × (1 − rate); dormant = baseline × (1 − rate / 2); service =
  baseline + 2 points, between 95% and 99%. An indicator without a target is not tracked.
- **Series**: the baseline, then each import whose data are later than its date; **current** = the last one.
- **Progress** = (baseline − current) / (baseline − target) for an indicator to bring down, (current − baseline) /
  (target − baseline) for service: 0 at the start, 1 at the target, negative if the indicator got worse. It is not
  measurable if a value is missing or if the target does not improve on the baseline.
- **Expected** = days from the start to the latest data date / days from the start to the end (start + duration in
  months, six by default), bounded between 0 and 1: the expected trajectory is linear.
- **Status**: reached if progress is 1 or more; on track if it is at least expected − 10 points; behind schedule
  otherwise.
- **Current month** = months elapsed from the start to the latest data date + 1, bounded by the duration (0 before
  the start).

The report of each review (highlights, consultant's reading, at most five priorities, next review) is kept per month.
Highlights can be prefilled with what koob dated within the month: closed actions, applied decisions, A3 sheets
changed, data received.

### Client portfolio {#portefeuille-clients}

The portfolio gathers, in the consultant's browser, one **follow-up sheet** per engagement: client, start, end (start
+ duration in months, moved to the last day of the month if needed), current month, data date, objectives and their
status (see above), last report, next review, open and overdue actions, monthly fee. The sheet holds no item data. It
is added from the follow-up page and updated at each visit; a client who runs koob on their own computer exports it as
JSON to send it. On import, every field is checked against a whitelist (dates, finite numbers, known statuses,
bounded texts) and any access link is removed.

- **Active**: the end has not passed.
- **Monthly recurring revenue** = sum of the fees of active clients; **to renew** = the same sum for those whose end
  falls within sixty days.
- **To do**, by severity (3 the highest): review overdue (3); review within seven days, engagement ended, renewal
  within sixty days, data older than forty-five days, objectives behind schedule (2); next review to schedule, overdue
  actions (1). Only severities 2 and 3 appear in the "To do" list.
- **Client order**: decreasing sum of severities, then nearest next review, then name.

### Anonymised client case {#cas-client-anonymise}

The "client case" sheet shows the result of an engagement to a prospect without betraying the client. It compares
the engagement's starting baseline with the latest reading of the follow-up.

- **Profile**: sector and headcount class (fewer than 10, 10 to 49, 50 to 249, 250 to 4,999, 5,000 employees or
  more) instead of the name; duration = current month of the follow-up.
- **Amounts** rounded to two significant figures (€2,375,132 → €2.4M), or removed: only proportions remain.
- **Change** = (after − before) / before, rounded to the percent, for stock value, overstock and dormant stock (a
  decrease is progress); **service** in whole percent and whole points of change.
- **Cash released** = decrease in stock value, rounded the same way; absent without a decrease.
- **Proposed title**: two improvements, stock value and service first, then the clearest of the others; never a
  setback.
- **Review**: each text is compared with the list of names never to mention (the client's name by default), ignoring
  case and accents and on whole words; as long as a name is found, printing, the slide and copying are blocked.

### Gemba walk {#gemba-walk}

The floor walk is prepared from the analysis of the chosen site (by default, the one holding the most stock value).
For each reason, in this order, koob keeps the first items not chosen yet:

- **Overstock** (4): highest overstock value, dormant items excluded;
- **Dormant stock** (3): highest stock value (stock × price);
- **Observed stockouts** (3): observed availability below 95%, class A first, then the lowest availability;
- **Location to review** (2): consumed item whose current location (read from the store name, with the same words as
  the layout screen) is not the recommended one, highest consumption value first;
- **Accuracy check** (2): class A items with the highest stock value.

An item also keeps the other reasons that apply to it (the check only if it was chosen for it). The walk follows the
order of stores, then codes.

- **Discrepancy** = counted stock − expected stock (final stock in the data); **accurate stock** if |discrepancy| ≤ 2%
  of the expected stock (a zero expected stock must be counted as zero).
- **Inventory accuracy** = accurate items / counted items.
- **Value of discrepancies** = Σ |discrepancy| × price; **net discrepancy** = Σ discrepancy × price.
- A finding becomes an action of the plan ("Gemba walk" routine, due in eight days), with the discrepancy and the
  reason for the visit as comment.

### Prospects {#prospects}

Each prospect goes through the sales stages: first contact, estimate sent, meeting booked, demo done, proposal handed
over, then signed or lost. Each change of stage is dated.

- **Amount at stake** = sum of the estimated amounts of ongoing prospects (neither signed nor lost).
- **Weighted amount** = Σ amount × probability of the stage: 5% at first contact, 10% estimate sent, 20% meeting
  booked, 35% demo done, 50% proposal handed over.
- **Conversion rate** = signed / (signed + lost); **time to sign** = average days from creation to entering
  "signed", for prospects tracked before their signature.
- **To follow up**: ongoing prospect whose dated follow-up has come, or, without a dated follow-up, that has stayed
  more than 21 days at the same stage.
- **Prefill**: company and contact from the proposal, pre-diagnosis or estimate in this browser; amount = Σ (days ×
  daily rate + monthly fee × months) of the services kept in the proposal.

### Demo report {#compte-rendu-de-demonstration}

The report is filled in right after the demo. It becomes a follow-up e-mail, in plain text:

- **Key figures**, as chosen, from the analysis of the loaded data: stock value, overstock (and number of items),
  dormant stock (and number of items), releasable cash, estimated annual gain, observed service level, items out of
  stock over the period. By default: stock value, overstock, cash, service.
- **Sections**: what made them react, priorities, questions and answers (one idea per line, typed bullets removed),
  next step and its date; an empty section does not appear.
- The e-mail is copied or opened in the user's mail client, without recipient: nothing is sent on its own.
- **Prospect**: the stage moves to "demo done" if it was earlier (never backwards, never for a signed or lost
  prospect); the next step becomes the next action, its date the follow-up; the notes receive the date, the
  participants and the first three reactions.

### Engagement letter {#lettre-de-mission}

The letter takes the services ticked in the proposal, at its daily rate:

- **Amount of a service** = days × daily rate + monthly fee × months (whole months); total excl. VAT = sum;
  VAT = total excl. VAT × rate (20% by default); total incl. VAT = excl. VAT + VAT. Amounts rounded to the cent.
- **Payment schedule (excl. VAT)**: deposit on signature = share of the days (30% by default) × total for the days;
  balance for the days = total for the days − deposit; instalment for month *m* = sum of the monthly fees lasting at
  least *m* months. The instalments add up to the total excl. VAT; a zero instalment is not shown.
- **Duration** = the longest monthly fee, in months, or the time allowed to deliver the days (3 months by default)
  if longer. **End date** = the day before the same day, that many months after the start (start on 15 January, six
  months: end on 14 July); if that day does not exist in the final month, the last day of the month (31 January plus
  one month: 28 or 29 February). Without a start date, the letter gives the duration from signature.
- The suggested clauses (background, both parties' commitments, data and confidentiality, termination) can be
  edited; an emptied clause is removed and the articles are renumbered. It is a template, to have reviewed.

### 5S line-side audit {#audit-5s-du-bord-de-ligne}

The audit is run during the gemba walk, one area at a time (workstation, line, store). Twenty criteria, four per
pillar (sort, set in order, shine, standardise, sustain), are scored from 0 (absent) to 4 (always); a criterion that
does not apply to the area is not scored.

- **Pillar score** = sum of the scores / (4 × number of scored criteria in the pillar) × 100; a pillar with no score
  has no result. **Overall score** = the same calculation over all scored criteria (not the average of the pillars: a
  pillar with a single scored criterion does not weigh as much as a full one). Rounded to one decimal.
- **Level**: to start below 40, under way from 40 to under 60, established from 60 to under 80, exemplary from 80.
- **Before/after**: for an area (name compared ignoring case and extra spaces), the first and last audits by date;
  change = last score − first score, in points, overall and per pillar. The list of areas shows the weakest first.
- **Criteria to improve**: those scored 0 or 1 in the last audit. Each can become an action plan item (gemba
  ritual, due in 14 days, audit findings as comment), once.
- The photo is reduced in the browser (640 px at most, JPEG) and kept with the audit; nothing leaves the computer.

---

## 8. Assumptions and known limits {#8-hypotheses-et-limites-connues}

These limits are shared by most parameter-setting tools. They are listed so you know where the figures are solid and
where they need an expert's eye.

**On demand**

1. **Past consumption stands in for demand.** Past stock-outs censored real demand, and exceptional consumption
   (prototypes, scrap, stock counts wrongly booked as consumption) is taken as is. No forecast: the target assumes
   the future looks like the analysed period. For growing volumes, use a projection scenario.
2. **Normal distribution and independent days.** The safety stock assumes normal demand and independent days
   (`σ day = σ bucket / √(days per bucket)`). This is reasonable for X items and most Y items. For intermittent or
   erratic demand (flagged “irregular demand”), the normal distribution usually underestimates the risk: for these
   items, the safety stock is at least the empirical quantile of the demand observed over a lead time
   (§3). Dedicated forecasts (Croston, SBA, compound Poisson distributions) **are not implemented**; the simulation
   (§4) checks the service obtained.
3. **No seasonality or trend** in the target calculation: strong seasonality inflates `σ` (and hence the safety
   stock) instead of being anticipated.

**On supply**

4. **Random lead time only with receipts.** Without a purchase order receipts file, the lead time is assumed fixed
   and the safety stock is underestimated for unreliable suppliers. With receipts, lead time variability goes into
   the safety stock, but the simulation replays the average lead time. Lead times missing from the extract take the
   default value, flagged item by item.
5. **Partial lot constraints**: the minimum order quantity and order multiple are applied if they are in the items
   extract (and the pallet in the order proposal); production capacity, quantity discounts and supplier free-shipping
   thresholds are not. Without these two
   columns, the target lot size may not be usable as is.
6. **Single costs**: one holding rate and one ordering cost for every item, with no specific obsolescence cost or
   stock-out cost.

**On measuring gains**

7. **Calibrated and tested on the same period.** Parameters are computed on the history and the simulation replays
   that same history: it is a consistency check, not a predictive validation. The gain actually achieved is
   measured after application (realised gains module).
8. **Ideal simulation on the supplier and execution side**: on-time deliveries, exact quantities, parameters applied
   to the letter. Gains are a **potential**, not a commitment.
9. **Overstock is a snapshot** at the date of the final stock.
10. **National public holidays only**: regional holidays and shutdowns are entered by hand; the lead time is still
    converted to working days with the 5/7 ratio.

**On the network**

11. Pooling is a formula calculation (no simulation), with Wilson for every item; koob prices the stock, area and
    management cost side of network choices, but **does not replace a transport optimisation tool**.

---

## 9. Where to look in the code {#9-ou-regarder-dans-le-code}

| Calculation | Class |
|---|---|
| Stock rebuild, buckets, CV, ADI | `domaine/service/HistoriqueArticle.java` |
| ABC, XYZ, target, simulation, gains | `domaine/service/ServiceAnalyse.java` |
| Normal distribution quantile | `domaine/service/LoiNormale.java` |
| Pooling, multi-site diagnosis | `domaine/service/ServiceReseau.java` |
| Areas | `domaine/service/Dimensionneur.java` |
| Decisions, measuring realised gains | `domaine/service/ServiceDecisions.java` |
| Rescheduling open orders | `domaine/service/ServiceEchelonnement.java` |
| Order proposal | `domaine/service/ServicePropositionCommandes.java` |
| Service level / stock trade-off | `domaine/service/ServiceArbitrage.java` |
| Change from one analysis to the next | `domaine/service/ComparaisonAnalyses.java` |
| Supplier reliability | `domaine/service/ServiceFiabiliteFournisseurs.java` |
| Forecast and backtest | `domaine/service/ServicePrevision.java` |
| Action plan, overdue actions, deadlines met | `domaine/service/ServicePlanActions.java` |
| Quick estimate without data extract | `domaine/service/ServiceEstimation.java` |
| Maturity self-assessment: scores, level, priorities | `domaine/service/ServiceMaturite.java` |
| Answer code of the remote questionnaire | `domaine/modele/maturite/CodeReponses.java` |
| Support proposal: cost, return on investment | `domaine/service/ServiceProposition.java` |
| Default values | `domaine/modele/analyse/ParametresAnalyse.java` |

The unit tests (`src/test/java/com/koob/domaine/service/`) check these formulas on cases that can be worked out by
hand, in particular `ServiceAnalyseTest`: economic order quantity, safety stock, consistency of intermediate values,
simulation without stock-out on steady demand, stock-outs detected on a demand peak.
