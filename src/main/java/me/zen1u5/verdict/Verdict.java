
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
import java.util.Map;
import java.util.UUID;

public final class Verdict extends JavaPlugin implements Listener {

    private NamespacedKey verdictKey;
    private NamespacedKey slowKey;

    private final Map<UUID, Long> cooldowns = new HashMap<>();

    private static final long COOLDOWN = 90_000L;
    private static final double MAX_RANGE = 100.0;

    @Override
    public void onEnable() {
        verdictKey = new NamespacedKey(this, "verdict");
        slowKey = new NamespacedKey(this, "slow");

        getServer().getPluginManager().registerEvents(this, this);
        getCommand("verdict").setExecutor(this);

        getLogger().info("Verdict enabled!");
    }

    @Override
    public void onDisable() {
        for (Player player : getServer().getOnlinePlayers()) {
            removeSlow(player);
        }
    }

    private ItemStack createVerdict() {
        ItemStack item = new ItemStack(Material.CROSSBOW);
        CrossbowMeta meta = (CrossbowMeta) item.getItemMeta();

        meta.setDisplayName("§4§lVERDICT");
        meta.setLore(java.util.List.of(
                "§7A final judgment.",
                "§c90-second cooldown",
                "§c5-second reload",
                "§c100-block range"
        ));

        meta.getPersistentDataContainer().set(
                verdictKey, PersistentDataType.BYTE, (byte) 1
        );

        item.setItemMeta(meta);
        return item;
    }

    private boolean isVerdict(ItemStack item) {
        return item != null
                && item.getType() == Material.CROSSBOW
                && item.hasItemMeta()
                && item.getItemMeta().getPersistentDataContainer()
                .has(verdictKey, PersistentDataType.BYTE);
    }

    private boolean holdingVerdict(Player player) {
        return isVerdict(player.getInventory().getItemInMainHand())
                || isVerdict(player.getInventory().getItemInOffHand());
    }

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

        player.getInventory().addItem(createVerdict());
        return true;
    }

    @EventHandler
    public void onShoot(EntityShootBowEvent event) {
        if (!(event.getEntity() instanceof Player player)
                || !isVerdict(event.getBow())) {
            return;
        }

        long now = System.currentTimeMillis();
        UUID id = player.getUniqueId();

        if (cooldowns.getOrDefault(id, 0L) > now) {
            event.setCancelled(true);
            return;
        }

        if (!(event.getProjectile() instanceof Arrow arrow)) {
            event.setCancelled(true);
            return;
        }

        cooldowns.put(id, now + COOLDOWN);

        getServer().getScheduler().runTaskTimer(this, task -> {
            if (!arrow.isValid() || arrow.isDead()) {
                task.cancel();
                return;
            }

            if (arrow.getLocation().distanceSquared(
                    player.getLocation()) > MAX_RANGE * MAX_RANGE) {
                arrow.remove();
                task.cancel();
            }
        }, 1L, 1L);
    }

    private void updateRestrictions(Player player) {
        var attribute = player.getAttribute(Attribute.MOVEMENT_SPEED);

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

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        updateRestrictions(event.getPlayer());
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        removeSlow(event.getPlayer());
    }

    @EventHandler
    public void onSlotChange(PlayerItemHeldEvent event) {
        getServer().getScheduler().runTask(
                this, () -> updateRestrictions(event.getPlayer())
        );
    }

    @EventHandler
    public void onSwap(PlayerSwapHandItemsEvent event) {
        getServer().getScheduler().runTask(
                this, () -> updateRestrictions(event.getPlayer())
        );
    }

    @EventHandler
    public void onSprint(PlayerToggleSprintEvent event) {
        if (event.isSprinting() && holdingVerdict(event.getPlayer())) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onGlide(EntityToggleGlideEvent event) {
        if (event.getEntity() instanceof Player player
                && event.isGliding()
                && holdingVerdict(player)) {
            event.setCancelled(true);
        }
    }

    private void removeSlow(Player player) {
        var attribute = player.getAttribute(Attribute.MOVEMENT_SPEED);
        if (attribute != null) {
            attribute.removeModifier(slowKey);
        }
    }
}
