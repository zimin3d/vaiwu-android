#pragma once

#include "vaiwu/game/Rpg.hpp"
#include "vaiwu/game/Shop.hpp"
#include "vaiwu/game/VaiwuPet.hpp"

namespace vaiwu::android {

[[nodiscard]] inline bool applyEquipment(
    game::CharacterId character,
    game::RpgProgress& progress,
    int slot,
    int itemId)
{
    using namespace game;
    if (slot < 0 || slot >= kEquipSlotCount || itemId < -1 || itemId >= kEquipItemCount) {
        return false;
    }
    setEquipped(progress, static_cast<EquipSlot>(slot), itemId);
    normalizeRpg(character, progress);
    return progress.equipped[slot] == itemId;
}

/**
 * Returns the quantity of [item] currently owned by [pet] for display in the Shop.
 * Consumables live in `pet.consumableCount(id)`, while HP and MP potions live in `pet.rpg()`.
 */
[[nodiscard]] inline int shopItemCarriedCount(const game::VaiwuPet& pet, game::ShopItem item)
{
    using namespace game;
    const ShopItemInfo& info = shopItem(item);
    if (info.equip >= 0) {
        return 0;
    }
    if (info.potion) {
        return pet.rpg().potions;
    }
    if (info.mpPotion) {
        return pet.rpg().mpPotions;
    }
    return pet.consumableCount(static_cast<int>(item));
}

} // namespace vaiwu::android
