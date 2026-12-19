package dev.ifair.luahud.api.models;

import dev.ifair.luahud.api.LuaApiRegistrar;
import dev.ifair.luahud.api.LuaType;
import dev.ifair.luahud.api.ModelBuilder;
import dev.ifair.luahud.render.resource.TextureImage;

public final class ImageModel {
    private ImageModel() {}

    public static ModelBuilder<TextureImage> register(LuaApiRegistrar api) {
        ModelBuilder<TextureImage> model = api.model("Image", TextureImage.class);
        model.integer("width", "Image width in pixels", TextureImage::width);
        model.integer("height", "Image height in pixels", TextureImage::height);
        model.field("averageColor", ColorType.COLOR, "Packed ARGB with average alpha and alpha-weighted RGB",
                TextureImage::averageColor);

        var subImage = model.method("subImage", model.type(),
                "Return a cropped Image. Coordinates are zero-based from the top-left of this image. "
                        + "The rectangle must fit inside the image and have positive dimensions.");
        var x = subImage.parameter("x", LuaType.integer(), "Left edge in pixels");
        var y = subImage.parameter("y", LuaType.integer(), "Top edge in pixels");
        var width = subImage.parameter("width", LuaType.integer(), "Crop width in pixels");
        var height = subImage.parameter("height", LuaType.integer(), "Crop height in pixels");
        subImage.call((self, args) -> self.subImage(args.get(x), args.get(y), args.get(width), args.get(height)));

        var getPixel = model.method("getPixel", ColorType.COLOR,
                "Return the packed ARGB integer at a zero-based pixel coordinate within this image.");
        var pixelX = getPixel.parameter("x", LuaType.integer(), "Pixel X from the left edge");
        var pixelY = getPixel.parameter("y", LuaType.integer(), "Pixel Y from the top edge");
        getPixel.call((self, args) -> self.getPixel(args.get(pixelX), args.get(pixelY)));
        return model;
    }
}
