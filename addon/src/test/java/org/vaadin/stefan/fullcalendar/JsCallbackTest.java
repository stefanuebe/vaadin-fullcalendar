package org.vaadin.stefan.fullcalendar;

import org.vaadin.stefan.fullcalendar.option.CssSelectorValue;
import org.vaadin.stefan.fullcalendar.option.JsCallback;
import com.vaadin.flow.component.html.Div;
import com.vaadin.flow.dom.JsFunction;
import com.vaadin.flow.js.JsDefinition;
import com.vaadin.flow.js.JsExpression;
import com.vaadin.flow.js.JsSnippets;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

import java.lang.reflect.Field;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.time.DayOfWeek;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Tests for {@link JsCallback} and the callback-related paths in {@link FullCalendar}.
 */
class JsCallbackTest {

    // --- option fields and raw options with JsCallback ---

    @Test
    void setField_withJsCallback_doesNotThrow() {
        FullCalendar calendar = new FullCalendar();
        assertDoesNotThrow(() ->
            calendar.options().setDayCellClass(
                JsCallback.of("function(arg) { return []; }")));
    }

    @Test
    void setField_withNull_doesNotThrow() {
        FullCalendar calendar = new FullCalendar();
        assertDoesNotThrow(() ->
            calendar.options().setDropAccept((CssSelectorValue) null));
    }

    @Test
    void setRawOption_withJsCallback_doesNotThrow() {
        FullCalendar calendar = new FullCalendar();
        assertDoesNotThrow(() ->
            calendar.options().setRawOption("dayCellClassNames",
                JsCallback.of("function(arg) { return []; }")));
    }

    // --- the entryDidMount field ---

    @Test
    void setEntryDidMount_storesCallback() {
        FullCalendar calendar = new FullCalendar();
        calendar.options().setEntryDidMount(
            JsCallback.of("function(info) { info.el.title = 'test'; }"));
        JsCallback cb = calendar.options().getEntryDidMount();
        assertNotNull(cb);
        assertEquals("function(info) { info.el.title = 'test'; }", cb.getJsFunction());
    }

    @Test
    void setEntryDidMount_null_clearsCallback() {
        FullCalendar calendar = new FullCalendar();
        calendar.options().setEntryDidMount(
            JsCallback.of("function(info) {}"));
        calendar.options().setEntryDidMount(null);
        assertNull(calendar.options().getEntryDidMount());
    }

    // --- JsCallback unit tests ---

    @Test
    void jsCallback_of_null_returnsNull() {
        assertNull(JsCallback.of((String) null));
    }

    @Test
    void jsCallback_clearCallback_returnsNull() {
        assertNull(JsCallback.clearCallback());
    }

    @Test
    void jsCallback_of_blank_returnsNull() {
        assertNull(JsCallback.of(""));
        assertNull(JsCallback.of("   "));
    }

    @Test
    void jsCallback_of_returnsInstance() {
        JsCallback cb = JsCallback.of("function() {}");
        assertNotNull(cb);
        assertEquals("function() {}", cb.getJsFunction());
    }

    @Test
    void jsCallback_strips_whitespace() {
        JsCallback cb = JsCallback.of("  function() {}  ");
        assertEquals("function() {}", cb.getJsFunction());
    }

    @Test
    void jsCallback_toMarkerJson() {
        JsCallback cb = JsCallback.of("function() { return true; }");
        var marker = cb.toMarkerJson();
        assertEquals("function() { return true; }", marker.get("__jsCallback").asString());
    }

    @Test
    void jsCallback_fromMarkerJson_readsToMarkerJson() {
        JsCallback cb = JsCallback.of("function() { return true; }");
        assertEquals(cb, JsCallback.fromMarkerJson(cb.toMarkerJson()));
    }

    @Test
    void jsCallback_isMarker() {
        assertTrue(JsCallback.isMarker(JsCallback.of("() => {}").toMarkerJson()));
        assertFalse(JsCallback.isMarker(JsonFactory.createObject().put("month", "short")));
        assertFalse(JsCallback.isMarker(JsonFactory.create("() => {}")));
        assertFalse(JsCallback.isMarker(null));
    }

    @Test
    void jsCallback_fromMarkerJson_rejectsOtherValues() {
        for (JsonNode value : List.of(JsonFactory.createObject(), JsonFactory.createObject().put("__jsCallback", 1),
                JsonFactory.createObject().putNull("__jsCallback"), JsonFactory.createObject().put("__jsCallback", " "),
                JsonFactory.create("function() {}"))) {
            assertThrows(IllegalArgumentException.class, () -> JsCallback.fromMarkerJson(value), value.toString());
        }
        assertThrows(NullPointerException.class, () -> JsCallback.fromMarkerJson(null));
    }

    @Test
    void jsCallback_equals_and_hashCode() {
        JsCallback a = JsCallback.of("function() {}");
        JsCallback b = JsCallback.of("function() {}");
        JsCallback c = JsCallback.of("function() { return 1; }");
        assertEquals(a, b);
        assertEquals(a.hashCode(), b.hashCode());
        assertNotEquals(a, c);
    }

    // --- JsCallback round-trip via the getter ---

    @Test
    void setField_withJsCallback_getterReturnsJsCallback() {
        FullCalendar calendar = new FullCalendar();
        JsCallback cb = JsCallback.of("function(arg) { return []; }");
        calendar.options().setDayCellClass(cb);

        // the getter returns the original JsCallback, not the marker JSON
        var result = calendar.options().getDayCellClass();
        assertInstanceOf(JsCallback.class, result);
        assertEquals(cb, result);
    }

    @Test
    void setRawOption_withJsCallback_getRawOptionReturnsMarker() {
        FullCalendar calendar = new FullCalendar();
        JsCallback cb = JsCallback.of("function() { return true; }");
        calendar.options().setRawOption("selectAllow", cb);

        // a raw option is kept in its client form, the callback marker
        JsonNode result = calendar.options().getRawOption("selectAllow").orElseThrow();
        assertTrue(JsCallback.isMarker(result));
        assertEquals(cb, JsCallback.fromMarkerJson(result));
    }

    // --- Native event listener field tests ---

    @Test
    void addEntryNativeEventListener_storesInMap() {
        FullCalendar calendar = new FullCalendar();
        calendar.addEntryNativeEventListener("click", "e => alert('hi')");

        var map = getNativeEventsMap(calendar);
        assertEquals(1, map.size());
        assertEquals(JsCallback.of("e => alert('hi')"), map.get("click"));
    }

    @Test
    void addEntryNativeEventListener_multipleListeners() {
        FullCalendar calendar = new FullCalendar();
        calendar.addEntryNativeEventListener("click", "e => {}");
        calendar.addEntryNativeEventListener("mouseover", "e => {}");

        var map = getNativeEventsMap(calendar);
        assertEquals(2, map.size());
    }

    @Test
    void addEntryNativeEventListener_classCallback_takesTheMethodNamedLikeTheEvent() {
        FullCalendar calendar = new FullCalendar();
        calendar.addEntryNativeEventListener("click", JsCallback.of(TestSnippets.class));

        assertEquals(JsCallback.of(SNIPPETS.click()), getNativeEventsMap(calendar).get("click"));
    }

    // --- buildEntryDidMount — the value the client composes eventDidMount from ---

    @Test
    void buildEntryDidMount_userCallbackOnly_returnsItsMarker() {
        FullCalendar calendar = new FullCalendar();
        calendar.setAutoProvideEntryIdOnClient(false);
        calendar.options().setEntryDidMount(JsCallback.of("function(info) { info.el.title = 'x'; }"));

        assertEquals(JsCallback.of("function(info) { info.el.title = 'x'; }").toMarkerJson(),
                calendar.buildEntryDidMount());
    }

    @Test
    void buildEntryDidMount_nothingSet_returnsNull() {
        FullCalendar calendar = new FullCalendar();
        calendar.setAutoProvideEntryIdOnClient(false);
        assertNull(calendar.buildEntryDidMount());
    }

    @Test
    void buildEntryDidMount_allLayers_composesThem() {
        FullCalendar calendar = new FullCalendar();
        calendar.options().setEntryDidMount(JsCallback.of("info => info.el.title = 'x'"));
        calendar.addEntryNativeEventListener("click", "e => {}");

        JsonNode composed = calendar.buildEntryDidMount().get(FullCalendar.ENTRY_DID_MOUNT_MARKER_KEY);
        assertTrue(composed.get("autoId").asBoolean());
        assertEquals(JsCallback.of("info => info.el.title = 'x'").toMarkerJson(), composed.get("user"));
        assertEquals(JsCallback.of("e => {}").toMarkerJson(), composed.get("listeners").get("click"));
    }

    @Test
    void buildEntryDidMount_autoIdOnly_hasNoUserCallbackAndNoListeners() {
        FullCalendar calendar = new FullCalendar();

        JsonNode composed = calendar.buildEntryDidMount().get(FullCalendar.ENTRY_DID_MOUNT_MARKER_KEY);
        assertTrue(composed.get("autoId").asBoolean());
        assertFalse(composed.has("user"));
        assertTrue(composed.get("listeners").isEmpty());
    }

    @Test
    void buildEntryDidMount_userCallbackCleared_nativeListenerRemains() {
        FullCalendar calendar = new FullCalendar();
        calendar.setAutoProvideEntryIdOnClient(false);
        calendar.options().setEntryDidMount(JsCallback.of("function(info) { }"));
        calendar.addEntryNativeEventListener("mouseover", "e => {}");
        calendar.options().setEntryDidMount(null);

        JsonNode composed = calendar.buildEntryDidMount().get(FullCalendar.ENTRY_DID_MOUNT_MARKER_KEY);
        assertFalse(composed.get("autoId").asBoolean());
        assertFalse(composed.has("user"));
        assertTrue(composed.get("listeners").has("mouseover"));
    }

    @Test
    void buildEntryDidMount_classCallback_takesTheEntryDidMountMethod() {
        FullCalendar calendar = new FullCalendar();
        calendar.setAutoProvideEntryIdOnClient(false);
        calendar.options().setEntryDidMount(JsCallback.of(TestSnippets.class));

        assertEquals(JsCallback.of(SNIPPETS.entryDidMount()).toMarkerJson(), calendar.buildEntryDidMount());
    }

    // --- autoProvideEntryIdOnClient ---

    @Test
    void autoProvideEntryIdOnClient_defaultsToTrue() {
        FullCalendar calendar = new FullCalendar();
        assertTrue(calendar.isAutoProvideEntryIdOnClient());
    }

    @Test
    void setAutoProvideEntryIdOnClient_roundTrip() {
        FullCalendar calendar = new FullCalendar();
        calendar.setAutoProvideEntryIdOnClient(false);
        assertFalse(calendar.isAutoProvideEntryIdOnClient());
        calendar.setAutoProvideEntryIdOnClient(true);
        assertTrue(calendar.isAutoProvideEntryIdOnClient());
    }

    // --- Snippets ---

    @JsDefinition
    public interface TestSnippets extends JsSnippets {
        @JsExpression("return function(info) { info.el.title = info.event.title; };")
        JsFunction entryDidMount();

        @JsExpression("return function(arg) { return $0 + arg.event.title.length; };")
        JsFunction titleLengthClass(String prefix);

        @JsExpression("return function(e) { };")
        JsFunction click();

        @JsExpression("return function(arg) { return [$0, $1, $2, $3]; };")
        JsFunction values(int number, boolean flag, Character character, DayOfWeek day);
    }

    @JsDefinition
    public interface ListSnippets extends JsSnippets {
        @JsExpression("return function() { return $0; };")
        JsFunction withList(List<String> values);
    }

    private static final TestSnippets SNIPPETS = JsSnippets.of(TestSnippets.class);

    /** Package-private, as an application may declare its snippets. */
    @JsDefinition
    interface PackagePrivateSnippets extends JsSnippets {
        @JsExpression("return function(info) { };")
        JsFunction entryDidMount();
    }

    @Test
    void ofClass_packagePrivateInterface_takesTheMethod() {
        JsCallback callback = JsCallback.forProperty(JsCallback.of(PackagePrivateSnippets.class), "entryDidMount");
        assertEquals(JsCallback.of(JsSnippets.of(PackagePrivateSnippets.class).entryDidMount()), callback);
    }

    /** Named like the properties of the setters outside the options. */
    @JsDefinition
    public interface SetterSnippets extends JsSnippets {
        @JsExpression("return function() { };")
        JsFunction allow();

        @JsExpression("return function() { };")
        JsFunction success();

        @JsExpression("return function() { };")
        JsFunction failure();

        @JsExpression("return function() { };")
        JsFunction eventDataTransform();

        @JsExpression("return function() { };")
        JsFunction eventDataCallback();
    }

    @Test
    void ofClass_settersOutsideTheOptions_takeTheMethodNamedLikeTheirProperty() {
        JsCallback callback = JsCallback.of(SetterSnippets.class);
        SetterSnippets snippets = JsSnippets.of(SetterSnippets.class);

        JsonFeedEntrySource source = new JsonFeedEntrySource("/feed")
                .withAllow(callback).withSuccess(callback).withFailure(callback).withEventDataTransform(callback);
        assertEquals(JsCallback.of(snippets.allow()), source.getAllow());
        assertEquals(JsCallback.of(snippets.success()), source.getSuccess());
        assertEquals(JsCallback.of(snippets.failure()), source.getFailure());
        assertEquals(JsCallback.of(snippets.eventDataTransform()), source.getEventDataTransform());

        Draggable draggable = new Draggable(new Div()).withEventDataCallback(callback);
        assertEquals(JsCallback.of(snippets.eventDataCallback()), draggable.getEventDataCallback());
    }

    @Test
    void ofSnippet_marker_hasTheFunctionIdAndTheCaptures() {
        JsCallback callback = JsCallback.of(SNIPPETS.titleLengthClass("len-"));

        JsonNode snippet = callback.toMarkerJson().get("__jsSnippet");
        assertEquals(SNIPPETS.titleLengthClass("len-").getDeclaredCall().getFunctionId(), snippet.get("id").asString());
        assertEquals("[\"len-\"]", snippet.get("captures").toString());
        assertTrue(callback.isSnippet());
        assertNull(callback.getJsFunction());
    }

    @Test
    void ofSnippet_plainCaptures_areSentAsJsonValues() {
        JsonNode captures = JsCallback.of(SNIPPETS.values(3, true, 'x', DayOfWeek.MONDAY))
                .toMarkerJson().get("__jsSnippet").get("captures");
        assertEquals("[3,true,\"x\",\"MONDAY\"]", captures.toString());
    }

    @Test
    void ofSnippet_otherCapture_throws() {
        ListSnippets snippets = JsSnippets.of(ListSnippets.class);
        assertThrows(IllegalArgumentException.class, () -> JsCallback.of(snippets.withList(List.of("a"))));
    }

    @Test
    void ofSnippet_stringFunction_throws() {
        assertThrows(IllegalArgumentException.class,
                () -> JsCallback.of(JsFunction.of("return 1;")));
    }

    @Test
    void ofSnippet_null_returnsNull() {
        assertNull(JsCallback.of((JsFunction) null));
        assertNull(JsCallback.of((Class<TestSnippets>) null));
    }

    @Test
    void ofSnippet_markerRoundTrip() {
        JsCallback callback = JsCallback.of(SNIPPETS.titleLengthClass("len-"));
        assertEquals(callback, JsCallback.fromMarkerJson(callback.toMarkerJson()));
        assertTrue(JsCallback.isMarker(callback.toMarkerJson()));
    }

    @Test
    void ofSnippet_equalsByFunctionAndCaptures() {
        assertEquals(JsCallback.of(SNIPPETS.titleLengthClass("a")), JsCallback.of(SNIPPETS.titleLengthClass("a")));
        assertEquals(JsCallback.of(SNIPPETS.titleLengthClass("a")).hashCode(),
                JsCallback.of(SNIPPETS.titleLengthClass("a")).hashCode());
        assertNotEquals(JsCallback.of(SNIPPETS.titleLengthClass("a")), JsCallback.of(SNIPPETS.titleLengthClass("b")));
    }

    @Test
    void ofClass_optionField_sendsTheMethodNamedLikeTheField() {
        FullCalendar calendar = new FullCalendar();
        calendar.options().setEntryDidMount(JsCallback.of(TestSnippets.class));

        assertEquals(JsCallback.of(SNIPPETS.entryDidMount()).toMarkerJson(),
                FullCalendarOptions.toJson(calendar.calendarOptions).get("eventDidMount"));
    }

    @Test
    void ofClass_rawOption_takesTheMethodNamedLikeTheOption() {
        FullCalendar calendar = new FullCalendar();
        calendar.options().setRawOption("click", JsCallback.of(TestSnippets.class));

        assertEquals(JsCallback.of(SNIPPETS.click()).toMarkerJson(), calendar.options().getRawOption("click").orElseThrow());
    }

    @Test
    void ofClass_missingMethod_throwsOnLookup() {
        JsCallback callback = JsCallback.of(TestSnippets.class);
        assertThrows(IllegalArgumentException.class, () -> JsCallback.forProperty(callback, "eventContent"));
    }

    @Test
    void ofClass_methodWithParameters_throwsOnLookup() {
        JsCallback callback = JsCallback.of(TestSnippets.class);
        assertThrows(IllegalArgumentException.class, () -> JsCallback.forProperty(callback, "titleLengthClass"));
    }

    @Test
    void ofClass_withoutProperty_cannotBeSent() {
        assertThrows(IllegalStateException.class, () -> JsCallback.of(TestSnippets.class).toMarkerJson());
    }

    @Test
    void forProperty_otherCallbacks_stayAsTheyAre() {
        JsCallback string = JsCallback.of("e => {}");
        assertSame(string, JsCallback.forProperty(string, "click"));
        assertNull(JsCallback.forProperty(null, "click"));
    }

    @Test
    void snippetCallback_ofAnOptionWithAClientHandler_runsAfterTheHandler() {
        FullCalendar calendar = new FullCalendar();
        calendar.options().setViewDidMount(JsCallback.of(SNIPPETS.click()));

        Map<String, JsonNode> options = new HashMap<>();
        options.put("viewDidMount", JsCallback.of(SNIPPETS.click()).toMarkerJson());
        calendar.contributeOptions(options);

        assertTrue(options.get("viewDidMount").path(FullCalendar.AFTER_CLIENT_HANDLER_KEY).asBoolean());
    }

    @Test
    void snippetCallbacks_areSerializable() throws Exception {
        for (JsCallback callback : List.of(JsCallback.of(SNIPPETS.titleLengthClass("a")), JsCallback.of(TestSnippets.class))) {
            var bytes = new ByteArrayOutputStream();
            try (var out = new ObjectOutputStream(bytes)) {
                out.writeObject(callback);
            }
            try (var in = new ObjectInputStream(new ByteArrayInputStream(bytes.toByteArray()))) {
                assertEquals(callback, in.readObject());
            }
        }
    }

    // --- Helpers ---

    @SuppressWarnings("unchecked")
    private static Map<String, JsCallback> getNativeEventsMap(FullCalendar calendar) {
        try {
            Field field = FullCalendar.class.getDeclaredField("customNativeEventsMap");
            field.setAccessible(true);
            return (Map<String, JsCallback>) field.get(calendar);
        } catch (ReflectiveOperationException e) {
            throw new RuntimeException(e);
        }
    }
}
