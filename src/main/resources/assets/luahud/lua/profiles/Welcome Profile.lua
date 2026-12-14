lh.on("reload", function()
    lh.section({
        backgroundColor = 0,
    })

    lh.drawTexture("luahud:icon.png", { scale = 10, newLine = true })
    lh.draw("Thanks for installing LuaHUD, ")
    lh.draw(lh.player.name)
    lh.drawln("!")
    lh.drawln("Run '/luahud help' to visit the documentation")
    lh.drawln("Press H to open mod screen")
    lh.drawln("Press J to toggle this")
end)
