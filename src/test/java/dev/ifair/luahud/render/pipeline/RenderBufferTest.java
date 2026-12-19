package dev.ifair.luahud.render.pipeline;

import dev.ifair.luahud.render.layout.Anchor;
import dev.ifair.luahud.render.layout.CanvasTransform;
import dev.ifair.luahud.render.layout.SectionLayout;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class RenderBufferTest {
    @BeforeEach
    @AfterEach
    void clearBuffer() {
        RenderBuffer.clear();
    }

    @Test void newlineClosesTheCurrentRowAndCreatesEmptyRowsAtRowBoundaries() {
        RenderBuffer.beginSection(SectionLayout.defaults(Anchor.TOP_LEFT, 2, 2));
        RenderBuffer.add(new RenderElement.Text(new RenderText.Literal("first"), 0, 0, false, 0, 0), CanvasTransform.IDENTITY, false);

        RenderBuffer.newLine(2);

        assertEquals(2, RenderBuffer.sections().getFirst().rows().size());
        assertEquals(1, RenderBuffer.sections().getFirst().rows().get(0).entries().size());
        assertEquals(0, RenderBuffer.sections().getFirst().rows().get(1).entries().size());
    }

    @ParameterizedTest
    @ValueSource(ints = {0, -1, Integer.MIN_VALUE})
    void newlineCountMustBePositive(int count) {
        assertThrows(IllegalArgumentException.class, () -> RenderBuffer.newLine(count));
    }
}
