package app.dancebooth

/** Dance styles and scenes. Every routine is described as an original one, not a copy of any real choreography. */
object Choices {
    data class Item(val name: String, val prompt: String)

    val dances = listOf(
        Item("Pop", "an original high-energy pop routine with sharp arm hits, shoulder pops, hip sways and a quick spin"),
        Item("Hip-hop", "an original hip-hop groove with bouncy two-steps, body rolls, arm swings and confident head nods"),
        Item("Reggaeton", "an original reggaeton routine with bouncy hip movement, side steps, arm swings and playful turns"),
        Item("Salsa", "original solo salsa shines with quick forward and back basic steps, hip motion, arm styling and turns"),
        Item("Bachata", "original solo bachata with side-to-side four-count steps, a hip pop on every fourth beat and smooth arm styling"),
        Item("Cumbia", "original cumbia with relaxed side steps, a gentle shoulder and hip sway and circling turns"),
        Item("Merengue", "original merengue with quick marching steps in place, hip motion and turns"),
        Item("K-pop style", "an original idol-style routine with crisp, precise arm angles, sharp footwork and a finishing pose"),
        Item("Disco", "an original disco routine with pointing up and down, side steps, rolling arms and a twirl"),
        Item("Breakdance", "original breaking with toprock steps, footwork close to the floor and a freeze pose"),
        Item("Ballet", "graceful original ballet with pliés, an arabesque, a pirouette and flowing arms"),
        Item("Line dance", "an original country line dance with grapevines, heel taps, kicks and claps"),
        Item("Freestyle", "a carefree original freestyle with bouncing, waving arms, spins and laughter"),
    )

    /** prompt == null keeps the photo's own background. */
    data class Scene(val name: String, val prompt: String?)

    const val CUSTOM = "Describe my own…"

    val scenes = listOf(
        Scene("Dance studio", "a bright dance studio with wooden floors and wall mirrors"),
        Scene("Neon nightclub", "a nightclub dance floor with colorful neon lights and haze"),
        Scene("Concert stage", "a big concert stage with spotlights and a cheering crowd in the dark"),
        Scene("Beach at sunset", "a sandy beach at golden sunset with gentle waves"),
        Scene("City street at night", "a lively city street at night with glowing shop signs"),
        Scene("Rooftop", "a city rooftop at dusk with the skyline behind"),
        Scene("Park", "a green park on a sunny day with trees"),
        Scene("Living room", "a cozy living room with warm lamps"),
        Scene("Fiesta", "a festive outdoor party with string lights and colorful decorations"),
        Scene("Keep the photo's background", null),
        Scene(CUSTOM, ""),
    )
}
