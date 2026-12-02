# AI-Java-Agent-KULAC

A **pure-Java desktop application and Gemini AI Study Agent** built as the final project for **COP1800C Java Programming**.

It integrates a formal software requirements and productivity-estimation assignment into an interactive Java Swing workspace powered by Google Gemini **Function Calling**—with **zero external JAR dependencies** (100% standard JDK).

---

## COP1800C Course Integration

This project fulfills the COP1800C competency:

> *"Gather software requirements and translate them into appropriate architectural designs, prototypes, or user interfaces."*

### Core Productivity Formula
To estimate the **actual hours required** to complete a task based on a person's productivity percentage:

$$\text{Actual Hours Required} = \frac{\text{Task Hours}}{\text{Productivity Percentage} / 100}$$

| Base Task Hours | Productivity (%) | Productivity Ratio | Actual Hours Required |
| :--- | :--- | :--- | :--- |
| `8.00 h` | `100%` | `1.00` | `8.00 h` |
| `8.00 h` | `80%` | `0.80` | `10.00 h` |
| `6.00 h` | `50%` | `0.50` | `12.00 h` |
| `10.00 h` | `125%` | `1.25` | `8.00 h` |

- **Requirements, Architecture & Pseudocode Design:** See [docs/REQUIREMENTS_AND_DESIGN.md](docs/REQUIREMENTS_AND_DESIGN.md).

---

## Key Features

- **Pending Assignments Tracker:** Add, complete/reopen, and delete course assignments with automatic persistence in `data/assignments.json` (auto-seeded with sample assignments on first launch).
- **Single-Task Effort Calculator:** Deterministic COP1800C calculator panel showing the step-by-step formula breakdown and input validation (prevents negative hours and division by zero).
- **Workload Productivity Estimator:** Dynamically recalculates the actual hours needed across all pending assignments for any productivity percentage.
- **Gemini AI Study Agent (Function Calling):** Multi-turn chat panel (`SwingWorker` off-EDT execution) where Gemini inspects real assignment data and runs exact calculations via Java tools rather than guessing numbers.
- **Offline Calculator Mode:** Works out of the box even without a `GEMINI_API_KEY`; all UI tracking and productivity calculations remain fully functional offline.

---

## How It Works

### 1. Startup & Dependency Wiring
1. `Main.main` reads `GEMINI_API_KEY` and `GEMINI_MODEL` (default `gemini-2.5-flash`) using `EnvLoader`, checking OS environment variables first and falling back to `.env`.
2. `PendingAssignmentsTool` loads existing tasks from `data/assignments.json`. If the file does not exist yet, it seeds three sample assignments (`ASG-1`, `ASG-2`, `ASG-3`) and saves them to disk.
3. `AgentController` connects `PendingAssignmentsTool` and `GeminiClient`, and `MainWindow` starts on the Swing Event Dispatch Thread (EDT).

### 2. Two Modes of Operation in the UI
- **Left Panel — Direct Assignments & Calculator (Deterministic / Offline-Ready):**
  - Every table action (**Add Assignment**, **Toggle Complete**, **Delete Selected**) updates `PendingAssignmentsTool` and immediately persists to `data/assignments.json`.
  - **Recalculate Workload** applies `ProductivityCalculator.calculateFromPercent(estimatedHours, productivityPercentage)` to every incomplete assignment and updates the summary footer with total base hours vs. total actual hours required.
  - **Single-Task Effort Calculator** validates inputs (`taskHours >= 0`, `productivityPercentage > 0`) and prints the step-by-step formula breakdown (`taskHours / (productivity% -> ratio) = actualHours`).
- **Right Panel — Gemini AI Study Agent (Function Calling Loop):**
  - Sending a prompt launches a background `SwingWorker` so the Swing UI never freezes.
  - If `GEMINI_API_KEY` is missing or still set to `your_key_here`, `AgentController` immediately returns an **Offline Mode** notice without attempting network calls.
  - When configured, `AgentController` enters a bounded loop (up to 5 iterations):
    1. Sends the conversation history, system prompt, and tool declarations to Gemini via `GeminiClient`.
    2. If Gemini replies with one or more `functionCall` parts, `AgentController` executes them locally through `PendingAssignmentsTool.executeTool(...)`, displays the executed tools under `[Tools Executed]`, and sends the `functionResponse` back to Gemini.
    3. Once Gemini produces a final text reply, it is printed in the chat area, and the assignments table refreshes automatically if `add_assignment` or `complete_assignment` changed any task.

### 3. Component Flow
```text
MainWindow (Swing UI)
   ├── Direct UI actions ──────────────────────► AgentController ──► PendingAssignmentsTool ──► ProductivityCalculator
   │                                                                          │
   └── Chat prompt (SwingWorker) ──► AgentController ◄──(functionCall/Response)──► GeminiClient (v1beta REST)
```

---

## Gemini AI Agent Tools

`PendingAssignmentsTool` exposes five structured functions to Gemini:

| Tool Name | Purpose |
| :--- | :--- |
| `get_pending_assignments` | Lists all incomplete assignments with course, title, base hours, and due date. |
| `calculate_task_hours` | Computes actual hours for a single task using `taskHours` and `productivityPercentage`. |
| `calculate_pending_workload` | Computes total actual hours across all pending tasks plus a per-task breakdown. |
| `add_assignment` | Creates and persists a new pending assignment from natural language. |
| `complete_assignment` | Marks an assignment completed by ID (e.g., `ASG-1`) and refreshes the UI table. |

**Example Prompts to Try:**
- *"Check my pending assignments and calculate the total actual hours needed at 75% productivity."*
- *"How many actual hours will a 6-hour Java project take if my productivity is 80%?"*
- *"Add a new COP1800C assignment titled 'Final Exam Review' for 3.5 hours due 2026-12-14."*
- *"Mark ASG-1 as completed."*

---

## Project Structure

```text
├── docs/
│   └── REQUIREMENTS_AND_DESIGN.md         # Software requirements, pseudocode & architecture
├── src/
│   ├── main/java/agent/
│   │   ├── Main.java                      # Application entry point & dependency wiring
│   │   ├── controller/
│   │   │   └── AgentController.java       # Coordinates UI, tools & Gemini tool-calling loop
│   │   ├── gemini/
│   │   │   └── GeminiClient.java          # Pure-JDK HTTP client for Gemini v1beta REST API
│   │   ├── model/
│   │   │   └── Assignment.java            # Assignment domain model with validation
│   │   ├── tools/
│   │   │   ├── ProductivityCalculator.java # Core COP1800C formula engine
│   │   │   └── PendingAssignmentsTool.java # JSON persistence + Gemini tool dispatcher
│   │   ├── ui/
│   │   │   └── MainWindow.java            # Two-pane Swing UI (Calculator/Table + AI Chat)
│   │   └── util/
│   │       ├── EnvLoader.java             # .env & environment variable loader
│   │       └── JsonUtil.java              # Dependency-free JSON parser & serializer
│   └── test/java/agent/
│       └── ProjectTests.java              # Pure-Java unit & integration test suite
├── .env.example                           # Environment template
└── AI-Java-Agent-KULAC.iml                # IntelliJ IDEA module configuration
```

---

## Getting Started

### Prerequisites
- **JDK 17 or newer** (tested with JDK 21; IntelliJ project configured for JDK 25).
- *(Optional)* A Google Gemini API key for live AI chat.

### 1. Configure Environment (Optional for AI Chat)
Copy `.env.example` to `.env` and add your API key:

```env
GEMINI_API_KEY=your_key_here
GEMINI_MODEL=gemini-2.5-flash
```

### 2. Run from IntelliJ IDEA
1. Open the project folder in IntelliJ IDEA.
2. Ensure the Project SDK is set to JDK 17+ (`File > Project Structure > Project`).
3. Run `agent.Main` ([Main.java](src/main/java/agent/Main.java)).

### 3. Compile and Run from Terminal
```bash
mkdir -p out/main out/test
javac -d out/main $(find src/main/java -name "*.java")
java -cp out/main agent.Main
```

### 4. Run Unit & Integration Tests
The test suite verifies the productivity formula, edge-case validation, JSON serialization, `.env` loading, assignment persistence, offline fallback, and mocked Gemini tool-calling round-trips:

```bash
javac -cp out/main -d out/test src/test/java/agent/ProjectTests.java
java -ea -cp out/main:out/test agent.ProjectTests
```
