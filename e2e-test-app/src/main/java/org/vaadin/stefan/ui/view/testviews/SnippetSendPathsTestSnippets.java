package org.vaadin.stefan.ui.view.testviews;

import com.vaadin.flow.dom.JsFunction;
import com.vaadin.flow.js.JsDefinition;
import com.vaadin.flow.js.JsExpression;
import com.vaadin.flow.js.JsSnippets;

/**
 * Snippets for {@link SnippetSendPathsTestView}.
 */
@JsDefinition
public interface SnippetSendPathsTestSnippets extends JsSnippets {

    /**
     * Records in {@code window.__snippetsArrived} that the snippet reached the client under the given name. The
     * client creates the callback when it gets the value, so the name is recorded then. The callback allows
     * everything.
     */
    @JsExpression("(window.__snippetsArrived = window.__snippetsArrived || []).push($0);"
            + " return function() { return true; };")
    JsFunction arrived(String name);
}
