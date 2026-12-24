# Coding standards

The reviewer applies these rules to each change. They need judgement, so no tool can check them.

- **Trace each claim.** Look at each version, number, "works", "always" and "never" in documents, comments and report texts. Each one comes from a recorded run: a test, the tested facts in the spec, or the result in a ticket. The claim is not wider than the run. Mark all other claims "not tested".
- **Report each gap.** If a command cannot read something, the report has a finding that names it. If a command cannot detect a problem, the report lists this as a limit. An empty report means that the command looked and found nothing.
- **Compare the rules.** When a change adds a fact or a rule to a spec, read the other rules of that spec with it. Report each pair that cannot both be true.
