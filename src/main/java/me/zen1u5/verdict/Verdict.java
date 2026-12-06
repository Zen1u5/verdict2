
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
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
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
    private static final int COOLDOWN_TICKS = 1800;
    private static final double MAX_RANGE = 100.0;
    private static final double ARROW_DAMAGE = 40.0;

    @Override
    public void onEnable() {
        verdictKey = new NamespacedKey(this, "verdict");
        slowKey = new NamespacedKey(this, "verdict_slow");

        loadCooldowns();

        getServer().getPluginManager().registerEvents(this, this);

        if (getCommand("verdict") != null) {
            getCommand("verdict").setExecutor(this);
        }

        for (Player player : getServer().getOnlinePlayers()) {
            restoreCooldown(player);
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
                "§c✥  Damage: §740",
                "§c◷  Cooldown: §790s",
                "§c➶  Range: §7100 Blocks",
                "§c♟  Movement Speed: §7-15%",
                "§c⊗  Sprinting: §7Disabled",
                "§c➤  Elytra: §7Disabled",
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
            return true;
        }

        Map<Integer, ItemStack> leftover =
                player.getInventory().addItem(createVerdict());

        leftover.values().forEach(item ->
                player.getWorld().dropItemNaturally(
                        player.getLocation(), item
                )
        );

        return true;
    }

    // Handles firing, damage and the 90-second cooldown.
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
            return;
        }

        if (!(event.getProjectile() instanceof Arrow arrow)) {
            event.setCancelled(true);
            return;
        }

        // Start the 90-second cooldown.
        cooldowns.put(id, now + COOLDOWN);

        // Pearl-style cooldown animation.
        player.setCooldown(Material.CROSSBOW, COOLDOWN_TICKS);

        // Increased damage, without bypassing protections.
        arrow.setDamage(ARROW_DAMAGE);

        saveCooldowns();

        // Measure range from the firing position.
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

    // Restore cooldown animation after reconnecting.
    private void restoreCooldown(Player player) {
        long remaining =
                cooldowns.getOrDefault(player.getUniqueId(), 0L)
                        - System.currentTimeMillis();

        if (remaining > 0) {
            int ticks = (int) Math.ceil(remaining / 50.0);
            player.setCooldown(Material.CROSSBOW, ticks);
        }
    }

    // Movement restrictions.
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

    // Refresh restrictions after inventory changes.
    private void refresh(Player player) {
        getServer().getScheduler().runTask(
                this,
                () -> updateRestrictions(player)
        );
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();

        restoreCooldown(player);
        refresh(player);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        removeSlow(event.getPlayer());
        saveCooldowns();
    }

    @EventHandler
    public void onSlotChange(PlayerItemHeldEvent event) {
        refresh(event.getPlayer());
    }

    @EventHandler
    public void onSwap(PlayerSwapHandItemsEvent event) {
        refresh(event.getPlayer());
    }

    @EventHandler
    public void onDrop(PlayerDropItemEvent event) {
        refresh(event.getPlayer());
    }

    @EventHandler
    public void onInventoryClick(InventoryClickEvent event) {
        if (event.getWhoClicked() instanceof Player player) {
            refresh(player);
        }
    }

    @EventHandler
    public void onInventoryDrag(InventoryDragEvent event) {
        if (event.getWhoClicked() instanceof Player player) {
            refresh(player);
        }
    }

    // Disable sprinting while holding Verdict.
    @EventHandler
    public void onSprint(PlayerToggleSprintEvent event) {
        if (event.isSprinting()
                && holdingVerdict(event.getPlayer())) {
            event.setCancelled(true);
        }
    }

    // Disable Elytra activation while holding Verdict.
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
                getLogger().warning("Invalid cooldown UUID: " + key);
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
