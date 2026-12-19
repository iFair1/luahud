-- Edit this file if you want to change how LuaHUD shows errors.
-- Acts as a standard lua script
lh.on("error", function(error)
    if not error.isNew then return end
    lh.sendMessage({
        text = "[LuaHUD] ",
        color = "red",
        extra = {
            { text = "[" .. error.phase .. "] error in " .. error.group .. ": ", color = "white" },
            {
                text = "View",
                color = "white",
                underlined = true,
                click_event = { action = "suggest_command", command = "/luahud errors " .. error.id },
                hover_event = { action = "show_text", value = { text = error.message } },
            },
        },
    })
end)
