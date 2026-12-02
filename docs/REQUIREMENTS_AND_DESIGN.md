# COP1800C Software Requirements, Architectural Design & Pseudocode

This document translates the **COP1800C Java Programming** assignment requirements into a formal software specification, pseudocode design, and layered Java architecture integrated into **AI-Java-Agent-KULAC**.

---

## 1. Software Requirements Gathering

### 1.1 Problem Statement
Students and developers frequently underestimate how long a task will take because initial estimates assume 100% ideal productivity. The system must compute the **actual hours required** to complete an individual task—or an entire queue of pending assignments—based on a person's real **productivity percentage**.

### 1.2 Core Business Formula
$$\text{productivityRatio} = \frac{\text{productivityPercentage}}{100.0}$$

$$\text{actualHoursRequired} = \frac{\text{taskHours}}{\text{productivityRatio}}$$

**Example Scenarios:**
- `8.0` task hours at `100%` productivity (`1.00`) = `8.00` actual hours required.
- `8.0` task hours at `80%` productivity (`0.80`) = `10.00` actual hours required.
- `6.0` task hours at `50%` productivity (`0.50`) = `12.00` actual hours required.
- `10.0` task hours at `125%` productivity (`1.25`) = `8.00` actual hours required.

### 1.3 Inputs, Outputs, and Validation Rules
- **Inputs:**
  - `taskHours` (`double`): Base estimated task hours at standard 100% pace.
  - `productivityPercentage` (`double`): Person's productivity percentage (e.g., `80` for `80%`).
  - *(Optional workload mode)*: List of `Assignment` items (`id`, `course`, `title`, `estimatedHours`, `dueDate`, `completed`).
- **Outputs:**
  - `actualHoursRequired` (`double`, rounded to 2 decimal places for display).
  - Step-by-step formula breakdown (`taskHours / (productivity% -> ratio) = actualHours`).
  - *(Workload mode)*: Pending assignment count, total base task hours, and total actual hours required.
- **Validation & Edge Cases:**
  1. Reject non-numeric, `NaN`, or infinite inputs.
  2. Reject `taskHours < 0` (and require `estimatedHours > 0` when creating an assignment).
  3. Reject `productivityPercentage <= 0` to prevent division by zero or negative hours.
  4. Exclude already completed assignments when calculating pending workload totals.

### 1.4 Functional & Non-Functional Requirements
- **FR-1:** Compute actual hours required for a single task given task hours and productivity percentage.
- **FR-2:** Manage a persistent list of pending and completed assignments (`add`, `toggle complete`, `delete`, `list`).
- **FR-3:** Compute the total actual hours required across all pending assignments at a chosen productivity percentage.
- **FR-4:** Provide an interactive desktop UI prototype (`MainWindow`) so calculations work deterministically offline.
- **FR-5:** Expose the calculator and assignment tracker as Gemini Function Calling tools (`PendingAssignmentsTool`) for natural-language planning.
- **NFR-1:** Pure Java standard library implementation (JDK 17+/25) with zero external JAR dependencies.
- **NFR-2:** Non-blocking Swing UI (network calls executed off the Event Dispatch Thread via `SwingWorker`).

---

## 2. Pseudo-Code Design

### 2.1 Single-Task Effort Calculation
```text
FUNCTION CalculateActualHours(taskHours, productivityPercentage)
    IF taskHours IS NOT finite OR taskHours < 0 THEN
        THROW ValidationError("Task hours must be >= 0")
    END IF

    IF productivityPercentage IS NOT finite OR productivityPercentage <= 0 THEN
        THROW ValidationError("Productivity percentage must be > 0")
    END IF

    SET productivityRatio = productivityPercentage / 100.0
    SET actualHoursRequired = taskHours / productivityRatio

    RETURN CalculationResult(
        taskHours,
        productivityPercentage,
        productivityRatio,
        actualHoursRequired
    )
END FUNCTION
```

### 2.2 Pending Assignments Batch Workload Estimator
```text
FUNCTION CalculatePendingWorkload(assignmentsList, productivityPercentage)
    CALL ValidateProductivity(productivityPercentage)

    SET totalBaseHours = 0.0
    SET totalActualHours = 0.0
    SET pendingCount = 0
    CREATE empty list breakdown

    FOR EACH assignment IN assignmentsList DO
        IF assignment.completed IS FALSE THEN
            SET result = CalculateActualHours(assignment.estimatedHours, productivityPercentage)
            SET totalBaseHours = totalBaseHours + assignment.estimatedHours
            SET totalActualHours = totalActualHours + result.actualHoursRequired
            SET pendingCount = pendingCount + 1

            APPEND {
                id: assignment.id,
                course: assignment.course,
                title: assignment.title,
                taskHours: ROUND(assignment.estimatedHours, 2),
                actualHoursRequired: ROUND(result.actualHoursRequired, 2)
            } TO breakdown
        END IF
    END FOR

    RETURN WorkloadSummary(
        pendingCount,
        productivityPercentage,
        ROUND(totalBaseHours, 2),
        ROUND(totalActualHours, 2),
        breakdown
    )
END FUNCTION
```

### 2.3 AI Agent Tool-Calling Loop
```text
FUNCTION HandleUserChat(userMessage, conversationHistory, assignmentsTool)
    IF Gemini API key is missing THEN
        RETURN OfflineModeNotice
    END IF

    APPEND UserMessage(userMessage) TO workingHistory

    FOR step FROM 1 TO MAX_TOOL_ITERATIONS DO
        SET modelResponse = CALL GeminiGenerateContent(workingHistory, toolDeclarations)
        APPEND modelResponse.rawContent TO workingHistory

        IF modelResponse.functionCalls IS EMPTY THEN
            COMMIT workingHistory
            RETURN modelResponse.text
        END IF

        CREATE empty list functionResponses
        FOR EACH call IN modelResponse.functionCalls DO
            SET output = assignmentsTool.ExecuteTool(call.name, call.args)
            APPEND FunctionResponse(call.name, output) TO functionResponses
        END FOR

        APPEND UserTurn(functionResponses) TO workingHistory
    END FOR

    RETURN MaxIterationsNotice
END FUNCTION
```

---

## 3. Architectural Design

```text
+-------------------------------------------------------------------+
|                     agent.ui.MainWindow (Swing)                   |
|  - Assignments JTable & CRUD   - Single-Task Effort Calculator    |
|  - Workload Totals Summary     - Gemini Chat Panel (SwingWorker)  |
+---------------------------------+---------------------------------+
                                  |
                                  v
+-------------------------------------------------------------------+
|               agent.controller.AgentController                    |
|  - Deterministic UI delegation                                    |
|  - Multi-turn Gemini tool-calling orchestration loop              |
+------------------+--------------------------------+---------------+
                   |                                |
                   v                                v
+----------------------------------+  +-----------------------------+
| agent.tools.PendingAssignmentsTool|  |  agent.gemini.GeminiClient  |
|  - CRUD + JSON file persistence  |  |  - java.net.http.HttpClient |
|  - Function declarations         |  |  - Gemini v1beta REST API   |
|  - Uses ProductivityCalculator   |  |  - Uses agent.util.JsonUtil |
+------------------+---------------+  +-----------------------------+
                   |
                   v
+----------------------------------+
| agent.tools.ProductivityCalculator|
|  - Core COP1800C formula engine  |
|  - Input validation & formatting |
+----------------------------------+
```
