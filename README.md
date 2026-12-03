# SureBox Auction Tracker (prototype)

Client-side Fabric project for Minecraft 1.21.11.

## What this prototype is intended to do
- Read listing prices from item tooltip lore in the currently open menu titled "Аукцион".
- Automatically record every listing price it sees while the auction is open (no clicking, no commands).
- Keep the last 50 prices per item (ID + name + stack size) and compare against the median.
- Show the typical price and % difference in the item tooltip.
- Draw a translucent slot tint:
  - green: at least 20% below the typical price;
  - yellow: 10–19% below typical;
  - red: more than 10% above typical.
- Save price history to `config/surebox-auction-prices.properties`.

## Important limitations
- This is a source prototype, not a verified ready-to-install JAR.
- It only sees listings that the game client has actually received/rendered. It does not monitor the server while Minecraft is closed or while the auction is not open.
- It does not click, buy, send custom packets, bypass server controls, or automate purchases.
- The example parser assumes the tooltip line is formatted like `Стоимость: 1.000$`.
- It needs testing against the exact SureBox menu and server rules. Use it only if the server permits client-side price overlays.

## Build
1. Install a Java 21 JDK and Gradle.
2. Open this folder in IntelliJ IDEA as a Gradle project.
3. Run the Gradle task `build`.
4. If the build succeeds, the remapped JAR will be in `build/libs/`.
5. Put that JAR in the Minecraft `mods` folder alongside Fabric API for 1.21.11.

The Fabric toolchain versions are declared in `gradle.properties`; check Fabric's version selector if you update them.
