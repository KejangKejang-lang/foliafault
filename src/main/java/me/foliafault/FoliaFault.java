package me.foliafault;

import java.lang.reflect.Method;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;
import me.clip.placeholderapi.expansion.PlaceholderExpansion;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.plugin.RegisteredServiceProvider;
import org.bukkit.plugin.java.JavaPlugin;

public class FoliaFault extends JavaPlugin {
    private static final BigDecimal THOUSAND = BigDecimal.valueOf(1000);

    private final List<String> suffixes = new ArrayList<>();
    private int decimals = 2;

    // penyedia ekonomi Vault, dibaca lewat refleksi supaya tidak perlu jar tambahan
    private volatile RegisteredServiceProvider<Object> provider;
    private volatile Method getBalance;

    private Expansion expansion;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        decimals = Math.max(0, Math.min(6, getConfig().getInt("format.decimals", 2)));
        List<String> list = getConfig().getStringList("format.suffixes");
        if (list.isEmpty()) {
            list = List.of("K", "M", "B", "T", "Qi", "Sx", "Sp", "Oc", "No", "Dc");
        }
        suffixes.addAll(list);

        expansion = new Expansion(this);
        if (!expansion.register()) {
            getLogger().warning("Pengenal 'vault' sudah dipakai ekspansi lain. "
                    + "Hapus ekspansi Vault bawaan PlaceholderAPI supaya placeholder FoliaFault dipakai.");
        }
        getLogger().info("FoliaFault aktif.");
    }

    @Override
    public void onDisable() {
        if (expansion != null) expansion.unregister();
    }

    @SuppressWarnings("unchecked")
    private boolean resolve() {
        RegisteredServiceProvider<Object> rsp = provider;
        if (rsp != null && rsp.getPlugin().isEnabled() && getBalance != null) return true;
        try {
            Class<Object> cls = (Class<Object>) Class.forName(
                    "net.milkbowl.vault.economy.Economy", true, getClass().getClassLoader());
            RegisteredServiceProvider<Object> found = Bukkit.getServicesManager().getRegistration(cls);
            if (found == null) return false;
            getBalance = cls.getMethod("getBalance", OfflinePlayer.class);
            provider = found;
            return true;
        } catch (ReflectiveOperationException | LinkageError e) {
            return false;
        }
    }

    private double balance(OfflinePlayer p) {
        if (p == null || !resolve()) return 0.0;
        try {
            Object r = getBalance.invoke(provider.getProvider(), p);
            return r instanceof Number n ? n.doubleValue() : 0.0;
        } catch (ReflectiveOperationException e) {
            return 0.0;
        }
    }

    private static String plain(BigDecimal v) {
        return v.signum() == 0 ? "0" : v.stripTrailingZeros().toPlainString();
    }

    String raw(OfflinePlayer p) {
        double v = balance(p);
        if (Double.isNaN(v) || Double.isInfinite(v)) return "0";
        return plain(BigDecimal.valueOf(v).setScale(decimals, RoundingMode.DOWN));
    }

    String formatted(OfflinePlayer p) {
        double v = balance(p);
        if (Double.isNaN(v) || Double.isInfinite(v)) return "0";
        String sign = v < 0 ? "-" : "";
        BigDecimal x = BigDecimal.valueOf(Math.abs(v));
        int idx = -1;
        while (x.compareTo(THOUSAND) >= 0 && idx + 1 < suffixes.size()) {
            x = x.divide(THOUSAND, 12, RoundingMode.DOWN);
            idx++;
        }
        String num = plain(x.setScale(decimals, RoundingMode.DOWN));
        return sign + num + (idx >= 0 ? suffixes.get(idx) : "");
    }

    // ekspansi PlaceholderAPI: %vault_money% dan %vault_money_formatted%
    private static final class Expansion extends PlaceholderExpansion {
        private final FoliaFault plugin;

        Expansion(FoliaFault plugin) {
            this.plugin = plugin;
        }

        @Override
        public String getIdentifier() {
            return "vault";
        }

        @Override
        public String getAuthor() {
            return "FoliaFault";
        }

        @Override
        public String getVersion() {
            return plugin.getPluginMeta().getVersion();
        }

        @Override
        public boolean persist() {
            return true;
        }

        @Override
        public String onRequest(OfflinePlayer player, String params) {
            if (player == null) return "";
            switch (params.toLowerCase(java.util.Locale.ROOT)) {
                case "money":
                    return plugin.raw(player);
                case "money_formatted":
                    return plugin.formatted(player);
                default:
                    return null;
            }
        }
    }
}
