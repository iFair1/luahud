package dev.ifair.luahud.render;

import static org.junit.jupiter.api.Assertions.assertEquals;

public final class RenderTestAssertions {
    private RenderTestAssertions() {}

    public static void assertFirstText(String expected) {
        var text = (RenderElement.Text) RenderBuffer.sections().getFirst().rows().getFirst().entries().getFirst().element();
        assertEquals(expected, text.value());
    }

    static java.util.List<RenderElement> elements(RenderRow row) {
        return row.entries().stream().map(RenderRow.Entry::element).toList();
    }
}
