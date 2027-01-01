package app.karaage.wallpaper.scene

enum class KeyPath(val paths: List<String>, val components: Int) {
    POSITION(listOf("position"), 2),
    POSITION_X(listOf("position.x"), 1),
    POSITION_Y(listOf("position.y"), 1),
    Z_POSITION(listOf("zPosition"), 1),
    ANCHOR(listOf("anchorPoint"), 2),
    ANCHOR_X(listOf("anchorPoint.x"), 1),
    ANCHOR_Y(listOf("anchorPoint.y"), 1),
    BOUNDS(listOf("bounds"), 4),
    BOUNDS_ORIGIN(listOf("bounds.origin"), 2),
    BOUNDS_X(listOf("bounds.origin.x"), 1),
    BOUNDS_Y(listOf("bounds.origin.y"), 1),
    BOUNDS_SIZE(listOf("bounds.size"), 2),
    BOUNDS_WIDTH(listOf("bounds.size.width"), 1),
    BOUNDS_HEIGHT(listOf("bounds.size.height"), 1),
    OPACITY(listOf("opacity"), 1),
    HIDDEN(listOf("hidden"), 1),
    TRANSFORM(listOf("transform"), 16),
    TRANSLATION(listOf("transform.translation"), 2),
    TRANSLATION_X(listOf("transform.translation.x"), 1),
    TRANSLATION_Y(listOf("transform.translation.y"), 1),
    TRANSLATION_Z(listOf("transform.translation.z"), 1),
    SCALE(listOf("transform.scale", "transform.scale.xy"), 1),
    SCALE_X(listOf("transform.scale.x"), 1),
    SCALE_Y(listOf("transform.scale.y"), 1),
    ROTATION_X(listOf("transform.rotation.x"), 1),
    ROTATION_Y(listOf("transform.rotation.y"), 1),
    ROTATION_Z(listOf("transform.rotation.z", "transform.rotation"), 1),
    BACKGROUND_COLOR(listOf("backgroundColor"), 4),
    BORDER_COLOR(listOf("borderColor"), 4),
    BORDER_WIDTH(listOf("borderWidth"), 1),
    CORNER_RADIUS(listOf("cornerRadius"), 1),
    CONTENTS(listOf("contents"), 1),
    COLORS(listOf("colors"), 0),
    LOCATIONS(listOf("locations"), 0),
    START_POINT(listOf("startPoint"), 2),
    END_POINT(listOf("endPoint"), 2),
    EMITTER_POSITION(listOf("emitterPosition"), 2),
    EMITTER_SIZE(listOf("emitterSize"), 2),
    BIRTH_RATE(listOf("birthRate"), 1),
    ;

    val isColor: Boolean get() = this == BACKGROUND_COLOR || this == BORDER_COLOR

    companion object {
        private val index = entries.flatMap { key -> key.paths.map { it to key } }.toMap()
        fun of(path: String?): KeyPath? = index[path?.trim()]
    }
}
