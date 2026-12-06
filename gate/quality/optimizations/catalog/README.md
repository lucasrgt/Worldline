# Optimization catalog

Each record is one UTF-8 `.properties` file named after its stable ID. It describes one
optimization in Worldline's own code: what it changes, its risks, how to roll it back and the
evidence behind it. `../TEMPLATE.properties` lists every required field.

`tools/harness/OptimizationCatalogCheck.java` (gate step `optimization`) fails when:

- a field is missing, the schema is not `worldline.optimization.v1`, or the file name differs
  from the ID;
- a source `@OptimizationRef` names an ID with no record;
- an annotation-tracked record has no source reference, or a symbol-tracked record names a
  member that does not resolve to exactly one place;
- a decided record has no evidence.
