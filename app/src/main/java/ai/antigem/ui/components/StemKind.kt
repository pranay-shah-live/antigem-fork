package ai.antigem.ui.components

/** STEM block kinds kept for markdown parsing; offline rendering bundle is removed in Antigem Lite. */
enum class StemKind(val label: String, val lang: String, val interactive: Boolean) {
    SMILES("MOLECULE", "smiles", false),
    FUNCTION_PLOT("FUNCTION PLOT", "functionplot", true),
    JSXGRAPH("GEOMETRY", "jsxgraph", true),
    MATTER("SIMULATION", "matter", true),
    TIKZ("TIKZ", "tikz", false);

    companion object {
        fun fromLang(lang: String): StemKind? = when (lang.trim().lowercase()) {
            "smiles" -> SMILES
            "functionplot", "function-plot", "function_plot" -> FUNCTION_PLOT
            "jsxgraph" -> JSXGRAPH
            "matter", "matterjs", "matter-js", "matter.js" -> MATTER
            "tikz", "circuitikz", "tikzpicture" -> TIKZ
            else -> null
        }
    }
}
