package id.madko.madtools.ui.navigation

import id.madko.madtools.model.ToolId

sealed class Screen(val route: String) {
    data object Home : Screen("home")
    data object Tools : Screen("tools?focusSearch={focusSearch}") {
        fun createRoute(focusSearch: Boolean = false) = "tools?focusSearch=$focusSearch"
    }
    data object Files : Screen("files")
    data object Workspace : Screen("workspace/{toolId}") {
        fun createRoute(toolId: ToolId) = "workspace/${toolId.routeKey}"
    }
}
