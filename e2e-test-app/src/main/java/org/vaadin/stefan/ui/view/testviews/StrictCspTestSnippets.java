package org.vaadin.stefan.ui.view.testviews;

import com.vaadin.flow.dom.JsFunction;
import com.vaadin.flow.js.JsDefinition;
import com.vaadin.flow.js.JsExpression;
import com.vaadin.flow.js.JsFunctionParameterNames;
import com.vaadin.flow.js.JsSnippets;

/**
 * The callbacks of {@link StrictCspTestView}, declared as snippets so the build puts them into the bundle.
 */
@JsDefinition
public interface StrictCspTestSnippets extends JsSnippets {

    /** Picked by {@code JsCallback.of(StrictCspTestSnippets.class)} for {@code setEntryDidMount}. */
    @JsExpression("return function(info) { info.el.setAttribute('data-did-mount', 'true'); };")
    JsFunction entryDidMount();

    /**
     * Picked by {@code JsCallback.of(StrictCspTestSnippets.class)} for the native {@code click} listener. It reads
     * {@code info} of the mount.
     */
    @JsExpression("return function(e) {"
            + " var el = document.getElementById('click-count');"
            + " el.textContent = String(parseInt(el.textContent || '0') + 1);"
            + " document.getElementById('clicked-title').textContent = info.event.title;"
            + " };")
    @JsFunctionParameterNames("info")
    JsFunction click();

    /** A snippet with a parameter, for {@code JsCallback.of(JsFunction)}. */
    @JsExpression("return function(arg) { return $0 + arg.event.title.length; };")
    JsFunction titleLengthClass(String prefix);
}
