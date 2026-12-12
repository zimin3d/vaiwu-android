package su.neit.vaiwu.party

import android.graphics.Bitmap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import su.neit.vaiwu.Palette
import su.neit.vaiwu.R
import su.neit.vaiwu.VaiwuColors
import su.neit.vaiwu.VaiwuRadius
import su.neit.vaiwu.VaiwuSpacing
import su.neit.vaiwu.combat.elementColorArgb
import kotlin.math.roundToInt

/**
 * Specialty Armory & Weapon Upgrade panel inside [PartyBattleLobbyScreen].
 * Each heroine can only equip weapons matching her [PartyWeaponType], and any
 * owned weapon can be upgraded from Lv. 1 to Lv. 5 using coins.
 */
@Composable
internal fun PartyArmorySection(
    armory: PartyArmoryState,
    coins: Int,
    charNames: Array<String>,
    portraits: Map<Int, Bitmap>,
    initialHeroId: Int,
    onCraftWeapon: (String) -> Unit,
    onUpgradeWeapon: (String) -> Unit,
    onEquipWeapon: (Int, String) -> Unit,
) {
    var selectedHeroId by remember { mutableIntStateOf(initialHeroId.coerceIn(0, PartyBattleCatalog.heroSpecs.lastIndex)) }
    val heroSpec = PartyBattleCatalog.heroSpec(selectedHeroId)
    val equipped = armory.equippedWeaponFor(selectedHeroId)
    val classWeapons = remember(heroSpec.weaponType) {
        PartyWeaponCatalog.weaponsForType(heroSpec.weaponType)
    }

    Column(verticalArrangement = Arrangement.spacedBy(VaiwuSpacing.medium)) {
        // Header with balance
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.party_armory_subtitle),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(VaiwuSpacing.small))
            Surface(
                shape = RoundedCornerShape(VaiwuRadius.chip),
                color = Color(Palette.SurfaceVariant),
                border = BorderStroke(1.dp, VaiwuColors.accent),
            ) {
                Text(
                    text = stringResource(R.string.party_armory_coins, coins),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = VaiwuColors.accent,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                )
            }
        }

        // 8-heroine selector grid (2 rows x 4)
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            PartyBattleCatalog.heroSpecs.chunked(4).forEach { rowSpecs ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    for (spec in rowSpecs) {
                        val isSelected = spec.characterId == selectedHeroId
                        val elemColor = Color(elementColorArgb(spec.element))
                        val heroEq = armory.equippedWeaponFor(spec.characterId)
                        Surface(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { selectedHeroId = spec.characterId },
                            shape = RoundedCornerShape(10.dp),
                            color = if (isSelected) elemColor.copy(alpha = 0.24f) else MaterialTheme.colorScheme.surface,
                            border = BorderStroke(
                                if (isSelected) 2.dp else 1.dp,
                                if (isSelected) elemColor else MaterialTheme.colorScheme.outline,
                            ),
                        ) {
                            Column(
                                modifier = Modifier.padding(5.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                val bmp = portraits[spec.characterId]
                                if (bmp != null) {
                                    Image(
                                        bitmap = bmp.asImageBitmap(),
                                        contentDescription = null,
                                        contentScale = ContentScale.Fit,
                                        modifier = Modifier.size(32.dp),
                                    )
                                }
                                Text(
                                    text = charNames.getOrElse(spec.characterId) { spec.slug },
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = stringResource(
                                        R.string.party_armory_type_lv,
                                        stringResource(spec.weaponType.nameRes),
                                        heroEq.level,
                                    ),
                                    fontSize = 8.sp,
                                    color = elemColor,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }
        }

        // Selected heroine specialty banner
        val elemColor = Color(elementColorArgb(heroSpec.element))
        Surface(
            shape = MaterialTheme.shapes.medium,
            color = Color(Palette.SurfaceVariant),
            border = BorderStroke(1.dp, elemColor.copy(alpha = 0.7f)),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(VaiwuSpacing.medium),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(VaiwuSpacing.small),
            ) {
                Image(
                    painter = painterResource(heroSpec.weaponType.iconRes),
                    contentDescription = null,
                    modifier = Modifier.size(34.dp),
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(
                            R.string.party_armory_hero_header,
                            charNames.getOrElse(heroSpec.characterId) { heroSpec.slug },
                            stringResource(heroSpec.roleLabelRes),
                        ),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = stringResource(
                            R.string.party_armory_class_weapon,
                            stringResource(heroSpec.weaponType.nameRes),
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = elemColor,
                    )
                }
            }
        }

        // Class-specific weapons list
        Column(verticalArrangement = Arrangement.spacedBy(VaiwuSpacing.small)) {
            for (weapon in classWeapons) {
                val owned = armory.isOwned(weapon.id)
                val level = if (owned) armory.levelOf(weapon.id) else 1
                val isEquipped = equipped.weapon.id == weapon.id
                val stats = weapon.statsAtLevel(level)
                val upgradeCost = weapon.upgradeCost(level)
                val rarityColor = Color(weapon.rarity.colorArgb)

                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.medium,
                    colors = CardDefaults.cardColors(
                        containerColor = if (isEquipped) {
                            Color(Palette.SurfaceVariant)
                        } else {
                            MaterialTheme.colorScheme.surface
                        },
                    ),
                    border = BorderStroke(
                        if (isEquipped) 2.dp else 1.dp,
                        if (isEquipped) rarityColor else MaterialTheme.colorScheme.outline,
                    ),
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(VaiwuSpacing.medium),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Image(
                                painter = painterResource(weapon.iconRes),
                                contentDescription = null,
                                modifier = Modifier.size(40.dp),
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = stringResource(weapon.nameRes),
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = rarityColor,
                                )
                                Text(
                                    text = formatWeaponStatsLine(stats),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Surface(
                                shape = RoundedCornerShape(VaiwuRadius.chip),
                                color = rarityColor.copy(alpha = 0.18f),
                                border = BorderStroke(1.dp, rarityColor),
                            ) {
                                Text(
                                    text = when {
                                        !owned -> stringResource(R.string.party_armory_locked)
                                        level >= PartyWeaponCatalog.MAX_WEAPON_LEVEL -> stringResource(R.string.party_armory_max_lv)
                                        else -> stringResource(R.string.party_armory_lv_badge, level, PartyWeaponCatalog.MAX_WEAPON_LEVEL)
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = rarityColor,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                )
                            }
                        }

                        // Action buttons: Forge / Equip / Upgrade
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            if (!owned) {
                                Button(
                                    onClick = { onCraftWeapon(weapon.id) },
                                    enabled = coins >= weapon.craftPrice,
                                    modifier = Modifier.fillMaxWidth().height(38.dp),
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                    colors = ButtonDefaults.buttonColors(containerColor = rarityColor, contentColor = Color(0xFF140D26L)),
                                ) {
                                    Text(
                                        text = stringResource(R.string.party_armory_craft_btn, weapon.craftPrice),
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 12.sp,
                                    )
                                }
                            } else {
                                if (isEquipped) {
                                    Surface(
                                        shape = RoundedCornerShape(8.dp),
                                        color = Color(Palette.Secondary).copy(alpha = 0.22f),
                                        border = BorderStroke(1.dp, Color(Palette.Secondary)),
                                    ) {
                                        Text(
                                            text = stringResource(R.string.party_armory_equipped),
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = Color(Palette.Secondary),
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                                        )
                                    }
                                } else {
                                    OutlinedButton(
                                        onClick = { onEquipWeapon(selectedHeroId, weapon.id) },
                                        modifier = Modifier.height(36.dp),
                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 2.dp),
                                    ) {
                                        Text(
                                            text = stringResource(R.string.party_armory_equip_btn),
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Bold,
                                        )
                                    }
                                }

                                if (level < PartyWeaponCatalog.MAX_WEAPON_LEVEL) {
                                    Button(
                                        onClick = { onUpgradeWeapon(weapon.id) },
                                        enabled = coins >= upgradeCost,
                                        modifier = Modifier.weight(1f).height(36.dp),
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp),
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = Color(Palette.Primary),
                                            contentColor = Color.White,
                                        ),
                                    ) {
                                        Text(
                                            text = stringResource(
                                                R.string.party_armory_upgrade_btn,
                                                level + 1,
                                                upgradeCost,
                                            ),
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun formatWeaponStatsLine(stats: PartyWeaponStats): String {
    val parts = mutableListOf<String>()
    if (stats.atk > 0) parts.add("ATK +${stats.atk}")
    if (stats.hp > 0) parts.add("HP +${stats.hp}")
    if (stats.def > 0) parts.add("DEF +${stats.def}")
    if (stats.agi > 0f) parts.add("AGI +${(stats.agi * 100f).roundToInt()}%")
    if (stats.superBonusPct > 0f) {
        parts.add(stringResource(R.string.party_armory_stat_ult, stats.superBonusPct.roundToInt()))
    }
    if (stats.healBonusPct > 0f) {
        parts.add(stringResource(R.string.party_armory_stat_heal, stats.healBonusPct.roundToInt()))
    }
    return parts.joinToString(" · ")
}
