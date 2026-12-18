package id.madko.madtools.ui.navigation

import id.madko.madtools.model.ToolId

sealed class Screen(val route: String) {
    data object Main : Screen("main")
    data object Workspace : Screen("workspace/{toolId}") {
        fun createRoute(toolId: ToolId) = "workspace/${toolId.routeKey}"
    }
}
