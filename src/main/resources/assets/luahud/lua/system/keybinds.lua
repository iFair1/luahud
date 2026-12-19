-- Toggle profiles using the binding from the profile list.
lh.on("key-press", function (key) -- on every key press
    if lh.display.isScreenOpen then return end -- return early if a screen is open

    -- Iterate over every profile and toggle the matching ones
    for _, profile in ipairs(lh.luahud.profiles) do
        if profile.keybind == key then
            profile:setActive(not profile.active)
        end
    end
end)

