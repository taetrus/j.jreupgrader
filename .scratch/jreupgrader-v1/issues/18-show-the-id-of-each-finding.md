# 18: Show the id of each finding in the readable report

**What to build:** A developer reads a finding in `readiness-report.md` and finds its explanation in the README. Now this is difficult. The README lists the explanations by id, for example `no-classes`. The readable report has only the text of the finding.

**Blocked by:** 16 (Run the check again on the first real application). The tool must not change during that run.

**Status:** ready-for-agent

**Spec:** none. The retro of tickets 10 to 15 on 2026-12-27 found this.

Ticket 16 first told an agent to search `readiness-report.md` for four ids. The search found nothing, although one of the findings was in the report.

- [ ] Each finding in `readiness-report.md` shows its id. This includes the findings in "Problems in target bundles that are not in use".
- [ ] A search of `readiness-report.md` for an id finds it exactly when the JSON file has a finding with this id.
- [ ] The JSON file and `summary-to-share.txt` do not change.
- [ ] The table of findings in the README says that the id is in both files. The heading of its column is now "`id` in the JSON file".
- [ ] `engine/tools/CheckRealBundles.java` finds no new problem.
