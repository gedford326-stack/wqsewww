package pro.surebox.tracker;

import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemLore;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Passive local price tracker. Whenever the auction menu is open, every listing
 * the client renders is recorded automatically. Nothing is clicked, sent or bought.
 */
public final class PriceTracker {
    private static final Pattern PRICE =
            Pattern.compile("Стоимость:\\s*([0-9][0-9 .,_]*)\\s*\\$", Pattern.CASE_INSENSITIVE);

    private static final int WINDOW = 50;       // last N prices kept per item
    private static final int MIN_SAMPLES = 3;   // need this many before highlighting
    private static final int MAX_SEEN = 20000;

    private static final Map<String, LinkedList<Long>> HISTORY = new HashMap<>();
    private static final Set<String> SEEN = new LinkedHashSet<>();
    private static final Path FILE = FabricLoader.getInstance()
            .getConfigDir().resolve("surebox-auction-prices.properties");
    private static boolean dirty = false;

    private PriceTracker() {}

    public static boolean isAuctionScreen() {
        var screen = Minecraft.getInstance().screen;
        return screen != null && screen.getTitle().getString().toLowerCase().contains("аукцион");
    }

    public static synchronized void load() {
        if (!Files.exists(FILE)) return;
        Properties p = new Properties();
        try (Reader reader = Files.newBufferedReader(FILE)) {
            p.load(reader);
        } catch (Exception e) {
            System.err.println("[SureBox Tracker] Could not load price history: " + e.getMessage());
            return;
        }
        for (String key : p.stringPropertyNames()) {
            LinkedList<Long> list = new LinkedList<>();
            for (String part : p.getProperty(key, "").split(";")) {
                try {
                    long v = Long.parseLong(part.trim());
                    if (v > 0) list.add(v);
                } catch (NumberFormatException ignored) {}
            }
            if (!list.isEmpty()) HISTORY.put(key, list);
        }
    }

    public static synchronized void saveIfDirty() {
        if (!dirty) return;
        Properties p = new Properties();
        HISTORY.forEach((key, list) -> {
            StringBuilder sb = new StringBuilder();
            for (long v : list) { if (sb.length() > 0) sb.append(';'); sb.append(v); }
            p.setProperty(key, sb.toString());
        });
        try {
            Files.createDirectories(FILE.getParent());
            try (Writer writer = Files.newBufferedWriter(FILE)) {
                p.store(writer, "SureBox Auction Tracker local price history");
            }
            dirty = false;
        } catch (IOException e) {
            System.err.println("[SureBox Tracker] Could not save price history: " + e.getMessage());
        }
    }

    /** Called while rendering a slot: records the listing and returns an ARGB tint (0 = none). */
    public static synchronized int highlightColor(ItemStack stack) {
        Listing listing = readListing(stack);
        if (listing == null) return 0;
        record(listing);

        Double discount = discount(listing);
        if (discount == null) return 0;
        if (discount >= 0.20) return 0x6630D050;   // green: very cheap
        if (discount >= 0.10) return 0x66E0C030;   // yellow: cheap
        if (discount < -0.10) return 0x66D04040;   // red: overpriced
        return 0;
    }

    /** Extra tooltip lines with the learned median and the difference. */
    public static synchronized List<Component> tooltipLines(ItemStack stack) {
        Listing listing = readListing(stack);
        if (listing == null) return List.of();
        LinkedList<Long> list = HISTORY.get(listing.key);
        if (list == null || list.size() < MIN_SAMPLES) {
            return List.of(Component.literal("[Tracker] Мало данных для сравнения")
                    .withStyle(ChatFormatting.DARK_GRAY));
        }
        long median = median(list);
        double d = (median - listing.price) / (double) median;
        ChatFormatting color = d >= 0.10 ? ChatFormatting.GREEN
                : d < -0.10 ? ChatFormatting.RED : ChatFormatting.GRAY;
        String sign = d >= 0 ? "дешевле на " : "дороже на ";
        return List.of(
                Component.literal("[Tracker] Типичная цена: " + median + "$ (" + list.size() + " лотов)")
                        .withStyle(ChatFormatting.GRAY),
                Component.literal("[Tracker] " + sign + Math.round(Math.abs(d) * 100) + "%")
                        .withStyle(color));
    }

    private static Double discount(Listing listing) {
        LinkedList<Long> list = HISTORY.get(listing.key);
        if (list == null || list.size() < MIN_SAMPLES) return null;
        long median = median(list);
        if (median <= 0) return null;
        return (median - listing.price) / (double) median;
    }

    private static void record(Listing listing) {
        // Expiry timer changes every second, so it is intentionally NOT part of the signature.
        String signature = listing.key + "|" + listing.price + "|" + listing.seller;
        if (!SEEN.add(signature)) return;
        if (SEEN.size() > MAX_SEEN) {
            Iterator<String> it = SEEN.iterator();
            it.next();
            it.remove();
        }
        LinkedList<Long> list = HISTORY.computeIfAbsent(listing.key, k -> new LinkedList<>());
        list.add(listing.price);
        while (list.size() > WINDOW) list.removeFirst();
        dirty = true;
    }

    private static long median(List<Long> values) {
        List<Long> sorted = new ArrayList<>(values);
        Collections.sort(sorted);
        int n = sorted.size();
        return n % 2 == 1 ? sorted.get(n / 2) : (sorted.get(n / 2 - 1) + sorted.get(n / 2)) / 2;
    }

    private static Listing readListing(ItemStack stack) {
        if (stack == null || stack.isEmpty()) return null;
        ItemLore lore = stack.get(DataComponents.LORE);
        if (lore == null) return null;

        String allLore = String.join("\n", lore.lines().stream().map(Component::getString).toList());
        Matcher matcher = PRICE.matcher(allLore);
        if (!matcher.find()) return null;

        String digits = matcher.group(1).replaceAll("[^0-9]", "");
        if (digits.isEmpty()) return null;
        try {
            long price = Long.parseLong(digits);
            if (price <= 0) return null;
            String seller = extractLineValue(allLore, "Продавец:");
            String itemId = BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
            String key = itemId + "|" + stack.getHoverName().getString() + "|x" + stack.getCount();
            return new Listing(key, price, seller);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static String extractLineValue(String text, String prefix) {
        for (String line : text.split("\\R")) {
            int at = line.indexOf(prefix);
            if (at >= 0) return line.substring(at + prefix.length()).trim();
        }
        return "";
    }

    private record Listing(String key, long price, String seller) {}
}
