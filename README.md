# EquiClimate

EquiClimate is a small Flask + Java simulation app for exploring how biased or incomplete vulnerability data can affect climate adaptation funding allocations.

## Structure

```text
equiclimate/
├── app.py
├── engine/
│   ├── src/main/java/equiclimate/
│   │   ├── AllocationEngine.java
│   │   ├── FairnessMetrics.java
│   │   ├── Main.java
│   │   └── Region.java
│   └── engine.jar
├── static/
│   ├── script.js
│   └── style.css
├── templates/
│   └── index.html
└── requirements.txt
```

## Run

Install Flask:

```powershell
python -m pip install -r requirements.txt
```

Start the web app:

```powershell
python app.py
```

Open `http://127.0.0.1:5000`.

## Java Engine

The Flask app calls `engine/engine.jar` when that file exists. If the JAR is missing, the app uses a Python fallback with the same region data and formulas so the demo remains runnable in lightweight environments.

To build the JAR on a machine with a JDK:

```powershell
New-Item -ItemType Directory -Force engine/build | Out-Null
javac -d engine/build engine/src/main/java/equiclimate/*.java
jar cfe engine/engine.jar equiclimate.Main -C engine/build .
```

The engine reads flat JSON from stdin and writes JSON to stdout. Supported modes are `single` and `sensitivity`.
