package dev.lciszewski27.whereismymoney.ui.settings.pages

import android.content.res.Resources
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.ui.draw.shadow
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mikepenz.aboutlibraries.Libs
import com.mikepenz.aboutlibraries.util.withContext as withAboutLibrariesJson
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import compose.icons.SimpleIcons
import compose.icons.simpleicons.Github
import dev.lciszewski27.whereismymoney.BuildConfig
import dev.lciszewski27.whereismymoney.domain.model.Contributor
import dev.lciszewski27.whereismymoney.ui.settings.SettingsPage
import dev.lciszewski27.whereismymoney.ui.settings.SettingsUiEvent
import dev.lciszewski27.whereismymoney.ui.theme.LocalAnimationsEnabled
import dev.lciszewski27.whereismymoney.ui.theme.MoneySpacing
import dev.lciszewski27.whereismymoney.ui.theme.WhereIsMyMoneyTheme
import kotlinx.serialization.json.Json
import kotlin.time.Duration.Companion.milliseconds

@Composable
internal fun AboutSettingsPage(
    onEvent: (SettingsUiEvent) -> Unit,
    onNavigate: (SettingsPage) -> Unit
) {
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    var contributors by remember { mutableStateOf<List<Contributor>>(emptyList()) }
    // License count is read off the main thread: the generated data may be
    // large, and `build()` throws when it is missing — never crash the page.
    var libsCount by remember { mutableStateOf<Int?>(null) }

    // LocalResources is configuration-aware: it changes when locale/density
    // do, so the raw JSON is re-read instead of keeping stale strings.
    val resources = LocalResources.current
    LaunchedEffect(resources) {
        contributors = loadContributors(resources)
    }
    LaunchedEffect(context.applicationContext) {
        val appContext = context.applicationContext
        libsCount = withContext(Dispatchers.IO) {
            runCatching {
                Libs.Builder().withAboutLibrariesJson(appContext).build().libraries.size
            }.getOrNull()
        }
    }

    AboutSettingsPageContent(
        contributors = contributors,
        libsCount = libsCount,
        onContributorClick = { contributor ->
            if (contributor.githubUrl.isNotBlank()) {
                uriHandler.openUri(contributor.githubUrl)
            }
        },
        onNavigateToLicenses = { onNavigate(SettingsPage.LICENSES) }
    )
}

@Composable
private fun AboutSettingsPageContent(
    contributors: List<Contributor>,
    libsCount: Int?,
    onContributorClick: (Contributor) -> Unit,
    onNavigateToLicenses: () -> Unit
) {
    val animationsEnabled = LocalAnimationsEnabled.current
    val versionName = BuildConfig.VERSION_NAME

    val context = LocalContext.current

    val uriHandler = LocalUriHandler.current

    data class LinkItem(val name: String, val link: String, val icon: ImageVector)

    val Buttons = listOf(
        LinkItem(
            name = "Github",
            link = "https://github.com/lciszewski27/where-is-my-money",
            icon = SimpleIcons.Github
        ),
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = MoneySpacing.md),
        verticalArrangement = Arrangement.spacedBy(MoneySpacing.xxl)
    ) {
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(MoneySpacing.md))
                .background(color = MaterialTheme.colorScheme.surfaceContainer)

        ) {
            // ── App Info ────────────────────────────────────────
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = MoneySpacing.xxl),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(MoneySpacing.xs)
            ) {
                Box(
                    modifier = Modifier
                        .shadow(
                            elevation = 6.dp,
                            shape = RoundedCornerShape(28.dp),
                            clip = false
                        )
                        .clip(RoundedCornerShape(28.dp))
                ) {
                    // The real launcher icon, loaded the way the launcher
                    // loads it (PackageManager composes the adaptive
                    // layers). painterResource cannot be used here: the
                    // mipmap resolves to an adaptive-icon XML, which
                    // crashes it with "Only VectorDrawables and rasterized
                    // asset types are supported".
                    val appIcon = remember(context.applicationContext) {
                        loadLauncherIcon(context.applicationContext)
                    }
                    if (appIcon != null) {
                        Image(
                            bitmap = appIcon.asImageBitmap(),
                            contentDescription = "App icon",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.size(112.dp)
                        )
                    } else {
                        // Fallback: the bundled raster foreground, always present.
                        Image(
                            painter = painterResource(
                                id = dev.lciszewski27.whereismymoney.R.mipmap.ic_launcher_foreground
                            ),
                            contentDescription = "App icon",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.size(112.dp)
                        )
                    }
                }
                Spacer(Modifier.height(MoneySpacing.sm))
                Text(
                    text = "Where is my money?",
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Black,
                    color = MaterialTheme.colorScheme.primary
                )
                Text(
                    text = "Every debt, settled. Track what you owe\nand what you're owed — offline, always.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center
                )
                // Version pill instead of a bare label line.
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    modifier = Modifier.padding(top = MoneySpacing.xs)
                ) {
                    Text(
                        text = "Version $versionName",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(
                            horizontal = MoneySpacing.md,
                            vertical = MoneySpacing.xxs
                        )
                    )
                }
                HorizontalDivider(
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                    modifier = Modifier.padding(
                        horizontal = MoneySpacing.md,
                        vertical = MoneySpacing.md
                    )
                )
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(
                        8.dp,
                        Alignment.CenterHorizontally
                    ),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Buttons.forEach { button ->
                        LinkButton(name = button.name, onClick = {
                            if (button.link.isNotBlank()) {
                                uriHandler.openUri(button.link)
                            }
                        }, icon = button.icon)
                    }
                }
            }
        }

        if (contributors.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(200.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(
                        Icons.Outlined.FavoriteBorder, contentDescription = null,
                        modifier = Modifier.size(64.dp),
                        tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)
                    )
                    Spacer(Modifier.height(MoneySpacing.sm))
                    Text(
                        "Loading contributors...",
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        } else {
            // ── Header ──────────────────────────────────────────
            Column(
                modifier = Modifier
                    .fillMaxWidth(),
                horizontalAlignment = Alignment.Start

            ) {
                Icon(
                    Icons.Filled.Favorite, contentDescription = null,
                    modifier = Modifier.size(40.dp),
                    tint = MaterialTheme.colorScheme.primary
                )
                Spacer(Modifier.height(MoneySpacing.sm))
                Text(
                    text = if (contributors.size == 1) "The person behind the project"
                    else "${contributors.size} people behind the project",
                    style = MaterialTheme.typography.displaySmall,
                    fontWeight = FontWeight.ExtraBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    lineHeight = 36.sp
                )
            }

            // ── Contributor Cards ─────────────────────────────────
            val numberContributors = contributors.size
            val isPreview = LocalInspectionMode.current
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                contributors.forEachIndexed { index, contributor ->
                    var visible by remember { mutableStateOf(isPreview) }
                    LaunchedEffect(Unit) {
                        if (!isPreview) {
                            kotlinx.coroutines.delay((index * 50).milliseconds)
                            visible = true
                        }
                    }

                    AnimatedVisibility(
                        visible = visible,
                        enter = if (animationsEnabled) {
                            fadeIn(animationSpec = spring(stiffness = Spring.StiffnessLow)) +
                                    slideInVertically(
                                        initialOffsetY = { it / 2 },
                                        animationSpec = spring(
                                            dampingRatio = Spring.DampingRatioLowBouncy,
                                            stiffness = Spring.StiffnessLow
                                        )
                                    )
                        } else EnterTransition.None
                    ) {
                        ContributorCard(
                            contributor = contributor,
                            index = index,
                            count = numberContributors,
                            onClick = { onContributorClick(contributor) }
                        )
                    }
                }
            }

            Spacer(Modifier.height(MoneySpacing.xl))
        }
        // ── Open source section: label kept tight to its card ────
        Column(verticalArrangement = Arrangement.spacedBy(MoneySpacing.xs)) {
            Text(
                "Also great open source software",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(horizontal = MoneySpacing.sm),
            )
            // ── Open Source Licenses link (always reachable) ────────
            LicensesLinkCard(
                libsCount = libsCount,
                onClick = onNavigateToLicenses,
            )
        }

        Spacer(Modifier.height(MoneySpacing.xl))
    }
}

/**
 * M3 Expressive entry point to the build-time generated open source licenses.
 */
@Composable
private fun LicensesLinkCard(
    libsCount: Int?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val animationsEnabled = LocalAnimationsEnabled.current
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    // M3 Expressive: corners ease tighter under the finger.
    val cardCorner by animateDpAsState(
        targetValue = if (pressed && animationsEnabled) MoneySpacing.xs else MoneySpacing.md,
        animationSpec = spring(dampingRatio = 0.7f, stiffness = 500f),
        label = "licenses_corner",
    )
    Box(
        modifier = modifier
            .fillMaxWidth()
            .clickable(
                interactionSource = interactionSource,
                indication = androidx.compose.material3.ripple(),
                onClick = onClick
            )
            .clip(RoundedCornerShape(cardCorner))
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .padding(horizontal = MoneySpacing.md, vertical = MoneySpacing.md)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Filled.Description,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(24.dp)
            )
            Spacer(Modifier.width(MoneySpacing.sm))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Open Source Licenses",
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium
                )
                Text(
                    text = libsCount?.let { "This app uses $it open source libraries" }
                        ?: "Licenses of the app's open source dependencies",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Icon(
                imageVector = Icons.Filled.ChevronRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

private val avatarBackgrounds = listOf(
    0xFF1A6B52, 0xFF4A6FA5, 0xFF7B52AB, 0xFFC43E00,
    0xFF00897B, 0xFF5C6BC0, 0xFFAD1457, 0xFF00695C,
    0xFF4527A0, 0xFF283593, 0xFF2E7D32, 0xFFE65100
)

private val contributorJson = Json { ignoreUnknownKeys = true }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ContributorCard(
    contributor: Contributor,
    onClick: () -> Unit,
    index: Int,
    count: Int,
    modifier: Modifier = Modifier
) {
    SegmentedListItem(
        onClick = onClick,
        modifier = modifier.fillMaxWidth(),
        shapes = ListItemDefaults.segmentedShapes(
            index = index,
            count = count
        ),
        colors = ListItemDefaults.colors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
        ),
        content = {
            Text(
                text = contributor.name,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Medium
            )
        },
        supportingContent = {
            Text(
                text = contributor.role,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        },
        leadingContent = {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center
            ) {
                ContributorAvatar(
                    name = contributor.name,
                    imageDrawable = contributor.imageDrawable,
                    size = 64.dp
                )
            }
        },
    )

}


@Composable
private fun ContributorAvatar(
    name: String,
    imageDrawable: String,
    modifier: Modifier = Modifier,
    size: Dp = 56.dp
) {
    val initial = name.firstOrNull()?.uppercase() ?: "?"
    val bgColor =
        // floorMod: abs(Int.MIN_VALUE) stays negative and would index out of bounds.
        Color(
            avatarBackgrounds[
                Math.floorMod(name.hashCode().toLong(), avatarBackgrounds.size.toLong()).toInt()
            ]
        )

    // Resolve the bundled picture by resource name. No network, no loading
    // state: the image is packaged with the APK.
    val resources = LocalResources.current
    val avatarId = remember(imageDrawable, resources) {
        if (imageDrawable.isBlank()) 0
        else resources.getIdentifier(imageDrawable, "drawable", "dev.lciszewski27.whereismymoney")
    }
    val painter = if (avatarId != 0) painterResource(id = avatarId) else null

    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(bgColor),
        contentAlignment = Alignment.Center
    ) {
        if (painter != null) {
            Image(
                painter = painter,
                contentDescription = name,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(size)
                    .clip(CircleShape)
            )
        } else {
            Text(
                text = initial,
                color = Color.White,
                fontWeight = FontWeight.Bold,
                fontSize = (size.value * 0.45).sp
            )
        }
    }
}

@Composable
private fun LinkButton(
    name: String,
    icon: ImageVector,
    onClick: () -> Unit
) {
    // M3 Expressive: squishy pill that eases its corners while pressed.
    val animationsEnabled = LocalAnimationsEnabled.current
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val cornerRadius by animateDpAsState(
        targetValue = if (pressed && animationsEnabled) 10.dp else 18.dp,
        animationSpec = spring(dampingRatio = 0.6f, stiffness = 500f),
        label = "link_corner",
    )

    Surface(
        shape = RoundedCornerShape(cornerRadius),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        contentColor = MaterialTheme.colorScheme.onSurface,
        modifier = Modifier
            .clickable(
                interactionSource = interactionSource,
                indication = androidx.compose.material3.ripple()
            ) {
                onClick()
            }
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(MoneySpacing.xs),
            modifier = Modifier.padding(
                horizontal = MoneySpacing.md,
                vertical = MoneySpacing.xs
            )
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = name,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}

/**
 * The app's launcher icon as a composed bitmap, exactly as the launcher
 * shows it (adaptive background + foreground, rounded by the launcher
 * mask). Returns null when [PackageManager] cannot provide one, in which
 * case the caller falls back to a bundled raster.
 */
private fun loadLauncherIcon(appContext: android.content.Context): android.graphics.Bitmap? =
    runCatching {
        val drawable = appContext.packageManager.getApplicationIcon(appContext.packageName)
        val size = maxOf(drawable.intrinsicWidth, drawable.intrinsicHeight)
            .coerceAtLeast(1)
        val bitmap = android.graphics.Bitmap.createBitmap(
            size, size, android.graphics.Bitmap.Config.ARGB_8888
        )
        val canvas = android.graphics.Canvas(bitmap)
        drawable.setBounds(0, 0, size, size)
        drawable.draw(canvas)
        bitmap
    }.getOrNull()

private fun loadContributors(resources: Resources): List<Contributor> {
    return try {
        val jsonString = resources.openRawResource(
            dev.lciszewski27.whereismymoney.R.raw.contributors
        ).bufferedReader().use { it.readText() }
        contributorJson.decodeFromString<List<Contributor>>(jsonString)
    } catch (e: Exception) {
        e.printStackTrace()
        emptyList()
    }
}

@Preview(showBackground = true)
@Composable
private fun AboutSettingsPagePreview() {
    val sampleContributors = listOf(
        Contributor(name = "Łukasz", role = "Lead Developer"),
        Contributor(name = "Android Dev", role = "Contributor"),
        Contributor(name = "Designer", role = "UI/UX")
    )
    WhereIsMyMoneyTheme {
        AboutSettingsPageContent(
            contributors = sampleContributors,
            libsCount = 42,
            onContributorClick = {},
            onNavigateToLicenses = {}
        )
    }
}
