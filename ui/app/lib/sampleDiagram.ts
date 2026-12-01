// Built-in sample Activity Diagram the /editor page opens with (spec #81):
// start, actions, an if/else with branch labels, a fork, a duplicated action
// label, one [[…]] Hyperlink, and end. Nothing is persisted — a reload of the
// page restores this sample.
export const SAMPLE_DIAGRAM: string = `@startuml
start
:Receive order;
if (Order valid?) then (yes)
  :Validate payment;
else (no)
  :Reject order;
endif
fork
  :Pick items;
fork again
  :Pack items;
end fork
:Ship order;
:Ship order;
:See the [[https://plantuml.com PlantUML documentation]];
end
@enduml
`
