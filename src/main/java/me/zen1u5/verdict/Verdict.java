
package me.zen1u5.verdict;

import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Arrow;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityShootBowEvent;
import org.bukkit.event.entity.EntityToggleGlideEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerItemHeldEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import org.bukkit.event.player.PlayerToggleSprintEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.CrossbowMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public final class Verdict extends JavaPlugin implements Listener {

    private NamespacedKey verdictKey;
    private NamespacedKey slowKey;

    private final Map<UUID, Long> cooldowns = new HashMap<>();

    private static final long COOLDOWN = 90_000L;
    private static final int RECOVERY_TICKS = 100;
    private static final double MAX_RANGE = 100.0;

    @Override
    public void onEnable() {
        verdictKey = new NamespacedKey(this, "verdict");
        slowKey = new NamespacedKey(this, "verdict_slow");

        loadCooldowns();

        getServer().getPluginManager().registerEvents(this, this);

        if (getCommand("verdict") != null) {
            getCommand("verdict").setExecutor(this);
        } else {
            getLogger().severe("Command 'verdict' is missing from plugin.yml!");
        }

        for (Player player : getServer().getOnlinePlayers()) {
            updateRestrictions(player);
        }

        getLogger().info("Verdict enabled!");
    }

    @Override
    public void onDisable() {
        saveCooldowns();

        for (Player player : getServer().getOnlinePlayers()) {
            removeSlow(player);
        }
    }

    // Creates the Verdict crossbow.
    private ItemStack createVerdict() {
        ItemStack item = new ItemStack(Material.CROSSBOW);
        CrossbowMeta meta = (CrossbowMeta) item.getItemMeta();

        meta.setDisplayName("§4§lVERDICT");

        meta.setLore(List.of(
                "§7§oAn ancient weapon forged through a forbidden pact.",
                "§7§oIts judgment cannot be escaped.",
                "§r",
                "§c§o\"One shot. One judgment. No second chances.\"",
                "§7§oCommissioned by Grand. Claimed by the Abyss.",
                "§8§m━━━━━━━━━━━━━━━━━━━━━━━━",
                "§c✥  One shot §7(Normal damage)",
                "§c➶  Range: §4100 §7Blocks",
                "§c◷  Cooldown: §790s",
                "§c⟳  Recovery: §75s",
                "§c➤  No Elytra While Held",
                "§c♟  -15% Movement Speed",
                "§c⊗  Sprinting Disabled",
                "§8§m━━━━━━━━━━━━━━━━━━━━━━━━"
        ));

        meta.getPersistentDataContainer().set(
                verdictKey,
                PersistentDataType.BYTE,
                (byte) 1
        );

        item.setItemMeta(meta);
        return item;
    }

    // Checks whether an item is Verdict.
    private boolean isVerdict(ItemStack item) {
        return item != null
                && item.getType() == Material.CROSSBOW
                && item.hasItemMeta()
                && item.getItemMeta()
                .getPersistentDataContainer()
                .has(verdictKey, PersistentDataType.BYTE);
    }

    // Checks both hands.
    private boolean holdingVerdict(Player player) {
        return isVerdict(player.getInventory().getItemInMainHand())
                || isVerdict(player.getInventory().getItemInOffHand());
    }

    // /verdict command.
    @Override
    public boolean onCommand(
            CommandSender sender,
            Command command,
            String label,
            String[] args
    ) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage("Players only.");
            return true;
        }

        if (!player.hasPermission("verdict.admin")) {
            player.sendMessage("§cYou don't have permission.");
            return true;
        }

        Map<Integer, ItemStack> leftover =
                player.getInventory().addItem(createVerdict());

        leftover.values().forEach(item ->
                player.getWorld().dropItemNaturally(
                        player.getLocation(), item
                )
        );

        player.sendMessage("§4§lVERDICT §7has been delivered.");
        return true;
    }

    // Handles firing and cooldown.
    @EventHandler
    public void onShoot(EntityShootBowEvent event) {
        if (!(event.getEntity() instanceof Player player)
                || !isVerdict(event.getBow())) {
            return;
        }

        UUID id = player.getUniqueId();
        long now = System.currentTimeMillis();

        if (cooldowns.getOrDefault(id, 0L) > now) {
            event.setCancelled(true);

            long remaining =
                    cooldowns.get(id) - now;

            player.sendMessage(
                    "§cVerdict recharging: §f"
                            + ((remaining + 999) / 1000)
                            + "s"
            );
            return;
        }

        if (!(event.getProjectile() instanceof Arrow arrow)) {
            event.setCancelled(true);
            return;
        }

        // Preserve normal Minecraft arrow damage.
        cooldowns.put(id, now + COOLDOWN);
        saveCooldowns();

        // Five-second crossbow recovery indicator.
        player.setCooldown(Material.CROSSBOW, RECOVERY_TICKS);

        // Measure range from the arrow's firing position.
        var origin = arrow.getLocation().clone();

        getServer().getScheduler().runTaskTimer(this, task -> {
            if (!arrow.isValid() || arrow.isDead()) {
                task.cancel();
                return;
            }

            if (arrow.getLocation().distanceSquared(origin)
                    >= MAX_RANGE * MAX_RANGE) {
                arrow.remove();
                task.cancel();
            }
        }, 1L, 1L);
    }

    // Applies movement restrictions.
    private void updateRestrictions(Player player) {
        var attribute =
                player.getAttribute(Attribute.MOVEMENT_SPEED);

        if (attribute == null) return;

        if (holdingVerdict(player)) {
            if (attribute.getModifier(slowKey) == null) {
                attribute.addModifier(new AttributeModifier(
                        slowKey,
                        -0.15,
                        AttributeModifier.Operation.MULTIPLY_SCALAR_1
                ));
            }
        } else {
            attribute.removeModifier(slowKey);
        }
    }

    private void removeSlow(Player player) {
        var attribute =
                player.getAttribute(Attribute.MOVEMENT_SPEED);

        if (attribute != null) {
            attribute.removeModifier(slowKey);
        }
    }

    // Player joins.
    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        getServer().getScheduler().runTask(
                this,
                () -> updateRestrictions(event.getPlayer())
        );
    }

    // Player leaves.
    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        removeSlow(event.getPlayer());
        saveCooldowns();
    }

    // Hotbar changes.
    @EventHandler
    public void onSlotChange(PlayerItemHeldEvent event) {
        getServer().getScheduler().runTask(
                this,
                () -> updateRestrictions(event.getPlayer())
        );
    }

    // Offhand swaps.
    @EventHandler
    public void onSwap(PlayerSwapHandItemsEvent event) {
        getServer().getScheduler().runTask(
                this,
                () -> updateRestrictions(event.getPlayer())
        );
    }

    // Dropping an item.
    @EventHandler
    public void onDrop(PlayerDropItemEvent event) {
        getServer().getScheduler().runTask(
                this,
                () -> updateRestrictions(event.getPlayer())
        );
    }

    // Sprinting disabled while holding Verdict.
    @EventHandler
    public void onSprint(PlayerToggleSprintEvent event) {
        if (event.isSprinting()
                && holdingVerdict(event.getPlayer())) {
            event.setCancelled(true);
        }
    }

    // Elytra disabled while holding Verdict.
    @EventHandler
    public void onGlide(EntityToggleGlideEvent event) {
        if (event.getEntity() instanceof Player player
                && event.isGliding()
                && holdingVerdict(player)) {
            event.setCancelled(true);
        }
    }

    // Load cooldowns from config.yml.
    private void loadCooldowns() {
        for (String key : getConfig().getKeys(false)) {
            try {
                cooldowns.put(
                        UUID.fromString(key),
                        getConfig().getLong(key)
                );
            } catch (IllegalArgumentException ignored) {
                getLogger().warning(
                        "Invalid cooldown UUID: " + key
                );
            }
        }
    }

    // Save cooldowns across restarts.
    private void saveCooldowns() {
        for (Map.Entry<UUID, Long> entry : cooldowns.entrySet()) {
            getConfig().set(
                    entry.getKey().toString(),
                    entry.getValue()
            );
        }

        saveConfig();
    }
}
