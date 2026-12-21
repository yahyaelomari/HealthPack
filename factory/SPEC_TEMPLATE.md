# Spec template

The main session writes the spec with Yahya, before the planner runs, and saves it to `.factory/plans/<issue>-spec.md`. Ask at most 3 questions, only where the answer changes the design; pick sensible defaults for the rest and list them.

```
# Spec: <issue #n> <title>          Status: draft | approved
Milestone: M<n>

## Goal
What exists afterwards, from the user's or the calling service's side, in two sentences.

## Behaviour
Every rule, state change and number. Error cases and what the caller gets back.

## Contracts
Endpoints, gRPC RPCs, events/queues, tables: names and shapes at the level of detail Yahya cares about.
(The planner writes them out in full.)

## Out of scope
What this issue does not do, so no worker adds it.

## Defaults chosen
Decisions made without asking, so Yahya can overrule them.

## How Yahya will check it
What he runs and what he should see.
```
