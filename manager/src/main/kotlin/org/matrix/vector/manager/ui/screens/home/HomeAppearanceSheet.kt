package org.matrix.vector.manager.ui.screens.home

import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BubbleChart
import androidx.compose.material.icons.rounded.Dashboard
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.OpenInBrowser
import androidx.compose.material.icons.rounded.Reorder
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.matrix.vector.manager.R
import org.matrix.vector.manager.di.ServiceLocator
import org.matrix.vector.ui.navigation.LocalNavigator
import org.matrix.vector.ui.ChoiceRow
import org.matrix.vector.ui.R as UiR
import org.matrix.vector.ui.SheetAction
import org.matrix.vector.ui.SheetHeading
import org.matrix.vector.ui.ToggleRow
import org.matrix.vector.ui.appearance.AppearanceSheet
import org.matrix.vector.ui.net.DohSettingSection

/**
 * How this screen looks, edited from this screen.
 *
 * Delegates the shared Theme, Colour, AMOLED, and Ambience sections to [AppearanceSheet] and
 * appends the Vector-specific Home activity, Navigation, and Network/Links controls.
 */
@Composable
fun HomeAppearanceSheet(onDismiss: () -> Unit) {
    val settings = ServiceLocator.settings
    val navigator = LocalNavigator.current
    val floating by settings.floatingNav.collectAsStateWithLifecycle()
    val contributorOrder by settings.contributorOrder.collectAsStateWithLifecycle()
    val windowMonths by settings.activityWindowMonths.collectAsStateWithLifecycle()
    val openExternally by settings.openLinksExternally.collectAsStateWithLifecycle()

    AppearanceSheet(settings = settings, onDismiss = onDismiss) {
        HorizontalDivider(Modifier.padding(vertical = 8.dp))

        SheetHeading(stringResource(R.string.settings_activity), Icons.Rounded.History)
        ChoiceRow {
            // Zero is "as far back as there is", last because it is the widest.
            listOf(1, 3, 6, 12, 0).forEach { months ->
                FilterChip(
                    selected = windowMonths == months,
                    onClick = { settings.setActivityWindowMonths(months) },
                    label = {
                        Text(
                            if (months == 0) {
                                stringResource(R.string.settings_window_all)
                            } else {
                                pluralStringResource(
                                    R.plurals.settings_window_months,
                                    months,
                                    months,
                                )
                            }
                        )
                    },
                )
            }
        }
        ChoiceRow {
            ContributorOrder.entries.forEach { option ->
                FilterChip(
                    selected = ContributorOrder.from(contributorOrder) == option,
                    onClick = { settings.setContributorOrder(option.key) },
                    label = { Text(stringResource(option.labelRes)) },
                )
            }
        }

        HorizontalDivider(Modifier.padding(vertical = 8.dp))

        SheetHeading(stringResource(R.string.settings_navigation), Icons.Rounded.Dashboard)
        ToggleRow(
            title = stringResource(R.string.settings_floating_nav),
            icon = Icons.Rounded.BubbleChart,
            subtitle = stringResource(R.string.settings_floating_nav_summary),
            checked = floating,
            onCheckedChange = settings::setFloatingNav,
        )
        SheetAction(
            title = stringResource(UiR.string.settings_rearrange_panels),
            icon = Icons.Rounded.Reorder,
            onClick = {
                navigator.editingPanels = true
                onDismiss()
            },
            subtitle = stringResource(UiR.string.settings_rearrange_panels_summary),
        )

        HorizontalDivider(Modifier.padding(vertical = 8.dp))

        DohSettingSection(settings, ServiceLocator.dns.status, ServiceLocator.dns::retry)

        ToggleRow(
            title = stringResource(R.string.settings_open_externally),
            icon = Icons.Rounded.OpenInBrowser,
            subtitle = stringResource(R.string.settings_open_externally_summary),
            checked = openExternally,
            onCheckedChange = settings::setOpenLinksExternally,
        )
    }
}
