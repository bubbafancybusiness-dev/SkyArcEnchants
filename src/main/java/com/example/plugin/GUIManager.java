import org.bukkit.event.inventory.InventoryClickEvent;

public class GUIManager {

    // Other code...

    private void handleClickInExamineGui(InventoryClickEvent event) {
        int slot = event.getSlot();
        
        // Allowed slots now include the 'back slot'.
        List<Integer> allowedSlots = Arrays.asList(10, 11, 12, 13, 14, 15, 16, BACK_SLOT);
        
        if (!allowedSlots.contains(slot)) {
            event.setCancelled(true); // Prevent click on the disallowed slots.
            return;
        }
        
        // Explicit back button handling logic.
        if (slot == BACK_SLOT) {
            event.setCancelled(true); // Cancel the event before proceeding.
            returnAllItemsToPlayer(event.getWhoClicked());
            openMainGUI(event.getWhoClicked());
        }
    }

    // Global guard improvement logic.
    public void globalGuard(InventoryClickEvent event) {
        if (isExamineGUI(event.getInventory())) {
            int slot = event.getSlot();
            List<Integer> allowedSlots = Arrays.asList(10, 11, 12, 13, 14, 15, 16, BACK_SLOT);
            if (!allowedSlots.contains(slot)) {
                event.setCancelled(true); // Cancel click outside valid slots.
            }
        }
    }

    // Other code...
}