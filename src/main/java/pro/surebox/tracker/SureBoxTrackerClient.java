package pro.surebox.tracker;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.item.v1.ItemTooltipCallback;

public final class SureBoxTrackerClient implements ClientModInitializer {
    private int ticks = 0;

    @Override
    public void onInitializeClient() {
        PriceTracker.load();

        // Save to disk every ~10 seconds (only if something changed) and on exit.
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            if (++ticks >= 200) {
                ticks = 0;
                PriceTracker.saveIfDirty();
            }
        });
        ClientLifecycleEvents.CLIENT_STOPPING.register(client -> PriceTracker.saveIfDirty());

        // Show learned price info in the item tooltip inside the auction menu.
        ItemTooltipCallback.EVENT.register((stack, context, flag, lines) -> {
            if (PriceTracker.isAuctionScreen()) lines.addAll(PriceTracker.tooltipLines(stack));
        });
    }
}
