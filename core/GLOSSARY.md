# Core: Workflow Engine

Coloured Petri Net (CPN) engine generated from PlantUML activity diagrams to execute, trace, and verify state transitions, plus the `eu.describeit.plantflow.render` package that renders Activity Diagrams and Petri nets to SVG.

## Language

**Activity Diagram**:
A workflow specification written in PlantUML syntax defining sequential actions, decision branches, and execution boundaries.
_Avoid_: Flowchart, process diagram

**Place**:
A named state container in the net that holds a collection of coloured tokens.
_Avoid_: State node, queue, buffer

**Start Place**:
The dedicated initial Place created from the `start` node in a diagram, pre-populated with an initial seed token.
_Avoid_: Entry node, root place

**End Place**:
The dedicated sink Place created from the `end` node in a diagram with no outgoing arcs.
_Avoid_: Exit node, terminal state

**Decision Place**:
A Place preceding a conditional branch where a token awaits guard evaluation by competing branch transitions.
_Avoid_: Condition place, choice node, fork place

**Branch Place**:
An intermediate Place holding tokens routed along an active conditional branch (`then` or `else`) prior to executing branch actions.
_Avoid_: Path place, conditional buffer

**Merge Place**:
The Place representing the convergence point (`endif`) where conditional branch paths rejoin before continuing execution.
_Avoid_: Join place, endif place, synchronization place

**Transition**:
An executable step in the net that consumes tokens from input places, optionally evaluates guard conditions or executes registered action handlers, and produces tokens to output places.
_Avoid_: Event, task, command

**Action Transition**:
A Transition that executes a registered Action Handler when fired to transform tokens.
_Avoid_: Task transition, operation step

**Branch Transition**:
A structural Transition carrying a Guard condition that routes tokens from a Decision Place to a Branch Place without executing an action handler.
_Avoid_: Decision transition, conditional arc, gate transition

**Structural Transition**:
A Transition that routes tokens across diagram control structures without executing an action handler.
_Avoid_: Control transition, dummy transition, routing step

**Arc**:
A directed connection between a Place and a Transition (or Transition and Place) represented in the incidence matrix.
_Avoid_: Edge, link, arrow

**Incidence Matrix**:
The algebraic matrix representation encoding input and output arc relations and weights between Places and Transitions.
_Avoid_: Graph topology table, connectivity matrix

**Token**:
An immutable record value carrying payload data, unique identifier, and timestamp attributes residing in Places.
_Avoid_: Item, message, context map

**Marking**:
The complete distribution and assignment of Tokens across all Places in the net, indexed by matrix place positions.
_Avoid_: Global state, snapshot

**Execution Context**:
A mutable context object passed into Guard and Action Handlers to read or update workflow variables.
_Avoid_: Environment, session state

**Enabled Transition**:
A Transition whose input places hold required tokens and whose guard condition evaluates to true with the current token and execution context.
_Avoid_: Active transition, runnable step

**Firing**:
The atomic step of consuming input tokens from input places according to the incidence matrix, executing any registered action handler, and placing resulting tokens into output places.
_Avoid_: Execution, dispatch, step run

**Guard**:
A boolean condition bound via the Handler Registry that must evaluate to true for input tokens before a Transition is enabled.
_Avoid_: Precondition, check, filter

**Action Handler**:
A registered function executed upon transition firing that consumes input token data and produces transformed token data for output places.
_Avoid_: Job, task callback, processor

**Handler Registry**:
The central registry mapping diagram expression strings and labels to executable Guard predicates and Action handlers.
_Avoid_: Script engine, dispatcher

**Handler Provider**:
A pluggable supplier that populates the Handler Registry with Guards and Action Handlers for one or more Activity Diagrams.
_Avoid_: Plugin, handler module

**Fork**:
A control structure that creates parallel execution branches in an activity diagram, enabling concurrent workflow paths.
_Avoid_: Parallel split, concurrent node, thread

**Join**:
A synchronizing control structure (`end fork`) that continues once all Parallel Branches of the same Fork activation have completed. A Parallel Branch terminated by `detach` is never completed — it delivers no token onward — so a Join whose Parallel Branches all detach never continues.
_Avoid_: Merge, first-completion point

**Merge**:
A non-synchronizing control structure (`end merge`) that routes the first completed Parallel Branch of a Fork activation onward once, using that branch's Token, while remaining branches finish independently without triggering another continuation.
_Avoid_: Join, synchronization point, converge

**Parallel Branch**:
An independent execution path created by a fork that runs concurrently with other branches.
_Avoid_: Concurrent path, thread, async path

**Repeat Loop**:
A `repeat ... repeat while` control structure whose body executes at least once and then repeats while the Loop Condition evaluates true (post-test loop).
_Avoid_: While loop, do-while block, iteration node

**Loop Condition**:
The guard expression on `repeat while (...)` evaluated after each iteration of a Repeat Loop, routing the Token back into the loop or onward to the loop exit.
_Avoid_: Loop guard, exit condition, while condition

**Infinite Loop**:
A Repeat Loop whose Loop Condition is constant true (`repeat while (true)`), exited only via `detach`.
_Avoid_: Endless loop, unconditional loop

**Activity Diagram Parser**:
The top-level parser and facade that transforms PlantUML activity diagram syntax into an executable Petri Net structure.
_Avoid_: Diagram importer, workflow parser

**SwitchNode**:
The AST node for a `switch`/`case`/`endswitch` construct, holding the switch expression (documentation only, not compiled into a guard) and the ordered list of Case Branches.
_Avoid_: Switch statement, case node

**Case Branch**:
One branch of a switch/case/endswitch construct: a case condition (carried verbatim as the guard key of the case's branch transition) paired with the ordered actions executed when that condition matches.
_Avoid_: Case clause, match arm

**Endswitch Merge Place**:
The Place representing the convergence point (`endswitch`) where the Case Branch paths rejoin before continuing execution.
_Avoid_: Switch join, endswitch node, case merge

**Petri Net Renderer**:
The `core` component (`eu.describeit.plantflow.render`) that renders a compiled Petri net (`PetriNetStructure`) as an SVG: `PetriNetSourceGenerator` generates the net's PlantUML source and `PetriNetRenderer` renders that text through the PlantUML renderer. Distinct from the **Render Server** in the restapi subproject, which renders raw PlantUML source over HTTP.
_Avoid_: Net visualizer, graph renderer
