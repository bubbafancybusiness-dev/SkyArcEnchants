# SkyArcEnchants

SkyArcEnchants is a Paper plugin (1.20.4) that provides enchantment gems, dust boosting, and GUI-based application/removal.

Quick start
- Requirements: Java 17, Paper 1.20.4 server
- Build: mvn -U clean package
- Drop resulting JAR into server's plugins folder
- On first run the plugin will copy enchants.yml, guis.yml, messages.yml into plugins/SkyArcEnchants/

Files of interest
- src/main/java/... : Java source files
- src/main/resources/enchants.yml — enchant definitions, dust tiers, unexamined template
- src/main/resources/guis.yml — GUI text/layout, sounds, XP costs
- src/main/resources/messages.yml — all player-facing messages

Notes
- Unexamined gems are generic per-tier items. Placing one in the Examine GUI will reveal a random enchant.
- Apply/Remove/Examine actions cost configurable XP levels.
- Only allowed items can be placed into GUI slots as enforced by GUIManager.