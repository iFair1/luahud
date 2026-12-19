package dev.ifair.luahud.render.pipeline;

import static org.junit.jupiter.api.Assertions.assertEquals;

public final class RenderTestAssertions {
    private RenderTestAssertions() {}

    public static void assertFirstText(String expected) {
        var text = (RenderElement.Text) RenderBuffer.sections().getFirst().rows().getFirst().entries().getFirst().element();
        assertEquals(new RenderText.Literal(expected), text.value());
    }

    static java.util.List<RenderElement> elements(RenderRow row) {
        return row.entries().stream().map(RenderRow.Entry::element).toList();
    }
}
