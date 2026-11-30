package org.vaadin.stefan.fullcalendar;

import com.vaadin.flow.dom.JsFunction;
import org.junit.jupiter.api.Test;
import org.vaadin.stefan.fullcalendar.option.JsCallback;
import tools.jackson.databind.node.ObjectNode;

import static org.junit.jupiter.api.Assertions.*;

class SnippetFunctionsTest {

    private final JsFunction first = JsFunction.of("return 1;");
    private final JsFunction second = JsFunction.of("return 2;");
    private final JsFunction third = JsFunction.of("return 3;");

    private ObjectNode json() {
        ObjectNode json = JsonFactory.createObject();
        json.set("top", JsCallback.of(first).toMarkerJson());
        json.putArray("list").add(1).add(JsCallback.of(second).toMarkerJson());
        json.putObject("nested").set("deep", JsCallback.of(third).toMarkerJson());
        json.put("plain", "x");
        return json;
    }

    @Test
    void extract_leavesNullAndRecordsThePaths_inOrder() {
        ObjectNode original = json();
        SnippetFunctions extracted = SnippetFunctions.extract(original);

        assertArrayEquals(new JsFunction[]{first, second, third}, extracted.functions());
        assertEquals("[[\"top\",\"__jsSnippet\"],[\"list\",1,\"__jsSnippet\"],[\"nested\",\"deep\",\"__jsSnippet\"]]",
                extracted.paths().toString());
        assertEquals("{\"top\":{\"__jsSnippet\":null},\"list\":[1,{\"__jsSnippet\":null}],"
                + "\"nested\":{\"deep\":{\"__jsSnippet\":null}},\"plain\":\"x\"}", extracted.json().toString());
        // the value passed in keeps its functions
        assertEquals(json(), original);
    }

    @Test
    void restore_putsTheFunctionsBack() {
        assertEquals(json(), SnippetFunctions.extract(json()).restore());
    }

    /** A key that looks like an index stays a key. */
    @Test
    void restore_keyThatIsANumber() {
        ObjectNode json = JsonFactory.createObject();
        json.putObject("1").set("0", JsCallback.of(first).toMarkerJson());

        SnippetFunctions extracted = SnippetFunctions.extract(json);

        assertTrue(extracted.hasFunctions());
        assertEquals(json, extracted.restore());
    }

    @Test
    void extract_withoutFunctions_hasNone() {
        assertFalse(SnippetFunctions.extract(JsonFactory.createObject().put("a", 1)).hasFunctions());
    }
}
