package eu.kanade.presentation.library.components

import androidx.compose.foundation.pager.PagerState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryScrollableTabRow
import androidx.compose.material3.Tab
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import eu.kanade.presentation.category.visualName
import tachiyomi.domain.category.model.Category
import tachiyomi.presentation.core.components.material.TabText

import androidx.compose.material3.ScrollableTabRow
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color

@Composable
internal fun LibraryTabs(
    categories: List<Category>,
    pagerState: PagerState,
    getItemCountForCategory: (Category) -> Int?,
    onTabItemClick: (Int) -> Unit,
) {
    val currentPageIndex = pagerState.currentPage.coerceAtMost(categories.lastIndex)
    ScrollableTabRow(
        selectedTabIndex = currentPageIndex,
        edgePadding = 0.dp,
        indicator = {},
        divider = {},
    ) {
        categories.forEachIndexed { index, category ->
            val tint = androidx.compose.animation.animateColorAsState(
                if (currentPageIndex == index) MaterialTheme.colorScheme.primary.copy(alpha = .18f)
                else Color.Transparent,
                androidx.compose.animation.core.tween(180), label = "category",
            )
            Tab(
                selected = currentPageIndex == index,
                onClick = { onTabItemClick(index) },
                selectedContentColor = MaterialTheme.colorScheme.primary,
                unselectedContentColor = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier
                    .padding(horizontal = 4.dp, vertical = 3.dp)
                    .clip(CircleShape)
                    .background(tint.value),
                text = {
                    TabText(
                        text = category.visualName,
                        badgeCount = getItemCountForCategory(category),
                    )
                },
            )
        }
    }
}
