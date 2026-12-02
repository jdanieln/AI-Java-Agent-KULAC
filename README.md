# AI-Java-Agent-KULAC

A Java Swing desktop application and Gemini AI study agent built for **COP1800C Java Programming**, combining:

1. **COP1800C Task Effort & Productivity Calculator** — Computes the actual hours required to complete a task or an entire pending assignment queue using:
   $$\text{Actual Hours Required} = \frac{\text{Task Hours}}{\text{Productivity Percentage} / 100}$$
2. **Pending Assignments Tracker** — Create, complete, delete, and persist course assignments in `data/assignments.json`.
3. **Gemini AI Study Agent (Function Calling)** — Ask natural-language questions about your pending workload, study schedule, or effort estimates, backed by deterministic Java tools.

---

## Documentation & Academic Design

- Full software requirements, validation rules, layered architecture, and pseudocode design:
  [docs/REQUIREMENTS_AND_DESIGN.md](docs/REQUIREMENTS_AND_DESIGN.md)

---

## Project Structure

```text
src/
├── main/java/agent/
│   ├── Main.java                          # Application entry point & dependency wiring
│   ├── controller/AgentController.java    # Coordinates UI, tools, and Gemini loop
│   ├── gemini/GeminiClient.java           # Pure-JDK REST client for Gemini API
│   ├── model/Assignment.java              # Assignment domain entity
│   ├── tools/
│   │   ├── ProductivityCalculator.java    # Core COP1800C productivity formula
│   │   └── PendingAssignmentsTool.java    # Assignment storage + Gemini tool dispatcher
│   ├── ui/MainWindow.java                 # Swing desktop interface
│   └── util/
│       ├── EnvLoader.java                 # .env configuration loader
│       └── JsonUtil.java                  # Dependency-free JSON parser & serializer
└── test/java/agent/
    └── ProjectTests.java                  # Pure-Java unit & integration test suite
```

---

## Setup & Running

### 1. Configure Environment (Optional for AI Chat)
Copy `.env.example` to `.env` and set your Gemini API key:

```env
GEMINI_API_KEY=your_key_here
GEMINI_MODEL=gemini-2.5-flash
```

> **Note:** Even without a `GEMINI_API_KEY`, the application runs in **Offline Calculator Mode**, allowing full use of the Pending Assignments Tracker and Single-Task Productivity Calculator.

### 2. Compile and Run (CLI)
Requires JDK 17 or newer (tested on JDK 21 / configured for JDK 25 in IntelliJ):

```bash
mkdir -p out/main out/test
javac -d out/main $(find src/main/java -name "*.java")
java -cp out/main agent.Main
```

### 3. Run Unit Tests
```bash
javac -cp out/main -d out/test src/test/java/agent/ProjectTests.java
java -ea -cp out/main:out/test agent.ProjectTests
```
