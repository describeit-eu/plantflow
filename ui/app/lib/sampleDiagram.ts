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
