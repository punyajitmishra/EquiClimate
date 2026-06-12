const controls = {
  a: document.querySelector("#a"),
  b: document.querySelector("#b"),
  c: document.querySelector("#c"),
  totalBudget: document.querySelector("#totalBudget"),
  missingPct: document.querySelector("#missingPct"),
  undercountFactor: document.querySelector("#undercountFactor"),
};

const outputs = {
  a: document.querySelector("#aValue"),
  b: document.querySelector("#bValue"),
  c: document.querySelector("#cValue"),
  totalBudget: document.querySelector("#totalBudgetValue"),
  missingPct: document.querySelector("#missingPctValue"),
  undercountFactor: document.querySelector("#undercountFactorValue"),
};

const tableBody = document.querySelector("#regionsTable tbody");
const engineStatus = document.querySelector("#engineStatus");
let allocationChart;
let missingChart;
let undercountChart;
let currentRows = [];
let sortState = { key: "biasedAllocation", direction: -1 };

const vulnerableColor = "#d85c41";
const neutralColor = "#60717d";
const baselineColor = "rgba(96, 113, 125, 0.5)";
const biasedColor = "rgba(216, 92, 65, 0.78)";

function debounce(fn, wait = 300) {
  let timer;
  return (...args) => {
    clearTimeout(timer);
    timer = setTimeout(() => fn(...args), wait);
  };
}

function params() {
  return Object.fromEntries(
    Object.entries(controls).map(([key, input]) => [key, Number(input.value)])
  );
}

function money(value, compact = false) {
  return new Intl.NumberFormat("en-US", {
    style: "currency",
    currency: "USD",
    maximumFractionDigits: compact ? 1 : 0,
    notation: compact ? "compact" : "standard",
  }).format(value);
}

function percent(value, digits = 1) {
  return `${(value * 100).toFixed(digits)}%`;
}

function updateOutputLabels() {
  outputs.a.value = Number(controls.a.value).toFixed(2);
  outputs.b.value = Number(controls.b.value).toFixed(7);
  outputs.c.value = Number(controls.c.value).toFixed(6);
  outputs.totalBudget.value = money(Number(controls.totalBudget.value), true);
  outputs.missingPct.value = percent(Number(controls.missingPct.value), 0);
  outputs.undercountFactor.value = Number(controls.undercountFactor.value).toFixed(2);
}

async function postJson(url, payload) {
  const response = await fetch(url, {
    method: "POST",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify(payload),
  });
  if (!response.ok) {
    throw new Error(`${url} returned ${response.status}`);
  }
  return response.json();
}

function makeOrUpdateChart(instance, canvasId, config) {
  if (instance) {
    instance.data = config.data;
    instance.options = config.options;
    instance.update();
    return instance;
  }
  return new Chart(document.querySelector(canvasId), config);
}

function renderAllocation(data) {
  const labels = data.regions.map((region) => region.name);
  allocationChart = makeOrUpdateChart(allocationChart, "#allocationChart", {
    type: "bar",
    data: {
      labels,
      datasets: [
        {
          label: "Baseline allocation",
          data: data.regions.map((region) => region.baselineAllocation),
          backgroundColor: baselineColor,
          borderColor: "#60717d",
          borderWidth: 1,
        },
        {
          label: "Biased allocation",
          data: data.regions.map((region) => region.biasedAllocation),
          backgroundColor: biasedColor,
          borderColor: vulnerableColor,
          borderWidth: 1,
        },
      ],
    },
    options: {
      responsive: true,
      maintainAspectRatio: false,
      plugins: {
        legend: { position: "bottom" },
        tooltip: {
          callbacks: {
            afterTitle(items) {
              const region = data.regions[items[0].dataIndex];
              return region.groupLabel === "vulnerable" ? "Vulnerable region" : "Non-vulnerable region";
            },
            label(item) {
              return `${item.dataset.label}: ${money(item.parsed.y)}`;
            },
          },
        },
      },
      scales: {
        x: {
          ticks: {
            maxRotation: 45,
            minRotation: 45,
            color(context) {
              const region = data.regions[context.index];
              return region?.groupLabel === "vulnerable" ? vulnerableColor : neutralColor;
            },
          },
          grid: { display: false },
        },
        y: {
          beginAtZero: true,
          ticks: {
            callback: (value) => money(value, true),
          },
        },
      },
    },
  });
}

function renderGap(data) {
  const baseline = data.baseline.allocationGap;
  const biased = data.biased.allocationGap;
  document.querySelector("#baselineGap").textContent = percent(baseline);
  document.querySelector("#biasedGap").textContent = percent(biased);

  const direction = biased < 0 ? "less" : "more";
  document.querySelector("#gapInterpretation").textContent =
    `In this biased scenario, vulnerable regions receive ${percent(Math.abs(biased), 1)} ${direction} than their need-based share.`;
}

function renderTable() {
  const rows = [...currentRows].sort((left, right) => {
    const a = left[sortState.key];
    const b = right[sortState.key];
    if (typeof a === "string") {
      return a.localeCompare(b) * sortState.direction;
    }
    return (a - b) * sortState.direction;
  });

  tableBody.innerHTML = rows
    .map((region) => {
      const label = region.groupLabel === "vulnerable" ? "Vulnerable" : "Non-vulnerable";
      const badgeClass = region.groupLabel === "vulnerable" ? "group-badge vulnerable" : "group-badge";
      return `
        <tr>
          <td>${region.name}</td>
          <td><span class="${badgeClass}">${label}</span></td>
          <td>${region.population.toLocaleString()}</td>
          <td>${region.riskIndex.toFixed(2)}</td>
          <td>${region.effectiveRisk.toFixed(2)}</td>
          <td>${money(region.incomeProxy)}</td>
          <td>${region.biasedScore.toFixed(3)}</td>
          <td>${money(region.baselineAllocation)}</td>
          <td>${money(region.biasedAllocation)}</td>
        </tr>
      `;
    })
    .join("");
}

function renderSensitivity(data) {
  missingChart = makeOrUpdateChart(missingChart, "#missingChart", {
    type: "line",
    data: {
      labels: data.missingPctSweep.map((point) => percent(point.value, 0)),
      datasets: [
        {
          label: "Allocation gap",
          data: data.missingPctSweep.map((point) => point.gap),
          borderColor: vulnerableColor,
          backgroundColor: "rgba(216, 92, 65, 0.12)",
          fill: true,
          tension: 0.28,
        },
      ],
    },
    options: lineOptions(),
  });

  undercountChart = makeOrUpdateChart(undercountChart, "#undercountChart", {
    type: "line",
    data: {
      labels: data.undercountSweep.map((point) => point.value.toFixed(2)),
      datasets: [
        {
          label: "Allocation gap",
          data: data.undercountSweep.map((point) => point.gap),
          borderColor: neutralColor,
          backgroundColor: "rgba(96, 113, 125, 0.12)",
          fill: true,
          tension: 0.28,
        },
      ],
    },
    options: lineOptions(),
  });
}

function lineOptions() {
  return {
    responsive: true,
    maintainAspectRatio: false,
    plugins: {
      legend: { display: false },
      tooltip: {
        callbacks: {
          label: (item) => `Gap: ${percent(item.parsed.y, 2)}`,
        },
      },
    },
    scales: {
      y: {
        ticks: {
          callback: (value) => percent(value, 0),
        },
      },
    },
  };
}

async function refreshSimulation() {
  updateOutputLabels();
  engineStatus.textContent = "Updating";
  try {
    const data = await postJson("/api/simulate", params());
    engineStatus.textContent = data._engine === "python-fallback" ? "Fallback engine" : "Java engine";
    currentRows = data.regions;
    renderAllocation(data);
    renderGap(data);
    renderTable();
  } catch (error) {
    engineStatus.textContent = "Engine error";
    console.error(error);
  }
}

async function refreshSensitivity() {
  try {
    const data = await postJson("/api/sensitivity", params());
    renderSensitivity(data);
  } catch (error) {
    console.error(error);
  }
}

const debouncedRefresh = debounce(() => {
  refreshSimulation();
  refreshSensitivity();
});

Object.values(controls).forEach((input) => {
  input.addEventListener("input", () => {
    updateOutputLabels();
    debouncedRefresh();
  });
});

document.querySelectorAll("[data-preset]").forEach((button) => {
  button.addEventListener("click", () => {
    const preset = button.dataset.preset;
    const values = {
      none: { missingPct: 0, undercountFactor: 1 },
      moderate: { missingPct: 0.22, undercountFactor: 0.86 },
      severe: { missingPct: 0.42, undercountFactor: 0.72 },
    }[preset];
    Object.entries(values).forEach(([key, value]) => {
      controls[key].value = value;
    });
    refreshSimulation();
    refreshSensitivity();
  });
});

document.querySelectorAll("th[data-sort]").forEach((header) => {
  header.addEventListener("click", () => {
    const key = header.dataset.sort;
    sortState = {
      key,
      direction: sortState.key === key ? sortState.direction * -1 : 1,
    };
    renderTable();
  });
});

updateOutputLabels();
refreshSimulation();
refreshSensitivity();
