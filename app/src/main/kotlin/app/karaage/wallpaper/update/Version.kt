package app.karaage.wallpaper.update

data class Version(val major: Int, val minor: Int, val patch: Int) : Comparable<Version> {
    override fun compareTo(other: Version): Int = compareValuesBy(this, other, Version::major, Version::minor, Version::patch)

    override fun toString(): String = "$major.$minor.$patch"

    companion object {
        private val PATTERN = Regex("""v?(\d{1,6})\.(\d{1,6})\.(\d{1,6})""")

        fun parse(text: String): Version? = PATTERN.matchEntire(text)?.destructured?.let { (major, minor, patch) ->
            Version(major.toInt(), minor.toInt(), patch.toInt())
        }
    }
}
