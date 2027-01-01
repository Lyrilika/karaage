package app.karaage.wallpaper

import app.karaage.wallpaper.format.CamlParser
import app.karaage.wallpaper.scene.CamlDocument

object Fixtures {
    fun caml(
        body: String = "",
        states: String = "",
        transitions: String = "",
        attributes: String = "",
        style: String = "",
    ) = """
        <?xml version="1.0" encoding="UTF-8"?>
        <caml xmlns="http://www.apple.com/CoreAnimation/1.0">
          <CALayer id="root" name="Root" bounds="0 0 100 200" position="50 100" $attributes>
            $style
            <sublayers>$body</sublayers>
            <states>$states</states>
            <stateTransitions>$transitions</stateTransitions>
          </CALayer>
        </caml>
    """.trimIndent()

    fun parse(text: String): CamlDocument = CamlParser.parse(text.byteInputStream())

    fun state(name: String, vararg values: Triple<String, String, Number>) =
        "<LKState name=\"$name\"><elements>" + values.joinToString("") { (id, key, value) ->
            "<LKStateSetValue targetId=\"$id\" keyPath=\"$key\"><value type=\"real\" value=\"$value\"/></LKStateSetValue>"
        } + "</elements></LKState>"

    const val BOX = """<CALayer id="box" name="Box" bounds="0 0 10 20" position="30 40"/>"""
}
