package org.vaadin.stefan.fullcalendar;

import com.vaadin.flow.dom.JsFunction;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;
import tools.jackson.databind.node.POJONode;

import java.io.Serializable;
import java.util.ArrayList;
import java.util.List;

/**
 * Takes the snippet functions out of a JSON value, so they can go to the client as parameters of a call of
 * {@link FullCalendarJs}. Vaadin resolves a function only there, not inside JSON. The JSON keeps the marker object
 * with null in place of the function, and {@link #paths()} says where each function goes. See ADR 0006.
 *
 * @param json      a copy of the value without functions
 * @param paths     per function the path in {@code json}, as property names and array indexes
 * @param functions the functions, in the order of the paths
 */
record SnippetFunctions(JsonNode json, ArrayNode paths, JsFunction[] functions) implements Serializable {

    static SnippetFunctions extract(JsonNode value) {
        JsonNode copy = value.deepCopy();
        ArrayNode paths = JsonFactory.createArray();
        List<JsFunction> functions = new ArrayList<>();
        walk(copy, JsonFactory.createArray(), paths, functions);
        return new SnippetFunctions(copy, paths, functions.toArray(JsFunction[]::new));
    }

    boolean hasFunctions() {
        return functions.length > 0;
    }

    /**
     * Puts the functions back where {@link #extract} took them out. Changes {@link #json()} and returns it.
     *
     * @return the JSON with the functions
     */
    JsonNode restore() {
        for (int i = 0; i < functions.length; i++) {
            JsonNode path = paths.get(i);
            JsonNode parent = json;
            for (int j = 0; j < path.size() - 1; j++) {
                parent = path.get(j).isInt() ? parent.get(path.get(j).asInt()) : parent.get(path.get(j).asString());
            }
            JsonNode last = path.get(path.size() - 1);
            if (parent instanceof ArrayNode array) {
                array.set(last.asInt(), array.pojoNode(functions[i]));
            } else {
                ((ObjectNode) parent).putPOJO(last.asString(), functions[i]);
            }
        }
        return json;
    }

    private static void walk(JsonNode node, ArrayNode path, ArrayNode paths, List<JsFunction> functions) {
        if (node instanceof ObjectNode object) {
            for (String key : List.copyOf(object.propertyNames())) {
                JsonNode child = object.get(key);
                ArrayNode childPath = path.deepCopy().add(key);
                if (child instanceof POJONode pojo && pojo.getPojo() instanceof JsFunction function) {
                    object.putNull(key);
                    paths.add(childPath);
                    functions.add(function);
                } else {
                    walk(child, childPath, paths, functions);
                }
            }
        } else if (node instanceof ArrayNode array) {
            for (int i = 0; i < array.size(); i++) {
                walk(array.get(i), path.deepCopy().add(i), paths, functions);
            }
        }
    }
}
