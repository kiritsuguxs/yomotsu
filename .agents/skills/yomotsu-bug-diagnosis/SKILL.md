---
name: yomotsu-bug-diagnosis
description: Investigate crashes, hangs, stale state, and regressions in Yomotsu when the failing subsystem is unclear or multiple app components interact.
---

- Capture the first actionable exception or visible symptom, the triggering action, and any relevant saved state. Trace the first Yomotsu frame or failing action back to the feature entry point. Use Android logcat when a device is available and redact sensitive chapter URLs or credentials from shared logs.
- For state bugs, trace where state is written and where it is observed. Check whether recreation, process restart, or a retried background job changes the outcome, choosing the scenario that matches the report.
- Follow the failing path across app, domain, and data code as needed. When the fault is isolated to the reader, OCR, or SQLDelight persistence, consult the matching Yomotsu skill for subsystem checks.
- Verify the fix using the original trigger. Prefer an existing focused test or a small regression test when the failure can be reproduced at that layer. Record any reproduction or verification step blocked by missing device access or data.
