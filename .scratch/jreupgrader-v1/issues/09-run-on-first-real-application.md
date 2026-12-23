# 09: Run both on the first real application

**What to build:** The developer builds the tool on the network where the first real application is, and runs the readiness check and the Agent SDK test there. The results decide what goes into the quirks application and whether the model part of the design is possible.

Only the developer can do this ticket.

**Blocked by:** 07 (Summary that is safe to share), 08 (Agent SDK test)

**Status:** ready-for-human

**Spec:** build order step 2

- [ ] Find out if the network can download private GitHub repositories. If it can, create a private repository. If it cannot, create a public one.
- [ ] Before the first push, check that nothing in the repository names an employer, its applications or its network.
- [ ] Download and build the tool with Maven and npm packages from the mirrors. Record each problem.
- [ ] Run the readiness check on one real application on Windows 10.
- [ ] Compare the full report with what you know about the application. Record false and missing findings in general words.
- [ ] Run the Agent SDK test with the model that is configured there.
- [ ] Read the summary completely, decide if it can be shared, and bring it back if it can.
- [ ] Record these under a `## Comments` heading in this ticket: the summary, the Agent SDK result, the Equinox version, and other quirks that you know about. Do not record private names.
- [ ] Update the spec with the results. Then make the tickets for build steps 3 to 6 from the spec.
