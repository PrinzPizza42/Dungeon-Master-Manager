# <Feature>

Status: planned | in progress | done
Branch: <branch>
Other app: <not affected, or the plan there>

## Goal

<What the user can do afterwards, in 2 or 3 sentences.>

## Behavior

- <Where it is in the UI, what happens on click, exact texts>
- <Defaults, empty and invalid input, limits>
- <What happens to existing data>

## Not included

- <Things that are easy to add by mistake>

## Decisions

- <Choice and reason, so nobody discusses it again>

## Read first

- `<path>`: `<function or class>`, <why it matters>

## Steps

Each step compiles, is tested and gets its own commit.

- [ ] 1. <Result of the step>
  - Change: `<path>`, `<function>`: <what>
  - Signature or data model: `<code, where it matters>`
  - Copy the pattern of: `<existing function>`
  - Test: `<TestClass>`: <cases with input and expected result>
  - Check: `./check.sh <TestClass>`
  - Commit: "<message>"

## Risks

- <What could break without a test noticing>

## Done when

- [ ] `./check.sh` passes
- [ ] <Behavior that can be observed in the app>
- [ ] Click through by the user: <steps>
