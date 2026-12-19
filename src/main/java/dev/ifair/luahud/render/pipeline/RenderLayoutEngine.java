package dev.ifair.luahud.render.pipeline;

import dev.ifair.luahud.render.layout.CanvasTransform;
import dev.ifair.luahud.render.layout.InlineAlignment;
import dev.ifair.luahud.render.layout.InlineDirection;
import dev.ifair.luahud.render.layout.RenderDimensions;
import dev.ifair.luahud.render.layout.RowAlignment;
import dev.ifair.luahud.render.layout.RowDirection;
import dev.ifair.luahud.render.layout.SectionLayout;

import java.util.ArrayList;
import java.util.List;

final class RenderLayoutEngine {
    private record MeasuredElement(RenderRow.Entry entry, int width, int height) {}
    private record MeasuredRow(List<MeasuredElement> elements, int width, int height) {}

    RenderLayout layout(
            List<RenderSection> sections,
            ElementWidthProvider widthProvider,
            ElementHeightProvider heightProvider,
            int screenWidth,
            int screenHeight
    ) {
        List<RenderLayout.PositionedElement> positioned = new ArrayList<>();

        for (RenderSection section : sections) {
            SectionLayout options = section.layout();
            if (section.canvas() != null) {
                RenderElement.Canvas canvas = section.canvas();
                int width = widthProvider.width(canvas, options.scale());
                int height = heightProvider.height(canvas, options.scale());
                int x = options.anchor().resolveX(screenWidth, width, options.offsetX());
                int y = options.anchor().resolveY(screenHeight, height, options.offsetY());
                positioned.add(new RenderLayout.PositionedElement(canvas, x, y, y, y, x, width, options.scale(), height,
                        options.rotation().rotationAt(x, y, options.scale()), CanvasTransform.IDENTITY));
                continue;
            }
            List<MeasuredRow> rows = measure(section, widthProvider, heightProvider, options);
            int sectionWidth = rows.stream().mapToInt(MeasuredRow::width).max().orElse(0);
            int rowGap = options.scaledRowGap();
            int sectionHeight = rows.stream().mapToInt(row -> occupiedHeight(row, options)).sum()
                    + Math.max(0, rows.size() - 1) * rowGap;
            int sectionX = options.anchor().resolveX(screenWidth, sectionWidth, options.offsetX());
            int sectionY = options.anchor().resolveY(screenHeight, sectionHeight, options.offsetY());
            CanvasTransform sectionRotation = options.rotation().rotationAt(sectionX, sectionY, options.scale());
            int rowCursor = options.rowDirection() == RowDirection.TOP_TO_BOTTOM
                    ? sectionY : sectionY + sectionHeight;

            for (int rowIndex = 0; rowIndex < rows.size(); rowIndex++) {
                MeasuredRow row = rows.get(rowIndex);
                int rowX = alignRow(sectionX, sectionWidth, row.width(), options.rowAlignment());
                int rowY;
                if (options.rowDirection() == RowDirection.TOP_TO_BOTTOM) {
                    rowY = rowCursor;
                    rowCursor += occupiedHeight(row, options) + rowGap;
                } else {
                    rowCursor -= occupiedHeight(row, options);
                    rowY = rowCursor;
                    rowCursor -= rowGap;
                }
                positionElements(positioned, row, rowX, rowY, row.height(), options, sectionRotation);
            }
        }

        return new RenderLayout(positioned);
    }

    private static List<MeasuredRow> measure(
            RenderSection section,
            ElementWidthProvider widthProvider,
            ElementHeightProvider heightProvider,
            SectionLayout options
    ) {
        List<MeasuredRow> rows = new ArrayList<>(section.rows().size());
        for (RenderRow row : section.rows()) {
            List<MeasuredElement> elements = row.entries().stream()
                    .map(entry -> new MeasuredElement(
                            entry,
                            Math.max(0, widthProvider.width(entry.element(), options.scale())),
                            Math.max(0, heightProvider.height(entry.element(), options.scale()))))
                    .toList();
            int contentWidth = elements.stream().mapToInt(MeasuredElement::width).sum();
            int visibleCount = (int) elements.stream().filter(element -> element.width() > 0).count();
            int inlineSpacing = Math.max(0, visibleCount - 1)
                    * (options.scaledInlineSpacing() + options.scaledInlineGap());
            int padding = contentWidth == 0 ? 0
                    : RenderDimensions.scaleOffset(RenderDimensions.PADDING_LEFT, options.scale())
                    + RenderDimensions.scaleOffset(RenderDimensions.PADDING_RIGHT, options.scale());
            int rowHeight = options.autoRowHeight() && !elements.isEmpty()
                    ? elements.stream().mapToInt(MeasuredElement::height).max().orElse(0)
                    : options.scaledRowHeight();
            rows.add(new MeasuredRow(elements, contentWidth + padding + inlineSpacing, rowHeight));
        }
        return rows;
    }

    private static int occupiedHeight(MeasuredRow row, SectionLayout options) {
        return row.height() + options.scaledRowSpacing();
    }

    private static int alignRow(int sectionX, int sectionWidth, int rowWidth, RowAlignment alignment) {
        return switch (alignment) {
            case LEFT -> sectionX;
            case CENTER -> sectionX + (sectionWidth - rowWidth) / 2;
            case RIGHT -> sectionX + sectionWidth - rowWidth;
        };
    }

    private static void positionElements(
            List<RenderLayout.PositionedElement> output,
            MeasuredRow row,
            int rowX,
            int rowY,
            int rowHeight,
            SectionLayout options,
            CanvasTransform sectionRotation
    ) {
        int firstVisible = firstVisible(row.elements());
        int lastVisible = lastVisible(row.elements());
        boolean leftToRight = options.inlineDirection() == InlineDirection.LEFT_TO_RIGHT;
        int cursor = leftToRight ? rowX : rowX + row.width();
        int inlineGap = options.scaledInlineGap();

        int topSpacing = options.spacingAbove();

        for (int index = 0; index < row.elements().size(); index++) {
            MeasuredElement measured = row.elements().get(index);
            if (measured.width() == 0) continue;

            int leftPadding = index == (leftToRight ? firstVisible : lastVisible)
                    ? RenderDimensions.scaleOffset(RenderDimensions.PADDING_LEFT, options.scale()) : 0;
            int rightPadding = index == (leftToRight ? lastVisible : firstVisible)
                    ? RenderDimensions.scaleOffset(RenderDimensions.PADDING_RIGHT, options.scale()) : 0;
            if (index != lastVisible) {
                if (leftToRight) {
                    rightPadding += options.scaledInlineSpacing();
                } else {
                    leftPadding += options.scaledInlineSpacing();
                }
            }
            int backgroundWidth = leftPadding + measured.width() + rightPadding;

            if (!leftToRight) cursor -= backgroundWidth;
            RenderElement element = measured.entry().element();
            int backgroundX = cursor + RenderDimensions.scaleOffset(element.offsetX(), options.scale());
            int backgroundY = rowY + RenderDimensions.scaleOffset(element.offsetY(), options.scale());
            int elementRowY = backgroundY + topSpacing;
            int contentY = alignInline(elementRowY, rowHeight, measured.height(), options.inlineAlignment());
            int contentX = backgroundX + leftPadding;
            float contentScale = element instanceof RenderElement.Text text
                    ? RenderElementMeasurer.effectiveTextScale(text.scale(), options.scale())
                    : (float) measured.width() / RenderDimensions.BASE_ICON_SIZE;
            int elementTop = switch (element) {
                case RenderElement.Item ignored -> contentY - 1;
                case RenderElement.Stack ignored -> contentY - 1;
                case RenderElement.Texture ignored -> contentY - 1;
                default -> contentY;
            };
            output.add(new RenderLayout.PositionedElement(
                    element,
                    backgroundX,
                    backgroundY,
                    elementRowY,
                    contentY,
                    contentX,
                    backgroundWidth,
                    options.scale(),
                    rowHeight + options.scaledRowSpacing(),
                    sectionRotation,
                    measured.entry().rotation().rotationAt(contentX, elementTop, contentScale)
            ));
            if (leftToRight) cursor += backgroundWidth;
            if (index != lastVisible) cursor += leftToRight ? inlineGap : -inlineGap;
        }
    }

    private static int alignInline(int rowY, int rowHeight, int elementHeight, InlineAlignment alignment) {
        return switch (alignment) {
            case TOP -> rowY;
            case CENTER -> rowY + (rowHeight - elementHeight) / 2;
            case BOTTOM -> rowY + rowHeight - elementHeight;
        };
    }

    private static int firstVisible(List<MeasuredElement> elements) {
        for (int i = 0; i < elements.size(); i++) {
            if (elements.get(i).width() > 0) return i;
        }
        return -1;
    }

    private static int lastVisible(List<MeasuredElement> elements) {
        for (int i = elements.size() - 1; i >= 0; i--) {
            if (elements.get(i).width() > 0) return i;
        }
        return -1;
    }
}
