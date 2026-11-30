# Snippet callbacks travel as parameters of a declared call

Supersedes ADR 0005.

A `JsCallback` can be a snippet, a `JsFunction` that a `@JsDefinition` interface extending `JsSnippets` declares (#479). Flow turns a snippet into a function on the client only when it is a parameter of a call, not when it sits inside JSON. Our callbacks sit inside JSON: in the options, in entry sources, resources, resource columns and draggables.

So the add-on uses the pattern of Vaadin Charts (vaadin/flow-components#10796), which needs public Flow API only (#486):

- The marker keeps the `JsFunction` itself in the JSON, as a POJO node: `{"__jsSnippet": <JsFunction>}`.
- Before a client call, `SnippetFunctions` takes every function out of the JSON, leaves null in its place and records its path. The functions go as varargs parameters of a call declared on `FullCalendarJs`, a `@JsDefinition` interface extending `JsInvokers`. Its script puts each function back at its path and then calls the client method. Without functions, the add-on keeps the plain `callJsFunction`.
- The initial options stay the element property `initialOptions`, from which `connectedCallback` creates the calendar. A property cannot hold a function, so when the options hold one, the server adds `__awaitFunctions`. The client then waits, and the declared call `initWithFunctions`, which arrives in the same response, puts the functions in and creates the calendar. A client call queued before the attach would reach the client before it and create the calendar without the functions, because Flow sends such calls first. So until the client has the initial options, `FullCalendar` holds back its client calls (`whenInitialStateSent`) and sends them right after.

The client gets the snippet function with its parameters bound. The snippet method's expression is `return function(...) {...}`, the function as the string form takes it, so calling it once gives the callback. That keeps the migration from a string to a snippet a copy of the string, as before.

The cost is the custom Java serialization of `FullCalendar`. Java serialization writes a `JsonNode` as JSON text, which cannot hold a `JsFunction`. So the JSON options (raw options per calendar and per view, and the options last sent) are written apart: the JSON without functions, the paths and the functions as Java objects. A new field that holds such JSON has to be added there, or session serialization fails (`SerializationTest`).

A Flow helper for this pattern is being prototyped (vaadin/flow#27538). If it ships, `SnippetFunctions` and `FullCalendarJs` can move to it without a change to `JsCallback`.

## Considered Options

- Read the snippet's id with `JsFunction.getDeclaredCall()` and look it up in `window.Vaadin.Flow.jsSnippets` (ADR 0005): works inside JSON and element properties, but both ends rely on Flow internals, so a Flow update could break every snippet callback.
- Create the calendar from a call instead of the `initialOptions` property, as `Chart` does: would move the whole creation path. Waiting for `initWithFunctions` keeps the property path and changes nothing without snippets.
