# Snippet callbacks are read from Flow's snippet registry

Superseded by ADR 0006: the add-on no longer reads Flow internals.

A `JsCallback` can be a snippet, a `JsFunction` that a `@JsDefinition` interface extending `JsSnippets` declares (#479). Vaadin's build puts the JavaScript of such interfaces into the frontend bundle, so nothing is compiled from a string and the callback works under `vaadin.content-security-policy=strict`.

Flow turns a snippet into a function on the client only when it is a top-level parameter of `callJsFunction`/`executeJs`. Our callbacks sit inside JSON: in the options, which reach the client first as the element property `initialOptions`, in entry sources, resources, resource columns and draggables. The calendar is created in `connectedCallback`, before any client call arrives.

So the server writes the snippet's function id and its plain captures into the JSON, as `{"__jsSnippet": {"id", "captures"}}`, read with `JsFunction.getDeclaredCall()`, `JsCall.getFunctionId()` and `JsCall.flattenArguments()`. The client looks the id up in `window.Vaadin.Flow.jsSnippets`, calls the entry with the captures and calls the result once, because the snippet method's expression is `return function(...) {...}`, the function as the string form takes it. That keeps the migration from a string to a snippet a copy of the string.

The cost is that both ends rely on Flow internals. `JsFunction.getDeclaredCall()` is marked "for internal use only" in Flow 25.4, and `window.Vaadin.Flow.jsSnippets` is described in the Javadoc of `JsSnippets` only "roughly", not as a contract. Flow reads the registry itself only through its internal `DeclaredJavaScript.js`. If Flow renames the method, the add-on no longer compiles. If it changes the registry, snippet callbacks stop working, and `strict-csp.spec.js`, which runs the calendar under a policy without `unsafe-eval`, fails. Both show up when the Vaadin version is raised. A public Flow API for reading a snippet's id, or for resolving a snippet nested in JSON on the client, would remove the risk.

## Considered Options

- Send the snippets as top-level parameters of `callJsFunction` and put placeholders into the JSON: public API only, but the calendar creation would have to wait for the functions, and each path (options, sources, resources, columns, draggables) would need its own registration and ordering.
- Match the strings of `JsCallback.of(String)` against `@JsStringFallback` declarations: the application would repeat each string in an interface, and it would still go through Flow's string handling. Declaring the snippet directly is no more work.
