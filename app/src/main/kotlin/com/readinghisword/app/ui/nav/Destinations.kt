package com.readinghisword.app.ui.nav

import androidx.annotation.StringRes
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Star
import androidx.compose.ui.graphics.vector.ImageVector
import com.readinghisword.app.R

/** The five top-level destinations (docs/kit/06-UI-SPEC.md), labeled with the site's own strings. */
enum class Destination(@StringRes val label: Int, val icon: ImageVector) {
    Today(R.string.site_t_plan, Icons.Filled.Home),
    Lessons(R.string.site_lessons, Icons.Filled.List),
    Bible(R.string.site_t_study, Icons.Filled.Star),
    Notes(R.string.site_t_notes, Icons.Filled.Edit),
    More(R.string.site_t_more, Icons.Filled.Menu),
}
