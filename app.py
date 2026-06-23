import json
import os
import subprocess
import sys
from pathlib import Path

BASE_DIR = Path(__file__).resolve().parent
VENDOR_DIR = BASE_DIR / ".vendor"
if VENDOR_DIR.exists():
    sys.path.insert(0, str(VENDOR_DIR))

try:
    from flask import Flask, jsonify, render_template, request
except ImportError as exc:  # pragma: no cover - helpful startup message
    raise SystemExit(
        "Flask is not installed. Run `python -m pip install -r requirements.txt` "
        "from the equiclimate directory."
    ) from exc


app = Flask(__name__)
ENGINE_JAR = BASE_DIR / "engine" / "engine.jar"
DEFAULT_BUDGET = 10_000_000


REGIONS = [
    {
        "name": "Delta Commons",
        "population": 420000,
        "riskIndex": 0.86,
        "incomeProxy": 14200,
        "groupLabel": "vulnerable",
    },
    {
        "name": "Marshview",
        "population": 235000,
        "riskIndex": 0.74,
        "incomeProxy": 18800,
        "groupLabel": "vulnerable",
    },
    {
        "name": "Northbank",
        "population": 590000,
        "riskIndex": 0.51,
        "incomeProxy": 27600,
        "groupLabel": "non_vulnerable",
    },
    {
        "name": "Pine Flats",
        "population": 310000,
        "riskIndex": 0.64,
        "incomeProxy": 22900,
        "groupLabel": "vulnerable",
    },
    {
        "name": "Harbor East",
        "population": 485000,
        "riskIndex": 0.79,
        "incomeProxy": 41300,
        "groupLabel": "non_vulnerable",
    },
    {
        "name": "Cedar Ridge",
        "population": 176000,
        "riskIndex": 0.33,
        "incomeProxy": 32100,
        "groupLabel": "non_vulnerable",
    },
    {
        "name": "Lowland West",
        "population": 365000,
        "riskIndex": 0.91,
        "incomeProxy": 11900,
        "groupLabel": "vulnerable",
    },
    {
        "name": "Summit Ward",
        "population": 212000,
        "riskIndex": 0.28,
        "incomeProxy": 46200,
        "groupLabel": "non_vulnerable",
    },
    {
        "name": "Riverbend",
        "population": 548000,
        "riskIndex": 0.69,
        "incomeProxy": 24700,
        "groupLabel": "vulnerable",
    },
    {
        "name": "Glassport",
        "population": 295000,
        "riskIndex": 0.58,
        "incomeProxy": 38900,
        "groupLabel": "non_vulnerable",
    },
    {
        "name": "Mesa Verde",
        "population": 156000,
        "riskIndex": 0.42,
        "incomeProxy": 20500,
        "groupLabel": "vulnerable",
    },
    {
        "name": "Old Quarry",
        "population": 402000,
        "riskIndex": 0.47,
        "incomeProxy": 35200,
        "groupLabel": "non_vulnerable",
    },
]


def as_float(payload, key, default):
    try:
        return float(payload.get(key, default))
    except (TypeError, ValueError):
        return default


def score_region(region, a, b, c, missing_pct=0.0, undercount_factor=1.0):
    effective_risk = region["riskIndex"]
    if region["groupLabel"] == "vulnerable":
        effective_risk *= max(0.0, 1.0 - missing_pct) * undercount_factor

    raw_score = (
        a * effective_risk
        + b * region["population"]
        - c * (region["incomeProxy"] / 1000.0)
    )
    return max(0.0, raw_score), effective_risk


def compute_allocations(params, missing_pct=0.0, undercount_factor=1.0):
    a = as_float(params, "a", 1.0)
    b = as_float(params, "b", 0.000001)
    c = as_float(params, "c", 0.00005)
    total_budget = as_float(params, "totalBudget", DEFAULT_BUDGET)

    scored = []
    for region in REGIONS:
        score, effective_risk = score_region(region, a, b, c, missing_pct, undercount_factor)
        scored.append((region, score, effective_risk))

    total_score = sum(item[1] for item in scored)
    if total_score <= 0:
        share = 1.0 / len(scored)
        allocations = {region["name"]: total_budget * share for region, _, _ in scored}
    else:
        allocations = {
            region["name"]: total_budget * score / total_score
            for region, score, _ in scored
        }

    details = []
    for region, score, effective_risk in scored:
        details.append(
            {
                **region,
                "effectiveRisk": effective_risk,
                "score": score,
                "allocation": allocations[region["name"]],
            }
        )
    return allocations, details


def allocation_gap(allocations, total_budget):
    total_need = sum(region["riskIndex"] * region["population"] for region in REGIONS)
    vulnerable_need = sum(
        region["riskIndex"] * region["population"]
        for region in REGIONS
        if region["groupLabel"] == "vulnerable"
    )
    vulnerable_allocation = sum(
        allocations[region["name"]]
        for region in REGIONS
        if region["groupLabel"] == "vulnerable"
    )
    return (vulnerable_allocation / total_budget) - (vulnerable_need / total_need)


def compute_single(params):
    total_budget = as_float(params, "totalBudget", DEFAULT_BUDGET)
    missing_pct = as_float(params, "missingPct", 0.0)
    undercount_factor = as_float(params, "undercountFactor", 1.0)

    baseline_allocations, baseline_details = compute_allocations(params)
    biased_allocations, biased_details = compute_allocations(
        params, missing_pct, undercount_factor
    )

    regions = []
    for base, biased in zip(baseline_details, biased_details):
        regions.append(
            {
                **base,
                "baselineScore": base["score"],
                "biasedScore": biased["score"],
                "baselineAllocation": baseline_allocations[base["name"]],
                "biasedAllocation": biased_allocations[base["name"]],
                "effectiveRisk": biased["effectiveRisk"],
            }
        )

    return {
        "baseline": {
            "allocations": baseline_allocations,
            "allocationGap": allocation_gap(baseline_allocations, total_budget),
        },
        "biased": {
            "allocations": biased_allocations,
            "allocationGap": allocation_gap(biased_allocations, total_budget),
        },
        "regions": regions,
    }


def compute_sensitivity(params):
    total_budget = as_float(params, "totalBudget", DEFAULT_BUDGET)
    missing_sweep = []
    undercount_sweep = []

    for index in range(11):
        value = index * 0.05
        allocations, _ = compute_allocations(params, value, 1.0)
        missing_sweep.append(
            {"value": value, "gap": allocation_gap(allocations, total_budget)}
        )

    for index in range(11):
        value = 1.0 - index * 0.03
        allocations, _ = compute_allocations(params, 0.0, value)
        undercount_sweep.append(
            {"value": value, "gap": allocation_gap(allocations, total_budget)}
        )

    return {"missingPctSweep": missing_sweep, "undercountSweep": undercount_sweep}


def engine_fallback(params):
    mode = params.get("mode", "single")
    if mode == "sensitivity":
        return compute_sensitivity(params)
    return compute_single(params)


def call_engine(params):
    if ENGINE_JAR.exists():
        result = subprocess.run(
            ["java", "-jar", str(ENGINE_JAR)],
            input=json.dumps(params),
            capture_output=True,
            text=True,
            check=False,
            timeout=10,
        )
        if result.returncode != 0:
            raise RuntimeError(result.stderr or "Java engine failed")
        return json.loads(result.stdout)

    output = engine_fallback(params)
    output["_engine"] = "python-fallback"
    return output


@app.get("/")
def index():
    return render_template("index.html")


@app.post("/api/simulate")
def simulate():
    params = request.get_json(silent=True) or {}
    params["mode"] = "single"
    return jsonify(call_engine(params))


@app.post("/api/sensitivity")
def sensitivity():
    params = request.get_json(silent=True) or {}
    params["mode"] = "sensitivity"
    return jsonify(call_engine(params))


if __name__ == "__main__":
    app.run(
        host="0.0.0.0",
        port=int(os.environ.get("PORT", 5000)),
        debug=os.environ.get("FLASK_DEBUG") == "1"
    )
