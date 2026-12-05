package dev.ifair.luahud.api.models;

import dev.ifair.luahud.api.LuaApiRegistrar;
import dev.ifair.luahud.api.ModelBuilder;
import dev.ifair.luahud.render.TextureImage;

public final class ImageModel {
    private ImageModel() {}

    public static ModelBuilder<TextureImage> register(LuaApiRegistrar api) {
        ModelBuilder<TextureImage> model = api.model("Image", TextureImage.class);
        model.integer("width", "Image width in pixels", TextureImage::width);
        model.integer("height", "Image height in pixels", TextureImage::height);
        model.field("averageColor", ColorType.COLOR, "Packed ARGB with average alpha and alpha-weighted RGB",
                TextureImage::averageColor);
        return model;
    }
}
